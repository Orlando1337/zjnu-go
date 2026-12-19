package edu.zjnu.campus.data

import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.LibraryAreaNode
import edu.zjnu.campus.data.model.LibraryConfigInfo
import edu.zjnu.campus.data.model.LibraryDateOption
import edu.zjnu.campus.data.model.LibraryDateSegment
import edu.zjnu.campus.data.model.LibraryDryRunPreview
import edu.zjnu.campus.data.model.LibrarySeatBooking
import edu.zjnu.campus.data.model.LibrarySeatItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class LibraryQuickSelectResult(
  val dates: List<LibraryDateOption>,
  val tree: List<LibraryAreaNode>,
)

/**
 * 浙江师范大学图书馆空间预约系统（zwgl.zjnu.edu.cn）仓库：
 * - 只读查询：配置、quickSelect 空间树、开放日期、座位空闲状态、我的预约记录。
 * - 人工确认单笔写操作：/api/Seat/confirm（AES-128-CBC aesjson）与 /api/Space/cancel（明文 id），
 *   写请求严格禁止自动重试，仅在用户确认后单次发送。
 */
class LibraryRepository(private val client: OkHttpClient) {
  private val json = Json { ignoreUnknownKeys = true }
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val zwglBase: String = WrdVpn.toWebVpnUrl(CampusConstants.ZWGL_URL)

  @Volatile
  private var cachedToken: String = ""

  @Volatile
  private var cachedConfig: LibraryConfigInfo? = null

  fun clearToken() {
    cachedToken = ""
    cachedConfig = null
  }

  private fun formatAuthValue(token: String): String {
    val trimmed = token.trim()
    return if (trimmed.startsWith("bearer", ignoreCase = true)) trimmed else "bearer$trimmed"
  }

  private fun authHeaders(token: String): Map<String, String> = buildMap {
    put("User-Agent", CampusConstants.USER_AGENT)
    put("Content-Type", "application/json")
    put("X-Requested-With", "XMLHttpRequest")
    put("Origin", CampusConstants.WEBVPN_ORIGIN)
    put("Referer", zwglBase.toHttpUrl().resolve("h5/")!!.toString())
    put("lang", "zh")
    if (token.isNotBlank()) {
      // zwgl 前端 Axios 拦截器规范：bearer 后无空格
      put("authorization", formatAuthValue(token))
    }
  }

