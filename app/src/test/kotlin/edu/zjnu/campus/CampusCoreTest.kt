package edu.zjnu.campus

import com.sun.net.httpserver.HttpServer
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.CasCrypto
import edu.zjnu.campus.core.Redactor
import edu.zjnu.campus.core.WrdVpn
import okhttp3.CookieJar
import java.net.InetSocketAddress
import edu.zjnu.campus.data.AuthRepository
import edu.zjnu.campus.data.ExamRepository
import edu.zjnu.campus.data.GradeRepository
import edu.zjnu.campus.data.LibraryRepository
import edu.zjnu.campus.data.ScheduleRepository
import edu.zjnu.campus.data.TycgRepository
import edu.zjnu.campus.data.UpdateRepository
import edu.zjnu.campus.data.model.CloudReleaseInfo
import edu.zjnu.campus.data.model.ExamItem
import edu.zjnu.campus.data.model.FreeCourtCell
import edu.zjnu.campus.data.model.GradeCourseFilter
import edu.zjnu.campus.data.model.GradeItem
import edu.zjnu.campus.data.model.LibraryAreaNode
import edu.zjnu.campus.data.model.LibraryDateOption
import edu.zjnu.campus.data.model.LibraryDateSegment
import edu.zjnu.campus.data.model.LibrarySeatItem
import edu.zjnu.campus.data.model.MyBookingRecord
import java.time.LocalDate
import java.io.File
import edu.zjnu.campus.data.model.ScheduleSnapshot
import edu.zjnu.campus.data.model.SelectedBookingCell
import edu.zjnu.campus.data.model.VenueInfo
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

class CampusCoreTest {

  @Test
  fun testWrdVpnEncodingMatchesRealZjnuHosts() {
    val key = "wrdvpnisthebest!".toByteArray(Charsets.UTF_8)
    val iv = "wrdvpnisthebest!".toByteArray(Charsets.UTF_8)
    val ivHex = iv.joinToString("") { "%02x".format(it) }

    for ((host, expected) in WrdVpn.knownEncodedHosts) {
      val cipher = Cipher.getInstance("AES/CFB128/NoPadding")
      cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
      val computed = ivHex + cipher.doFinal(host.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
      assertEquals("WRDVPN mismatch for $host", expected, computed)
    }

    assertEquals(
      "https://webvpn.zjnu.edu.cn/https/${WrdVpn.knownEncodedHosts["tycg.zjnu.edu.cn"]}/",
      WrdVpn.toWebVpnUrl("https://tycg.zjnu.edu.cn/"),
    )
    assertEquals(
      "https://webvpn.zjnu.edu.cn/https/${WrdVpn.knownEncodedHosts["jwdd.zjnu.edu.cn"]}/sso/jziotlogin",
      WrdVpn.toWebVpnUrl("https://jwdd.zjnu.edu.cn/sso/jziotlogin"),
    )
  }

  @Test
  fun testCasPasswordEncryptionRoundTrip() {
    val salt = "AbCdEfGh12345678"
    val rawPw = "ZjnuP@ssw0rd!中文"
    val encrypted = CasCrypto.encryptPassword(rawPw, salt)
    val rawBytes = Base64.getDecoder().decode(encrypted)

    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(salt.toByteArray(Charsets.UTF_8), "AES"), IvParameterSpec("0000000000000000".toByteArray()))
    val decrypted = cipher.doFinal(rawBytes)
    val recovered = String(decrypted, 64, decrypted.size - 64, Charsets.UTF_8)
    assertEquals(rawPw, recovered)
    val prefixTail = String(decrypted, 16, 48, Charsets.US_ASCII)
    assertTrue(prefixTail.all { it in CasCrypto.AES_CHARS })
  }

  @Test
  fun testParseLoginFormAndMfaChallenge() {
    val loginHtml = """
      <form id="pwdFromId" method="post" action="/http/abc/authserver/login">
        <input id="username" name="username" type="text" value="" />
        <input id="password" name="passwordText" type="password" value="" />
        <input id="saltPassword" name="password" type="hidden" value="" />
        <input id="rememberMe" name="rememberMe" type="checkbox" value="true" />
        <input id="execution" name="execution" type="hidden" value="e1s1" />
        <input id="pwdEncryptSalt" type="hidden" value="Mcjrlj7aG6O1gZmb" />
      </form>
    """.trimIndent()
    val pageUrl = "https://webvpn.zjnu.edu.cn/http/abc/authserver/login?service=https%3A%2F%2Fwebvpn.zjnu.edu.cn%2Flogin"
    val form = AuthRepository.parseLoginForm(loginHtml, pageUrl)
    assertNotNull(form)
    assertEquals(pageUrl, form!!.submitUrl)
    assertEquals("Mcjrlj7aG6O1gZmb", form.salt)
    assertFalse(form.fields.containsKey("passwordText"))
    assertEquals("e1s1", form.fields["execution"])

    val mfaHtml = """
      <div class="reauth-tab-item" data-type="4">企业微信验证码</div>
      <div class="reauth-tab-item" data-type="3">短信验证码</div>
      <a class="reauth-tab-more-item" id="11">邮箱验证码</a>
      <script>
      var reAuthParams = {
        "isSleepAccount": "0",
        "reAuthType": "4",
        "isMultifactor": "true",
        "service": "https:\/\/webvpn.zjnu.edu.cn\/login?cas_login=true",
        "reAuthUserId": "202400000001"
      };
      </script>
    """.trimIndent()
    val ch = AuthRepository.parseMfaChallenge(
      "https://webvpn.zjnu.edu.cn/http/abc/authserver/reAuthCheck/reAuthLoginView.do",
      mfaHtml,
      "202400000001",
    )
    assertNotNull(ch)
    assertEquals("4", ch!!.currentType)
    assertEquals("https://webvpn.zjnu.edu.cn/login?cas_login=true", ch.service)
    assertEquals(listOf("4", "3", "11"), ch.methods.map { it.type })
  }

