package edu.zjnu.campus.core

import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object CampusConstants {
  const val WEBVPN_HOST = "webvpn.zjnu.edu.cn"
  const val WEBVPN_ORIGIN = "https://webvpn.zjnu.edu.cn"
  const val TYCG_URL = "https://tycg.zjnu.edu.cn/"
  const val JWDD_SSO_URL = "https://jwdd.zjnu.edu.cn/sso/jziotlogin"
  const val ZWGL_URL = "http://zwgl.zjnu.edu.cn/"
  const val ZWGL_CAS_URL = "http://zwgl.zjnu.edu.cn/api/cas/cas"
  const val DEFAULT_VENUE_ID = 236
  const val USER_AGENT =
    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
  // 与已验证的 Python 参考脚本一致：authserver 在桌面 UA 下稳定返回完整的二验标签页（企业微信/短信/邮箱）
  const val AUTH_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
}

object WrdVpn {
  private val keyBytes = "wrdvpnisthebest!".toByteArray(Charsets.UTF_8)
  private val ivBytes = "wrdvpnisthebest!".toByteArray(Charsets.UTF_8)
  private val ivHex = ivBytes.toHexString()

  val knownEncodedHosts: Map<String, String> = mapOf(
    "authserver.zjnu.edu.cn" to "77726476706e69737468656265737421f1e2559434357a467b1ac7b6925b367b621b2f49c7b0",
    "tycg.zjnu.edu.cn" to "77726476706e69737468656265737421e4ee429b692a625e6b468ca88d1b203b",
    "jwdd.zjnu.edu.cn" to "77726476706e69737468656265737421fae04598692a625e6b468ca88d1b203b",
  )

  fun encodeHost(hostname: String): String {
    val normalized = hostname.trim().lowercase()
    knownEncodedHosts[normalized]?.let { return it }
    val cipher = Cipher.getInstance("AES/CFB128/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(ivBytes))
    val encrypted = cipher.doFinal(normalized.toByteArray(Charsets.UTF_8))
    return ivHex + encrypted.toHexString()
  }

  fun toWebVpnUrl(rawUrl: String): String {
    val withScheme = if ("://" in rawUrl) rawUrl else "https://$rawUrl"
    val uri = URI(withScheme)
    if (uri.host.equals(CampusConstants.WEBVPN_HOST, ignoreCase = true)) return rawUrl
    val scheme = (uri.scheme ?: "https").lowercase()
    require(scheme == "http" || scheme == "https") { "仅支持 http/https: $rawUrl" }
    val host = uri.host ?: throw IllegalArgumentException("无法解析域名: $rawUrl")
    val proto = if (uri.port > 0) "$scheme-${uri.port}" else scheme
    val encodedHost = encodeHost(host)
    val rawPath = uri.rawPath.orEmpty().ifEmpty { "/" }
    val path = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
    val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
    val fragPart = uri.rawFragment?.let { "#$it" }.orEmpty()
    return "${CampusConstants.WEBVPN_ORIGIN}/$proto/$encodedHost$path$queryPart$fragPart"
  }

  private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}

object CasCrypto {
  const val AES_CHARS = "ABCDEFGHJKMNPQRSTWXYZabcdefhijkmnprstwxyz2345678"
  private val random = SecureRandom()

  fun randomString(length: Int): String {
    val sb = StringBuilder(length)
    repeat(length) {
      sb.append(AES_CHARS[random.nextInt(AES_CHARS.length)])
    }
    return sb.toString()
  }

  /**
   * 严格复刻 authserver encrypt.js:
   * AES-128-CBC + PKCS7 (JCE PKCS5Padding 等价), 64位随机前缀 + 16位随机IV + Base64。
   */
  fun encryptPassword(password: String, salt: String): String {
    val keyStr = salt.trim()
    if (keyStr.isEmpty()) return password
    val keySpec = SecretKeySpec(keyStr.toByteArray(Charsets.UTF_8), "AES")
    val ivSpec = IvParameterSpec(randomString(16).toByteArray(Charsets.UTF_8))
    val plaintext = (randomString(64) + password).toByteArray(Charsets.UTF_8)
    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.ENCRYPT_MODE, keySpec, ivSpec)
    val encrypted = cipher.doFinal(plaintext)
    return Base64.getEncoder().encodeToString(encrypted)
  }

  fun generateDeviceBfp(): String {
    val digest = MessageDigest.getInstance("MD5").digest(UUID.randomUUID().toString().toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02X".format(it) }
  }
}

object Redactor {
  private val paramRegex = Regex("([?&](?:service|ticket|token|uuid|lt|execution|salt|code|key)=)[^&\"'\\s<>]+", RegexOption.IGNORE_CASE)
  private val greetingRegex = Regex("(你好[，,]\\s*)[^|\\s<\"']{1,12}")
  private val emailRegex = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
  private val phoneRegex = Regex("(?<!\\w)1[3-9]\\d[\\d*]{6,8}\\d(?!\\w)")
  private val longNumRegex = Regex("\\b\\d{8,}\\b")

  fun redactUrl(url: String): String = paramRegex.replace(url, "$1<value>")

  fun redactText(text: String): String {
    var s = paramRegex.replace(text, "$1<value>")
    s = greetingRegex.replace(s, "$1<user>")
    s = emailRegex.replace(s, "<email>")
    s = phoneRegex.replace(s, "<phone>")
    s = longNumRegex.replace(s, "<num>")
    return s
  }
}