  private fun postReadOnlyJson(
    path: String,
    payload: JsonObject = buildJsonObject {},
    requireAuth: Boolean = true,
  ): JsonObject {
    val cleanPath = path.trimStart('/')
    val url = zwglBase.toHttpUrl().resolve(cleanPath)!!.toString()
    var token = if (requireAuth) ensureTokenBlocking() else cachedToken

    for (attempt in 0..1) {
      val mergedPayload = if (requireAuth && token.isNotBlank()) {
        buildJsonObject {
          payload.forEach { (k, v) -> put(k, v) }
          put("authorization", JsonPrimitive(formatAuthValue(token)))
        }
      } else {
        payload
      }
      val req = Request.Builder()
        .url(url)
        .apply { authHeaders(token).forEach { (k, v) -> header(k, v) } }
        .post(Json.encodeToString(JsonObject.serializer(), mergedPayload).toRequestBody(jsonMediaType))
        .build()

      client.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (resp.code == 200 && text.trimStart().startsWith("{")) {
          val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
          if (parsed != null) {
            val code = parsed["code"]?.jsonPrimitive?.contentOrNull
            val errMsg = apiMessage(parsed)
            if (
              requireAuth &&
              attempt == 0 &&
              (code == "10001" || code == "401" || "重新登录" in errMsg || "尚未登录" in errMsg)
            ) {
              cachedToken = ""
              token = ensureTokenBlocking(forceRefresh = true)
              return@use
            }
            return parsed
          }
        }
        if (requireAuth && attempt == 0 && (resp.code in setOf(302, 401, 403) || "/authserver/login" in text)) {
          cachedToken = ""
          token = ensureTokenBlocking(forceRefresh = true)
          return@use
        }
        throw IllegalStateException("图书馆接口返回异常 (HTTP ${resp.code})")
      }
    }
    throw IllegalStateException("图书馆接口请求失败，请刷新重试。")
  }

  /**
   * 写接口单次提交（零自动重试），避免网络波动或 5xx 导致重复预约/取消。
   */
  private fun postWriteJson(
    path: String,
    payloadBuilder: (authValue: String) -> JsonObject,
  ): JsonObject {
    val cleanPath = path.trimStart('/')
    val url = zwglBase.toHttpUrl().resolve(cleanPath)!!.toString()
    val token = ensureTokenBlocking()
    val authValue = formatAuthValue(token)
    val bodyObj = payloadBuilder(authValue)

    val req = Request.Builder()
      .url(url)
      .apply { authHeaders(token).forEach { (k, v) -> header(k, v) } }
      .post(Json.encodeToString(JsonObject.serializer(), bodyObj).toRequestBody(jsonMediaType))
      .build()

    client.newCall(req).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (resp.code == 200 && text.trimStart().startsWith("{")) {
        val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        if (parsed != null) {
          val code = parsed["code"]?.jsonPrimitive?.contentOrNull
          val errMsg = apiMessage(parsed)
          if (code == "10001" || code == "401" || "重新登录" in errMsg || "尚未登录" in errMsg) {
            cachedToken = ""
            throw IllegalStateException("图书馆登录状态已过期，请再次点击确认重试。")
          }
          return parsed
        }
      }
      if (resp.code in setOf(302, 401, 403) || "/authserver/login" in text) {
        cachedToken = ""
        throw IllegalStateException("会话已过期，请重新登录统一身份认证。")
      }
      throw IllegalStateException("图书馆接口返回异常 (HTTP ${resp.code})")
    }
  }

  private fun fetchConfigBlocking(): LibraryConfigInfo? = runCatching {
    val obj = postReadOnlyJson("api/index/config", requireAuth = false)
    val cipherData = obj.str("data")
    if (cipherData.isNotBlank()) {
      val decrypted = decryptPayload(cipherData)
      val cfg = parseConfigJson(decrypted)
      cachedConfig = cfg
      cfg
    } else {
      null
    }
  }.getOrNull()

  private fun ensureTokenBlocking(forceRefresh: Boolean = false): String {
    if (!forceRefresh && cachedToken.isNotBlank()) return cachedToken

    val casRawUrl = cachedConfig?.casUrl?.takeIf { it.isNotBlank() }
      ?: fetchConfigBlocking()?.casUrl?.takeIf { it.isNotBlank() }
      ?: CampusConstants.ZWGL_CAS_URL

    val casWebVpnUrl = WrdVpn.toWebVpnUrl(casRawUrl)
    val res = CampusHttp.followGetRedirects(client, casWebVpnUrl, maxHops = 25)
    if ("/authserver/login" in res.finalUrl || "/reAuthCheck/" in res.finalUrl) {
      cachedToken = ""
      throw IllegalStateException("会话已过期，请重新登录统一身份认证。")
    }
    if ("/wengine-vpn/failed" in res.finalUrl) {
      cachedToken = ""
      throw IllegalStateException("WebVPN 无法访问图书馆系统，请稍后重试。")
    }

    val casCode = extractCasParam(res.finalUrl, res.lastFragment)
      ?: throw IllegalStateException("未能从图书馆单点登录回调获取凭证 (HTTP ${res.statusCode})。")

    // 只读换取图书馆 H5 会话令牌（不执行任何预约/取消操作）
    val url = zwglBase.toHttpUrl().resolve("api/cas/user")!!.toString()
    val body = buildJsonObject { put("cas", JsonPrimitive(casCode)) }
    val req = Request.Builder()
      .url(url)
      .apply { authHeaders("").forEach { (k, v) -> header(k, v) } }
      .post(Json.encodeToString(JsonObject.serializer(), body).toRequestBody(jsonMediaType))
      .build()
    client.newCall(req).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (resp.code != 200 || !text.trimStart().startsWith("{")) {
        throw IllegalStateException("图书馆登录认证返回异常 (HTTP ${resp.code})")
      }
      val obj = json.parseToJsonElement(text).jsonObject
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "图书馆单点登录换取 Token 失败"))
      }
      val token = (obj["member"] as? JsonObject)?.str("token").orEmpty()
      if (token.isBlank()) {
        throw IllegalStateException("图书馆返回空 Token")
      }
      cachedToken = token
      return token
    }
  }

  suspend fun getConfig(): Result<LibraryConfigInfo> = withContext(Dispatchers.IO) {
    runCatching {
      cachedConfig ?: fetchConfigBlocking() ?: LibraryConfigInfo()
    }
  }

  suspend fun getQuickSelect(date: String? = null): Result<LibraryQuickSelectResult> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = buildJsonObject {
        put("id", JsonPrimitive("1"))
        if (!date.isNullOrBlank()) put("date", JsonPrimitive(date))
      }
      // zwgl 实时 H5 入口 /SeatScreening/1 使用 /reserve/index/quickSelect，成功返回 code == 0
      val obj = postReadOnlyJson("reserve/index/quickSelect", payload = payload, requireAuth = false)
      if (!isApiSuccess(obj, expectedCode = 0)) {
        throw IllegalStateException(apiErrorDetail(obj, "获取图书馆空间列表失败"))
      }
      parseQuickSelect(obj)
    }
  }

  suspend fun getDates(areaId: String? = null): Result<List<LibraryDateOption>> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = buildJsonObject {
        if (!areaId.isNullOrBlank()) put("build_id", JsonPrimitive(areaId))
      }
      val obj = postReadOnlyJson("api/Seat/date", payload = payload, requireAuth = true)
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "获取开放日期失败"))
      }
      parseDateOptions(obj)
    }
  }

  suspend fun getAreaTree(date: String? = null): Result<List<LibraryAreaNode>> =
    getQuickSelect(date).map { it.tree }

  suspend fun getSeats(
    areaId: String,
    day: String,
    segment: LibraryDateSegment,
  ): Result<List<LibrarySeatItem>> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = buildJsonObject {
        put("area", JsonPrimitive(areaId))
        put("segment", JsonPrimitive(segment.id))
        put("day", JsonPrimitive(day))
        put("startTime", JsonPrimitive(segment.start))
        put("endTime", JsonPrimitive(segment.end))
      }
      val obj = postReadOnlyJson("api/Seat/seat", payload = payload, requireAuth = true)
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "获取座位状态失败"))
      }
      parseSeatList(obj)
    }
  }

  suspend fun getMySeatBookings(): Result<List<LibrarySeatBooking>> = withContext(Dispatchers.IO) {
    runCatching {
      val payload = buildJsonObject {
        put("page", JsonPrimitive(1))
        put("limit", JsonPrimitive(20))
      }
      val obj = postReadOnlyJson("api/Member/seat", payload = payload, requireAuth = true)
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "获取我的座位预约失败"))
      }
      parseMySeatBookings(obj)
    }
  }

  // ==================== 人工确认单笔预约与取消（零自动重试） ====================

  suspend fun submitSeatBooking(
    seatId: String,
    segmentId: String,
    encryptDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
  ): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      require(seatId.isNotBlank() && segmentId.isNotBlank()) { "座位或时段参数为空，请重新选择。" }
      val obj = postWriteJson("api/Seat/confirm") { authValue ->
        buildSeatConfirmEnvelope(seatId, segmentId, authValue, encryptDate)
      }
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "座位预约失败"))
      }
      apiMessage(obj).ifBlank { "座位预约成功" }
    }
  }

  suspend fun cancelSeatBooking(bookingId: String): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      require(bookingId.isNotBlank()) { "预约记录 ID 为空，无法取消。" }
      // /api/Space/cancel 不在 zwgl encryptRequest 列表内，按网页端明文提交 id + authorization
      val obj = postWriteJson("api/Space/cancel") { authValue ->
        buildSeatCancelEnvelope(bookingId, authValue)
      }
      if (!isApiSuccess(obj, expectedCode = 1)) {
        throw IllegalStateException(apiErrorDetail(obj, "取消座位预约失败"))
      }
      apiMessage(obj).ifBlank { "已取消座位预约" }
    }
  }

  // ==================== 本地确认单信息构建器 ====================

  fun buildSeatBookingDryRun(
    buildingName: String,
    floorName: String,
    area: LibraryAreaNode,
    date: LibraryDateOption,
    segment: LibraryDateSegment,
    seat: LibrarySeatItem,
  ): LibraryDryRunPreview = buildSeatBookingDryRunPreview(
    zwglBaseUrl = zwglBase,
    buildingName = buildingName,
    floorName = floorName,
    area = area,
    date = date,
    segment = segment,
    seat = seat,
  )

  companion object {
    private const val AES_IV = "ZZWBKJ_ZHIHUAWEI"
    private val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")
    private val DATE_KEY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd")
    private val prettyJson = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun dailyAesKey(date: LocalDate = LocalDate.now(SHANGHAI_ZONE)): String {
      val day = date.format(DATE_KEY_FMT)
      return day + day.reversed()
    }

    /** 复刻 zwgl H5 crypto.encrypt：AES-128-CBC + PKCS7，key = YYYYMMDD + reverse(YYYYMMDD)。 */
    fun encryptPayload(plainJson: String, date: LocalDate = LocalDate.now(SHANGHAI_ZONE)): String {
      val keySpec = SecretKeySpec(dailyAesKey(date).toByteArray(Charsets.UTF_8), "AES")
      val ivSpec = IvParameterSpec(AES_IV.toByteArray(Charsets.UTF_8))
      val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
      cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
      val encrypted = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))
      return Base64.getEncoder().encodeToString(encrypted)
    }

    fun decryptPayload(cipherBase64: String, date: LocalDate = LocalDate.now(SHANGHAI_ZONE)): String {
      val keySpec = SecretKeySpec(dailyAesKey(date).toByteArray(Charsets.UTF_8), "AES")
      val ivSpec = IvParameterSpec(AES_IV.toByteArray(Charsets.UTF_8))
      val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
      cipher.init(Cipher.DECRYPT_MODE, keySpec, ivSpec)
      val raw = Base64.getDecoder().decode(cipherBase64.replace("\\/", "/").trim())
      return String(cipher.doFinal(raw), Charsets.UTF_8)
    }

    fun extractCasParam(finalUrl: String, lastFragment: String?): String? {
      finalUrl.toHttpUrlOrNull()?.queryParameter("cas")?.takeIf { it.isNotBlank() }?.let { return it }
      val frag = lastFragment.orEmpty()
      val query = frag.substringAfter("?", "")
      if (query.isNotEmpty()) {
        for (pair in query.split("&")) {
          val (k, v) = pair.split("=", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
          if (k == "cas" && v.isNotBlank()) return v
        }
      }
      Regex("""[?&]cas=([^&#\s]+)""").find(finalUrl)?.groupValues?.getOrNull(1)?.let { return it }
      Regex("""[?&]cas=([^&#\s]+)""").find(frag)?.groupValues?.getOrNull(1)?.let { return it }
      return null
    }

    fun parseConfigJson(rawJson: String): LibraryConfigInfo {
      val obj = prettyJson.parseToJsonElement(rawJson).jsonObject
      val web = obj["web"] as? JsonObject
      val cfg = obj["config"] as? JsonObject
      return LibraryConfigInfo(
        title = web?.str("title").orEmpty().ifBlank { "图书馆空间预约" },
        startTime = cfg?.str("start").orEmpty(),
        endTime = cfg?.str("end").orEmpty(),
        closeTime = cfg?.str("close").orEmpty(),
        newOpenTime = cfg?.str("new").orEmpty(),
        cancelLimitMin = cfg?.str("seatcancel")?.toIntOrNull()
          ?: web?.str("seatcancel")?.toIntOrNull()
          ?: -60,
        casUrl = cfg?.str("cas_url").orEmpty().replace("\\/", "/"),
      )
    }

    fun formatDayTip(dayStr: String): String {
      val date = runCatching { LocalDate.parse(dayStr) }.getOrNull() ?: return ""
      val today = LocalDate.now(SHANGHAI_ZONE)
      return when (date) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        today.plusDays(2) -> "后天"
        else -> when (date.dayOfWeek) {
          DayOfWeek.MONDAY -> "周一"
          DayOfWeek.TUESDAY -> "周二"
          DayOfWeek.WEDNESDAY -> "周三"
          DayOfWeek.THURSDAY -> "周四"
          DayOfWeek.FRIDAY -> "周五"
          DayOfWeek.SATURDAY -> "周六"
          DayOfWeek.SUNDAY -> "周日"
        }
      }
    }

    fun parseDateOptions(obj: JsonObject): List<LibraryDateOption> {
      val arr = obj["data"] as? JsonArray ?: return emptyList()
      return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val day = o.str("day").ifBlank { o.str("date") }
        if (day.isBlank()) return@mapNotNull null
        val shortLabel = if (day.length >= 10) day.substring(5).replace("-", "/") else day
        val timesArr = o["times"] as? JsonArray ?: JsonArray(emptyList())
        val segments = timesArr.mapNotNull { tEl ->
          val to = tEl as? JsonObject ?: return@mapNotNull null
          val id = to.str("id")
          if (id.isBlank()) return@mapNotNull null
          LibraryDateSegment(
            id = id,
            start = to.str("start"),
            end = to.str("end"),
          )
        }
        LibraryDateOption(
          day = day,
          shortLabel = shortLabel,
          tipLabel = formatDayTip(day),
          segments = segments,
        )
      }
    }

    fun isApiSuccess(obj: JsonObject, expectedCode: Int): Boolean {
      val code = obj["code"]?.jsonPrimitive?.intOrNull
        ?: obj["code"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
      return code == expectedCode
    }

    fun apiMessage(obj: JsonObject): String =
      obj.str("msg").ifBlank { obj.str("message") }.ifBlank { obj.str("info") }

    fun apiErrorDetail(obj: JsonObject, fallback: String): String {
      val codeRaw = obj["code"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
      val msg = apiMessage(obj)
      return when {
        msg.isNotBlank() && codeRaw.isNotBlank() -> "$msg (code=$codeRaw)"
        msg.isNotBlank() -> msg
        codeRaw.isNotBlank() -> "$fallback (code=$codeRaw, keys=${obj.keys.joinToString(",")})"
        else -> "$fallback (keys=${obj.keys.joinToString(",")})"
      }
    }

    /** 解析 /reserve/index/quickSelect：扁平 premises/storey/area -> 3 级馆舍/楼层/阅览区树。 */
    fun parseQuickSelect(obj: JsonObject): LibraryQuickSelectResult {
      val data = obj["data"] as? JsonObject ?: return LibraryQuickSelectResult(emptyList(), emptyList())
      val dateArr = data["date"] as? JsonArray ?: JsonArray(emptyList())
      val dates = dateArr.mapNotNull { el ->
        val day = (el as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (day.isBlank()) return@mapNotNull null
        val shortLabel = if (day.length >= 10) day.substring(5).replace("-", "/") else day
        LibraryDateOption(
          day = day,
          shortLabel = shortLabel,
          tipLabel = formatDayTip(day),
        )
      }

      fun toLeaf(o: JsonObject, children: List<LibraryAreaNode> = emptyList()): LibraryAreaNode? {
        val id = o.str("id")
        val name = o.str("name").ifBlank { o.str("title") }
        if (id.isBlank() || name.isBlank()) return null
        val freeNum = o.int("free_num") ?: o.int("available") ?: o.int("free") ?: o.int("left_num")
        val totalNum = o.int("total_num") ?: o.int("total") ?: o.int("count")
        val isValidRaw = o["isValid"]?.jsonPrimitive?.contentOrNull
        val isValid = isValidRaw == null || isValidRaw == "1" || isValidRaw.equals("true", ignoreCase = true)
        return LibraryAreaNode(
          id = id,
          name = name,
          fullPathName = o.str("nameMerge"),
          isValid = isValid,
          freeCount = freeNum,
          totalCount = totalNum,
          statusCode = o.int("status"),
          children = children,
        )
      }

      val premisesRaw = (data["premises"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        .sortedBy { it.int("sort") ?: 0 }
      val storeysRaw = (data["storey"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        .sortedBy { it.int("sort") ?: 0 }
      val areasRaw = (data["area"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

      val tree = premisesRaw.mapNotNull { b ->
        val bId = b.str("id")
        if (bId.isBlank()) return@mapNotNull null
        val floors = storeysRaw
          .filter { it.str("topId") == bId || it.str("parentId") == bId }
          .mapNotNull { f ->
            val fId = f.str("id")
            val rooms = areasRaw
              .filter { it.str("parentId") == fId && (it.str("topId").isBlank() || it.str("topId") == bId) }
              .mapNotNull { r -> toLeaf(r) }
            if (rooms.isEmpty()) null else toLeaf(f, rooms)
          }
        if (floors.isNotEmpty()) {
          toLeaf(b, floors)
        } else {
          val directRooms = areasRaw.filter { it.str("topId") == bId }.mapNotNull { r -> toLeaf(r) }
          if (directRooms.isNotEmpty()) toLeaf(b, directRooms) else null
        }
      }
      return LibraryQuickSelectResult(dates = dates, tree = tree)
    }

    fun parseAreaTree(obj: JsonObject): List<LibraryAreaNode> {
      val arr = obj["data"] as? JsonArray ?: return emptyList()
      fun parseNode(o: JsonObject): LibraryAreaNode? {
        val id = o.str("id")
        val name = o.str("name").ifBlank { o.str("title") }
        if (id.isBlank() || name.isBlank()) return null
        val childrenArr = o["children"] as? JsonArray ?: JsonArray(emptyList())
        val children = childrenArr.mapNotNull { (it as? JsonObject)?.let(::parseNode) }
        val freeNum = o.int("free_num") ?: o.int("available") ?: o.int("free") ?: o.int("left_num")
        val totalNum = o.int("total_num") ?: o.int("total") ?: o.int("count")
        val isValidRaw = o["isValid"]?.jsonPrimitive?.contentOrNull
        val isValid = isValidRaw == null || isValidRaw == "1" || isValidRaw.equals("true", ignoreCase = true)
        return LibraryAreaNode(
          id = id,
          name = name,
          fullPathName = o.str("nameMerge"),
          isValid = isValid,
          freeCount = freeNum,
          totalCount = totalNum,
          statusCode = o.int("status"),
          children = children,
        )
      }
      return arr.mapNotNull { (it as? JsonObject)?.let(::parseNode) }
    }

    fun seatStatusLabel(status: Int): String = when (status) {
      1 -> "空闲"
      7 -> "暂离"
      2, 10, 11 -> "已约"
      6, 8, 9 -> "使用中"
      3, 4, 5 -> "关闭"
      else -> "不可约"
    }

    fun parseSeatList(obj: JsonObject): List<LibrarySeatItem> {
      val dataEl = obj["data"]
      val arr = when (dataEl) {
        is JsonArray -> dataEl
        is JsonObject -> (dataEl["list"] as? JsonArray) ?: (dataEl["data"] as? JsonArray) ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
      }
      return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o.str("id")
        if (id.isBlank()) return@mapNotNull null
        val name = o.str("name").ifBlank { o.str("no") }.ifBlank { o.str("seat_no") }.ifBlank { id }
        val status = o.int("status") ?: 0
        val inLabelRaw = o["in_label"]?.jsonPrimitive?.contentOrNull
        val inLabel = inLabelRaw == null || inLabelRaw == "1" || inLabelRaw.equals("true", ignoreCase = true)
        LibrarySeatItem(
          id = id,
          name = name,
          status = status,
          statusLabel = seatStatusLabel(status),
          inLabel = inLabel,
        )
      }
    }

    fun parseMySeatBookings(obj: JsonObject): List<LibrarySeatBooking> {
      val dataEl = obj["data"]
      val arr = when (dataEl) {
        is JsonArray -> dataEl
        is JsonObject -> (dataEl["data"] as? JsonArray) ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
      }
      return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o.str("id")
        val statusCode = o.str("status")
        val oksign = o.str("oksign")
        LibrarySeatBooking(
          id = id,
          spaceName = o.str("nameMerge").ifBlank { "图书馆阅览室" },
          seatName = o.str("name"),
          day = o.str("day"),
          startTime = o.str("start"),
          endTime = o.str("end"),
          statusCode = statusCode,
          statusName = o.str("statusName").ifBlank { "已预约" },
          canCancelPreview = id.isNotBlank() && statusCode in setOf("1", "2", "9") && oksign != "0",
        )
      }
    }

    fun buildSeatConfirmEnvelope(
      seatId: String,
      segmentId: String,
      authValue: String,
      encryptDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
    ): JsonObject {
      val plainObj = buildJsonObject {
        put("seat_id", JsonPrimitive(seatId))
        put("segment", JsonPrimitive(segmentId))
      }
      val compactPlain = Json.encodeToString(JsonObject.serializer(), plainObj)
      val cipher = encryptPayload(compactPlain, encryptDate)
      return buildJsonObject {
        put("aesjson", JsonPrimitive(cipher))
        put("authorization", JsonPrimitive(authValue))
      }
    }

    fun buildSeatCancelEnvelope(
      bookingId: String,
      authValue: String,
    ): JsonObject = buildJsonObject {
      put("id", JsonPrimitive(bookingId))
      put("authorization", JsonPrimitive(authValue))
    }

    fun buildSeatBookingDryRunPreview(
      zwglBaseUrl: String,
      buildingName: String,
      floorName: String,
      area: LibraryAreaNode,
      date: LibraryDateOption,
      segment: LibraryDateSegment,
      seat: LibrarySeatItem,
      encryptDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
    ): LibraryDryRunPreview {
      val plainObj = buildJsonObject {
        put("seat_id", JsonPrimitive(seat.id))
        put("segment", JsonPrimitive(segment.id))
      }
      val prettyPlain = prettyJson.encodeToString(JsonObject.serializer(), plainObj)
      val encryptedEnvelope = buildSeatConfirmEnvelope(
        seatId = seat.id,
        segmentId = segment.id,
        authValue = "bearer<token>",
        encryptDate = encryptDate,
      )
      val targetUrl = zwglBaseUrl.toHttpUrl().resolve("api/Seat/confirm")!!.toString()
      val locationText = listOf(buildingName, floorName, area.name)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
      return LibraryDryRunPreview(
        title = "确认座位预约",
        actionLabel = "POST /api/Seat/confirm",
        endpointUrl = targetUrl,
        summaryRows = listOf(
          "所在空间" to locationText,
          "座位编号" to seat.name,
          "预约日期" to "${date.day}${if (date.tipLabel.isNotBlank()) " (${date.tipLabel})" else ""}",
          "预约时段" to segment.label,
        ),
        plainJsonBody = prettyPlain,
        encryptedJsonBody = prettyJson.encodeToString(JsonObject.serializer(), encryptedEnvelope),
        noteText = "确认后将向图书馆系统单笔提交该座位预约，请在开始后规定时限内到馆签到。",
        seatId = seat.id,
        segmentId = segment.id,
      )
    }

    fun buildSeatCancelDryRunPreview(
      zwglBaseUrl: String,
      booking: LibrarySeatBooking,
    ): LibraryDryRunPreview {
      val plainObj = buildJsonObject {
        put("id", JsonPrimitive(booking.id))
        put("authorization", JsonPrimitive("bearer<token>"))
      }
      val targetUrl = zwglBaseUrl.toHttpUrl().resolve("api/Space/cancel")!!.toString()
      return LibraryDryRunPreview(
        title = "取消座位 Dry-Run 预览",
        actionLabel = "POST /api/Space/cancel",
        endpointUrl = targetUrl,
        summaryRows = listOf(
          "空间区域" to booking.spaceName,
          "座位编号" to booking.seatName.ifBlank { "—" },
          "预约时段" to "${booking.day} ${booking.startTime}–${booking.endTime}".trim(),
          "当前状态" to booking.statusName,
        ),
        plainJsonBody = prettyJson.encodeToString(JsonObject.serializer(), plainObj),
        encryptedJsonBody = null,
        noteText = "已强制锁定为 Dry-Run 预览模式：不会真正取消该预约。如需退座请在学校「浙师图文」公众号或官方网页操作。",
      )
    }

    private fun JsonObject.str(key: String): String =
      (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()

    private fun JsonObject.int(key: String): Int? =
      (this[key] as? JsonPrimitive)?.intOrNull
        ?: (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
  }
}