  @Test
  fun testScheduleParsingAndIcsExport() {
    assertEquals(listOf(2, 3, 4), ScheduleRepository.parseWeeks("2-4周"))
    assertEquals(listOf(1, 3, 5), ScheduleRepository.parseWeeks("1-6周(单)"))
    assertEquals(listOf(2, 4, 6), ScheduleRepository.parseWeeks("1-6周(双)"))
    assertEquals(listOf(1, 5, 6, 7), ScheduleRepository.parseWeeks("1周,5-7周"))
    assertEquals(10 to 11, ScheduleRepository.parsePeriods("10-11"))
    assertEquals(11 to 11, ScheduleRepository.parsePeriods("11-11"))

    val payload = Json.parseToJsonElement(
      """
      {
        "kbList": [
          {
            "kcmc": "高等分析化学",
            "cdmc": "17-131",
            "xm": "测试教师",
            "xqj": "1",
            "jcs": "10-11",
            "zcd": "2-3周",
            "xqmc": "主校区（金华）",
            "xf": "2.0",
            "kch_id": "C001"
          }
        ]
      }
      """.trimIndent()
    ).jsonObject
    val courses = ScheduleRepository.parseCourses(payload)
    assertEquals(1, courses.size)
    assertEquals("高等分析化学", courses[0].name)
    assertEquals(10, courses[0].startPeriod)
    assertEquals(11, courses[0].endPeriod)
    assertEquals(listOf(2, 3), courses[0].weeks)

    val snapshot = ScheduleSnapshot(
      xnm = "2026",
      xqm = "3",
      semesterLabel = "2026-2027 第1学期",
      termStartDate = "2026-09-07",
      lastSyncedEpochMs = 0L,
      bellSchedule = ScheduleRepository.DEFAULT_ZJNU_BELLS,
      courses = courses,
    )
    val ics = ScheduleRepository.buildIcsContent(snapshot)
    assertTrue("BEGIN:VCALENDAR" in ics)
    assertTrue("SUMMARY:高等分析化学" in ics)
    assertTrue("LOCATION:17-131" in ics)
    assertTrue("DTSTART;TZID=Asia/Shanghai:20260914T180000" in ics)
    assertTrue("DTEND;TZID=Asia/Shanghai:20260914T192500" in ics)
  }

  @Test
  fun testTycgOrderPreviewAndLimits() {
    assertEquals("abc123", TycgRepository.extractTokenFromFragment("/?token=abc123"))
    val venue = VenueInfo(id = 84, name = "综合馆羽毛球馆")
    val s1 = SelectedBookingCell(venue, "2026-12-20", "08:00-09:00", FreeCourtCell("1", "416", 10098, 1077, 152, "0.00", "1", 1))
    val s2 = SelectedBookingCell(venue, "2026-12-20", "09:00-10:00", FreeCourtCell("1", "416", 10099, 1078, 152, "0.00", "1", 1))
    val preview = TycgRepository.buildCreateOrderPreview(
      tycgBaseUrl = "https://webvpn.zjnu.edu.cn/https/abc/",
      selected = listOf(s1, s2),
      maxCourts = 1,
      maxSlotsPerCourt = 1,
    )
    assertEquals(1, preview.warnings.size)
    val outer = Json.parseToJsonElement(preview.jsonBody).jsonObject
    assertEquals("84", outer["goods_id"]!!.jsonPrimitive.content)
    assertEquals("3", outer["order_type"]!!.jsonPrimitive.content)
    val inner = Json.parseToJsonElement(outer["other_param"]!!.jsonPrimitive.content).jsonObject
    assertEquals("10098,10099", inner["price_ids"]!!.jsonPrimitive.content)
    assertEquals("1077,1078", inner["time_ids"]!!.jsonPrimitive.content)
    assertEquals("416,416", inner["field_ids"]!!.jsonPrimitive.content)
  }

  @Test
  fun testRedaction() {
    assertEquals(
      "https://webvpn.zjnu.edu.cn/h5/index.html?v=1#/?token=<value>",
      Redactor.redactUrl("https://webvpn.zjnu.edu.cn/h5/index.html?v=1#/?token=secret_jwt"),
    )
    val txt = Redactor.redactText("你好，张三 | 13812345678 | a@b.edu.cn | 202400001234")
    assertFalse("张三" in txt)
    assertFalse("13812345678" in txt)
    assertFalse("a@b.edu.cn" in txt)
    assertFalse("202400001234" in txt)
  }

