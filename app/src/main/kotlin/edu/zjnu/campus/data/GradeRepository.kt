package edu.zjnu.campus.data

import android.content.Context
import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.GradeCourseFilter
import edu.zjnu.campus.data.model.GradeItem
import edu.zjnu.campus.data.model.GradeSnapshot
import edu.zjnu.campus.data.model.GradeSubItem
import edu.zjnu.campus.data.model.GradeSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.time.LocalDate

class GradeRepository(
  private val context: Context,
  private val client: OkHttpClient,
) {
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
  private val cacheFile: File get() = File(context.filesDir, "grades_cache.json")

  @Volatile
  private var cachedJwRoot: String? = null

  @Volatile
  private var cachedGnmkdm: String = DEFAULT_GNMKDM

  fun loadCachedSnapshot(): GradeSnapshot? = runCatching {
    if (!cacheFile.exists()) return null
    json.decodeFromString<GradeSnapshot>(cacheFile.readText(Charsets.UTF_8))
  }.getOrNull()

  fun saveSnapshot(snapshot: GradeSnapshot) {
    cacheFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
  }

  fun clearSessionCache() {
    cachedJwRoot = null
    cachedGnmkdm = DEFAULT_GNMKDM
  }

  /**
   * 同步正方教务成绩单：
   * - 默认 xnmOverride/xqmOverride 为空时一次性拉取全部学年学期成绩，并本地离线缓存。
   * - 若学校教务不允许空学年查询，则自动回退按近 4 学年逐年拉取并去重汇总。
   * - 若指定了单个学期，则仅刷新该学期并合并到已有缓存。
   */
  suspend fun syncGrades(
    xnmOverride: String? = null,
    xqmOverride: String? = null,
  ): Result<GradeSnapshot> = withContext(Dispatchers.IO) {
    runCatching {
      val (jwRoot, gnmkdm) = enterJwSystem()
      warmUpGradeModule(jwRoot, gnmkdm)

      val fetchedItems: List<GradeItem> = if (!xnmOverride.isNullOrBlank()) {
        val raw = queryGradesJson(jwRoot, gnmkdm, xnmOverride, xqmOverride.orEmpty())
        parseGradesPayload(raw)
      } else {
        val allRaw = queryGradesJson(jwRoot, gnmkdm, "", "")
        val directItems = parseGradesPayload(allRaw)
        if (directItems.isNotEmpty()) {
          directItems
        } else {
          // 部分正方教务配置不允许 xnm=""，回退按近 4 学年拉取
          val nowYear = LocalDate.now().year
          val collected = mutableListOf<GradeItem>()
          for (y in nowYear downTo (nowYear - 3)) {
            val yearItems = runCatching {
              parseGradesPayload(queryGradesJson(jwRoot, gnmkdm, y.toString(), ""))
            }.getOrDefault(emptyList())
            if (yearItems.isNotEmpty()) {
              collected.addAll(yearItems)
            } else {
              for (term in listOf("12", "3", "16")) {
                val termItems = runCatching {
                  parseGradesPayload(queryGradesJson(jwRoot, gnmkdm, y.toString(), term))
                }.getOrDefault(emptyList())
                collected.addAll(termItems)
              }
            }
          }
          collected
        }
      }

      val finalItems = if (!xnmOverride.isNullOrBlank()) {
        val existing = loadCachedSnapshot()?.items.orEmpty()
        val kept = existing.filterNot {
          it.xnm == xnmOverride && (xqmOverride.isNullOrBlank() || it.xqm == xqmOverride)
        }
        deduplicateAndSort(kept + fetchedItems)
      } else {
        deduplicateAndSort(fetchedItems)
      }

      val snapshot = GradeSnapshot(
        lastSyncedEpochMs = System.currentTimeMillis(),
        items = finalItems,
      )
      saveSnapshot(snapshot)
      snapshot
    }
  }

  /**
   * 按需拉取单门课程的平时分/期末分等成绩分项明细（cjcx_cxCjxqGjh.html）。
   * 若教务系统未开放分项明细，则返回空列表而非抛出异常。
   */
  suspend fun fetchGradeDetail(item: GradeItem): Result<List<GradeSubItem>> = withContext(Dispatchers.IO) {
    runCatching {
      if (item.jxbId.isBlank()) return@runCatching emptyList()
      val (jwRoot, gnmkdm) = cachedJwRoot?.let { it to cachedGnmkdm } ?: enterJwSystem()
      val url = jwRoot.toHttpUrl().resolve("cjcx/cjcx_cxCjxqGjh.html?gnmkdm=$gnmkdm")!!.toString()
      val body = FormBody.Builder()
        .add("xnm", item.xnm)
        .add("xqm", item.xqm)
        .add("jxb_id", item.jxbId)
        .add("kcmc", item.courseName)
        .build()
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", "${jwRoot}cjcx/cjcx_cxDgXscj.html?gnmkdm=$gnmkdm&layout=default")
        .header("X-Requested-With", "XMLHttpRequest")
        .post(body)
        .build()

      client.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (resp.code == 302 || "/authserver/login" in text || "/login_slogin" in text) {
          cachedJwRoot = null
          throw IllegalStateException("会话已过期，请先重新同步成绩或重新登录。")
        }
        if (resp.code != 200) return@use emptyList()
        parseGradeDetailResponse(text)
      }
    }
  }

  private fun enterJwSystem(): Pair<String, String> {
    val ssoWebVpnUrl = WrdVpn.toWebVpnUrl(CampusConstants.JWDD_SSO_URL)
    val landing = CampusHttp.followGetRedirects(client, ssoWebVpnUrl, maxHops = 25)
    if ("/authserver/login" in landing.finalUrl || "/reAuthCheck/" in landing.finalUrl || "/login_slogin" in landing.finalUrl) {
      cachedJwRoot = null
      throw IllegalStateException("会话已过期，请先重新登录统一身份认证。")
    }
    if ("/jwglxt/" !in landing.finalUrl) {
      throw IllegalStateException("未能进入教务系统 (HTTP ${landing.statusCode})")
    }
    val jwRoot = landing.finalUrl.substringBefore("/jwglxt/") + "/jwglxt/"
    val discoveredGnmkdm = discoverGradeGnmkdm(landing.body) ?: DEFAULT_GNMKDM
    cachedJwRoot = jwRoot
    cachedGnmkdm = discoveredGnmkdm
    return jwRoot to discoveredGnmkdm
  }

  private fun warmUpGradeModule(jwRoot: String, gnmkdm: String) {
    runCatching {
      val url = jwRoot.toHttpUrl().resolve("cjcx/cjcx_cxDgXscj.html?gnmkdm=$gnmkdm&layout=default")!!.toString()
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.USER_AGENT)
        .header("Referer", "${jwRoot}xtgl/index_initMenu.html")
        .get()
        .build()
      client.newCall(req).execute().close()
    }
  }

  private fun queryGradesJson(
    jwRoot: String,
    gnmkdm: String,
    xnm: String,
    xqm: String,
  ): JsonObject {
    val endpoints = listOf(
      "cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=$gnmkdm",
      "cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=$gnmkdm",
    )
    var lastError = "教务成绩接口返回异常"

    for (endpoint in endpoints) {
      val url = jwRoot.toHttpUrl().resolve(endpoint)!!.toString()
      val form = FormBody.Builder()
        .add("xnm", xnm)
        .add("xqm", xqm)
        .add("kcbj", "")
        .add("_search", "false")
        .add("nd", System.currentTimeMillis().toString())
        .add("queryModel.showCount", "5000")
        .add("queryModel.currentPage", "1")
        .add("queryModel.sortName", "")
        .add("queryModel.sortOrder", "asc")
        .add("time", "0")
        .build()
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", "${jwRoot}cjcx/cjcx_cxDgXscj.html?gnmkdm=$gnmkdm&layout=default")
        .header("X-Requested-With", "XMLHttpRequest")
        .post(form)
        .build()

      client.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        val trimmed = text.trimStart()
        if (resp.code in setOf(301, 302, 303)) {
          lastError = "教务会话已过期，请重新登录后再试"
          continue
        }
        if (resp.code == 200 && trimmed.startsWith("{")) {
          val parsed = runCatching { json.parseToJsonElement(trimmed).jsonObject }.getOrNull()
          if (parsed != null && ("items" in parsed || "rows" in parsed || "list" in parsed)) {
            return parsed
          }
        }
        if ("无功能权限" in text || "没有权限" in text) {
          lastError = "当前账号暂无该成绩查询接口权限"
        } else {
          lastError = "教务成绩接口返回异常 (HTTP ${resp.code})"
        }
      }
    }
    throw IllegalStateException(lastError)
  }

  companion object {
    const val DEFAULT_GNMKDM = "N305005"

    private val companionJson = Json { ignoreUnknownKeys = true }
    private val GNMKDM_REGEX = Regex("""cjcx/[^"'<>]*?gnmkdm=([A-Za-z0-9_]+)""", RegexOption.IGNORE_CASE)
    private val RATIO_PAREN_REGEX = Regex("""^(.+?)\s*[（(]\s*([^）)]+)\s*[）)]\s*$""")

    fun discoverGradeGnmkdm(html: String): String? =
      GNMKDM_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    fun normalizeTermCode(rawXqm: String, rawXqmmc: String): String {
      val cleanXqm = rawXqm.trim()
      if (cleanXqm in setOf("3", "12", "16")) return cleanXqm
      val cleanMc = rawXqmmc.trim()
      return when {
        cleanMc == "1" || "第一" in cleanMc || "第1" in cleanMc || cleanXqm == "1" -> "3"
        cleanMc == "2" || "第二" in cleanMc || "第2" in cleanMc || cleanXqm == "2" -> "12"
        cleanMc == "3" || "第三" in cleanMc || "第3" in cleanMc || "短" in cleanMc -> "16"
        cleanXqm.isNotBlank() -> cleanXqm
        else -> cleanMc
      }
    }

    fun formatShortSemesterLabel(xnm: String, xqm: String): String {
      val y = xnm.toIntOrNull()
      val yearShort = if (y != null) "${(y % 100).toString().padStart(2, '0')}-${((y + 1) % 100).toString().padStart(2, '0')}" else xnm
      val termShort = when (xqm) {
        "3" -> "秋"
        "12" -> "春"
        "16" -> "短"
        else -> xqm
      }
      return "$yearShort $termShort"
    }

    fun semesterSortOrder(xqm: String): Int = when (xqm) {
      "16" -> 3
      "12" -> 2
      "3" -> 1
      else -> 0
    }

    fun parseGradesPayload(payload: JsonObject): List<GradeItem> {
      val arr = (payload["items"] as? JsonArray)
        ?: (payload["rows"] as? JsonArray)
        ?: (payload["list"] as? JsonArray)
        ?: return emptyList()

      val rawList = arr.mapIndexedNotNull { idx, el ->
        val o = runCatching { el.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
        val name = o.str("kcmc")
        if (name.isEmpty()) return@mapIndexedNotNull null

        val xnmmc = o.str("xnmmc")
        val rawXnm = o.str("xnm").ifBlank {
          Regex("""\d{4}""").find(xnmmc)?.value.orEmpty()
        }
        val rawXqm = o.str("xqm")
        val rawXqmmc = o.str("xqmmc")
        val normalizedXqm = normalizeTermCode(rawXqm, rawXqmmc)
        val semLabel = if (rawXnm.isNotBlank() && normalizedXqm.isNotBlank()) {
          ScheduleRepository.formatSemesterLabel(rawXnm, normalizedXqm)
        } else {
          listOf(xnmmc, rawXqmmc).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "未知学期" }
        }

        val scoreText = o.str("cj").ifBlank { o.str("xmcj") }.ifBlank { o.str("bfzcj") }
        val bfzcj = o.str("bfzcj").toDoubleOrNull()
        val directScore = scoreText.toDoubleOrNull()
        val numericScore = bfzcj ?: directScore
        val credits = o.str("xf").toDoubleOrNull() ?: 0.0
        val gpa = o.str("jd").toDoubleOrNull()
        val creditGpa = o.str("xfjd").toDoubleOrNull()
          ?: if (gpa != null && credits > 0.0) credits * gpa else null

        val courseCode = o.str("kch").ifBlank { o.str("kch_id") }
        val jxbId = o.str("jxb_id")
        val examNature = o.str("ksxz")
        val uniqueId = "${rawXnm}_${normalizedXqm}_${courseCode.ifBlank { name }}_${jxbId.ifBlank { idx.toString() }}_${examNature}_${idx}"

        GradeItem(
          id = uniqueId,
          courseCode = courseCode,
          courseName = name,
          xnm = rawXnm,
          xqm = normalizedXqm,
          semesterLabel = semLabel,
          scoreText = scoreText.ifBlank { "—" },
          numericScore = numericScore,
          gpa = gpa,
          credits = credits,
          creditGpa = creditGpa,
          courseNature = o.str("kcxzmc"),
          courseCategory = o.str("kclbmc"),
          examNature = examNature,
          teacher = o.str("jsxm"),
          department = o.str("kkbmmc"),
          jxbId = jxbId,
          className = o.str("jxbmc"),
          isDegreeCourse = o.str("sfxwkc") == "是",
          isInvalid = o.str("sfzf") == "是",
          remark = o.str("cjbz"),
        )
      }
      return deduplicateAndSort(rawList)
    }

    fun parseGradeDetailResponse(text: String): List<GradeSubItem> {
      val trimmed = text.trim()
      if (trimmed.isEmpty()) return emptyList()

      // 1) JSON 形态（部分正方版本返回 items 数组）
      if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
        val parsed = runCatching {
          val el = companionJson.parseToJsonElement(trimmed)
          val arr = when {
            el is JsonArray -> el
            el is JsonObject -> (el["items"] as? JsonArray) ?: (el["list"] as? JsonArray)
            else -> null
          } ?: return@runCatching emptyList<GradeSubItem>()
          arr.mapNotNull { item ->
            val o = runCatching { item.jsonObject }.getOrNull() ?: return@mapNotNull null
            val rawName = o.str("xmblmc").ifBlank { o.str("xm") }.ifBlank { o.str("cjxm") }
            val score = o.str("xmcj").ifBlank { o.str("cj") }
            val ratio = o.str("xmbl")
            if (rawName.isBlank() && score.isBlank()) return@mapNotNull null
            splitSubItem(rawName, ratio, score)
          }
        }.getOrDefault(emptyList())
        if (parsed.isNotEmpty()) return parsed
      }

      // 2) HTML 表格形态（新版正方标准 cjcx_cxCjxqGjh.html 返回 <table id="subtab">）
      val doc = Jsoup.parse(trimmed)
      val table = doc.selectFirst("#subtab") ?: doc.selectFirst("table") ?: return emptyList()
      val rows = table.select("tbody tr").ifEmpty { table.select("tr") }
      val result = mutableListOf<GradeSubItem>()
      for (tr in rows) {
        val cells = tr.select("td").map { it.text().trim() }.filter { it.isNotEmpty() }
        if (cells.size < 2) continue
        // 跳过表头行
        if (cells.first() in setOf("成绩分项", "课程名称", "项目名称")) continue
        val item = when (cells.size) {
          2 -> splitSubItem(cells[0], "", cells[1])
          3 -> splitSubItem(cells[0], cells[1], cells[2])
          else -> splitSubItem(cells[cells.size - 3], cells[cells.size - 2], cells[cells.size - 1])
        }
        if (item.name.isNotBlank()) result.add(item)
      }
      return result
    }

    private fun splitSubItem(rawName: String, rawRatio: String, rawScore: String): GradeSubItem {
      val cleanRatio = rawRatio.trim()
      if (cleanRatio.isNotBlank()) {
        return GradeSubItem(name = rawName.trim(), ratio = cleanRatio, score = rawScore.trim())
      }
      val m = RATIO_PAREN_REGEX.find(rawName.trim())
      return if (m != null) {
        GradeSubItem(
          name = m.groupValues[1].trim(),
          ratio = m.groupValues[2].trim(),
          score = rawScore.trim(),
        )
      } else {
        GradeSubItem(name = rawName.trim(), ratio = "", score = rawScore.trim())
      }
    }

    fun deduplicateAndSort(items: List<GradeItem>): List<GradeItem> {
      val seen = LinkedHashSet<String>()
      val unique = mutableListOf<GradeItem>()
      for (item in items) {
        val key = "${item.xnm}|${item.xqm}|${item.courseCode.ifBlank { item.courseName }}|${item.jxbId}|${item.examNature}|${item.scoreText}"
        if (seen.add(key)) {
          unique.add(item)
        }
      }
      val resolved = applyRetakeOverrides(unique)
      return resolved.sortedWith(
        compareByDescending<GradeItem> { it.xnm.toIntOrNull() ?: 0 }
          .thenByDescending { semesterSortOrder(it.xqm) }
          .thenByDescending { it.credits }
          .thenBy { it.courseName },
      )
    }

    fun isMakeupOrRetake(item: GradeItem): Boolean {
      val ex = item.examNature.trim()
      return "补考" in ex || "重修" in ex || "缓考" in ex
    }

    /**
     * 挂科补考 / 重修成绩覆盖规则：
     * - 仅在同一课程（按课程代码，缺省按课程名）存在挂科记录或显式补考/重修记录时触发覆盖，
     *   避免误合并多学期正常修读的同名课程（如「形势与政策」）。
     * - 通过成绩优先覆盖挂科成绩；多次通过取更高绩点/更高分；多次均未通过取最新/更高分（不重复计挂科）。
     * - 被覆盖的旧记录标记 `isOverridden = true`，新有效记录保留 `coveredOriginalScore` 供详情溯源。
     */
    fun applyRetakeOverrides(items: List<GradeItem>): List<GradeItem> {
      if (items.size <= 1) return items
      val indexed = items.mapIndexed { idx, item -> idx to item.copy(isOverridden = false, coveredOriginalScore = "") }
      val result = indexed.map { it.second }.toMutableList()

      val groups = indexed
        .filterNot { it.second.isInvalid }
        .groupBy { (_, item) -> item.courseCode.ifBlank { item.courseName }.trim().lowercase() }

      for ((_, entries) in groups) {
        if (entries.size <= 1) continue
        val hasFailed = entries.any { isFail(it.second) }
        val hasMakeup = entries.any { isMakeupOrRetake(it.second) }
        if (!hasFailed && !hasMakeup) continue

        // 选出最终生效的覆盖记录
        val winner = entries.maxWith(
          compareBy<Pair<Int, GradeItem>>(
            { if (!isFail(it.second)) 1 else 0 },
            { it.second.gpa ?: -1.0 },
            { effectiveNumericScore(it.second) ?: -1.0 },
            { it.second.xnm.toIntOrNull() ?: 0 },
            { semesterSortOrder(it.second.xqm) },
            { if (isMakeupOrRetake(it.second)) 1 else 0 },
          ),
        )

        val overriddenScores = entries
          .filter { it.first != winner.first }
          .map { it.second.scoreText }
          .filter { it.isNotBlank() }
          .distinct()

        for ((origIdx, item) in entries) {
          if (origIdx == winner.first) {
            result[origIdx] = item.copy(
              isOverridden = false,
              coveredOriginalScore = overriddenScores.joinToString(" / "),
            )
          } else {
            result[origIdx] = item.copy(isOverridden = true)
          }
        }
      }
      return result
    }

    fun isElective(item: GradeItem): Boolean {
      val combined = "${item.courseNature} ${item.courseCategory}"
      return "选修" in combined || "任选" in combined || "公选" in combined
    }

    fun isFail(item: GradeItem): Boolean {
      val s = item.scoreText.trim()
      if (s.contains("不及格") || s.contains("不通过") || s.contains("不合格") ||
        s.contains("未通过") || s.contains("缺考") || s.contains("作弊") ||
        s.contains("旷考") || s.equals("F", ignoreCase = true) || s.equals("NP", ignoreCase = true)
      ) {
        return true
      }
      val num = item.numericScore
      return num != null && num < 60.0
    }

    fun isExcellent(item: GradeItem): Boolean {
      if (isFail(item)) return false
      val num = item.numericScore
      if (num != null) return num >= 90.0
      val s = item.scoreText.trim()
      return "优" in s || s.equals("A", ignoreCase = true) || s.equals("A+", ignoreCase = true)
    }

    fun isGood(item: GradeItem): Boolean {
      if (isFail(item) || isExcellent(item)) return false
      val num = item.numericScore
      if (num != null) return num in 80.0..<90.0
      val s = item.scoreText.trim()
      return "良" in s || s.equals("B+", ignoreCase = true) || s.equals("B", ignoreCase = true)
    }

    fun effectiveNumericScore(item: GradeItem): Double? {
      item.numericScore?.let { return it }
      val s = item.scoreText.trim()
      return when {
        "优" in s -> 95.0
        "良" in s -> 85.0
        "中" in s -> 75.0
        "不及格" in s -> 50.0
        "及格" in s -> 65.0
        else -> null
      }
    }

    fun filterGrades(
      items: List<GradeItem>,
      semesterKey: String?, // null = 全部学期, 否则 "$xnm|$xqm"
      courseFilter: GradeCourseFilter,
    ): List<GradeItem> {
      // 兜底对旧版离线缓存也执行一次补考/重修覆盖，确保升级后立即可用
      val resolved = if (items.none { it.isOverridden || it.coveredOriginalScore.isNotBlank() }) {
        applyRetakeOverrides(items)
      } else {
        items
      }
      return resolved.filter { item ->
        if (item.isOverridden) return@filter false
        val semOk = semesterKey == null || "${item.xnm}|${item.xqm}" == semesterKey
        val natureOk = when (courseFilter) {
          GradeCourseFilter.ALL -> true
          GradeCourseFilter.ELECTIVE -> isElective(item)
          GradeCourseFilter.REQUIRED -> !isElective(item)
        }
        semOk && natureOk
      }
    }

    /**
     * 按浙师大 5.0 绩点规则计算统计摘要：
     * - 自动排除已被补考/重修覆盖的旧记录 (`isOverridden`) 与作废记录 (`isInvalid`)
     * - 优先使用正方教务返回的官方课程绩点 `jd`
     * - P/NP（通过/合格/免修，无 `jd` 且非不及格）不纳入平均绩点与加权均分分母，但计入已修学分
     */
    fun computeSummary(items: List<GradeItem>): GradeSummary {
      val resolved = if (items.none { it.isOverridden || it.coveredOriginalScore.isNotBlank() }) {
        applyRetakeOverrides(items)
      } else {
        items
      }
      val valid = resolved.filterNot { it.isInvalid || it.isOverridden }
      var gpaWeightedSum = 0.0
      var gpaCredits = 0.0
      var scoreWeightedSum = 0.0
      var scoreCredits = 0.0
      var earnedCredits = 0.0
      var passedCount = 0
      var excellentCount = 0
      var goodCount = 0
      var failedCount = 0

      for (item in valid) {
        val fail = isFail(item)
        if (fail) {
          failedCount++
        } else {
          passedCount++
          earnedCredits += item.credits
          if (isExcellent(item)) excellentCount++
          else if (isGood(item)) goodCount++
        }

        if (item.credits > 0.0) {
          val effectiveGpa = item.gpa ?: if (fail && "缓考" !in item.scoreText && "免修" !in item.scoreText) 0.0 else null
          if (effectiveGpa != null) {
            gpaWeightedSum += effectiveGpa * item.credits
            gpaCredits += item.credits
          }
          val effScore = effectiveNumericScore(item)
          if (effScore != null) {
            scoreWeightedSum += effScore * item.credits
            scoreCredits += item.credits
          }
        }
      }

      return GradeSummary(
        weightedGpa = if (gpaCredits > 0.0) gpaWeightedSum / gpaCredits else null,
        weightedAvgScore = if (scoreCredits > 0.0) scoreWeightedSum / scoreCredits else null,
        earnedCredits = earnedCredits,
        gpaCredits = gpaCredits,
        courseCount = valid.size,
        passedCount = passedCount,
        excellentCount = excellentCount,
        goodCount = goodCount,
        failedCount = failedCount,
      )
    }

    fun extractSemesterKeys(items: List<GradeItem>): List<Triple<String, String, String>> {
      // Triple(key = "$xnm|$xqm", shortLabel, fullLabel)
      val map = LinkedHashMap<String, Triple<String, String, String>>()
      for (item in items) {
        if (item.isOverridden) continue
        val key = "${item.xnm}|${item.xqm}"
        if (key !in map) {
          map[key] = Triple(key, formatShortSemesterLabel(item.xnm, item.xqm), item.semesterLabel)
        }
      }
      return map.values.toList()
    }

    private fun JsonObject.str(key: String): String =
      this[key]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
  }
}
