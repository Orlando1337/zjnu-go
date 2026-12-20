package edu.zjnu.campus.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

@Serializable
data class StoredCookie(
  val name: String,
  val value: String,
  val domain: String,
  val path: String = "/",
  val expiresAt: Long = Long.MAX_VALUE,
  val secure: Boolean = false,
  val httpOnly: Boolean = false,
  val hostOnly: Boolean = false,
)

class PersistentCookieJar(private val prefs: SharedPreferences) : CookieJar {
  private val json = Json { ignoreUnknownKeys = true }
  private val lock = Any()
  private val cookies = mutableMapOf<String, StoredCookie>()

  init {
    loadFromDisk()
  }

  private fun cookieKey(domain: String, path: String, name: String): String = "$domain|$path|$name"

  private fun loadFromDisk() {
    synchronized(lock) {
      val raw = prefs.getString(KEY_COOKIES, null) ?: return
      runCatching {
        val list = json.decodeFromString<List<StoredCookie>>(raw)
        val now = System.currentTimeMillis()
        cookies.clear()
        list.filter { it.expiresAt > now }.forEach { c ->
          cookies[cookieKey(c.domain, c.path, c.name)] = c
        }
      }
    }
  }

  private fun saveToDiskLocked() {
    val now = System.currentTimeMillis()
    val valid = cookies.values.filter { it.expiresAt > now }
    prefs.edit().putString(KEY_COOKIES, json.encodeToString(valid)).apply()
  }

  override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
    synchronized(lock) {
      val now = System.currentTimeMillis()
      for (c in cookies) {
        val key = cookieKey(c.domain, c.path, c.name)
        if (c.expiresAt <= now) {
          this.cookies.remove(key)
        } else {
          this.cookies[key] = StoredCookie(
            name = c.name,
            value = c.value,
            domain = c.domain,
            path = c.path,
            expiresAt = c.expiresAt,
            secure = c.secure,
            httpOnly = c.httpOnly,
            hostOnly = c.hostOnly,
          )
        }
      }
      saveToDiskLocked()
    }
  }

  override fun loadForRequest(url: HttpUrl): List<Cookie> {
    synchronized(lock) {
      val now = System.currentTimeMillis()
      val matched = mutableListOf<Cookie>()
      val expired = mutableListOf<String>()
      for ((key, sc) in cookies) {
        if (sc.expiresAt <= now) {
          expired.add(key)
          continue
        }
        val built = runCatching {
          val b = Cookie.Builder()
            .name(sc.name)
            .value(sc.value)
            .path(sc.path)
            .expiresAt(sc.expiresAt)
          if (sc.hostOnly) b.hostOnlyDomain(sc.domain) else b.domain(sc.domain)
          if (sc.secure) b.secure()
          if (sc.httpOnly) b.httpOnly()
          b.build()
        }.getOrNull() ?: continue
        if (built.matches(url)) {
          matched.add(built)
        }
      }
      if (expired.isNotEmpty()) {
        expired.forEach { cookies.remove(it) }
        saveToDiskLocked()
      }
      return matched
    }
  }

  fun hasAnyCookies(): Boolean = synchronized(lock) { cookies.isNotEmpty() }

  fun hasCookieNamed(url: HttpUrl, name: String): Boolean =
    loadForRequest(url).any { it.name.equals(name, ignoreCase = true) && it.value.isNotBlank() }

  fun importCookieHeader(
    url: HttpUrl,
    cookieHeader: String,
    pathOverride: String = "/",
    skipNames: Set<String> = emptySet(),
  ): Map<String, String> {
    if (cookieHeader.isBlank()) return emptyMap()
    val imported = linkedMapOf<String, String>()
    val expiresAt = System.currentTimeMillis() + 7L * 24 * 60 * 60 * 1000L
    val domain = url.host.lowercase()
    val lowerSkip = skipNames.map { it.lowercase() }.toSet()
    synchronized(lock) {
      cookieHeader.split(";").forEach { rawPair ->
        val eq = rawPair.indexOf('=')
        if (eq <= 0) return@forEach
        val name = rawPair.substring(0, eq).trim()
        val value = rawPair.substring(eq + 1).trim()
        if (name.isEmpty() || name.lowercase() in lowerSkip) return@forEach
        val key = cookieKey(domain, pathOverride, name)
        cookies[key] = StoredCookie(
          name = name,
          value = value,
          domain = domain,
          path = pathOverride,
          expiresAt = expiresAt,
          secure = url.isHttps,
          httpOnly = false,
          hostOnly = true,
        )
        imported[name] = value
      }
      if (imported.isNotEmpty()) {
        saveToDiskLocked()
      }
    }
    return imported
  }

  fun saveDeviceBfp(bfp: String) {
    val normalized = bfp.trim().uppercase()
    if (!normalized.matches(Regex("[0-9A-F]{32}"))) return
    synchronized(lock) {
      prefs.edit().putString(KEY_BFP, normalized).apply()
    }
  }

  // 仅保存学号/工号用于重新登录预填，绝不保存密码
  fun getLastUsername(): String = synchronized(lock) {
    prefs.getString(KEY_LAST_USERNAME, null)?.trim().orEmpty()
  }

  fun saveLastUsername(username: String) {
    val trimmed = username.trim()
    if (trimmed.isEmpty()) return
    synchronized(lock) {
      prefs.edit().putString(KEY_LAST_USERNAME, trimmed).apply()
    }
  }

  fun isExplicitLogout(): Boolean = synchronized(lock) {
    prefs.getBoolean(KEY_EXPLICIT_LOGOUT, false)
  }

  fun setExplicitLogout(explicit: Boolean) {
    synchronized(lock) {
      prefs.edit().putBoolean(KEY_EXPLICIT_LOGOUT, explicit).apply()
    }
  }

  fun clearSessionCookies() {
    synchronized(lock) {
      cookies.clear()
      prefs.edit().remove(KEY_COOKIES).apply()
    }
  }

  fun getOrCreateDeviceBfp(reset: Boolean = false): String {
    synchronized(lock) {
      val existing = prefs.getString(KEY_BFP, null)
      if (!reset && existing != null && existing.matches(Regex("[0-9A-F]{32}"))) {
        return existing
      }
      val fresh = CasCrypto.generateDeviceBfp()
      prefs.edit().putString(KEY_BFP, fresh).apply()
      return fresh
    }
  }

  companion object {
    private const val PREF_NAME = "zjnu_campus_session"
    private const val KEY_COOKIES = "cookies_v1"
    private const val KEY_BFP = "device_bfp_v1"
    private const val KEY_LAST_USERNAME = "last_username_v1"
    private const val KEY_EXPLICIT_LOGOUT = "explicit_logout_v1"

    fun create(context: Context): PersistentCookieJar {
      val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
      return PersistentCookieJar(prefs)
    }
  }
}

