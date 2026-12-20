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
import edu.zjnu.campus.data.model.GitHubReleaseApiResponse
import edu.zjnu.campus.data.model.R2LatestManifest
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
   * 专用于云更新检查的短超时客户端（不带 WebVPN Cookie），
   * 确保 R2 超时时能快速回退至 GitHub Releases API。
   */
  private val manifestClient: OkHttpClient = OkHttpClient.Builder()
    .cookieJar(CookieJar.NO_COOKIES)
    .followRedirects(true)
    .followSslRedirects(true)
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .writeTimeout(10, TimeUnit.SECONDS)
    .build()

  /**
   * 专用于 APK 下载的独立客户端（不带 WebVPN Cookie）。
   */
  private val downloadClient: OkHttpClient = OkHttpClient.Builder()
    .cookieJar(CookieJar.NO_COOKIES)
    .followRedirects(true)
    .followSslRedirects(true)
    .connectTimeout(15, TimeUnit.SECONDS)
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
    prefs.getString(KEY_SOURCE, null)?.trim().orEmpty().ifEmpty {
      BuildConfig.DEFAULT_UPDATE_REPO.ifBlank { DEFAULT_GITHUB_REPO }
    }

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

  private fun fetchJsonText(url: String, accept: String): String {
    val req = Request.Builder()
      .url(url)
      .header("User-Agent", CampusConstants.USER_AGENT)
      .header("Accept", accept)
      .header("Cache-Control", "no-cache")
      .get()
      .build()
    manifestClient.newCall(req).execute().use { resp ->
      val raw = resp.body?.string().orEmpty()
      if (!resp.isSuccessful) {
        throw IllegalStateException("HTTP ${resp.code}")
      }
      if (!raw.trimStart().startsWith("{")) {
        throw IllegalStateException("返回内容不是有效的 JSON")
      }
      return raw
    }
  }

  suspend fun checkForUpdate(): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
    runCatching {
      val (curCode, curName) = currentVersion()
      val source = getUpdateSource()
      val repoSlug = extractGitHubRepoSlug(source) ?: DEFAULT_GITHUB_REPO
      val isCustomVersionJson = source.startsWith("https://") &&
        extractGitHubRepoSlug(source) == null &&
        !source.equals(R2_LATEST_MANIFEST_URL, ignoreCase = true)

      var lastError: Throwable? = null

      // 若用户显式配置了第三方自定义 version.json（非 R2 latest.json / 非 GitHub 仓库），优先读取该地址
      if (isCustomVersionJson) {
        try {
          val raw = fetchJsonText(source, "application/json, text/plain, */*")
          val parsed = parseLegacyVersionJson(raw, source, curCode, curName, "自定义源", json)
          return@runCatching parsed
        } catch (e: Throwable) {
          lastError = e
        }
      }

      // 1. 优先请求 Cloudflare R2 镜像 latest.json
      try {
        val raw = fetchJsonText(R2_LATEST_MANIFEST_URL, "application/json, text/plain, */*")
        return@runCatching parseR2LatestManifest(
          rawJson = raw,
          currentVersionCode = curCode,
          currentVersionName = curName,
          githubRepoSlug = repoSlug,
          json = json,
        )
      } catch (e: Throwable) {
        lastError = e
      }

      // 2. 兜底：回退至 GitHub Releases API
      val apiUrl = resolveGitHubApiLatestUrl(repoSlug)
      try {
        val raw = fetchJsonText(apiUrl, "application/vnd.github+json, application/json")
        return@runCatching parseGitHubReleaseApi(
          rawJson = raw,
          currentVersionCode = curCode,
          currentVersionName = curName,
          json = json,
        )
      } catch (e: Throwable) {
        val r2Msg = lastError.message
        val ghMsg = e.message ?: e.javaClass.simpleName
        throw IllegalStateException(
          if (!r2Msg.isNullOrBlank()) "检查更新失败：R2($r2Msg) / GitHub($ghMsg)"
          else "检查更新失败：$ghMsg",
        )
      }
    }
  }

  suspend fun downloadAndVerifyApk(
    result: UpdateCheckResult,
    onProgress: (downloadedBytes: Long, totalBytes: Long, viaMirror: Boolean, sourceLabel: String) -> Unit,
    onVerifying: () -> Unit,
  ): Result<File> = withContext(Dispatchers.IO) {
    runCatching {
      val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
      updatesDir.listFiles()?.forEach { old ->
        if (old.isFile && (old.name.endsWith(".apk") || old.name.endsWith(".tmp"))) {
          old.delete()
        }
      }

      val candidates = buildApkDownloadCandidates(
        primaryUrl = result.resolvedApkUrl,
        fallbackUrl = result.fallbackApkUrl,
        rawMirrorPrefix = getMirrorPrefix(),
      )
      val safeVer = result.latest.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "latest" }
      val tmpFile = File(updatesDir, "update_v$safeVer.apk.tmp")
      val finalFile = File(updatesDir, "update_v$safeVer.apk")

      var lastError: Throwable? = null
      var downloaded = false

      for (candidate in candidates) {
        if (tmpFile.exists()) tmpFile.delete()
        try {
          val req = Request.Builder()
            .url(candidate.url)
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
                  onProgress(written, total, candidate.viaMirror, candidate.label)
                }
              }
            }
            if (written < 100 * 1024) {
              throw IllegalStateException("下载文件过小 (${written}B)，可能被拦截或返回错误页")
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

      // 若清单提供 SHA-256（R2 latest.json / GitHub API digest / version.json），执行完整性校验
      onVerifying()
      val expectedSha = result.latest.sha256.trim().removePrefix("sha256:").removePrefix("SHA256:").lowercase()
      if (expectedSha.isNotEmpty()) {
        if (!expectedSha.matches(Regex("[0-9a-f]{64}"))) {
          tmpFile.delete()
          throw IllegalStateException("云端 SHA-256 摘要格式无效，已丢弃文件以确保安全。")
        }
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

  data class DownloadCandidate(
    val url: String,
    val viaMirror: Boolean,
    val label: String,
  )

  companion object {
    const val R2_LATEST_MANIFEST_URL = "https://dl.orlando1337.xyz/latest.json"
    const val DEFAULT_GITHUB_REPO = "Orlando1337/zjnu-go"

    private const val PREFS_NAME = "zjnu_cloud_update_prefs"
    private const val KEY_SOURCE = "update_source"
    private const val KEY_MIRROR = "update_mirror_prefix"
    private const val KEY_AUTO_CHECK = "update_auto_check"

    private val GITHUB_REPO_REGEX = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
    private val GITHUB_REPO_URL_REGEX = Regex("""^https?://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+?)(?:\.git)?/?$""")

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

    fun normalizeVersionString(raw: String): String =
      raw.trim().removePrefix("v").removePrefix("V").trim()

    /**
     * 语义化版本比对：返回 >0 表示 remote 新于 current，0 表示相同，<0 表示更旧。
     * 支持可选前缀 v/V、多段数字（如 1.6.1 vs 1.10.0）、prerelease（-alpha/-beta/-rc）及 +build。
     */
    fun compareSemVer(remoteRaw: String, currentRaw: String): Int {
      val (remoteCore, remotePre) = splitVersion(remoteRaw)
      val (currentCore, currentPre) = splitVersion(currentRaw)

      val maxLen = maxOf(remoteCore.size, currentCore.size)
      for (i in 0 until maxLen) {
        val r = remoteCore.getOrElse(i) { 0 }
        val c = currentCore.getOrElse(i) { 0 }
        if (r != c) return r.compareTo(c)
      }

      if (remotePre == null && currentPre == null) return 0
      if (remotePre == null) return 1
      if (currentPre == null) return -1

      val maxPre = maxOf(remotePre.size, currentPre.size)
      for (i in 0 until maxPre) {
        val rPart = remotePre.getOrNull(i) ?: return -1
        val cPart = currentPre.getOrNull(i) ?: return 1
        val rNum = rPart.toIntOrNull()
        val cNum = cPart.toIntOrNull()
        val cmp = when {
          rNum != null && cNum != null -> rNum.compareTo(cNum)
          rNum != null -> -1
          cNum != null -> 1
          else -> rPart.compareTo(cPart, ignoreCase = true)
        }
        if (cmp != 0) return cmp
      }
      return 0
    }

    private fun splitVersion(raw: String): Pair<List<Int>, List<String>?> {
      val clean = normalizeVersionString(raw).substringBefore("+")
      val coreStr = clean.substringBefore("-")
      val preStr = if ("-" in clean) clean.substringAfter("-").takeIf { it.isNotBlank() } else null
      val coreParts = coreStr.split(".")
        .map { part -> part.trim().takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        .ifEmpty { listOf(0) }
      val preParts = preStr?.split(".")?.filter { it.isNotEmpty() }
      return coreParts to preParts
    }

    fun extractGitHubRepoSlug(rawSource: String): String? {
      val s = rawSource.trim()
      if (GITHUB_REPO_REGEX.matches(s)) return s
      return GITHUB_REPO_URL_REGEX.find(s)?.groupValues?.get(1)
    }

    fun resolveGitHubApiLatestUrl(repoSlug: String): String =
      "https://api.github.com/repos/${repoSlug.trim()}/releases/latest"

    fun parseR2LatestManifest(
      rawJson: String,
      currentVersionCode: Int,
      currentVersionName: String,
      githubRepoSlug: String = DEFAULT_GITHUB_REPO,
      json: Json = Json { ignoreUnknownKeys = true },
    ): UpdateCheckResult {
      val r2 = json.decodeFromString<R2LatestManifest>(rawJson)
      val cleanVersion = normalizeVersionString(r2.version.ifBlank { r2.tag })
      if (cleanVersion.isBlank()) {
        throw IllegalStateException("R2 latest.json 缺少有效的 version 字段。")
      }
      val primaryUrl = r2.url.trim().ifBlank { r2.latestUrl.trim() }
      require(primaryUrl.startsWith("https://")) { "R2 latest.json 缺少有效的 https:// APK 下载地址" }

      val resolvedTag = r2.tag.trim().ifBlank { "v$cleanVersion" }
      val resolvedApkName = r2.apkName.trim().ifBlank { primaryUrl.substringAfterLast("/").substringBefore("?") }
      val githubFallback = if (githubRepoSlug.isNotBlank() && resolvedTag.isNotBlank() && resolvedApkName.isNotBlank()) {
        "https://github.com/$githubRepoSlug/releases/download/$resolvedTag/$resolvedApkName"
      } else {
        ""
      }
      val sha256 = r2.sha256.trim()
        .removePrefix("sha256:")
        .removePrefix("SHA256:")
        .lowercase()
      val displayName = r2.name.trim().ifBlank { resolvedTag }
      val hasUpdate = compareSemVer(cleanVersion, currentVersionName) > 0

      return UpdateCheckResult(
        currentVersionCode = currentVersionCode,
        currentVersionName = currentVersionName,
        latest = CloudReleaseInfo(
          versionCode = 0,
          versionName = cleanVersion,
          apkUrl = primaryUrl,
          sha256 = sha256,
          sizeBytes = r2.sizeBytes,
          releaseNotes = r2.notes.trim(),
          publishedAt = r2.publishedAt.trim(),
        ),
        hasUpdate = hasUpdate,
        resolvedApkUrl = primaryUrl,
        manifestSourceLabel = "R2 镜像",
        displayName = displayName,
        fallbackApkUrl = githubFallback,
      )
    }

    fun parseGitHubReleaseApi(
      rawJson: String,
      currentVersionCode: Int,
      currentVersionName: String,
      json: Json = Json { ignoreUnknownKeys = true },
    ): UpdateCheckResult {
      val gh = json.decodeFromString<GitHubReleaseApiResponse>(rawJson)
      val cleanVersion = normalizeVersionString(gh.tagName)
      if (cleanVersion.isBlank()) {
        throw IllegalStateException("GitHub Release API 缺少有效的 tag_name。")
      }
      val apkAsset = gh.assets.firstOrNull { it.name.equals("zjnu-go.apk", ignoreCase = true) }
        ?: gh.assets.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
        ?: throw IllegalStateException("GitHub Release 中未找到 APK 附件。")
      val apkUrl = apkAsset.browserDownloadUrl.trim()
      require(apkUrl.startsWith("https://")) { "GitHub APK 下载地址必须使用 https://" }

      val sha256 = apkAsset.digest.trim()
        .takeIf { it.startsWith("sha256:", ignoreCase = true) }
        ?.substringAfter(":")
        ?.lowercase()
        .orEmpty()
      val displayName = gh.name.trim().ifBlank { gh.tagName.trim() }
      val hasUpdate = compareSemVer(cleanVersion, currentVersionName) > 0

      return UpdateCheckResult(
        currentVersionCode = currentVersionCode,
        currentVersionName = currentVersionName,
        latest = CloudReleaseInfo(
          versionCode = 0,
          versionName = cleanVersion,
          apkUrl = apkUrl,
          sha256 = sha256,
          sizeBytes = apkAsset.size,
          releaseNotes = gh.body.trim(),
          publishedAt = gh.publishedAt.trim(),
        ),
        hasUpdate = hasUpdate,
        resolvedApkUrl = apkUrl,
        manifestSourceLabel = "GitHub API",
        displayName = displayName,
        fallbackApkUrl = "",
      )
    }

    private fun parseLegacyVersionJson(
      rawJson: String,
      manifestUrl: String,
      currentVersionCode: Int,
      currentVersionName: String,
      sourceLabel: String,
      json: Json,
    ): UpdateCheckResult {
      val release = json.decodeFromString<CloudReleaseInfo>(rawJson)
      val cleanVersion = normalizeVersionString(release.versionName)
      if (release.apkUrl.isBlank() || (release.versionCode <= 0 && cleanVersion.isBlank())) {
        throw IllegalStateException("云端 version.json 缺少有效的版本或 apkUrl。")
      }
      val resolvedApkUrl = resolveApkUrl(manifestUrl, release.apkUrl)
      val hasUpdate = if (cleanVersion.isNotBlank()) {
        compareSemVer(cleanVersion, currentVersionName) > 0
      } else {
        release.versionCode > currentVersionCode
      }
      return UpdateCheckResult(
        currentVersionCode = currentVersionCode,
        currentVersionName = currentVersionName,
        latest = release.copy(versionName = cleanVersion.ifBlank { release.versionName }),
        hasUpdate = hasUpdate,
        resolvedApkUrl = resolvedApkUrl,
        manifestSourceLabel = sourceLabel,
        displayName = if (cleanVersion.isNotBlank()) "v$cleanVersion" else "发现新版本",
        fallbackApkUrl = "",
      )
    }

    /**
     * APK 下载候选列表：
     * - 优先使用主地址（R2 带版本号直链 url，避免命中 /latest/ 旧缓存）；
     * - 失败则回退至 GitHub 原始下载直链；
     * - 如配置了额外加速前缀且存在 GitHub 链接，仅作最后兜底。
     */
    fun buildApkDownloadCandidates(
      primaryUrl: String,
      fallbackUrl: String,
      rawMirrorPrefix: String = "",
    ): List<DownloadCandidate> {
      val list = mutableListOf<DownloadCandidate>()
      val seen = mutableSetOf<String>()
      fun addCandidate(url: String, viaMirror: Boolean, label: String) {
        val u = url.trim()
        if (u.startsWith("https://") && seen.add(u)) {
          list.add(DownloadCandidate(u, viaMirror, label))
        }
      }

      val isPrimaryR2 = primaryUrl.startsWith("https://dl.orlando1337.xyz/")
      addCandidate(
        url = primaryUrl,
        viaMirror = isPrimaryR2,
        label = if (isPrimaryR2) "R2 镜像" else "直连",
      )

      if (fallbackUrl.isNotBlank()) {
        addCandidate(
          url = fallbackUrl,
          viaMirror = false,
          label = if (isGitHubUrl(fallbackUrl)) "GitHub 直连" else "备用直连",
        )
      }

      val mirror = normalizeMirrorPrefix(rawMirrorPrefix)
      val ghSource = listOf(fallbackUrl, primaryUrl).firstOrNull { isGitHubUrl(it) }
      if (mirror.isNotEmpty() && ghSource != null && !ghSource.startsWith(mirror)) {
        addCandidate(
          url = mirror + ghSource,
          viaMirror = true,
          label = "镜像加速",
        )
      }
      return list
    }

    private fun isGitHubUrl(url: String): Boolean =
      url.startsWith("https://github.com/") ||
        url.startsWith("https://raw.githubusercontent.com/") ||
        url.startsWith("https://objects.githubusercontent.com/")

    /**
     * 将用户填写的更新源解析为 Manifest URL：
     * - `owner/repo` -> `https://github.com/owner/repo/releases/latest/download/version.json`
     * - `https://github.com/owner/repo` -> 同上
     * - 任意 `https://.../latest.json` 或 `version.json` -> 直接使用
     */
    fun resolveManifestUrl(rawSource: String): String {
      val s = rawSource.trim()
      val slug = extractGitHubRepoSlug(s)
      if (slug != null) {
        return "https://github.com/$slug/releases/latest/download/version.json"
      }
      require(s.startsWith("https://")) { "更新源必须为 owner/repo 格式或 https:// 开头的 JSON 地址" }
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
      if (mirror.isNotEmpty() && isGitHubUrl(directUrl) && !directUrl.startsWith(mirror)) {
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