  @Test
  fun testFollowGetRedirectsThroughCasSilentSso() {
    var casHasSession = true
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    try {
      server.createContext("/tycg/") { ex ->
        ex.responseHeaders.add("Location", "/tycg/api/cas_auth/auth")
        ex.sendResponseHeaders(301, -1)
        ex.close()
      }
      server.createContext("/tycg/api/cas_auth/auth") { ex ->
        val q = ex.requestURI.rawQuery.orEmpty()
        if ("ticket=ST-OK" in q) {
          ex.responseHeaders.add("Location", "/tycg/h5/index.html?v=1#/?token=FAKE_SPA_TOKEN_99")
          ex.sendResponseHeaders(302, -1)
        } else {
          ex.responseHeaders.add("Location", "/authserver/login?service=tycg")
          ex.sendResponseHeaders(302, -1)
        }
        ex.close()
      }
      server.createContext("/authserver/login") { ex ->
        if (casHasSession) {
          ex.responseHeaders.add("Location", "/tycg/api/cas_auth/auth?ticket=ST-OK")
          ex.sendResponseHeaders(302, -1)
        } else {
          val bytes = "<html><title>统一身份认证平台</title></html>".toByteArray()
          ex.sendResponseHeaders(200, bytes.size.toLong())
          ex.responseBody.write(bytes)
        }
        ex.close()
      }
      server.createContext("/tycg/h5/index.html") { ex ->
        val bytes = "<html><title>uview-cli</title></html>".toByteArray()
        ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.write(bytes)
        ex.close()
      }
      server.start()
      val base = "http://127.0.0.1:${server.address.port}"
      val client = CampusHttp.buildClient(CookieJar.NO_COOKIES)

      // 1) 有效会话：必须穿透 /authserver/login 的 302 静默签发 ticket，并拿到 Fragment Token
      val okRes = CampusHttp.followGetRedirects(client, "$base/tycg/")
      assertEquals(200, okRes.statusCode)
      assertTrue("/h5/index.html" in okRes.finalUrl)
      assertEquals("FAKE_SPA_TOKEN_99", TycgRepository.extractTokenFromFragment(okRes.lastFragment.orEmpty()))

      // 2) 会话真正失效：/authserver/login 返回 200 登录页时，才判定为过期
      casHasSession = false
      val expiredRes = CampusHttp.followGetRedirects(client, "$base/tycg/")
      assertEquals(200, expiredRes.statusCode)
      assertTrue("/authserver/login" in expiredRes.finalUrl)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun testCloudUpdateManifestMirrorAndSha256() {
    assertEquals(
      "https://github.com/alice/zjnu-campus-app/releases/latest/download/version.json",
      UpdateRepository.resolveManifestUrl("alice/zjnu-campus-app"),
    )
    assertEquals(
      "https://github.com/alice/zjnu-campus-app/releases/latest/download/version.json",
      UpdateRepository.resolveManifestUrl("https://github.com/alice/zjnu-campus-app/"),
    )
    assertEquals(
      "https://cdn.example.com/app/version.json",
      UpdateRepository.resolveManifestUrl("https://cdn.example.com/app/version.json"),
    )

    val relApk = UpdateRepository.resolveApkUrl(
      "https://github.com/alice/zjnu-campus-app/releases/latest/download/version.json",
      "zjnu-campus-v1.1.0.apk",
    )
    assertEquals(
      "https://github.com/alice/zjnu-campus-app/releases/latest/download/zjnu-campus-v1.1.0.apk",
      relApk,
    )

    val candidates = UpdateRepository.buildCandidateUrls(relApk, "ghfast.top")
    assertEquals(2, candidates.size)
    assertEquals("https://ghfast.top/$relApk" to true, candidates[0])
    assertEquals(relApk to false, candidates[1])

    val directOnly = UpdateRepository.buildCandidateUrls(relApk, "")
    assertEquals(listOf(relApk to false), directOnly)

    val parsed = Json { ignoreUnknownKeys = true }.decodeFromString<CloudReleaseInfo>(
      """
      {
        "versionCode": 4,
        "versionName": "1.2.0",
        "apkUrl": "https://github.com/alice/zjnu-campus-app/releases/download/v1.2.0/zjnu-campus-v1.2.0.apk",
        "sha256": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "sizeBytes": 18000000,
        "releaseNotes": "测试更新"
      }
      """.trimIndent(),
    )
    assertEquals(4, parsed.versionCode)
    assertEquals("1.2.0", parsed.versionName)

    val tmp = File.createTempFile("zjnu_sha_test_", ".bin")
    try {
      tmp.writeText("zjnu-update-test", Charsets.UTF_8)
      val digest = UpdateRepository.computeSha256(tmp)
      assertEquals(64, digest.length)
      assertTrue(digest.all { it in '0'..'9' || it in 'a'..'f' })
    } finally {
      tmp.delete()
    }
  }

  @Test
  fun testGradeParsingSummaryAndDetailBreakdown() {
    assertEquals(
      "N305005",
      GradeRepository.discoverGradeGnmkdm("""<a onclick="clickMenu('N305005','/cjcx/cjcx_cxDgXscj.html?gnmkdm=N305005')">成绩查询</a>"""),
    )

    val payload = Json.parseToJsonElement(
      """
      {
        "items": [
          {
            "kcmc": "物理化学",
            "kch": "CHEM201",
            "xnm": "2025",
            "xqm": "3",
            "xnmmc": "2025-2026",
            "xqmmc": "1",
            "cj": "92",
            "bfzcj": "92",
            "jd": "4.2",
            "xf": "4.0",
            "kcxzmc": "专业必修课",
            "ksxz": "正常考试",
            "jsxm": "测试老师A",
            "jxb_id": "JXB001",
            "sfxwkc": "是"
          },
          {
            "kcmc": "音乐鉴赏",
            "kch": "ART102",
            "xnm": "2025",
            "xqm": "12",
            "xnmmc": "2025-2026",
            "xqmmc": "2",
            "cj": "优秀",
            "bfzcj": "95",
            "jd": "4.5",
            "xf": "2.0",
            "kcxzmc": "通识选修课",
            "ksxz": "正常考试",
            "jxb_id": "JXB002"
          },
          {
            "kcmc": "创新创业实践",
            "kch": "PRAC01",
            "xnm": "2025",
            "xqm": "12",
            "cj": "合格",
            "xf": "1.0",
            "kcxzmc": "专业必修课",
            "ksxz": "正常考试"
          },
          {
            "kcmc": "高等数学B",
            "kch": "MATH101",
            "xnm": "2024",
            "xqm": "12",
            "cj": "55",
            "bfzcj": "55",
            "jd": "0",
            "xf": "3.0",
            "kcxzmc": "学科基础必修",
            "ksxz": "正常考试"
          },
          {
            "kcmc": "作废测试课",
            "kch": "VOID01",
            "xnm": "2024",
            "xqm": "12",
            "cj": "100",
            "bfzcj": "100",
            "jd": "5.0",
            "xf": "5.0",
            "kcxzmc": "专业必修课",
            "sfzf": "是"
          }
        ]
      }
      """.trimIndent(),
    ).jsonObject

    val grades = GradeRepository.parseGradesPayload(payload)
    assertEquals(5, grades.size)
    // 排序：2025 第2学期优先于 2025 第1学期优先于 2024 第2学期
    assertEquals("2025", grades[0].xnm)
    assertEquals("12", grades[0].xqm)
    assertEquals("2025-2026 第2学期", grades[0].semesterLabel)

    // 全量统计（不含作废，合格计学分不计绩点分母，不及格计入绩点分母不计已修学分）
    val allSummary = GradeRepository.computeSummary(grades)
    assertEquals(4, allSummary.courseCount)
    assertEquals(3, allSummary.passedCount)
    assertEquals(1, allSummary.failedCount)
    assertEquals(2, allSummary.excellentCount)
    assertEquals(7.0, allSummary.earnedCredits, 1e-6) // 4.0 + 2.0 + 1.0
    assertEquals(9.0, allSummary.gpaCredits, 1e-6)    // 4.0 + 2.0 + 3.0
    val expectedGpa = (4.0 * 4.2 + 2.0 * 4.5 + 3.0 * 0.0) / 9.0
    assertEquals(expectedGpa, allSummary.weightedGpa!!, 1e-6)

    // 必修筛选（排除通识选修课）
    val reqOnly = GradeRepository.filterGrades(grades, null, GradeCourseFilter.REQUIRED)
    assertTrue(reqOnly.none { it.courseName == "音乐鉴赏" })
    val elecOnly = GradeRepository.filterGrades(grades, null, GradeCourseFilter.ELECTIVE)
    assertEquals(listOf("音乐鉴赏"), elecOnly.map { it.courseName })

    // 平时分 / 期末分 HTML 表格解析
    val htmlDetail = """
      <table id="subtab">
        <tbody>
          <tr><td>成绩分项</td><td>成绩分项比例</td><td>成绩</td></tr>
          <tr><td>平时成绩</td><td>40%</td><td>96</td></tr>
          <tr><td>期末成绩</td><td>60%</td><td>89</td></tr>
        </tbody>
      </table>
    """.trimIndent()
    val parsedHtml = GradeRepository.parseGradeDetailResponse(htmlDetail)
    assertEquals(2, parsedHtml.size)
    assertEquals("平时成绩", parsedHtml[0].name)
    assertEquals("40%", parsedHtml[0].ratio)
    assertEquals("96", parsedHtml[0].score)

    // JSON 分项解析（带括号比例拆分）
    val jsonDetail = """{"items":[{"xmblmc":"平时(30%)","xmcj":"95"},{"xmblmc":"期末(70%)","xmcj":"90"}]}"""
    val parsedJson = GradeRepository.parseGradeDetailResponse(jsonDetail)
    assertEquals(2, parsedJson.size)
    assertEquals("平时", parsedJson[0].name)
    assertEquals("30%", parsedJson[0].ratio)
    assertEquals("95", parsedJson[0].score)
  }

  private fun grade(
    name: String,
    code: String,
    xnm: String,
    xqm: String,
    score: String,
    gpa: Double?,
    credits: Double = 3.0,
    exam: String = "正常考试",
  ) = GradeItem(
    id = "${code}_${xnm}_${xqm}_$exam",
    courseCode = code,
    courseName = name,
    xnm = xnm,
    xqm = xqm,
    semesterLabel = ScheduleRepository.formatSemesterLabel(xnm, xqm),
    scoreText = score,
    numericScore = score.toDoubleOrNull(),
    gpa = gpa,
    credits = credits,
    courseNature = "专业必修课",
    examNature = exam,
  )

  @Test
  fun testRetakeAndMakeupOverrideFailedGrade() {
    val failed = grade("高等数学A", "MATH101", "2024", "3", "52", 0.0, credits = 4.0)
    val makeup = grade("高等数学A", "MATH101", "2024", "3", "65", 1.5, credits = 4.0, exam = "补考")
    // 多学期正常修读的同名课程不应被合并
    val policy1 = grade("形势与政策", "POL001", "2024", "3", "90", 4.0, credits = 0.5)
    val policy2 = grade("形势与政策", "POL001", "2024", "12", "88", 3.5, credits = 0.5)
    val other = grade("大学英语", "ENG101", "2024", "3", "85", 3.5, credits = 2.0)

    val resolved = GradeRepository.applyRetakeOverrides(listOf(failed, makeup, policy1, policy2, other))
    val failedResolved = resolved.first { it.examNature == "正常考试" && it.courseCode == "MATH101" }
    val makeupResolved = resolved.first { it.examNature == "补考" }
    assertTrue(failedResolved.isOverridden)
    assertFalse(makeupResolved.isOverridden)
    assertEquals("52", makeupResolved.coveredOriginalScore)
    assertTrue(resolved.filter { it.courseCode == "POL001" }.none { it.isOverridden })

    val visible = GradeRepository.filterGrades(resolved, null, GradeCourseFilter.ALL)
    assertEquals(4, visible.size)
    assertTrue(visible.none { it.scoreText == "52" })

    val summary = GradeRepository.computeSummary(resolved)
    assertEquals(0, summary.failedCount)
    assertEquals(4, summary.courseCount)
    assertEquals(7.0, summary.earnedCredits, 1e-6) // 4 + 0.5 + 0.5 + 2
    val expected = (4.0 * 1.5 + 0.5 * 4.0 + 0.5 * 3.5 + 2.0 * 3.5) / 7.0
    assertEquals(expected, summary.weightedGpa!!, 1e-6)

    // 重修仍未通过：只计一次挂科
    val fail1 = grade("线性代数", "MATH201", "2024", "3", "40", 0.0)
    val fail2 = grade("线性代数", "MATH201", "2025", "3", "55", 0.0, exam = "重修")
    val s2 = GradeRepository.computeSummary(GradeRepository.applyRetakeOverrides(listOf(fail1, fail2)))
    assertEquals(1, s2.failedCount)
    assertEquals(1, s2.courseCount)
  }

  @Test
  fun testCourtNumberAndCancelBookingRequest() {
    assertEquals("3号场", TycgRepository.formatCourtNumber("3"))
    assertEquals("11号场", TycgRepository.formatCourtNumber("11号场地"))
    assertEquals("5号场", TycgRepository.formatCourtNumber("羽毛球5"))

    val pending = MyBookingRecord(id = "88", orderItemId = "ORD123", title = "综合馆羽毛球馆", orderStatus = 2, canCancel = true)
    val (ep1, body1) = TycgRepository.buildCancelBookingRequest(pending)
    assertEquals("api/court/cancelOrder", ep1)
    assertEquals("ORD123", Json.parseToJsonElement(body1).jsonObject["order_id"]!!.jsonPrimitive.content)

    val paid = MyBookingRecord(id = "99", orderItemId = "ORD456", title = "北田羽毛球馆", orderStatus = 1, canCancel = true)
    val (ep2, body2) = TycgRepository.buildCancelBookingRequest(paid)
    assertEquals("api/pay/moniRefund", ep2)
    assertEquals("99", Json.parseToJsonElement(body2).jsonObject["order_item_id"]!!.jsonPrimitive.content)

    assertFalse(TycgRepository.isStatusCancelable("已取消", 1, "1", "A"))
    assertFalse(TycgRepository.isStatusCancelable("已退款", 1, "1", "A"))
    assertTrue(TycgRepository.isStatusCancelable("已完成", 1, "1", "A"))
    assertTrue(TycgRepository.isStatusCancelable("已预约", 1, "1", "A"))

    val payload = Json.parseToJsonElement(
      """{"code":1,"data":{"data":[
        {"id":7,"order_item_id":"X1","order_type":3,"goods_name":"北田羽毛球馆","court_field":"2026-12-20 08:00-09:00 3号场","status_text":"已预约","order_status":1},
        {"id":8,"order_item_id":"X2","order_type":2,"goods_name":"次卡"}
      ]}}""",
    ).jsonObject
    val parsed = TycgRepository.parseMyOrdersPayload(payload)
    assertEquals(1, parsed.size)
    assertTrue(parsed[0].canCancel)
    assertEquals("7", parsed[0].id)

    // 真实 tycg api/Pay/getMyOrder 3 层嵌套分页结构（uni.$u.http 拦截器解包一层后页面仍取 t.data.data）
    val nested3 = Json.parseToJsonElement(
      """{"code":1,"data":{"data":{"current_page":1,"data":[
        {"id":42,"order_item_id":"XCX0001","order_type":3,"goods_name":"浙师大萧山校区热身馆（羽毛球）","venue_name":"浙江师范大学萧山校区体育馆","court_field":"羽毛球5","pay_complete":"2026-12-19 21:52:36","status_text":"已支付","order_status":1},
        {"id":43,"order_item_id":"XCX0002","order_type":3,"goods_name":"北田羽毛球馆","court_field":"5","status_text":"已支付","order_status":1}
      ]}}}""",
    ).jsonObject
    val parsedNested = TycgRepository.parseMyOrdersPayload(nested3)
    assertEquals(2, parsedNested.size)
    assertEquals("5号场", parsedNested[0].courtField)
    assertEquals("5号场", parsedNested[1].courtField)
    assertTrue(parsedNested[0].canCancel)
    assertEquals("42", parsedNested[0].id)

    // 仅保留当前有效预约（过滤数月前的历史已支付记录）并挂接最新同场馆同场地号的退款 ID
    val ordersWithHistory = listOf(
      MyBookingRecord(id = "101", orderItemId = "O101", title = "综合馆羽毛球馆", venueName = "体育馆", courtField = "5号场", date = "2026-06-16 16:35:28", statusText = "已支付", orderStatus = 1, canCancel = true),
      MyBookingRecord(id = "102", orderItemId = "O102", title = "综合馆羽毛球馆", venueName = "体育馆", courtField = "5号场", date = "2026-12-19 21:52:36", statusText = "已支付", orderStatus = 1, canCancel = true),
      MyBookingRecord(id = "103", orderItemId = "O103", title = "北田羽毛球馆", venueName = "体育馆", courtField = "3号场", date = "2026-07-02 13:09:00", statusText = "已支付", orderStatus = 1, canCancel = true),
      MyBookingRecord(id = "104", orderItemId = "O104", title = "综合馆羽毛球馆", venueName = "体育馆", courtField = "2号场", date = "2026-12-19 21:58:00", statusText = "待确认", orderStatus = 2, canCancel = true),
    )
    val activeCourts = listOf(
      MyBookingRecord(id = "C1", title = "综合馆羽毛球馆", venueName = "体育馆", courtField = "5号场", timeText = "2026-12-20 20:00 ~ 21:00", statusText = "已预约", courtNo = "MOCK_CODE_1", canCancel = false),
    )
    val filtered = TycgRepository.filterActiveBookings(ordersWithHistory, activeCourts, courtQuerySucceeded = true, today = LocalDate.of(2026, 12, 19))
    assertEquals(2, filtered.size)
    assertEquals("102", filtered[0].id)
    assertEquals("MOCK_CODE_1", filtered[0].courtNo)
    assertEquals("2026-12-20 20:00 ~ 21:00", filtered[0].timeText)
    assertTrue(filtered[0].canCancel)
    assertEquals("104", filtered[1].id)

    val fallbackFiltered = TycgRepository.filterActiveBookings(ordersWithHistory, emptyList(), courtQuerySucceeded = false, today = LocalDate.of(2026, 12, 19))
    assertEquals(listOf("104", "102"), fallbackFiltered.map { it.id })
  }

  @Test
  fun testLibraryCryptoParsingAndDryRunPreview() {
    val fixedDate = LocalDate.of(2026, 12, 19)
    assertEquals("2026121991216202", LibraryRepository.dailyAesKey(fixedDate))

    val plain = """{"seat_id":"101","segment":"202"}"""
    val cipher = LibraryRepository.encryptPayload(plain, fixedDate)
    assertEquals(plain, LibraryRepository.decryptPayload(cipher, fixedDate))

    assertEquals(
      "TICKET_XYZ",
      LibraryRepository.extractCasParam("https://webvpn.zjnu.edu.cn/http/abc/h5/", "/CAS?cas=TICKET_XYZ"),
    )
    assertEquals(
      "TICKET_Q",
      LibraryRepository.extractCasParam("https://webvpn.zjnu.edu.cn/http/abc/h5/?cas=TICKET_Q", null),
    )

    val cfg = LibraryRepository.parseConfigJson(
      """{"web":{"title":"浙江师范图书馆座位预约系统","seatcancel":"-60"},"config":{"start":"07:00","end":"23:59","new":"07:00","cas_url":"http:\/\/zwgl.zjnu.edu.cn\/api\/cas\/cas"}}""",
    )
    assertEquals("http://zwgl.zjnu.edu.cn/api/cas/cas", cfg.casUrl)
    assertEquals(-60, cfg.cancelLimitMin)

    val treeJson = Json.parseToJsonElement(
      """{"code":1,"data":[{"id":"1","name":"图文信息中心","children":[{"id":"10","name":"四楼","children":[{"id":"100","name":"407自习室","free_num":12,"total_num":80,"isValid":1}]}]}]}""",
    ).jsonObject
    val tree = LibraryRepository.parseAreaTree(treeJson)
    assertEquals(1, tree.size)
    val area = tree[0].children[0].children[0]
    assertEquals("407自习室", area.name)
    assertEquals(12, area.freeCount)

    val seatsJson = Json.parseToJsonElement(
      """{"code":1,"data":[{"id":"501","name":"A01","status":1,"in_label":1},{"id":"502","name":"A02","status":6,"in_label":1}]}""",
    ).jsonObject
    val seats = LibraryRepository.parseSeatList(seatsJson)
    assertEquals(2, seats.size)
    assertTrue(seats[0].isFree)
    assertFalse(seats[1].isFree)
    assertEquals("使用中", seats[1].statusLabel)

    val preview = LibraryRepository.buildSeatBookingDryRunPreview(
      zwglBaseUrl = "https://webvpn.zjnu.edu.cn/http/abc/",
      buildingName = "图文信息中心",
      floorName = "四楼",
      area = area,
      date = LibraryDateOption("2026-12-20", "12/20", "明天"),
      segment = LibraryDateSegment("202", "08:00", "22:00"),
      seat = seats[0],
      encryptDate = fixedDate,
    )
    assertTrue(preview.endpointUrl.endsWith("/api/Seat/confirm"))
    assertNotNull(preview.encryptedJsonBody)
    val env = Json.parseToJsonElement(preview.encryptedJsonBody!!).jsonObject
    assertEquals("bearer<token>", env["authorization"]!!.jsonPrimitive.content)
    val decrypted = LibraryRepository.decryptPayload(env["aesjson"]!!.jsonPrimitive.content, fixedDate)
    assertTrue(""""seat_id":"501"""" in decrypted)
    assertTrue(""""segment":"202"""" in decrypted)

    // quickSelect 扁平响应解析（code=0 为成功，混合 Int/String total_num）
    val qsJson = Json.parseToJsonElement(
      """{
        "code": 0,
        "msg": "",
        "data": {
          "date": ["2026-12-19", "2026-12-20"],
          "premises": [
            {"id":"1","name":"图文信息中心","parentId":0,"topId":"1","total_num":2839,"free_num":2440,"sort":"0"},
            {"id":"48","name":"杭州校区","parentId":0,"topId":"48","total_num":"276","free_num":267,"sort":"1"}
          ],
          "storey": [
            {"id":"2","name":"一楼","parentId":"1","topId":"1","total_num":324,"free_num":236,"sort":"1"},
            {"id":"49","name":"杭州校区-三楼","parentId":"48","topId":"48","total_num":"276","free_num":267,"sort":"1"}
          ],
          "area": [
            {"id":"10","name":"新书畅阅空间","parentId":"2","topId":"1","total_num":"218","free_num":180,"nameMerge":"图文信息中心-一楼-新书畅阅空间"},
            {"id":"47","name":"杭州校区三楼阅览区","parentId":"49","topId":"48","total_num":"276","free_num":267}
          ]
        }
      }""".trimIndent(),
    ).jsonObject
    assertTrue(LibraryRepository.isApiSuccess(qsJson, expectedCode = 0))
    assertFalse(LibraryRepository.isApiSuccess(qsJson, expectedCode = 1))
    val qs = LibraryRepository.parseQuickSelect(qsJson)
    assertEquals(2, qs.dates.size)
    assertEquals(2, qs.tree.size)
    assertEquals("新书畅阅空间", qs.tree[0].children[0].children[0].name)
    assertEquals(180, qs.tree[0].children[0].children[0].freeCount)
    assertEquals(276, qs.tree[1].totalCount)

    // 鉴权失败时 server 返回 message 字段而非 msg
    val unauthJson = Json.parseToJsonElement("""{"code":10001,"message":"您尚未登录"}""").jsonObject
    assertEquals("您尚未登录", LibraryRepository.apiMessage(unauthJson))
    assertEquals("您尚未登录 (code=10001)", LibraryRepository.apiErrorDetail(unauthJson, "获取开放日期失败"))

    val blankErrJson = Json.parseToJsonElement("""{"code":0,"msg":""}""").jsonObject
    assertEquals("获取开放日期失败 (code=0, keys=code,msg)", LibraryRepository.apiErrorDetail(blankErrJson, "获取开放日期失败"))

    assertEquals("501", preview.seatId)
    assertEquals("202", preview.segmentId)
    val cancelEnv = LibraryRepository.buildSeatCancelEnvelope("7788", "bearerTOK")
    assertEquals("7788", cancelEnv["id"]!!.jsonPrimitive.content)
    assertEquals("bearerTOK", cancelEnv["authorization"]!!.jsonPrimitive.content)
    assertFalse(cancelEnv.containsKey("aesjson"))
  }

  @Test
  fun testLibrarySubmitAndCancelWireProtocolNoAutoRetry() {
    val fixedDate = LocalDate.of(2026, 12, 19)
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    val confirmBodies = mutableListOf<String>()
    val confirmAuthHeaders = mutableListOf<String?>()
    val cancelBodies = mutableListOf<String>()
    var confirmMode = "ok"

    try {
      server.createContext("/api/index/config") { ex ->
        val raw = """{"code":1,"msg":"ok","data":""}""".toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(200, raw.size.toLong())
        ex.responseBody.write(raw)
        ex.close()
      }
      server.createContext("/api/cas/cas") { ex ->
        ex.responseHeaders.add("Location", "http://127.0.0.1:${server.address.port}/h5/#/CAS?cas=MOCK_CAS_1")
        ex.sendResponseHeaders(302, -1)
        ex.close()
      }
      server.createContext("/h5/") { ex ->
        val raw = "<html></html>".toByteArray(Charsets.UTF_8)
        ex.sendResponseHeaders(200, raw.size.toLong())
        ex.responseBody.write(raw)
        ex.close()
      }
      server.createContext("/api/cas/user") { ex ->
        val raw = """{"code":1,"msg":"ok","member":{"token":"TOK_LIB_9"}}""".toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(200, raw.size.toLong())
        ex.responseBody.write(raw)
        ex.close()
      }
      server.createContext("/api/Seat/confirm") { ex ->
        confirmAuthHeaders.add(ex.requestHeaders.getFirst("authorization"))
        confirmBodies.add(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
        val resp = when (confirmMode) {
          "unauth" -> """{"code":10001,"message":"您尚未登录"}"""
          else -> """{"code":1,"msg":"预约成功"}"""
        }.toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(200, resp.size.toLong())
        ex.responseBody.write(resp)
        ex.close()
      }
      server.createContext("/api/Space/cancel") { ex ->
        cancelBodies.add(ex.requestBody.bufferedReader(Charsets.UTF_8).readText())
        val resp = """{"code":1,"msg":"取消成功"}""".toByteArray(Charsets.UTF_8)
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(200, resp.size.toLong())
        ex.responseBody.write(resp)
        ex.close()
      }
      server.start()

      val mockPort = server.address.port
      val client = CampusHttp.buildClient(CookieJar.NO_COOKIES).newBuilder()
        .addInterceptor { chain ->
          val orig = chain.request()
          val path = orig.url.encodedPath
          val mappedPath = when {
            path.endsWith("/api/index/config") -> "/api/index/config"
            path.endsWith("/api/cas/cas") -> "/api/cas/cas"
            path.endsWith("/api/cas/user") -> "/api/cas/user"
            path.endsWith("/api/Seat/confirm") -> "/api/Seat/confirm"
            path.endsWith("/api/Space/cancel") -> "/api/Space/cancel"
            path.endsWith("/h5/") -> "/h5/"
            else -> path
          }
          val rewritten = orig.url.newBuilder()
            .scheme("http")
            .host("127.0.0.1")
            .port(mockPort)
            .encodedPath(mappedPath)
            .build()
          chain.proceed(orig.newBuilder().url(rewritten).build())
        }
        .build()

      val repo = LibraryRepository(client)
      val bookRes = kotlinx.coroutines.runBlocking { repo.submitSeatBooking("501", "202", fixedDate) }
      assertTrue(bookRes.isSuccess)
      assertEquals("预约成功", bookRes.getOrNull())
      assertEquals(1, confirmBodies.size)
      assertEquals("bearerTOK_LIB_9", confirmAuthHeaders[0])
      val confirmObj = Json.parseToJsonElement(confirmBodies[0]).jsonObject
      assertEquals("bearerTOK_LIB_9", confirmObj["authorization"]!!.jsonPrimitive.content)
      val decrypted = LibraryRepository.decryptPayload(confirmObj["aesjson"]!!.jsonPrimitive.content, fixedDate)
      assertEquals("""{"seat_id":"501","segment":"202"}""", decrypted)

      val cancelRes = kotlinx.coroutines.runBlocking { repo.cancelSeatBooking("9901") }
      assertTrue(cancelRes.isSuccess)
      assertEquals("取消成功", cancelRes.getOrNull())
      assertEquals(1, cancelBodies.size)
      val cancelObj = Json.parseToJsonElement(cancelBodies[0]).jsonObject
      assertEquals("9901", cancelObj["id"]!!.jsonPrimitive.content)
      assertEquals("bearerTOK_LIB_9", cancelObj["authorization"]!!.jsonPrimitive.content)
      assertFalse(cancelObj.containsKey("aesjson"))

      // 鉴权过期时写接口不得自动重发，严格保持单次请求
      confirmMode = "unauth"
      val failRes = kotlinx.coroutines.runBlocking { repo.submitSeatBooking("501", "202", fixedDate) }
      assertTrue(failRes.isFailure)
      assertEquals(2, confirmBodies.size)
      assertTrue(failRes.exceptionOrNull()?.message.orEmpty().contains("已过期"))
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun testExamParsingSortingAndCountdown() {
    assertEquals(
      "N358105",
      ExamRepository.discoverExamGnmkdm("""<a onclick="clickMenu('N358105','/kwgl/kscx_cxXsksxxIndex.html?gnmkdm=N358105')">考试信息查询</a>"""),
    )

    val t1 = ExamRepository.parseExamTime("2027-01-12(08:30-10:30)")
    assertEquals("2027-01-12", t1.date)
    assertEquals("08:30", t1.startTime)
    assertEquals("10:30", t1.endTime)

    val t2 = ExamRepository.parseExamTime("2027年1月5日 14:00~16:00")
    assertEquals("2027-01-05", t2.date)
    assertEquals("14:00", t2.startTime)
    assertEquals("16:00", t2.endTime)

    val t3 = ExamRepository.parseExamTime("", fallbackDate = "2026/12/20", fallbackStart = "9:00", fallbackEnd = "11:00")
    assertEquals("2026-12-20", t3.date)
    assertEquals("09:00", t3.startTime)
    assertEquals("11:00", t3.endTime)

    assertEquals("张三、李四", ExamRepository.stripTeacherPrefix("2019001/张三;2020002/李四"))

    val payload = Json.parseToJsonElement(
      """{
        "items": [
          {"kch":"CS101","kcmc":"数据结构","kssj":"2026-12-22(14:00-16:00)","cdmc":"16幢301","cdxqmc":"本部","zwh":"24","ksmc":"期末考试","ksfs":"闭卷","jsxx":"1001/测试老师A"},
          {"kch":"MA102","kcmc":"高等数学","kssj":"2026-12-18(08:30-10:30)","cdmc":"17幢202","zwh":"08","ksmc":"期末考试","ksfs":"闭卷"},
          {"kch":"EN103","kcmc":"大学英语","kssj":"待定","cdmc":""},
          {"kch":"PH104","kcmc":"大学物理","kssj":"2026-12-20(08:30-10:30)","cdmc":"16幢105","zwh":"11","ksmc":"期末考试","ksfs":"开卷"}
        ]
      }""".trimIndent(),
    ).jsonObject

    val nowDate = LocalDate.of(2026, 12, 19)
    val nowTime = java.time.LocalTime.of(23, 10)
    val sorted = ExamRepository.sortExams(ExamRepository.parseExamsPayload(payload), nowDate, nowTime)
    assertEquals(listOf("大学物理", "数据结构", "大学英语", "高等数学"), sorted.map { it.courseName })
    assertEquals("测试老师A", sorted[1].teacher)

    val tomorrowCd = ExamRepository.formatExamCountdown(sorted[0], nowDate, nowTime)
    assertEquals("明天", tomorrowCd.badgeText)
    assertTrue(tomorrowCd.isUrgent)

    val threeDaysCd = ExamRepository.formatExamCountdown(sorted[1], nowDate, nowTime)
    assertEquals("3天", threeDaysCd.badgeText)
    assertTrue(threeDaysCd.isUrgent)

    val pendingCd = ExamRepository.formatExamCountdown(sorted[2], nowDate, nowTime)
    assertEquals("待定", pendingCd.badgeText)
    assertTrue(pendingCd.isPending)

    val pastCd = ExamRepository.formatExamCountdown(sorted[3], nowDate, nowTime)
    assertEquals("已考", pastCd.badgeText)
    assertTrue(pastCd.isPast)

    // 全角标点、紧凑时间、无年份显示及非钟点原文保留
    val fw = ExamRepository.parseExamTime("2027-01-05（08：30－10：30）")
    assertEquals("2027-01-05", fw.date)
    assertEquals("08:30", fw.startTime)
    assertEquals("10:30", fw.endTime)

    val compact = ExamRepository.parseExamTime("2027-01-05 1400-1600")
    assertEquals("14:00", compact.startTime)
    assertEquals("16:00", compact.endTime)

    assertEquals("01-05（周二） 08:30–10:30", ExamRepository.formatExamDisplayTime(
      ExamItem(id = "a", courseName = "测试", examDate = "2027-01-05", startTime = "08:30", endTime = "10:30"),
      "周二",
    ))
    assertEquals("01-05（周二） 第1-2节", ExamRepository.formatExamDisplayTime(
      ExamItem(id = "b", courseName = "测试", examDate = "2027-01-05", examTimeRaw = "2027-01-05(第1-2节)"),
      "周二",
    ))
    assertEquals("01-05（周二）", ExamRepository.formatExamDisplayTime(
      ExamItem(id = "c", courseName = "测试", examDate = "2027-01-05", examTimeRaw = "2027-01-05"),
      "周二",
    ))
  }

  @Test
  fun testMfaCallbackDiagnosticAndJsonReAuthParams() {
    val html = """
      <html><body><script>
      var reAuthParams = {"reAuthType":"4","isMultifactor":"true","isSleepAccount":"0","service":"https:\/\/webvpn.zjnu.edu.cn\/login?cas_login=true\u0026foo=1","reAuthUserId":"u1"};
      </script><div class="reauth-tab-item" data-type="4">企业微信验证码</div></body></html>
    """.trimIndent()
    val ch = AuthRepository.parseMfaChallenge(
      "https://webvpn.zjnu.edu.cn/http/abc/authserver/reAuthCheck/reAuthLoginView.do?isMultifactor=true",
      html,
      "fallback",
    )
    assertNotNull(ch)
    assertEquals("https://webvpn.zjnu.edu.cn/login?cas_login=true&foo=1", ch!!.service)

    val msg = AuthRepository.describeCallbackFailure(
      statusCode = 200,
      finalUrl = "https://webvpn.zjnu.edu.cn/http/abc/authserver/reAuthCheck/reAuthLoginView.do?isMultifactor=true",
      html = "<html><head><title>统一身份认证</title></head><body></body></html>",
      bfpOk = true,
      hasBfpCookie = false,
    )
    assertTrue("仍停留在二次验证页" in msg)
    assertTrue("bfp=true/false" in msg)
  }

  @Test
  fun testImproveInfoDetectionAndDiagnostic() {
    val improveUrl = "https://webvpn.zjnu.edu.cn/http/abc/authserver/improveInfo/improveUserInfo.do?service=foo"
    assertTrue(AuthRepository.looksLikeImproveInfo(improveUrl, "<html></html>"))
    assertTrue(
      AuthRepository.looksLikeImproveInfo(
        "https://webvpn.zjnu.edu.cn/http/abc/authserver/other.do",
        "<html><head><title>完善个人信息</title></head></html>",
      ),
    )
    assertFalse(
      AuthRepository.looksLikeImproveInfo(
        "https://webvpn.zjnu.edu.cn/http/abc/authserver/login",
        "<html><head><title>统一身份认证</title></head></html>",
      ),
    )
    val msg = AuthRepository.describeCallbackFailure(
      statusCode = 200,
      finalUrl = improveUrl,
      html = "<html><head><title>统一身份认证</title></head><body></body></html>",
      bfpOk = true,
      hasBfpCookie = true,
    )
    assertTrue("跳转至完善个人信息页" in msg)
  }

  @Test
  fun testParseMfaChallengeIncludesSmsEmailAndVariantMarkup() {
    val desktopHtml = """
      <html><body>
        <script>var reAuthParams = {"reAuthType":"4","isMultifactor":"true","isSleepAccount":"0","service":"https://webvpn.zjnu.edu.cn/login","reAuthUserId":"u1"};</script>
        <div id="tab_4" class="reauth-tab-item reauth-tab-active" data-type="4">企业微信验证码</div>
        <div id="tab_3" class="reauth-tab-item" data-type="3">短信验证码</div>
        <a id="11" class="reauth-tab-more-item">邮箱验证码</a>
      </body></html>
    """.trimIndent()
    val ch = AuthRepository.parseMfaChallenge(
      "https://webvpn.zjnu.edu.cn/http/abc/authserver/reAuthCheck/reAuthLoginView.do?isMultifactor=true",
      desktopHtml,
      "u1",
    )
    assertNotNull(ch)
    assertEquals(listOf("4", "3", "11"), ch!!.methods.map { it.type })
    assertEquals("reAuthDynamicCodeType", ch.methods.first { it.type == "3" }.authCodeTypeName)

    val variantHtml = """
      <html><body>
        <script>var reAuthParams = {"reAuthType":"4","isMultifactor":"true","isSleepAccount":"0","service":"https://webvpn.zjnu.edu.cn/login","reAuthUserId":"u1"};</script>
        <a id="3" onclick="changeReAuthType(this)">短信验证码</a>
      </body></html>
    """.trimIndent()
    val ch2 = AuthRepository.parseMfaChallenge(
      "https://webvpn.zjnu.edu.cn/http/abc/authserver/reAuthCheck/reAuthLoginView.do?isMultifactor=true",
      variantHtml,
      "u1",
    )
    assertNotNull(ch2)
    assertEquals(listOf("3", "4"), ch2!!.methods.map { it.type })
    assertTrue(AuthRepository.DYNAMIC_CODE_TYPE_MAP.containsKey("3"))
    assertTrue(WrdVpn.toWebVpnUrl("http://authserver.zjnu.edu.cn/authserver/").contains("/authserver/"))
  }

  @Test
  fun testR2LatestManifestGitHubFallbackAndSemVer() {
    assertTrue(UpdateRepository.compareSemVer("1.6.2", "1.6.1") > 0)
    assertTrue(UpdateRepository.compareSemVer("1.10.0", "1.9.9") > 0)
    assertTrue(UpdateRepository.compareSemVer("2.0", "1.9.9") > 0)
    assertEquals(0, UpdateRepository.compareSemVer("v1.6.1", "1.6.1"))
    assertEquals(0, UpdateRepository.compareSemVer("1.6.1+build1", "1.6.1"))
    assertTrue(UpdateRepository.compareSemVer("1.6.2-beta.1", "1.6.2") < 0)
    assertTrue(UpdateRepository.compareSemVer("1.6.2-beta.2", "1.6.2-beta.1") > 0)
    assertTrue(UpdateRepository.compareSemVer("1.6.0", "1.6.1") < 0)

    val r2Raw = """
      {
        "tag": "v1.7.0",
        "version": "1.7.0",
        "name": "浙师大助手 v1.7.0",
        "apk_name": "zjnu-go.apk",
        "url": "https://dl.orlando1337.xyz/v1.7.0/zjnu-go.apk",
        "latest_url": "https://dl.orlando1337.xyz/latest/zjnu-go.apk",
        "sha256": "SHA256:CA7B89E7E3E6934E1F1489051FA50DD083E5C898BF75F348C1306222439905F9",
        "size_bytes": 19269975,
        "notes": "修复若干问题\n接入 R2 镜像",
        "published_at": "2026-12-20T09:00:00Z"
      }
    """.trimIndent()
    val r2Res = UpdateRepository.parseR2LatestManifest(
      rawJson = r2Raw,
      currentVersionCode = 11,
      currentVersionName = "1.6.1",
      githubRepoSlug = "Orlando1337/zjnu-go",
    )
    assertTrue(r2Res.hasUpdate)
    assertEquals("1.7.0", r2Res.latest.versionName)
    assertEquals("浙师大助手 v1.7.0", r2Res.displayName)
    assertEquals("修复若干问题\n接入 R2 镜像", r2Res.latest.releaseNotes)
    assertEquals("ca7b89e7e3e6934e1f1489051fa50dd083e5c898bf75f348c1306222439905f9", r2Res.latest.sha256)
    assertEquals(19269975L, r2Res.latest.sizeBytes)
    assertEquals("https://dl.orlando1337.xyz/v1.7.0/zjnu-go.apk", r2Res.resolvedApkUrl)
    assertEquals("https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/zjnu-go.apk", r2Res.fallbackApkUrl)
    assertEquals("R2 镜像", r2Res.manifestSourceLabel)

    val r2Same = UpdateRepository.parseR2LatestManifest(r2Raw, 12, "1.7.0")
    assertFalse(r2Same.hasUpdate)

    val dlCandidates = UpdateRepository.buildApkDownloadCandidates(
      primaryUrl = r2Res.resolvedApkUrl,
      fallbackUrl = r2Res.fallbackApkUrl,
      rawMirrorPrefix = "https://gh-proxy.com/",
    )
    assertEquals(3, dlCandidates.size)
    assertEquals("https://dl.orlando1337.xyz/v1.7.0/zjnu-go.apk", dlCandidates[0].url)
    assertEquals("R2 镜像", dlCandidates[0].label)
    assertEquals("https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/zjnu-go.apk", dlCandidates[1].url)
    assertEquals("GitHub 直连", dlCandidates[1].label)
    assertEquals("https://gh-proxy.com/https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/zjnu-go.apk", dlCandidates[2].url)

    val ghRaw = """
      {
        "tag_name": "v1.7.0",
        "name": "Release v1.7.0",
        "body": "GitHub fallback notes",
        "published_at": "2026-12-20T09:00:00Z",
        "assets": [
          {
            "name": "version.json",
            "browser_download_url": "https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/version.json",
            "size": 1000
          },
          {
            "name": "zjnu-go.apk",
            "browser_download_url": "https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/zjnu-go.apk",
            "size": 19269975,
            "digest": "sha256:ca7b89e7e3e6934e1f1489051fa50dd083e5c898bf75f348c1306222439905f9"
          }
        ]
      }
    """.trimIndent()
    val ghRes = UpdateRepository.parseGitHubReleaseApi(ghRaw, 11, "1.6.1")
    assertTrue(ghRes.hasUpdate)
    assertEquals("Release v1.7.0", ghRes.displayName)
    assertEquals("GitHub fallback notes", ghRes.latest.releaseNotes)
    assertEquals("https://github.com/Orlando1337/zjnu-go/releases/download/v1.7.0/zjnu-go.apk", ghRes.resolvedApkUrl)
    assertEquals("ca7b89e7e3e6934e1f1489051fa50dd083e5c898bf75f348c1306222439905f9", ghRes.latest.sha256)
    assertEquals(19269975L, ghRes.latest.sizeBytes)
    assertEquals("GitHub API", ghRes.manifestSourceLabel)
  }
}
