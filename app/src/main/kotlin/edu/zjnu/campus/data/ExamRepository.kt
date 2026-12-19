package edu.zjnu.campus.data

import android.content.Context
import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.ExamItem
import edu.zjnu.campus.data.model.ExamSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class ParsedExamTime(
  val date: String = "",
  val startTime: String = "",
  val endTime: String = "",
)

data class ExamCountdownInfo(
  val badgeText: String,
  val dayOfWeekLabel: String,
  val isUrgent: Boolean,
  val isPast: Boolean,
  val isPending: Boolean,
)

/**
 * 浙江师范大学正方教务（jwglxt）考试安排只读仓库：
 * - 自动从菜单发现 kwgl 模块 gnmkdm（默认回退 N358105），支持离线缓存 exams_cache.json。
 * - 兼容多个正方接口路径与字段命名，按「待考优先（升序）→ 时间待定 → 已结束（降序）」整理。
 */
class ExamRepository(
  private val context: Context,
  private val client: OkHttpClient,
) {
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
  private val cacheFile: File get() = File(context.filesDir, "exams_cache.json")
  private val prefs get() = context.getSharedPreferences("zjnu_exam_prefs", Context.MODE_PRIVATE)

  @Volatile
  private var cachedGnmkdm: String = DEFAULT_GNMKDM

  fun loadCachedSnapshot(): ExamSnapshot? = runCatching {
    if (!cacheFile.exists()) return null
    json.decodeFromString<ExamSnapshot>(cacheFile.readText(Charsets.UTF_8))
  }.getOrNull()

  fun saveSnapshot(snapshot: ExamSnapshot) {
    cacheFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
  }

  fun clearSessionCache() {
    cachedGnmkdm = DEFAULT_GNMKDM
  }

  private fun getSavedSemester(): Pair<String, String>? {
    val xnm = prefs.getString(KEY_XNM, null) ?: return null
    val xqm = prefs.getString(KEY_XQM, null) ?: return null
    return xnm to xqm
  }

  private fun savePreferredSemester(xnm: String, xqm: String) {
    prefs.edit().putString(KEY_XNM, xnm).putString(KEY_XQM, xqm).apply()
  }

  suspend fun syncExams(
    xnmOverride: String? = null,
    xqmOverride: String? = null,
    preferredTerm: Pair<String, String>? = null,
  ): Result<ExamSnapshot> = withContext(Dispatchers.IO) {
    runCatching {
      val (jwRoot, gnmkdm) = enterJwSystem()
      val htmlDefault = warmUpExamModule(jwRoot, gnmkdm)

      val candidates = buildList {
        if (!xnmOverride.isNullOrBlank() && !xqmOverride.isNullOrBlank()) {
          add(xnmOverride to xqmOverride)
        } else {
          preferredTerm?.let { add(it) }
          getSavedSemester()?.let { add(it) }
          htmlDefault?.let { add(it) }
          val now = LocalDate.now(SHANGHAI_ZONE)
          val year = now.year
          if (now.monthValue >= 8) {
            add(year.toString() to "3")
            add(year.toString() to "12")
            add((year - 1).toString() to "12")
          } else {
            add((year - 1).toString() to "12")
            add((year - 1).toString() to "3")
            add(year.toString() to "3")
          }
        }
      }.distinct()

      var chosenXnm = candidates.first().first
      var chosenXqm = candidates.first().second
      var items: List<ExamItem> = emptyList()

      for ((xnm, xqm) in candidates) {
        val rawObj = queryExamsJson(jwRoot, gnmkdm, xnm, xqm)
        val parsed = sortExams(parseExamsPayload(rawObj))
        if (parsed.isNotEmpty() || !xnmOverride.isNullOrBlank()) {
          chosenXnm = xnm
          chosenXqm = xqm
          items = parsed
          break
        }
      }

      if (xnmOverride.isNullOrBlank() && items.isEmpty()) {
        // 全为空时保留首个首选学期标签，方便用户直观了解当前查询的是哪个学期
        chosenXnm = candidates.first().first
        chosenXqm = candidates.first().second
      }

      savePreferredSemester(chosenXnm, chosenXqm)
      val snapshot = ExamSnapshot(
        xnm = chosenXnm,
        xqm = chosenXqm,
        semesterLabel = ScheduleRepository.formatSemesterLabel(chosenXnm, chosenXqm),
        lastSyncedEpochMs = System.currentTimeMillis(),
        items = items,
      )
      saveSnapshot(snapshot)
      snapshot
    }
  }

  private fun enterJwSystem(): Pair<String, String> {
    val ssoWebVpnUrl = WrdVpn.toWebVpnUrl(CampusConstants.JWDD_SSO_URL)
    val landing = CampusHttp.followGetRedirects(client, ssoWebVpnUrl, maxHops = 25)
    if ("/authserver/login" in landing.finalUrl || "/reAuthCheck/" in landing.finalUrl || "/login_slogin" in landing.finalUrl) {
      throw IllegalStateException("会话已过期，请先重新登录统一身份认证。")
    }
    if ("/jwglxt/" !in landing.finalUrl) {
      throw IllegalStateException("未能进入教务系统 (HTTP ${landing.statusCode})")
    }
    val jwRoot = landing.finalUrl.substringBefore("/jwglxt/") + "/jwglxt/"
    val gnmkdm = discoverExamGnmkdm(landing.body) ?: DEFAULT_GNMKDM
    cachedGnmkdm = gnmkdm
    return jwRoot to gnmkdm
  }

  private fun warmUpExamModule(jwRoot: String, gnmkdm: String): Pair<String, String>? = runCatching {
    val url = jwRoot.toHttpUrl().resolve("kwgl/kscx_cxXsksxxIndex.html?gnmkdm=$gnmkdm&layout=default")!!.toString()
    val req = Request.Builder()
      .url(url)
      .header("User-Agent", CampusConstants.USER_AGENT)
      .header("Referer", "${jwRoot}xtgl/index_initMenu.html")
      .get()
      .build()
    client.newCall(req).execute().use { resp ->
      if (resp.code != 200) return@use null
      val html = resp.body?.string().orEmpty()
      val doc = Jsoup.parse(html)
      val xnm = doc.selectFirst("#xnm option[selected]")?.attr("value")?.trim().orEmpty()
      val xqm = doc.selectFirst("#xqm option[selected]")?.attr("value")?.trim().orEmpty()
      if (xnm.isNotBlank() && xqm.isNotBlank()) xnm to xqm else null
    }
  }.getOrNull()

  private fun queryExamsJson(
    jwRoot: String,
    gnmkdm: String,
    xnm: String,
    xqm: String,
  ): JsonObject {
    val endpoints = listOf(
      "kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=$gnmkdm",
      "kwgl/kscx_cxXsksxx.html?doType=query&gnmkdm=$gnmkdm",
      "kwgl/kscx_cxDgXsksxx.html?doType=query&gnmkdm=$gnmkdm",
    )
    var lastError = "教务考试接口返回异常"

    for (endpoint in endpoints) {
      val url = jwRoot.toHttpUrl().resolve(endpoint)!!.toString()
      val form = FormBody.Builder()
        .add("xnm", xnm)
        .add("xqm", xqm)
        .add("ksmcdmb_id", "")
        .add("kch", "")
        .add("kc", "")
        .add("ksrq", "")
        .add("kkbm_id", "")
        .add("_search", "false")
        .add("nd", System.currentTimeMillis().toString())
        .add("queryModel.showCount", "1000")
        .add("queryModel.currentPage", "1")
        .add("queryModel.sortName", "")
        .add("queryModel.sortOrder", "asc")
        .add("time", "0")
        .build()

      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", "${jwRoot}kwgl/kscx_cxXsksxxIndex.html?gnmkdm=$gnmkdm&layout=default")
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
        lastError = if ("无功能权限" in text || "没有权限" in text) {
          "当前账号暂无该考试查询接口权限"
        } else {
          "教务考试接口返回异常 (HTTP ${resp.code})"
        }
      }
    }
    throw IllegalStateException(lastError)
  }

  companion object {
    const val DEFAULT_GNMKDM = "N358105"
    private const val KEY_XNM = "exam_xnm"
    private const val KEY_XQM = "exam_xqm"
    val SHANGHAI_ZONE: ZoneId = ZoneId.of("Asia/Shanghai")

    private val GNMKDM_REGEX = Regex("""kwgl/[^"'<>]*?gnmkdm=([A-Za-z0-9_]+)""", RegexOption.IGNORE_CASE)
    private val DATE_DASH_REGEX = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
    private val DATE_CN_REGEX = Regex("""(\d{4})\s*年\s*(\d{1,2})\s*月\s*(\d{1,2})\s*日""")
    private val TIME_RANGE_REGEX = Regex("""(\d{1,2}:\d{2})\s*[-–—~至到]\s*(\d{1,2}:\d{2})""")
    private val TIME_COMPACT_RANGE_REGEX = Regex("""(?<!\d)(\d{2})(\d{2})\s*[-–—~至到]\s*(\d{2})(\d{2})(?!\d)""")
    private val TIME_CN_RANGE_REGEX = Regex("""(\d{1,2})\s*[点时]\s*(\d{1,2})?\s*分?\s*[-–—~至到]\s*(\d{1,2})\s*[点时]\s*(\d{1,2})?\s*分?""")
    private val SINGLE_TIME_REGEX = Regex("""(\d{1,2}:\d{2})""")
    private val TEACHER_ID_PREFIX_REGEX = Regex("""^\s*[A-Za-z0-9_-]+/\s*""")

    fun discoverExamGnmkdm(html: String): String? =
      GNMKDM_REGEX.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    private fun pad2(v: String): String = v.padStart(2, '0')

    private fun normalizePunctuation(raw: String): String = raw
      .replace('：', ':')
      .replace('～', '~')
      .replace('－', '-')
      .replace('—', '-')
      .replace('–', '-')
      .replace('（', '(')
      .replace('）', ')')
      .trim()

    fun parseExamTime(
      rawKssj: String,
      fallbackDate: String = "",
      fallbackStart: String = "",
      fallbackEnd: String = "",
    ): ParsedExamTime {
      val src = normalizePunctuation(rawKssj)
      val fbDate = normalizePunctuation(fallbackDate)
      val dateMatch = DATE_DASH_REGEX.find(src) ?: DATE_CN_REGEX.find(src)
      val parsedDate = dateMatch?.let {
        "${it.groupValues[1]}-${pad2(it.groupValues[2])}-${pad2(it.groupValues[3])}"
      } ?: (DATE_DASH_REGEX.find(fbDate) ?: DATE_CN_REGEX.find(fbDate))?.let {
        "${it.groupValues[1]}-${pad2(it.groupValues[2])}-${pad2(it.groupValues[3])}"
      }.orEmpty()

      val rangeSources = listOf(src, normalizePunctuation("$fallbackStart-$fallbackEnd"))
      var start = ""
      var end = ""
      for (cand in rangeSources) {
        if (cand.isBlank() || cand == "-") continue
        TIME_RANGE_REGEX.find(cand)?.let {
          start = normalizeClock(it.groupValues[1])
          end = normalizeClock(it.groupValues[2])
        }
        if (start.isNotBlank()) break
        TIME_COMPACT_RANGE_REGEX.find(cand)?.let { m ->
          val h1 = m.groupValues[1].toIntOrNull() ?: 99
          val m1 = m.groupValues[2].toIntOrNull() ?: 99
          val h2 = m.groupValues[3].toIntOrNull() ?: 99
          val m2 = m.groupValues[4].toIntOrNull() ?: 99
          if (h1 in 0..23 && m1 in 0..59 && h2 in 0..23 && m2 in 0..59) {
            start = "${m.groupValues[1]}:${m.groupValues[2]}"
            end = "${m.groupValues[3]}:${m.groupValues[4]}"
          }
        }
        if (start.isNotBlank()) break
        TIME_CN_RANGE_REGEX.find(cand)?.let { m ->
          start = "${pad2(m.groupValues[1])}:${pad2(m.groupValues[2].ifBlank { "00" })}"
          end = "${pad2(m.groupValues[3])}:${pad2(m.groupValues[4].ifBlank { "00" })}"
        }
        if (start.isNotBlank()) break
      }

      if (start.isBlank()) {
        start = normalizeClock(fallbackStart).ifBlank {
          SINGLE_TIME_REGEX.find(src)?.groupValues?.getOrNull(1)?.let(::normalizeClock).orEmpty()
        }
      }
      if (end.isBlank()) {
        end = normalizeClock(fallbackEnd)
      }

      return ParsedExamTime(date = parsedDate, startTime = start, endTime = end)
    }

    private fun normalizeClock(raw: String): String {
      val clean = normalizePunctuation(raw)
      val m = SINGLE_TIME_REGEX.find(clean) ?: return ""
      val parts = m.groupValues[1].split(":")
      val h = parts.getOrNull(0)?.toIntOrNull() ?: return ""
      val min = parts.getOrNull(1)?.toIntOrNull() ?: return ""
      if (h !in 0..23 || min !in 0..59) return ""
      return "${pad2(h.toString())}:${pad2(min.toString())}"
    }

    /** 格式化考试显示时间：不显示年份（MM-DD（周X）），保留精确时间或节次/原始补充文本。 */
    fun formatExamDisplayTime(item: ExamItem, dayOfWeekLabel: String = ""): String {
      val shortDate = if (item.examDate.length >= 10 && DATE_DASH_REGEX.matches(item.examDate.take(10))) {
        item.examDate.substring(5, 10)
      } else {
        item.examDate
      }
      val datePart = buildString {
        if (shortDate.isNotBlank()) {
          append(shortDate)
          if (dayOfWeekLabel.isNotBlank()) append("（$dayOfWeekLabel）")
        }
      }
      val clockPart = when {
        item.startTime.isNotBlank() && item.endTime.isNotBlank() -> "${item.startTime}–${item.endTime}"
        item.startTime.isNotBlank() -> item.startTime
        else -> ""
      }
      if (clockPart.isNotBlank()) {
        return listOf(datePart, clockPart).filter { it.isNotBlank() }.joinToString(" ")
      }
      val extraRaw = normalizePunctuation(item.examTimeRaw)
        .let { DATE_DASH_REGEX.replace(it, "") }
        .let { DATE_CN_REGEX.replace(it, "") }
        .trim()
        .trim('(', ')', ' ', ',', '，', '、', ';', '；')
        .trim()
      return when {
        datePart.isNotBlank() && extraRaw.isNotBlank() && extraRaw != "待定" -> "$datePart $extraRaw"
        datePart.isNotBlank() -> datePart
        extraRaw.isNotBlank() -> extraRaw
        item.examTimeRaw.isNotBlank() -> item.examTimeRaw
        else -> "时间待公布"
      }
    }

    fun stripTeacherPrefix(raw: String): String {
      if (raw.isBlank()) return ""
      return raw.split(Regex("[;,，；、]"))
        .map { part -> part.replace(TEACHER_ID_PREFIX_REGEX, "").trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString("、")
    }

    fun parseExamsPayload(obj: JsonObject): List<ExamItem> {
      val arr = (obj["items"] as? JsonArray)
        ?: (obj["rows"] as? JsonArray)
        ?: (obj["list"] as? JsonArray)
        ?: JsonArray(emptyList())

      val rawItems = arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val name = o.str("kcmc").ifBlank { o.str("kc") }
        if (name.isBlank()) return@mapNotNull null
        val code = o.str("kch").ifBlank { o.str("kch_id") }
        val kssjBase = o.str("kssj").ifBlank { o.str("ksrqsj") }.ifBlank { o.str("kssjmc") }
        val extraTimeField = listOf(
          o.str("kssjd"), o.str("sjd"), o.str("ksjc"), o.str("jcs"), o.str("jc"), o.str("ksqj"), o.str("kssj_bz"),
        ).firstOrNull { it.isNotBlank() }.orEmpty()
        val kssj = when {
          kssjBase.isBlank() -> extraTimeField
          extraTimeField.isNotBlank() && extraTimeField !in kssjBase -> "$kssjBase $extraTimeField"
          else -> kssjBase
        }
        val parsedTime = parseExamTime(
          rawKssj = kssj,
          fallbackDate = o.str("ksrq"),
          fallbackStart = o.str("ksqssj").ifBlank { o.str("kssj_ks") },
          fallbackEnd = o.str("ksjssj").ifBlank { o.str("kssj_js") },
        )
        val location = o.str("cdmc").ifBlank { o.str("ksdd") }.ifBlank { o.str("jsmc") }
        val campus = o.str("cdxqmc").ifBlank { o.str("xqmc") }
        val seat = o.str("zwh").ifBlank { o.str("zwmc") }.ifBlank { o.str("zwhmc") }
        val examName = o.str("ksmc").ifBlank { o.str("kslxmc") }
        val examMode = o.str("ksfs").ifBlank { o.str("khfs") }.ifBlank { o.str("ksfsmc") }
        val examNature = o.str("ksxz").ifBlank { o.str("cxbjmc") }.ifBlank { o.str("ksxzmc") }
        val teacher = stripTeacherPrefix(o.str("jsxx").ifBlank { o.str("jsxm") }.ifBlank { o.str("jkr") })
        val credits = o.str("xf")
        val className = o.str("jxbmc")
        val note = o.str("bz").ifBlank { o.str("kssj_bz") }.ifBlank { o.str("sm") }
        val idKey = listOf(code.ifBlank { name }, parsedTime.date, parsedTime.startTime, location, seat)
          .joinToString("|")
        ExamItem(
          id = idKey,
          courseCode = code,
          courseName = name,
          examTimeRaw = kssj,
          examDate = parsedTime.date,
          startTime = parsedTime.startTime,
          endTime = parsedTime.endTime,
          location = location,
          campus = campus,
          seatNumber = seat,
          examName = examName,
          examMode = examMode,
          examNature = examNature,
          teacher = teacher,
          credits = credits,
          className = className,
          note = note,
        )
      }

      return rawItems.distinctBy { it.id }
    }

    fun isExamPast(
      item: ExamItem,
      nowDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
      nowTime: LocalTime = LocalTime.now(SHANGHAI_ZONE),
    ): Boolean {
      val date = runCatching { LocalDate.parse(item.examDate) }.getOrNull() ?: return false
      if (date.isBefore(nowDate)) return true
      if (date.isAfter(nowDate)) return false
      val end = runCatching { LocalTime.parse(item.endTime) }.getOrNull() ?: return false
      return !end.isAfter(nowTime)
    }

    fun sortExams(
      items: List<ExamItem>,
      nowDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
      nowTime: LocalTime = LocalTime.now(SHANGHAI_ZONE),
    ): List<ExamItem> {
      val upcoming = mutableListOf<ExamItem>()
      val pending = mutableListOf<ExamItem>()
      val finished = mutableListOf<ExamItem>()

      for (item in items) {
        val parsedDate = runCatching { LocalDate.parse(item.examDate) }.getOrNull()
        when {
          parsedDate == null -> pending.add(item)
          isExamPast(item, nowDate, nowTime) -> finished.add(item)
          else -> upcoming.add(item)
        }
      }

      upcoming.sortWith(compareBy({ it.examDate }, { it.startTime }, { it.courseName }))
      pending.sortBy { it.courseName }
      finished.sortWith(compareByDescending<ExamItem> { it.examDate }.thenByDescending { it.startTime })
      return upcoming + pending + finished
    }

    fun formatExamCountdown(
      item: ExamItem,
      nowDate: LocalDate = LocalDate.now(SHANGHAI_ZONE),
      nowTime: LocalTime = LocalTime.now(SHANGHAI_ZONE),
    ): ExamCountdownInfo {
      val date = runCatching { LocalDate.parse(item.examDate) }.getOrNull()
        ?: return ExamCountdownInfo(
          badgeText = "待定",
          dayOfWeekLabel = "",
          isUrgent = false,
          isPast = false,
          isPending = true,
        )
      val dowLabel = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
      }
      val days = ChronoUnit.DAYS.between(nowDate, date)
      if (isExamPast(item, nowDate, nowTime)) {
        return ExamCountdownInfo("已考", dowLabel, isUrgent = false, isPast = true, isPending = false)
      }
      val start = runCatching { LocalTime.parse(item.startTime) }.getOrNull()
      val end = runCatching { LocalTime.parse(item.endTime) }.getOrNull()
      return when {
        days == 0L && start != null && end != null && !nowTime.isBefore(start) && nowTime.isBefore(end) ->
          ExamCountdownInfo("进行中", dowLabel, isUrgent = true, isPast = false, isPending = false)
        days == 0L ->
          ExamCountdownInfo("今天", dowLabel, isUrgent = true, isPast = false, isPending = false)
        days == 1L ->
          ExamCountdownInfo("明天", dowLabel, isUrgent = true, isPast = false, isPending = false)
        days in 2L..3L ->
          ExamCountdownInfo("${days}天", dowLabel, isUrgent = true, isPast = false, isPending = false)
        else ->
          ExamCountdownInfo("${days}天", dowLabel, isUrgent = false, isPast = false, isPending = false)
      }
    }

    private fun JsonObject.str(key: String): String =
      (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
  }
}
