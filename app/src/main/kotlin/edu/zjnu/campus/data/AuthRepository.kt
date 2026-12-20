package edu.zjnu.campus.data

import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.CasCrypto
import edu.zjnu.campus.core.PersistentCookieJar
import edu.zjnu.campus.core.Redactor
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.LoginOutcome
import edu.zjnu.campus.data.model.MfaChallenge
import edu.zjnu.campus.data.model.MfaMethod
import edu.zjnu.campus.data.model.SessionCheckState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URLEncoder

class AuthRepository(
  private val client: OkHttpClient,
  private val cookieJar: PersistentCookieJar,
) {
  private val json = Json { ignoreUnknownKeys = true }

  suspend fun checkSessionState(): SessionCheckState = withContext(Dispatchers.IO) {
    if (!cookieJar.hasAnyCookies()) return@withContext SessionCheckState.EXPIRED
    runCatching {
      val res = CampusHttp.followGetRedirects(
        client,
        "${CampusConstants.WEBVPN_ORIGIN}/",
        userAgent = CampusConstants.AUTH_USER_AGENT,
      )
      if (isPortalPage(res.finalUrl, res.statusCode, res.body)) {
        SessionCheckState.VALID
      } else {
        SessionCheckState.EXPIRED
      }
    }.getOrElse {
      SessionCheckState.NETWORK_ERROR
    }
  }

  suspend fun checkSessionValid(): Boolean = checkSessionState() == SessionCheckState.VALID

  suspend fun importWebViewSession(
    rootCookieHeader: String?,
    authCookieHeader: String?,
  ): SessionCheckState = withContext(Dispatchers.IO) {
    val rootRaw = rootCookieHeader.orEmpty().trim()
    if (rootRaw.isEmpty()) return@withContext SessionCheckState.EXPIRED
    cookieJar.clearSessionCookies()
    val rootUrl = "${CampusConstants.WEBVPN_ORIGIN}/".toHttpUrl()
    val rootMap = cookieJar.importCookieHeader(rootUrl, rootRaw, pathOverride = "/")
    val authUrlStr = WrdVpn.toWebVpnUrl("http://authserver.zjnu.edu.cn/authserver/")
    val authUrl = authUrlStr.toHttpUrl()
    val authPath = authUrl.encodedPath.trimEnd('/').ifEmpty { "/authserver" }
    val authFiltered = authCookieHeader.orEmpty()
      .split(";")
      .map { it.trim() }
      .filter { pair ->
        val eq = pair.indexOf('=')
        if (eq <= 0) return@filter false
        val name = pair.substring(0, eq).trim()
        val value = pair.substring(eq + 1).trim()
        name.isNotEmpty() && rootMap[name] != value
      }
      .joinToString("; ")
    val authMap = if (authFiltered.isNotEmpty()) {
      cookieJar.importCookieHeader(authUrl, authFiltered, pathOverride = authPath)
    } else {
      emptyMap()
    }
    val bfp = authMap.entries.firstOrNull { it.key.equals("MULTIFACTOR_BROWSER_FINGERPRINT", ignoreCase = true) }?.value
      ?: rootMap.entries.firstOrNull { it.key.equals("MULTIFACTOR_BROWSER_FINGERPRINT", ignoreCase = true) }?.value
    if (!bfp.isNullOrBlank()) {
      cookieJar.saveDeviceBfp(bfp)
    }
    checkSessionState()
  }

  fun clearSession(resetDeviceBfp: Boolean = false) {
    cookieJar.clearSessionCookies()
    if (resetDeviceBfp) {
      cookieJar.getOrCreateDeviceBfp(reset = true)
    }
  }

  suspend fun loginWithPassword(
    username: String,
    password: String,
    rememberMe: Boolean = true,
    freshSession: Boolean = false,
  ): LoginOutcome = withContext(Dispatchers.IO) {
    runCatching {
      if (freshSession) {
        cookieJar.clearSessionCookies()
      }
      val deviceBfp = cookieJar.getOrCreateDeviceBfp(reset = false)

      var entry = CampusHttp.followGetRedirects(
        client,
        "${CampusConstants.WEBVPN_ORIGIN}/",
        userAgent = CampusConstants.AUTH_USER_AGENT,
      )
      if (isPortalPage(entry.finalUrl, entry.statusCode, entry.body)) {
        return@withContext LoginOutcome.LoggedIn
      }
      // 若本地残留半登录态或旧账号 Cookie 导致入口停在非登录页（如 improveUserInfo / reAuthCheck），清一次会话 Cookie 重试
      if (!freshSession && "/authserver/login" !in entry.finalUrl && "/authserver/" in entry.finalUrl && cookieJar.hasAnyCookies()) {
        cookieJar.clearSessionCookies()
        entry = CampusHttp.followGetRedirects(
          client,
          "${CampusConstants.WEBVPN_ORIGIN}/",
          userAgent = CampusConstants.AUTH_USER_AGENT,
        )
        if (isPortalPage(entry.finalUrl, entry.statusCode, entry.body)) {
          return@withContext LoginOutcome.LoggedIn
        }
      }
      if ("/authserver/login" !in entry.finalUrl) {
        if (looksLikeImproveInfo(entry.finalUrl, entry.body)) {
          cookieJar.clearSessionCookies()
          return@withContext LoginOutcome.Failed(IMPROVE_INFO_MESSAGE)
        }
        return@withContext LoginOutcome.Failed("未跳转到预期登录页: ${Redactor.redactUrl(entry.finalUrl)}")
      }

      val loginUrl = entry.finalUrl
      val parsedForm = parseLoginForm(entry.body, loginUrl)
        ?: return@withContext LoginOutcome.Failed("解析统一身份认证表单失败，页面结构可能已变更。")

      // 复刻 common-header.js：在提交前注册设备标识 MULTIFACTOR_BROWSER_FINGERPRINT
      registerBfp(loginUrl, deviceBfp)

      // 按 login.js 逻辑预检验证码（不绕过）
      if (checkNeedCaptcha(loginUrl, username) == true) {
        return@withContext LoginOutcome.CaptchaRequired("账号触发图形/滑块验证码，请稍后重试或先在浏览器完成一次验证。")
      }

      val formBuilder = FormBody.Builder()
      for ((k, v) in parsedForm.fields) {
        when (k) {
          "username" -> formBuilder.add("username", username.trim())
          "password" -> formBuilder.add("password", CasCrypto.encryptPassword(password, parsedForm.salt))
          else -> formBuilder.add(k, v)
        }
      }
      if ("username" !in parsedForm.fields) formBuilder.add("username", username.trim())
      if ("password" !in parsedForm.fields) formBuilder.add("password", CasCrypto.encryptPassword(password, parsedForm.salt))
      if (rememberMe) formBuilder.add("rememberMe", "true")

      val postReq = Request.Builder()
        .url(parsedForm.submitUrl)
        .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", loginUrl)
        .post(formBuilder.build())
        .build()

      val afterPost = client.newCall(postReq).execute().use { resp ->
        val loc = resp.header("Location")
        if (resp.code in setOf(301, 302, 303, 307, 308) && !loc.isNullOrBlank()) {
          val nextUrl = resp.request.url.resolve(loc)?.toString()
            ?: return@withContext LoginOutcome.Failed("无法解析登录后跳转地址。")
          CampusHttp.followGetRedirects(client, nextUrl, userAgent = CampusConstants.AUTH_USER_AGENT)
        } else {
          edu.zjnu.campus.core.RedirectTraceResult(resp.request.url.toString(), resp.code, resp.body?.string().orEmpty(), null)
        }
      }

      if (isPortalPage(afterPost.finalUrl, afterPost.statusCode, afterPost.body)) {
        return@withContext LoginOutcome.LoggedIn
      }

      if (looksLikeMfa(afterPost.finalUrl, afterPost.body)) {
        val challenge = parseMfaChallenge(afterPost.finalUrl, afterPost.body, username.trim())
          ?: return@withContext LoginOutcome.Failed("触发二次验证但未能解析验证方式。")
        return@withContext LoginOutcome.MfaRequired(challenge)
      }

      if (looksLikeImproveInfo(afterPost.finalUrl, afterPost.body)) {
        cookieJar.clearSessionCookies()
        return@withContext LoginOutcome.Failed(IMPROVE_INFO_MESSAGE)
      }

      val errTip = extractErrorTip(afterPost.body)
      if (!errTip.isNullOrBlank()) {
        LoginOutcome.Failed(Redactor.redactText(errTip))
      } else {
        LoginOutcome.Failed("登录未进入门户 (HTTP ${afterPost.statusCode})")
      }
    }.getOrElse { exc ->
      LoginOutcome.Failed("网络或认证异常: ${exc.message ?: exc.javaClass.simpleName}")
    }
  }

  suspend fun switchMfaMethod(challenge: MfaChallenge, targetType: String): Result<MfaChallenge> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (challenge.currentType == targetType) return@runCatching challenge
        val url = challenge.reAuthUrl.toHttpUrl().resolve("changeReAuthType.do")!!.toString()
        val body = FormBody.Builder()
          .add("isMultifactor", challenge.isMultifactor)
          .add("reAuthType", targetType)
          .add("service", challenge.service)
          .build()
        val req = Request.Builder()
          .url(url)
          .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
          .header("Origin", CampusConstants.WEBVPN_ORIGIN)
          .header("Referer", challenge.reAuthUrl)
          .header("X-Requested-With", "XMLHttpRequest")
          .post(body)
          .build()
        client.newCall(req).execute().use { resp ->
          val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
          if (obj["code"]?.jsonPrimitive?.contentOrNull != "1") {
            val msg = obj["message"]?.jsonPrimitive?.contentOrNull ?: "切换验证方式失败"
            throw IllegalStateException(Redactor.redactText(msg))
          }
          val dataObj = obj["data"] as? JsonObject
          val newType = dataObj?.get("reAuthType")?.jsonPrimitive?.contentOrNull ?: targetType
          challenge.copy(currentType = newType)
        }
      }
    }

  suspend fun sendMfaDynamicCode(challenge: MfaChallenge): Result<Pair<String, Int>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val authCodeTypeName = DYNAMIC_CODE_TYPE_MAP[challenge.currentType]?.second
          ?: throw IllegalStateException("当前方式 (${challenge.currentType}) 不支持发送动态码")
        val url = challenge.reAuthUrl.toHttpUrl().resolve("../dynamicCode/getDynamicCodeByReauth.do")!!.toString()
        val body = FormBody.Builder()
          .add("userName", challenge.reAuthUserId)
          .add("authCodeTypeName", authCodeTypeName)
          .build()
        val req = Request.Builder()
          .url(url)
          .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
          .header("Origin", CampusConstants.WEBVPN_ORIGIN)
          .header("Referer", challenge.reAuthUrl)
          .header("X-Requested-With", "XMLHttpRequest")
          .post(body)
          .build()
        client.newCall(req).execute().use { resp ->
          val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
          val res = obj["res"]?.jsonPrimitive?.contentOrNull.orEmpty()
          val msg = Redactor.redactText(obj["returnMessage"]?.jsonPrimitive?.contentOrNull.orEmpty())
          val cooldown = obj["codeTime"]?.jsonPrimitive?.intOrNull ?: 120
          when (res) {
            "success", "wechat_success", "cpdaily_success", "other_success" ->
              (msg.ifBlank { "验证码已发送" }) to cooldown
            "code_time_fail" ->
              (msg.ifBlank { "发送过于频繁，请使用已收到的验证码或稍后再试" }) to cooldown
            else ->
              throw IllegalStateException(msg.ifBlank { "发送失败 ($res)" })
          }
        }
      }
    }

  suspend fun submitMfaCode(
    challenge: MfaChallenge,
    code: String,
    trustDevice: Boolean,
  ): LoginOutcome = withContext(Dispatchers.IO) {
    runCatching {
      val trimmed = code.trim()
      if (trimmed.isEmpty()) return@withContext LoginOutcome.Failed("请输入验证码")
      // 提交前再次确保设备指纹已注册到当前会话，避免弱网/切网导致 bfp 丢失后回调死循环回二验页
      val deviceBfp = cookieJar.getOrCreateDeviceBfp(reset = false)
      val bfpOk = registerBfp(challenge.reAuthUrl, deviceBfp)

      val url = challenge.reAuthUrl.toHttpUrl().resolve("reAuthSubmit.do")!!.toString()
      val isOtp = challenge.currentType == "10"
      val fb = FormBody.Builder()
        .add("service", challenge.service)
        .add("reAuthType", challenge.currentType)
        .add("isMultifactor", challenge.isMultifactor)
        .add("password", "")
        .add("dynamicCode", if (isOtp) "" else trimmed)
        .add("uuid", "")
        .add("answer1", "")
        .add("answer2", "")
        .add("otpCode", if (isOtp) trimmed else "")
      if (challenge.isSleepAccount == "0") {
        fb.add("skipTmpReAuth", if (trustDevice) "true" else "false")
      }
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", challenge.reAuthUrl)
        .header("X-Requested-With", "XMLHttpRequest")
        .post(fb.build())
        .build()

      client.newCall(req).execute().use { resp ->
        val rawBody = resp.body?.string().orEmpty()
        if (resp.code != 200 || !rawBody.trimStart().startsWith("{")) {
          return@withContext LoginOutcome.Failed("验证码校验接口返回异常 (HTTP ${resp.code})")
        }
        val obj = json.parseToJsonElement(rawBody).jsonObject
        val errCode = obj["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val rawMsg = obj["msg"]?.jsonPrimitive?.contentOrNull
          ?.ifBlank { null }
          ?: obj["message"]?.jsonPrimitive?.contentOrNull?.ifBlank { null }
          ?: obj["returnMessage"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val msg = Redactor.redactText(rawMsg)
        // 实测成功返回 code="reAuth_success"；非成功状态立即提示，避免误判进入回调页
        if (errCode.isNotEmpty() && errCode != "reAuth_success") {
          return@withContext LoginOutcome.Failed(msg.ifBlank { "验证码校验失败 (code=$errCode)" })
        }
      }

      // 回调 /authserver/login?service=... 进入 WebVPN 门户
      val callbackBase = challenge.reAuthUrl.toHttpUrl().resolve("../login")!!.toString()
      val effectiveService = challenge.service.ifBlank {
        runCatching { challenge.reAuthUrl.toHttpUrl().queryParameter("service").orEmpty() }.getOrDefault("")
      }
      val callbackUrl = if (effectiveService.isNotBlank()) {
        "$callbackBase?service=${URLEncoder.encode(effectiveService, "UTF-8")}"
      } else {
        callbackBase
      }
      val hasBfpCookie = cookieJar.hasCookieNamed(callbackBase.toHttpUrl(), "MULTIFACTOR_BROWSER_FINGERPRINT")
      val finalPage = CampusHttp.followGetRedirects(
        client,
        callbackUrl,
        maxHops = 25,
        userAgent = CampusConstants.AUTH_USER_AGENT,
      )
      if (isPortalPage(finalPage.finalUrl, finalPage.statusCode, finalPage.body)) {
        return@withContext LoginOutcome.LoggedIn
      }
      if (looksLikeImproveInfo(finalPage.finalUrl, finalPage.body)) {
        cookieJar.clearSessionCookies()
        return@withContext LoginOutcome.Failed(IMPROVE_INFO_MESSAGE)
      }

      // 部分情况下会话已建立，补查一次 WebVPN 门户根路径
      val portalFallback = runCatching {
        CampusHttp.followGetRedirects(
          client,
          "${CampusConstants.WEBVPN_ORIGIN}/",
          maxHops = 20,
          userAgent = CampusConstants.AUTH_USER_AGENT,
        )
      }.getOrNull()
      if (portalFallback != null && isPortalPage(portalFallback.finalUrl, portalFallback.statusCode, portalFallback.body)) {
        return@withContext LoginOutcome.LoggedIn
      }

      LoginOutcome.Failed(
        describeCallbackFailure(
          statusCode = finalPage.statusCode,
          finalUrl = finalPage.finalUrl,
          html = finalPage.body,
          bfpOk = bfpOk,
          hasBfpCookie = hasBfpCookie,
        ),
      )
    }.getOrElse { exc ->
      LoginOutcome.Failed("二验提交异常: ${exc.message ?: exc.javaClass.simpleName}")
    }
  }

  private fun registerBfp(loginUrl: String, bfp: String): Boolean = runCatching {
    val base = loginUrl.toHttpUrl()
    val rel = if ("/reAuthCheck/" in loginUrl) "../bfp/info" else "bfp/info"
    val target = base.resolve(rel)!!.newBuilder()
      .addQueryParameter("bfp", bfp)
      .addQueryParameter("_", System.currentTimeMillis().toString())
      .build()
    val req = Request.Builder()
      .url(target)
      .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
      .header("Referer", loginUrl)
      .header("X-Requested-With", "XMLHttpRequest")
      .get()
      .build()
    client.newCall(req).execute().use { it.code == 200 }
  }.getOrDefault(false)

  private fun checkNeedCaptcha(loginUrl: String, username: String): Boolean? = runCatching {
    val target = loginUrl.toHttpUrl().resolve("checkNeedCaptcha.htl")!!.newBuilder()
      .addQueryParameter("username", username.trim())
      .build()
    val req = Request.Builder()
      .url(target)
      .header("User-Agent", CampusConstants.AUTH_USER_AGENT)
      .header("Referer", loginUrl)
      .header("X-Requested-With", "XMLHttpRequest")
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      if (resp.code != 200) return@runCatching null
      val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
      obj["isNeed"]?.jsonPrimitive?.booleanOrNull
    }
  }.getOrNull()

  companion object {
    val DYNAMIC_CODE_TYPE_MAP: Map<String, Pair<String, String>> = mapOf(
      "3" to ("短信验证码" to "reAuthDynamicCodeType"),
      "4" to ("企业微信验证码" to "reAuthWChatDynamicCodeType"),
      "5" to ("今日校园验证码" to "reAuthCpdailyDynamicCodeType"),
      "11" to ("邮箱验证码" to "reAuthEmailDynamicCodeType"),
      "12" to ("钉钉验证码" to "reAuthDingTalkDynamicCodeType"),
      "13" to ("WeLink验证码" to "reAuthWeLinkDynamicCodeType"),
      "15" to ("公众号验证码" to "reAuthWeChatServiceDynamicCodeType"),
    )

    data class ParsedLoginForm(
      val submitUrl: String,
      val fields: Map<String, String>,
      val salt: String,
    )

    const val IMPROVE_INFO_MESSAGE =
      "该账号在统一身份认证触发了「完善个人信息」拦截，暂无法直接进入应用。请先用浏览器打开学校 WebVPN（webvpn.zjnu.edu.cn）按提示完成信息完善后再回来登录。"

    fun isPortalPage(url: String, statusCode: Int, html: String): Boolean {
      if (statusCode != 200) return false
      val parsed = runCatching { url.toHttpUrl() }.getOrNull() ?: return false
      if (!parsed.host.equals(CampusConstants.WEBVPN_HOST, ignoreCase = true)) return false
      if (parsed.encodedPath != "/" && parsed.encodedPath.isNotEmpty()) return false
      return "资源访问控制系统" in html || "wrdvpn-navbar__user" in html
    }

    fun looksLikeMfa(url: String, html: String): Boolean {
      val low = url.lowercase()
      if ("reauth" in low || "/mfa" in low) return true
      return "var reAuthParams" in html || "多因子认证" in html
    }

    fun looksLikeImproveInfo(url: String, html: String): Boolean {
      val low = url.lowercase()
      if ("/authserver/improveinfo" in low || "improveuserinfo" in low) return true
      if ("/authserver/" !in low) return false
      val title = runCatching { Jsoup.parse(html).title().trim() }.getOrDefault("")
      return "完善信息" in title || "完善个人信息" in title
    }

    fun parseLoginForm(html: String, pageUrl: String): ParsedLoginForm? {
      val doc = Jsoup.parse(html, pageUrl)
      val form = doc.selectFirst("#loginViewDiv #pwdFromId") ?: doc.selectFirst("form#pwdFromId") ?: return null
      val action = form.attr("action").trim()
      val pageHttp = pageUrl.toHttpUrl()
      val rawSubmit = if (action.isNotEmpty()) pageHttp.resolve(action) ?: pageHttp else pageHttp
      val submitUrl = if (rawSubmit.encodedQuery.isNullOrEmpty() && !pageHttp.encodedQuery.isNullOrEmpty()) {
        rawSubmit.newBuilder().encodedQuery(pageHttp.encodedQuery).build().toString()
      } else {
        rawSubmit.toString()
      }

      val fields = linkedMapOf<String, String>()
      var salt = ""
      for (inp in form.select("input")) {
        val id = inp.id().trim()
        val name = inp.attr("name").trim()
        val type = inp.attr("type").lowercase()
        val value = inp.attr("value")
        if (id == "pwdEncryptSalt") {
          salt = value.trim()
          continue
        }
        if (name.isEmpty() || name == "passwordText" || type == "checkbox") continue
        fields[name] = value
      }
      if (salt.isEmpty()) return null
      return ParsedLoginForm(submitUrl, fields, salt)
    }

    private val companionJson = Json { ignoreUnknownKeys = true }

    fun parseMfaChallenge(reAuthUrl: String, html: String, fallbackUsername: String): MfaChallenge? {
      val regex = Regex("""var\s+reAuthParams\s*=\s*(\{.*?\})\s*;""", setOf(RegexOption.DOT_MATCHES_ALL))
      val block = regex.find(html)?.groupValues?.getOrNull(1).orEmpty()
      val parsedBlock = runCatching { companionJson.parseToJsonElement(block).jsonObject }.getOrNull()
      fun extractField(key: String): String {
        parsedBlock?.get(key)?.jsonPrimitive?.contentOrNull?.let { return it }
        val m = Regex(""""$key"\s*:\s*"([^"]*)"""").find(block)
        return m?.groupValues?.getOrNull(1)?.replace("\\/", "/") ?: ""
      }

      val defaultType = extractField("reAuthType").ifBlank { "4" }
      val isMultifactor = extractField("isMultifactor").ifBlank { "true" }
      val isSleepAccount = extractField("isSleepAccount").ifBlank { "0" }
      val service = extractField("service")
      val userId = extractField("reAuthUserId").ifBlank { fallbackUsername }

      val doc = Jsoup.parse(html, reAuthUrl)
      val seen = mutableSetOf<String>()
      val methods = mutableListOf<MfaMethod>()

      fun addMethod(type: String, label: String) {
        if (type.isBlank() || !seen.add(type)) return
        val info = DYNAMIC_CODE_TYPE_MAP[type]
        if (info != null || type == "10") {
          val display = label.ifBlank { info?.first ?: "安全令牌 OTP" }
          methods.add(MfaMethod(type, display, info?.second))
        }
      }

      for (el in doc.select(".reauth-tab-item[data-type], .reauth-tab-more-item[data-type], [onclick*=handlePcTabClick][data-type]")) {
        addMethod(el.attr("data-type").trim(), el.text().trim())
      }
      for (el in doc.select(".reauth-tab-more-item[id], [onclick*=handleMoreItemClick][id], [onclick*=changeReAuthType][id]")) {
        addMethod(el.id().trim(), el.text().trim())
      }
      addMethod(defaultType, DYNAMIC_CODE_TYPE_MAP[defaultType]?.first.orEmpty())

      if (methods.isEmpty()) return null
      return MfaChallenge(
        reAuthUrl = reAuthUrl,
        currentType = defaultType,
        isMultifactor = isMultifactor,
        isSleepAccount = isSleepAccount,
        service = service,
        reAuthUserId = userId,
        methods = methods,
      )
    }

    fun describeCallbackFailure(
      statusCode: Int,
      finalUrl: String,
      html: String,
      bfpOk: Boolean,
      hasBfpCookie: Boolean,
    ): String {
      val lowUrl = finalUrl.lowercase()
      val stage = when {
        "reauthloginview" in lowUrl || "reauthcheck" in lowUrl -> "仍停留在二次验证页"
        looksLikeImproveInfo(finalUrl, html) -> "跳转至完善个人信息页"
        "/authserver/login" in lowUrl -> "退回统一身份认证登录页"
        "/wengine-vpn/failed" in lowUrl -> "WebVPN 代理失败"
        runCatching { finalUrl.toHttpUrl().encodedPath }.getOrNull() == "/" -> "已到门户路径但页面特征不匹配"
        else -> runCatching { finalUrl.toHttpUrl().encodedPath.substringAfterLast("/").ifBlank { "/" } }.getOrDefault("未知页面")
      }
      val title = runCatching { Jsoup.parse(html).title().trim() }.getOrDefault("")
      val errTip = extractErrorTip(html).orEmpty()
      val parts = buildList {
        add("HTTP $statusCode")
        add(stage)
        if (title.isNotBlank()) add("标题=${Redactor.redactText(title).take(24)}")
        if (errTip.isNotBlank()) add("提示=${Redactor.redactText(errTip).take(36)}")
        add("bfp=$bfpOk/$hasBfpCookie")
      }
      return "二验已通过，但回调门户失败（${parts.joinToString(" | ")}）"
    }

    fun extractErrorTip(html: String): String? {
      val doc = Jsoup.parse(html)
      return doc.select("#showErrorTip").map { it.text().trim() }.firstOrNull { it.isNotEmpty() }
    }
  }
}