data class RedirectTraceResult(
  val finalUrl: String,
  val statusCode: Int,
  val body: String,
  val lastFragment: String?,
)

object CampusHttp {
  fun buildClient(cookieJar: CookieJar): OkHttpClient = OkHttpClient.Builder()
    .cookieJar(cookieJar)
    .followRedirects(false)
    .followSslRedirects(false)
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(25, TimeUnit.SECONDS)
    .writeTimeout(20, TimeUnit.SECONDS)
    .build()

  fun followGetRedirects(
    client: OkHttpClient,
    startUrl: String,
    maxHops: Int = 20,
    userAgent: String = CampusConstants.USER_AGENT,
  ): RedirectTraceResult {
    var currentUrl = startUrl
    var lastFragment: String? = null
    for (hop in 0 until maxHops) {
      val req = Request.Builder()
        .url(currentUrl)
        .header("User-Agent", userAgent)
        .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .get()
        .build()

      client.newCall(req).execute().use { resp ->
        val code = resp.code
        val location = resp.header("Location")
        if (code in setOf(301, 302, 303, 307, 308) && !location.isNullOrBlank()) {
          val resolved = resp.request.url.resolve(location)
            ?: throw IllegalStateException("无法解析重定向地址: ${Redactor.redactUrl(location)}")
          val frag = resolved.fragment
          if (!frag.isNullOrBlank()) {
            lastFragment = frag
          }
          currentUrl = resolved.toString()
        } else {
          val text = resp.body?.string().orEmpty()
          return RedirectTraceResult(currentUrl, code, text, lastFragment)
        }
      }
    }
    throw IllegalStateException("重定向次数超过上限 ($maxHops)")
  }
}
