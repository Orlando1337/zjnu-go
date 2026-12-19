package edu.zjnu.campus.data

import android.content.Context
import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.BellPeriod
import edu.zjnu.campus.data.model.CourseItem
import edu.zjnu.campus.data.model.ScheduleSnapshot
import edu.zjnu.campus.data.model.SemesterOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

class ScheduleRepository(
  private val context: Context,
  private val client: OkHttpClient,
) {
  private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
  private val cacheFile: File get() = File(context.filesDir, "schedule_cache.json")
  private val prefs get() = context.getSharedPreferences("zjnu_schedule_prefs", Context.MODE_PRIVATE)

  fun loadCachedSnapshot(): ScheduleSnapshot? = runCatching {
    if (!cacheFile.exists()) return null
    json.decodeFromString<ScheduleSnapshot>(cacheFile.readText(Charsets.UTF_8))
  }.getOrNull()

  fun saveSnapshot(snapshot: ScheduleSnapshot) {
    cacheFile.writeText(json.encodeToString(snapshot), Charsets.UTF_8)
  }

  fun isAutoSyncEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_SYNC, true)

  fun setAutoSyncEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_AUTO_SYNC, enabled).apply()
  }

  fun getSavedTermStartDate(): String =
    prefs.getString(KEY_TERM_START, null) ?: defaultTermStartDate()

  fun setSavedTermStartDate(dateStr: String) {
    prefs.edit().putString(KEY_TERM_START, dateStr).apply()
    loadCachedSnapshot()?.let { snap ->
      saveSnapshot(snap.copy(termStartDate = dateStr))
    }
  }

  fun getPreferredSemester(): Pair<String, String>? {
    val xnm = prefs.getString(KEY_XNM, null) ?: return null
    val xqm = prefs.getString(KEY_XQM, null) ?: return null
    return xnm to xqm
  }

  fun setPreferredSemester(xnm: String, xqm: String) {
    prefs.edit().putString(KEY_XNM, xnm).putString(KEY_XQM, xqm).apply()
  }

  suspend fun syncSchedule(
    xnmOverride: String? = null,
    xqmOverride: String? = null,
  ): Result<ScheduleSnapshot> = withContext(Dispatchers.IO) {
    runCatching {
      val ssoWebVpnUrl = WrdVpn.toWebVpnUrl(CampusConstants.JWDD_SSO_URL)
      // 完整跟随 CAS 单点登录重定向（/authserver/login?service=... 有效会话会 302 签发 ticket 进入 /jwglxt/）
      val landing = CampusHttp.followGetRedirects(client, ssoWebVpnUrl, maxHops = 25)
      if ("/authserver/login" in landing.finalUrl || "/reAuthCheck/" in landing.finalUrl || "/login_slogin" in landing.finalUrl) {
        throw IllegalStateException("会话已过期，请先重新登录统一身份认证。")
      }
      if ("/jwglxt/" !in landing.finalUrl) {
        throw IllegalStateException("未能进入教务系统 (HTTP ${landing.statusCode})")
      }

      val jwRoot = landing.finalUrl.substringBefore("/jwglxt/") + "/jwglxt/"
      val candidates = mutableListOf<Pair<String, String>>()
      if (!xnmOverride.isNullOrBlank() && !xqmOverride.isNullOrBlank()) {
        candidates.add(xnmOverride to xqmOverride)
      } else {
        getPreferredSemester()?.let { candidates.add(it) }
        val year = LocalDate.now().year
        val month = LocalDate.now().monthValue
        if (month >= 8) {
          candidates.add(year.toString() to "3")
          candidates.add(year.toString() to "12")
          candidates.add((year - 1).toString() to "12")
        } else {
          candidates.add((year - 1).toString() to "12")
          candidates.add((year - 1).toString() to "3")
          candidates.add(year.toString() to "3")
        }
      }

      var chosenXnm = candidates.first().first
      var chosenXqm = candidates.first().second
      var kbObj: JsonObject? = null

      for ((xnm, xqm) in candidates.distinct()) {
        val obj = fetchRawScheduleJson(jwRoot, xnm, xqm)
        val list = obj["kbList"] as? JsonArray
        chosenXnm = xnm
        chosenXqm = xqm
        kbObj = obj
        if (list != null && list.isNotEmpty()) break
        if (!xnmOverride.isNullOrBlank()) break
      }

      val payload = kbObj ?: throw IllegalStateException("教务系统返回空课表数据。")
      val courses = parseCourses(payload)
      val xqhId = (payload["kbList"] as? JsonArray)
        ?.firstOrNull()?.jsonObject?.get("xqh_id")?.jsonPrimitive?.contentOrNull
        ?.ifBlank { "BB" } ?: "BB"
      val bells = fetchBellSchedule(jwRoot, chosenXnm, chosenXqm, xqhId).ifEmpty { DEFAULT_ZJNU_BELLS }

      setPreferredSemester(chosenXnm, chosenXqm)
      val snapshot = ScheduleSnapshot(
        xnm = chosenXnm,
        xqm = chosenXqm,
        semesterLabel = formatSemesterLabel(chosenXnm, chosenXqm),
        termStartDate = getSavedTermStartDate(),
        lastSyncedEpochMs = System.currentTimeMillis(),
        bellSchedule = bells,
        courses = courses,
      )
      saveSnapshot(snapshot)
      snapshot
    }
  }

  private fun fetchRawScheduleJson(jwRoot: String, xnm: String, xqm: String): JsonObject {
    val url = jwRoot.toHttpUrl().resolve("kbcx/xskbcx_cxXsgrkb.html?gnmkdm=N253508")!!.toString()
    val body = FormBody.Builder()
      .add("xnm", xnm)
      .add("xqm", xqm)
      .add("kzlx", "ck")
      .build()
    val req = Request.Builder()
      .url(url)
      .header("User-Agent", CampusConstants.USER_AGENT)
      .header("Origin", CampusConstants.WEBVPN_ORIGIN)
      .header("Referer", "${jwRoot}kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508&layout=default")
      .header("X-Requested-With", "XMLHttpRequest")
      .post(body)
      .build()
    return client.newCall(req).execute().use { resp ->
      val text = resp.body?.string().orEmpty()
      if (resp.code != 200 || !text.trimStart().startsWith("{")) {
        throw IllegalStateException("教务课表接口返回异常 (HTTP ${resp.code})")
      }
      json.parseToJsonElement(text).jsonObject
    }
  }

  private fun fetchBellSchedule(jwRoot: String, xnm: String, xqm: String, xqhId: String): List<BellPeriod> =
    runCatching {
      val url = jwRoot.toHttpUrl().resolve("kbcx/xskbcx_cxRjc.html")!!.toString()
      val body = FormBody.Builder()
        .add("xnm", xnm)
        .add("xqm", xqm)
        .add("xqh_id", xqhId)
        .build()
      val req = Request.Builder()
        .url(url)
        .header("User-Agent", CampusConstants.USER_AGENT)
        .header("Origin", CampusConstants.WEBVPN_ORIGIN)
        .header("Referer", "${jwRoot}kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508&layout=default")
        .header("X-Requested-With", "XMLHttpRequest")
        .post(body)
        .build()
      client.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (resp.code != 200 || !text.trimStart().startsWith("[")) return@runCatching emptyList()
        val arr = json.parseToJsonElement(text).jsonArray
        arr.mapNotNull { el ->
          val o = el.jsonObject
          val idx = o["jcmc"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return@mapNotNull null
          val start = o["qssj"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
          val end = o["jssj"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
          val sec = o["rsdmc"]?.jsonPrimitive?.contentOrNull.orEmpty()
          BellPeriod(idx, start, end, sec)
        }.sortedBy { it.index }
      }
    }.getOrDefault(emptyList())

  fun exportIcsFile(snapshot: ScheduleSnapshot): File {
    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
    val out = File(dir, "zjnu_schedule_${snapshot.xnm}_${snapshot.xqm}.ics")
    out.writeText(buildIcsContent(snapshot), Charsets.UTF_8)
    return out
  }

  companion object {
    private const val KEY_AUTO_SYNC = "auto_sync_enabled"
    private const val KEY_TERM_START = "term_start_date"
    private const val KEY_XNM = "preferred_xnm"
    private const val KEY_XQM = "preferred_xqm"

    // 实测从浙师大正方教务 kbcx/xskbcx_cxRjc.html 获取的官方 1-13 节作息表
    val DEFAULT_ZJNU_BELLS: List<BellPeriod> = listOf(
      BellPeriod(1, "08:00", "08:40", "上午"),
      BellPeriod(2, "08:45", "09:25", "上午"),
      BellPeriod(3, "09:40", "10:20", "上午"),
      BellPeriod(4, "10:35", "11:15", "上午"),
      BellPeriod(5, "11:20", "12:00", "上午"),
      BellPeriod(6, "14:00", "14:40", "下午"),
      BellPeriod(7, "14:45", "15:25", "下午"),
      BellPeriod(8, "15:40", "16:20", "下午"),
      BellPeriod(9, "16:30", "17:10", "下午"),
      BellPeriod(10, "18:00", "18:40", "晚上"),
      BellPeriod(11, "18:45", "19:25", "晚上"),
      BellPeriod(12, "19:40", "20:20", "晚上"),
      BellPeriod(13, "20:30", "21:10", "晚上"),
    )

    fun availableSemesters(): List<SemesterOption> {
      val nowYear = LocalDate.now().year
      val list = mutableListOf<SemesterOption>()
      for (y in nowYear downTo (nowYear - 2)) {
        list.add(SemesterOption(y.toString(), "12", "$y-${y + 1} 第2学期"))
        list.add(SemesterOption(y.toString(), "3", "$y-${y + 1} 第1学期"))
      }
      return list
    }

    fun formatSemesterLabel(xnm: String, xqm: String): String {
      val y = xnm.toIntOrNull()
      val yearPart = if (y != null) "$y-${y + 1}" else xnm
      val termPart = when (xqm) {
        "3" -> "第1学期"
        "12" -> "第2学期"
        "16" -> "第3学期"
        else -> "学期$xqm"
      }
      return "$yearPart $termPart"
    }

    fun defaultTermStartDate(today: LocalDate = LocalDate.now()): String {
      // 秋季学期默认9月第1个周一；春季学期默认2月末/3月初周一
      val approx = if (today.monthValue >= 8) {
        LocalDate.of(today.year, 9, 1)
      } else {
        LocalDate.of(today.year, 2, 24)
      }
      val monday = approx.with(DayOfWeek.MONDAY)
      return monday.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }

    fun currentWeekNumber(termStartDate: String, today: LocalDate = LocalDate.now()): Int {
      val start = runCatching { LocalDate.parse(termStartDate) }.getOrNull() ?: return 1
      val days = ChronoUnit.DAYS.between(start, today)
      return ((days / 7) + 1).toInt().coerceIn(1, 22)
    }

    /** 解析正方教务 `zcd` 字符串，如 "2-17周", "1-15周(单)", "2-16周(双)", "3周,5-9周"。 */
    fun parseWeeks(zcd: String): List<Int> {
      val result = sortedSetOf<Int>()
      for (part in zcd.split(",", "，")) {
        val p = part.trim()
        if (p.isEmpty()) continue
        val onlyOdd = "单" in p
        val onlyEven = "双" in p
        val rangeMatch = Regex("""(\d+)\s*-\s*(\d+)""").find(p)
        if (rangeMatch != null) {
          val a = rangeMatch.groupValues[1].toInt()
          val b = rangeMatch.groupValues[2].toInt()
          for (w in minOf(a, b)..maxOf(a, b)) {
            if (onlyOdd && w % 2 == 0) continue
            if (onlyEven && w % 2 != 0) continue
            result.add(w)
          }
        } else {
          Regex("""\d+""").find(p)?.value?.toIntOrNull()?.let { result.add(it) }
        }
      }
      return result.toList()
    }

    /** 解析 `jcs` 字符串，如 "10-11" 或 "11-11" 或 "3"。 */
    fun parsePeriods(jcs: String): Pair<Int, Int> {
      val nums = Regex("""\d+""").findAll(jcs).map { it.value.toInt() }.toList()
      return when {
        nums.size >= 2 -> minOf(nums[0], nums[1]) to maxOf(nums[0], nums[1])
        nums.size == 1 -> nums[0] to nums[0]
        else -> 1 to 1
      }
    }

    fun parseCourses(payload: JsonObject): List<CourseItem> {
      val kbList = payload["kbList"] as? JsonArray ?: return emptyList()
      return kbList.mapIndexedNotNull { idx, el ->
        val o = el.jsonObject
        val name = o["kcmc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (name.isEmpty()) return@mapIndexedNotNull null
        val xqj = o["xqj"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: return@mapIndexedNotNull null
        val jcs = o["jcs"]?.jsonPrimitive?.contentOrNull
          ?: o["jcor"]?.jsonPrimitive?.contentOrNull
          ?: "1-2"
        val (sp, ep) = parsePeriods(jcs)
        val zcd = o["zcd"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val weeks = parseWeeks(zcd)
        val id = "${idx}_${o["kch_id"]?.jsonPrimitive?.contentOrNull.orEmpty()}_${xqj}_${sp}_${ep}_${zcd}"
        CourseItem(
          id = id,
          name = name,
          location = o["cdmc"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
          teacher = o["xm"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
          dayOfWeek = xqj.coerceIn(1, 7),
          startPeriod = sp,
          endPeriod = ep,
          weeksText = zcd,
          weeks = weeks,
          campus = o["xqmc"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          credits = o["xf"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          category = o["kclb"]?.jsonPrimitive?.contentOrNull.orEmpty(),
          className = o["jxbmc"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        )
      }
    }

    fun buildIcsContent(snapshot: ScheduleSnapshot): String {
      val termStart = runCatching { LocalDate.parse(snapshot.termStartDate) }.getOrElse {
        LocalDate.parse(defaultTermStartDate())
      }
      val bellMap = snapshot.bellSchedule.associateBy { it.index }
      val sb = StringBuilder()
      sb.appendLine("BEGIN:VCALENDAR")
      sb.appendLine("VERSION:2.0")
      sb.appendLine("PRODID:-//ZJNU Campus//Schedule//ZH")
      sb.appendLine("CALSCALE:GREGORIAN")
      sb.appendLine("X-WR-CALNAME:浙师大课表 ${snapshot.semesterLabel}")
      sb.appendLine("X-WR-TIMEZONE:Asia/Shanghai")

      val dateFmt = DateTimeFormatter.ofPattern("yyyyMMdd")
      for (course in snapshot.courses) {
        val startClock = (bellMap[course.startPeriod]?.startTime ?: "08:00").replace(":", "") + "00"
        val endClock = (bellMap[course.endPeriod]?.endTime ?: "09:25").replace(":", "") + "00"
        for (week in course.weeks) {
          val date = termStart.plusDays(((week - 1) * 7L) + (course.dayOfWeek - 1L))
          val dayStr = date.format(dateFmt)
          val uid = "${course.id.hashCode()}_w${week}@zjnu.campus"
          sb.appendLine("BEGIN:VEVENT")
          sb.appendLine("UID:$uid")
          sb.appendLine("SUMMARY:${escapeIcs(course.name)}")
          if (course.location.isNotBlank()) {
            sb.appendLine("LOCATION:${escapeIcs(course.location)}")
          }
          val desc = buildString {
            if (course.teacher.isNotBlank()) append("教师: ${course.teacher}")
            if (course.weeksText.isNotBlank()) append(" | 周次: ${course.weeksText}")
            append(" | 第${course.startPeriod}-${course.endPeriod}节")
          }
          sb.appendLine("DESCRIPTION:${escapeIcs(desc)}")
          sb.appendLine("DTSTART;TZID=Asia/Shanghai:${dayStr}T$startClock")
          sb.appendLine("DTEND;TZID=Asia/Shanghai:${dayStr}T$endClock")
          sb.appendLine("BEGIN:VALARM")
          sb.appendLine("TRIGGER:-PT15M")
          sb.appendLine("ACTION:DISPLAY")
          sb.appendLine("DESCRIPTION:即将上课: ${escapeIcs(course.name)}")
          sb.appendLine("END:VALARM")
          sb.appendLine("END:VEVENT")
        }
      }
      sb.appendLine("END:VCALENDAR")
      return sb.toString()
    }

    private fun escapeIcs(s: String): String =
      s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n")
  }
}
