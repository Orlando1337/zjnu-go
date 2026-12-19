package edu.zjnu.campus.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import edu.zjnu.campus.BuildConfig
import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.data.model.CloudReleaseInfo
import edu.zjnu.campus.data.model.UpdateCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class UpdateRepository(private val context: Context) {
  private val appContext = context.applicationContext
  private val prefs get() = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val json = Json { ignoreUnknownKeys = true }

  /**
   * 专用于云更新的独立 HTTP 客户端：
   * - 不挂载 WebVPN CookieJar，绝不把学校 Cookie 发往 GitHub 或加速镜像；
   * - 开启标准 302 跟随，支持 GitHub Releases -> objects.githubusercontent.com 重定向。
   */
  private val downloadClient: OkHttpClient = OkHttpClient.Builder()
    .cookieJar(CookieJar.NO_COOKIES)
    .followRedirects(true)
    .followSslRedirects(true)
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(60, TimeUnit.SECONDS)
    .writeTimeout(30, TimeUnit.SECONDS)
    .build()

  fun currentVersion(): Pair<Int, String> {
    val pm = appContext.packageManager
    val info = runCatching { pm.getPackageInfo(appContext.packageName, 0) }.getOrNull()
    val code = if (info == null) {
      BuildConfig.VERSION_CODE
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      info.longVersionCode.toInt()
    } else {
      @Suppress("DEPRECATION")
      info.versionCode
    }
    val name = info?.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
    return code to name
  }

  fun getUpdateSource(): String =
    prefs.getString(KEY_SOURCE, null)?.trim().orEmpty().ifEmpty { BuildConfig.DEFAULT_UPDATE_REPO }

  fun setUpdateSource(source: String) {
    prefs.edit().putString(KEY_SOURCE, source.trim()).apply()
  }

  fun getMirrorPrefix(): String {
    val saved = prefs.getString(KEY_MIRROR, null)
    return saved?.trim() ?: BuildConfig.DEFAULT_UPDATE_MIRROR
  }

  fun setMirrorPrefix(mirror: String) {
    prefs.edit().putString(KEY_MIRROR, normalizeMirrorPrefix(mirror)).apply()
  }

  fun isAutoCheckEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_CHECK, true)

  fun setAutoCheckEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
  }

  suspend fun checkForUpdate(): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
    runCatching {
      val source = getUpdateSource()
      if (source.isBlank()) {
        throw IllegalStateException("请先在「云更新设置」填写 GitHub 仓库（如 用户名/zjnu-campus-app）或 version.json 地址。")
      }
      val baseManifestUrl = resolveManifestUrl(source)
      val mirror = getMirrorPrefix()
      val candidates = buildCandidateUrls(baseManifestUrl, mirror)

      var lastError: Throwable? = null
      var bodyText: String? = null
      var usedMirror = false

      for ((url, viaMirror) in candidates) {
        try {
          val req = Request.Builder()
            .url(url)
            .header("User-Agent", CampusConstants.USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Cache-Control", "no-cache")
            .get()
            .build()
          downloadClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
              throw IllegalStateException("HTTP ${resp.code}")
            }
            if (!raw.trimStart().startsWith("{")) {
              throw IllegalStateException("返回内容不是有效的 version.json")
            }
            bodyText = raw
            usedMirror = viaMirror
          }
          break
        } catch (e: Throwable) {
          lastError = e
        }
      }

      val manifestRaw = bodyText
        ?: throw IllegalStateException("检查更新失败：${lastError?.message ?: "无法连接更新源"}")
      val release = json.decodeFromString<CloudReleaseInfo>(manifestRaw)
      if (release.versionCode <= 0 || release.apkUrl.isBlank()) {
        throw IllegalStateException("云端 version.json 缺少有效的 versionCode 或 apkUrl。")
      }

      val resolvedApkUrl = resolveApkUrl(baseManifestUrl, release.apkUrl)
      val (curCode, curName) = currentVersion()
      UpdateCheckResult(
        currentVersionCode = curCode,
        currentVersionName = curName,
        latest = release,
        hasUpdate = release.versionCode > curCode,
        resolvedApkUrl = resolvedApkUrl,
        manifestSourceLabel = if (usedMirror) "镜像加速" else "GitHub/直连",
      )
    }
  }

  suspend fun downloadAndVerifyApk(
    result: UpdateCheckResult,
    onProgress: (downloadedBytes: Long, totalBytes: Long, viaMirror: Boolean) -> Unit,
    onVerifying: () -> Unit,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
      // 清理旧的缓存 APK，避免占用存储
      updatesDir.listFiles()?.forEach { old ->
        if (old.isFile && (old.name.endsWith(".apk") || old.name.endsWith(".tmp"))) {
          old.delete()
        }
      }

      val mirror = getMirrorPrefix()
      val candidates = buildCandidateUrls(result.resolvedApkUrl, mirror)
      val tmpFile = File(updatesDir, "update_v${result.latest.versionCode}.apk.tmp")
      val finalFile = File(updatesDir, "update_v${result.latest.versionCode}.apk")

      var lastError: Throwable? = null
      var downloaded = false

      for ((url, viaMirror) in candidates) {
        if (tmpFile.exists()) tmpFile.delete()
        try {
          val req = Request.Builder()
            .url(url)
            .header("User-Agent", CampusConstants.USER_AGENT)
            .get()
            .build()
          downloadClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
              throw IllegalStateException("下载失败 (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IllegalStateException("响应体为空")
            val total = body.contentLength().takeIf { it > 0 } ?: result.latest.sizeBytes
            var written = 0L
            val buffer = ByteArray(16 * 1024)
            body.byteStream().use { input ->
              FileOutputStream(tmpFile).use { output ->
                while (true) {
                  if (!coroutineContext.isActive) {
                    throw java.util.concurrent.CancellationException("已取消下载")
                  }
                  val read = input.read(buffer)
                  if (read == -1) break
                  output.write(buffer, 0, read)
                  written += read
                  onProgress(written, total, viaMirror)
                }
              }
            }
            if (written < 100 * 1024) {
              throw IllegalStateException("下载文件过小 (${written}B)，可能被镜像拦截或返回错误页")
            }
          }
          downloaded = true
          break
        } catch (e: java.util.concurrent.CancellationException) {
          tmpFile.delete()
          throw e
        } catch (e: Throwable) {
          tmpFile.delete()
          lastError = e
        }
      }

      if (!downloaded || !tmpFile.exists()) {
        throw IllegalStateException("APK 下载失败：${lastError?.message ?: "网络异常"}")
      }

      // SHA-256 完整性校验
      onVerifying()
      val expectedSha = result.latest.sha256.trim().lowercase()
      if (expectedSha.isNotEmpty()) {
        val actualSha = computeSha256(tmpFile)
        if (actualSha != expectedSha) {
          tmpFile.delete()
          throw IllegalStateException("APK 完整性校验失败（SHA-256 不匹配），已丢弃文件以确保安全。")
        }
      }

      if (finalFile.exists()) finalFile.delete()
      if (!tmpFile.renameTo(finalFile)) {
        tmpFile.copyTo(finalFile, overwrite = true)
        tmpFile.delete()
      }
      finalFile
    }
  }

  fun canInstallPackages(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      appContext.packageManager.canRequestPackageInstalls()
    } else {
      true
    }

  fun createUnknownSourcesPermissionIntent(): Intent =
    Intent(
      Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
      Uri.parse("package:${appContext.packageName}"),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

  fun createInstallApkIntent(apkFile: File): Intent {
    val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", apkFile)
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "application/vnd.android.package-archive")
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  }

  companion object {
    private const val PREFS_NAME = "zjnu_cloud_update_prefs"
    private const val KEY_SOURCE = "update_source"
    private const val KEY_MIRROR = "update_mirror_prefix"
    private const val KEY_AUTO_CHECK = "update_auto_check"

    private val GITHUB_REPO_REGEX = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")

    fun normalizeMirrorPrefix(raw: String): String {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return ""
      val withScheme = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
        trimmed
      } else {
        "https://$trimmed"
      }
      return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
    }

    /**
     * 将用户填写的更新源解析为 `version.json` URL：
     * - `owner/repo` -> `https://github.com/owner/repo/releases/latest/download/version.json`
     * - `https://github.com/owner/repo` -> 同上
     * - 任意 `https://.../version.json` -> 直接使用
     */
    fun resolveManifestUrl(rawSource: String): String {
      val s = rawSource.trim()
      if (GITHUB_REPO_REGEX.matches(s)) {
        return "https://github.com/$s/releases/latest/download/version.json"
      }
      val ghRepoUrl = Regex("""^https?://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+?)(?:\.git)?/?$""").find(s)
      if (ghRepoUrl != null) {
        val slug = ghRepoUrl.groupValues[1]
        return "https://github.com/$slug/releases/latest/download/version.json"
      }
      require(s.startsWith("https://")) { "更新源必须为 owner/repo 格式或 https:// 开头的 version.json 地址" }
      return s
    }

    fun resolveApkUrl(manifestUrl: String, rawApkUrl: String): String {
      val trimmed = rawApkUrl.trim()
      if (trimmed.startsWith("https://")) {
        return trimmed
      }
      require(!trimmed.startsWith("http://")) { "为保证安全，APK 下载地址必须使用 https://" }
      val resolved = manifestUrl.toHttpUrlOrNull()?.resolve(trimmed)?.toString()
        ?: throw IllegalStateException("无法解析 APK 下载地址: $trimmed")
      require(resolved.startsWith("https://")) { "解析后的 APK 下载地址必须使用 https://" }
      return resolved
    }

    /**
     * 构建候选下载 URL 列表：若配置了镜像前缀且目标为 GitHub 资源，则优先镜像、失败自动回退直连。
     */
    fun buildCandidateUrls(directUrl: String, rawMirrorPrefix: String): List<Pair<String, Boolean>> {
      val mirror = normalizeMirrorPrefix(rawMirrorPrefix)
      val isGithub = directUrl.startsWith("https://github.com/") ||
        directUrl.startsWith("https://raw.githubusercontent.com/") ||
        directUrl.startsWith("https://objects.githubusercontent.com/")
      if (mirror.isNotEmpty() && isGithub && !directUrl.startsWith(mirror)) {
        return listOf((mirror + directUrl) to true, directUrl to false)
      }
      return listOf(directUrl to false)
    }

    fun computeSha256(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      val buf = ByteArray(16 * 1024)
      file.inputStream().use { input ->
        while (true) {
          val n = input.read(buf)
          if (n == -1) break
          digest.update(buf, 0, n)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }
  }
}
