package edu.zjnu.campus.data

import edu.zjnu.campus.core.CampusConstants
import edu.zjnu.campus.core.CampusHttp
import edu.zjnu.campus.core.Redactor
import edu.zjnu.campus.core.WrdVpn
import edu.zjnu.campus.data.model.FreeCourtCell
import edu.zjnu.campus.data.model.MyBookingRecord
import edu.zjnu.campus.data.model.OrderPreview
import edu.zjnu.campus.data.model.SelectedBookingCell
import edu.zjnu.campus.data.model.TimeSlotAvailability
import edu.zjnu.campus.data.model.VenueDate
import edu.zjnu.campus.data.model.VenueDaySchedule
import edu.zjnu.campus.data.model.VenueInfo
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
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.time.ZoneId

class TycgRepository(private val client: OkHttpClient) {
  private val json = Json { ignoreUnknownKeys = true }
  private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
  private val tycgBase: String = WrdVpn.toWebVpnUrl(CampusConstants.TYCG_URL)

  @Volatile
  private var cachedToken: String = ""

  fun clearToken() {
    cachedToken = ""
  }

  suspend fun ensureToken(forceRefresh: Boolean = false): String = withContext(Dispatchers.IO) {
    if (!forceRefresh && cachedToken.isNotBlank()) return@withContext cachedToken
    // 完整跟随 CAS 单点登录重定向（/authserver/login?service=... 有效会话会 302 签发 ticket）
    val res = CampusHttp.followGetRedirects(client, tycgBase, maxHops = 20)
    if ("/authserver/login" in res.finalUrl || "/reAuthCheck/" in res.finalUrl) {
      cachedToken = ""
      throw IllegalStateException("会话已过期，请先重新登录统一身份认证。")
    }
    if ("/wengine-vpn/failed" in res.finalUrl) {
      cachedToken = ""
      throw IllegalStateException("WebVPN 代理地址异常，请稍后重试。")
    }
    val frag = res.lastFragment.orEmpty()
    val token = extractTokenFromFragment(frag)
      ?: runCatching { res.finalUrl.toHttpUrl().queryParameter("token") }.getOrNull()
    if (token.isNullOrBlank()) {
      cachedToken = ""
      throw IllegalStateException("未能获取体育场馆 Token (HTTP ${res.statusCode})，请确认 WebVPN 会话有效。")
    }
    cachedToken = token
    token
  }

  private fun executeJsonObject(requestBuilder: (String) -> Request, allowTokenRefresh: Boolean): JsonObject {
    val firstToken = if (cachedToken.isNotBlank()) cachedToken else ""
    var token = firstToken
    for (attempt in 0..1) {
      val req = requestBuilder(token)
      client.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        val looksLikeJson = resp.code == 200 && text.trimStart().startsWith("{")
        if (looksLikeJson) {
          val parsed = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
          if (parsed != null) {
            val code = (parsed["code"] as? JsonPrimitive)?.intOrNull
            val info = (parsed["info"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val tokenInvalid = code != 1 && (
              "token" in info.lowercase() || "登录" in info || "过期" in info || "无效" in info
            )
            if (tokenInvalid && allowTokenRefresh && attempt == 0) {
              cachedToken = ""
              val res = CampusHttp.followGetRedirects(client, tycgBase, maxHops = 20)
              val refreshed = extractTokenFromFragment(res.lastFragment.orEmpty())
              if (!refreshed.isNullOrBlank()) {
                cachedToken = refreshed
                token = refreshed
                return@use
              }
            }
            return parsed
          }
        }
        if (allowTokenRefresh && attempt == 0) {
          cachedToken = ""
          val res = CampusHttp.followGetRedirects(client, tycgBase, maxHops = 20)
          if ("/authserver/login" in res.finalUrl || "/reAuthCheck/" in res.finalUrl) {
            throw IllegalStateException("会话已过期，请先重新登录统一身份认证。")
          }
          val refreshed = extractTokenFromFragment(res.lastFragment.orEmpty())
          if (!refreshed.isNullOrBlank()) {
            cachedToken = refreshed
            token = refreshed
            return@use
          }
        }
        throw IllegalStateException("场馆接口返回异常 (HTTP ${resp.code})")
      }
    }
    throw IllegalStateException("场馆接口请求失败，请刷新重试。")
  }

  private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
  private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

  private fun authHeaders(token: String): Map<String, String> = mapOf(
    "User-Agent" to CampusConstants.USER_AGENT,
    "Authorization" to token,
    "Referer" to tycgBase.toHttpUrl().resolve("h5/index.html")!!.toString(),
  )

  private fun Request.Builder.applyHeaders(headers: Map<String, String>): Request.Builder {
    headers.forEach { (k, v) -> header(k, v) }
    return this
  }

  suspend fun listVenues(): Result<List<VenueInfo>> = withContext(Dispatchers.IO) {
    runCatching {
      val token = ensureToken()
      val url = tycgBase.toHttpUrl().resolve("api/court/index")!!.toString()
      val obj = executeJsonObject(
        requestBuilder = { tk ->
          Request.Builder()
            .url(url)
            .applyHeaders(authHeaders(tk.ifBlank { token }))
            .post("""{"page":1,"limit":50}""".toRequestBody(jsonMediaType))
            .build()
        },
        allowTokenRefresh = true,
      )
      if (obj.int("code") != 1) {
        throw IllegalStateException(obj.str("info") ?: "获取场馆列表失败")
      }
      val arr = (obj["data"] as? JsonObject)?.get("data") as? JsonArray ?: JsonArray(emptyList())
      arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = o.int("id") ?: return@mapNotNull null
        val name = o.str("court_name") ?: "场馆#$id"
        val vid = o.int("venue_id") ?: CampusConstants.DEFAULT_VENUE_ID
        VenueInfo(id = id, name = name, venueId = vid)
      }
    }
  }

  suspend fun getVenueDates(courtId: Int): Result<List<VenueDate>> = withContext(Dispatchers.IO) {
    runCatching {
      val token = ensureToken()
      val url = tycgBase.toHttpUrl().resolve("api/court/getTwoDaysDate")!!.newBuilder()
        .addQueryParameter("court_id", courtId.toString())
        .build()
      val obj = executeJsonObject(
        requestBuilder = { tk -> Request.Builder().url(url).applyHeaders(authHeaders(tk.ifBlank { token })).get().build() },
        allowTokenRefresh = true,
      )
      val arr = obj["data"] as? JsonArray ?: JsonArray(emptyList())
      arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val date = o.str("date") ?: return@mapNotNull null
        val week = o.str("week").orEmpty()
        val min = o.str("min") ?: date.takeLast(5)
        VenueDate(date = date, week = week, shortLabel = min)
      }
    }
  }

  suspend fun loadVenueDaySchedule(venue: VenueInfo, date: VenueDate): Result<VenueDaySchedule> =
    withContext(Dispatchers.IO) {
      runCatching {
        val token = ensureToken()

        // 1) 场馆限额
        val prodUrl = tycgBase.toHttpUrl().resolve("api/court/getCourtProduct")!!.newBuilder()
          .addQueryParameter("product_id", venue.id.toString()).build()
        val prodObj = executeJsonObject(
          requestBuilder = { tk -> Request.Builder().url(prodUrl).applyHeaders(authHeaders(tk.ifBlank { token })).get().build() },
          allowTokenRefresh = true,
        )
        val prodRes = (prodObj["data"] as? JsonObject)?.get("result") as? JsonObject
        val maxCourts = prodRes?.int("maxbooknum_s") ?: 1
        val maxSlotsPerCourt = prodRes?.int("maxbooknum_as") ?: 1

        // 2) 场地编号表
        val fieldsUrl = tycgBase.toHttpUrl().resolve("api/court/getFieldNoList")!!.newBuilder()
          .addQueryParameter("product_id", venue.id.toString()).build()
        val fieldsObj = executeJsonObject(
          requestBuilder = { tk -> Request.Builder().url(fieldsUrl).applyHeaders(authHeaders(tk.ifBlank { token })).get().build() },
          allowTokenRefresh = true,
        )
        val fieldsArr = ((fieldsObj["data"] as? JsonObject)?.get("result") as? JsonArray) ?: JsonArray(emptyList())
        val fieldOrder = mutableListOf<Pair<String, String>>()
        val fieldMap = mutableMapOf<String, String>()
        for (el in fieldsArr) {
          val o = el as? JsonObject ?: continue
          val id = o.str("id") ?: continue
          val seat = o.str("seat_number") ?: "场地#$id"
          fieldOrder.add(id to seat)
          fieldMap[id] = seat
        }

        // 3) 支付方式配置（只读）
        val payUrl = tycgBase.toHttpUrl().resolve("api/conf/pay_list")!!
        val payKeys = runCatching {
          val po = executeJsonObject(
            requestBuilder = { tk -> Request.Builder().url(payUrl).applyHeaders(authHeaders(tk.ifBlank { token })).get().build() },
            allowTokenRefresh = false,
          )
          val listObj = (po["data"] as? JsonObject)?.get("list") as? JsonObject
          listObj?.keys?.toList().orEmpty()
        }.getOrDefault(emptyList())

        // 4) 时段与空闲格子
        val priceUrl = tycgBase.toHttpUrl().resolve("api/court/getCourtPrice")!!.newBuilder()
          .addQueryParameter("product_id", venue.id.toString())
          .addQueryParameter("venue_id", venue.venueId.toString())
          .addQueryParameter("date", date.date)
          .build()
        val priceObj = executeJsonObject(
          requestBuilder = { tk -> Request.Builder().url(priceUrl).applyHeaders(authHeaders(tk.ifBlank { token })).get().build() },
          allowTokenRefresh = true,
        )
        if (priceObj.int("code") != 1) {
          val err = priceObj.str("info") ?: "暂不可查询或预约"
          return@runCatching VenueDaySchedule(
            venue = venue,
            date = date,
            totalFields = fieldOrder.size,
            maxCourts = maxCourts,
            maxSlotsPerCourt = maxSlotsPerCourt,
            payListKeys = payKeys,
            slots = emptyList(),
            errorMessage = err,
          )
        }

        val resultArr = ((priceObj["data"] as? JsonObject)?.get("result") as? JsonArray) ?: JsonArray(emptyList())
        val slots = resultArr.mapNotNull { slotEl ->
          val so = slotEl as? JsonObject ?: return@mapNotNull null
          val start = so.str("start_time").orEmpty()
          val end = so.str("end_time").orEmpty()
          val mealId = so.int("meal_id") ?: 0
          val cells = (so["fieldlist_s"] as? JsonArray) ?: JsonArray(emptyList())
          val freeList = mutableListOf<FreeCourtCell>()
          cells.forEachIndexed { idx, cellEl ->
            val co = cellEl as? JsonObject ?: return@forEachIndexed
            val lockRaw = co.str("lock")
            val isLocked = lockRaw == "true" || lockRaw == "1"
            val leftNum = co.int("leftNum") ?: 0
            if (isLocked || leftNum <= 0) return@forEachIndexed
            val fid = co.str("field_id") ?: fieldOrder.getOrNull(idx)?.first.orEmpty()
            val seat = fieldMap[fid] ?: fieldOrder.getOrNull(idx)?.second ?: "场地#${idx + 1}"
            freeList.add(
              FreeCourtCell(
                seatNumber = seat,
                fieldId = fid,
                priceId = co.int("price_id") ?: 0,
                timeId = co.int("time_id") ?: 0,
                mealId = mealId,
                timePrice = co.str("time_price") ?: "0.00",
                fieldType = co.str("field_type") ?: "1",
                leftNum = leftNum,
              )
            )
          }
          TimeSlotAvailability("$start-$end", start, end, freeList)
        }

        VenueDaySchedule(
          venue = venue,
          date = date,
          totalFields = fieldOrder.size,
          maxCourts = maxCourts,
          maxSlotsPerCourt = maxSlotsPerCourt,
          payListKeys = payKeys,
          slots = slots,
        )
      }
    }

  suspend fun getMyBookings(): Result<List<MyBookingRecord>> = withContext(Dispatchers.IO) {
    runCatching {
      val token = ensureToken()

      // 1) 主数据源：官方 H5 订单列表 api/Pay/getMyOrder（含 id、order_item_id、court_field、status_text 与可退场状态）
      val orderUrl = tycgBase.toHttpUrl().resolve("api/Pay/getMyOrder")!!.toString()
      val orderObj = executeJsonObject(
        requestBuilder = { tk ->
          Request.Builder()
            .url(orderUrl)
            .applyHeaders(authHeaders(tk.ifBlank { token }))
            .post("""{"page":1,"limit":30,"orderStatus":"all"}""".toRequestBody(jsonMediaType))
            .build()
        },
        allowTokenRefresh = true,
      )
      val orderRecords = if (orderObj.int("code") == 1) {
        parseMyOrdersPayload(orderObj)
      } else {
        emptyList()
      }

      // 2) 辅助数据源：api/court/getMyCourt（仅含当前有效/待使用场地，带核销入场码与精确起止时间）
      var courtQuerySucceeded = false
      val courtRecords = runCatching {
        val courtUrl = tycgBase.toHttpUrl().resolve("api/court/getMyCourt")!!.toString()
        val courtObj = executeJsonObject(
          requestBuilder = { tk ->
            Request.Builder()
              .url(courtUrl)
              .applyHeaders(authHeaders(tk.ifBlank { token }))
              .post("""{"page":1,"limit":20}""".toRequestBody(jsonMediaType))
              .build()
          },
          allowTokenRefresh = false,
        )
        if (courtObj.int("code") == 1) {
          courtQuerySucceeded = true
          parseMyCourtsPayload(courtObj)
        } else {
          emptyList()
        }
      }.getOrDefault(emptyList())

      if (orderRecords.isEmpty() && orderObj.int("code") != 1 && !courtQuerySucceeded) {
        throw IllegalStateException(orderObj.str("info") ?: "获取预约记录失败")
      }

      filterActiveBookings(
        orderRecords = orderRecords,
        courtRecords = courtRecords,
        courtQuerySucceeded = courtQuerySucceeded,
      )
    }
  }

  /**
   * 退场地 / 取消预约（严格对应官方 H5 pages-mine-order 的两个接口）：
   * - 待确认/待支付订单 (orderStatus == 2)：POST api/court/cancelOrder { order_id: order_item_id }
   * - 已预约/已生效订单：POST api/pay/moniRefund { app_id, project_id, open_id, order_item_id: id, refund_reason }
   */
  suspend fun cancelBooking(record: MyBookingRecord): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val token = ensureToken()
      val (endpoint, payload) = buildCancelBookingRequest(record)
      val url = tycgBase.toHttpUrl().resolve(endpoint)!!.toString()
      val obj = executeJsonObject(
        requestBuilder = { tk ->
          Request.Builder()
            .url(url)
            .applyHeaders(authHeaders(tk.ifBlank { token }))
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        },
        allowTokenRefresh = true,
      )
      val code = obj.int("code")
      val msg = obj.str("msg").orEmpty().ifBlank { obj.str("info").orEmpty() }
      if (code == 1 || (code == null && ("成功" in msg || "已取消" in msg || "已退" in msg))) {
        msg.ifBlank { if (record.orderStatus == 2) "订单已取消" else "退场申请已成功处理" }
      } else {
        throw IllegalStateException(
          msg.ifBlank { "退场/取消预约失败${code?.let { " (code=$it)" }.orEmpty()}，请检查是否已超过可退时间" },
        )
      }
    }
  }

  /**
   * 单次提交已由用户手动确认的预约请求（无自动重试、无后台定时提交）。
   */
  suspend fun submitOrder(preview: OrderPreview): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
      val token = ensureToken()
      val req = Request.Builder()
        .url(preview.url)
        .applyHeaders(authHeaders(token))
        .post(preview.jsonBody.toRequestBody(jsonMediaType))
        .build()
      client.newCall(req).execute().use { resp ->
        val obj = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
        if (obj["code"]?.jsonPrimitive?.intOrNull != 1) {
          throw IllegalStateException(obj["info"]?.jsonPrimitive?.contentOrNull ?: "预约提交失败")
        }
        val payUrl = (obj["data"] as? JsonObject)?.get("pay_url")?.jsonPrimitive?.contentOrNull
        if (!payUrl.isNullOrBlank()) {
          "预约已创建，请前往支付页完成支付: ${Redactor.redactUrl(payUrl)}"
        } else {
          obj["info"]?.jsonPrimitive?.contentOrNull ?: "预约成功！"
        }
      }
    }
  }

  fun buildOrderPreview(
    selected: List<SelectedBookingCell>,
    maxCourts: Int,
    maxSlotsPerCourt: Int,
    payWay: String = "0",
  ): OrderPreview = buildCreateOrderPreview(tycgBase, selected, maxCourts, maxSlotsPerCourt, payWay)

  companion object {
    private val DIGITS_ONLY = Regex("""^\d+$""")
    private val SPORT_PREFIX_NUM = Regex("""^(?:羽毛球|乒乓球|网球|排球|篮球|场地)\s*(\d+)$""")
    // 官方 H5 个人中心「我的订单」对已支付（「已完成」/「交易完成」）订单同样展示退款按钮，交由后端校验可退时限
    private val NON_CANCELABLE_STATUS = listOf("取消", "退款", "退场", "作废", "过期", "失效", "已使用", "已核销", "爽约")

    fun formatCourtNumber(seatNumber: String): String {
      val clean = seatNumber.trim()
      if (clean.isEmpty()) return "场地"
      if (DIGITS_ONLY.matches(clean)) return "${clean}号场"
      if (clean.endsWith("号场地")) return clean.removeSuffix("地")
      SPORT_PREFIX_NUM.matchEntire(clean)?.let { return "${it.groupValues[1]}号场" }
      return clean
    }

    fun isStatusCancelable(statusText: String, orderStatus: Int, id: String, orderItemId: String): Boolean {
      if (id.isBlank() && orderItemId.isBlank()) return false
      if (NON_CANCELABLE_STATUS.any { it in statusText }) return false
      return if (orderStatus == 2) orderItemId.isNotBlank() else id.isNotBlank()
    }

    /**
     * 仅保留当前有效/待使用预约（以及待确认订单 orderStatus == 2），过滤掉数月前的历史已支付记录：
     * - 以 api/court/getMyCourt 为活跃基准，匹配最新一笔同场馆同场地号的订单以挂接退款 ID 与订单编号；
     * - 若 getMyCourt 查询失败，则仅保留最近 2 天内或待确认的可退订单。
     */
    fun filterActiveBookings(
      orderRecords: List<MyBookingRecord>,
      courtRecords: List<MyBookingRecord>,
      courtQuerySucceeded: Boolean,
      today: LocalDate = LocalDate.now(ZoneId.of("Asia/Shanghai")),
    ): List<MyBookingRecord> {
      if (orderRecords.isEmpty()) return courtRecords

      val usedOrderIndices = mutableSetOf<Int>()
      val activeMerged = mutableListOf<MyBookingRecord>()
      val sortedOrderEntries = orderRecords.withIndex().sortedByDescending { it.value.date }

      for (c in courtRecords) {
        val cNormField = if (c.courtField.isNotBlank()) formatCourtNumber(c.courtField) else ""
        val cBaseTitle = c.title.substringBefore("（").substringBefore("(").trim()
        val match = sortedOrderEntries.firstOrNull { (idx, rec) ->
          if (idx in usedOrderIndices || !rec.canCancel) return@firstOrNull false
          val rNormField = if (rec.courtField.isNotBlank()) formatCourtNumber(rec.courtField) else ""
          val rBaseTitle = rec.title.substringBefore("（").substringBefore("(").trim()
          val venueOrTitleMatch =
            (c.title.isNotBlank() && (c.title in rec.title || rec.title in c.title)) ||
              (cBaseTitle.isNotBlank() && rBaseTitle.isNotBlank() && (cBaseTitle in rBaseTitle || rBaseTitle in cBaseTitle)) ||
              (c.venueName.isNotBlank() && rec.venueName.isNotBlank() && c.venueName == rec.venueName)
          val fieldMatch = cNormField.isBlank() || rNormField.isBlank() || cNormField == rNormField
          venueOrTitleMatch && fieldMatch
        }
        if (match != null) {
          usedOrderIndices.add(match.index)
          val rec = match.value
          activeMerged.add(
            rec.copy(
              courtField = cNormField.ifBlank { rec.courtField },
              timeText = c.timeText.ifBlank { rec.timeText },
              courtNo = c.courtNo.ifBlank { rec.courtNo },
              statusText = c.statusText.ifBlank { rec.statusText },
            ),
          )
        } else {
          activeMerged.add(c)
        }
      }

      orderRecords.forEachIndexed { idx, rec ->
        if (idx !in usedOrderIndices && rec.canCancel && rec.orderStatus == 2) {
          activeMerged.add(rec)
        }
      }

      if (!courtQuerySucceeded) {
        val cutoff = today.minusDays(2)
        val mergedIds = activeMerged.mapTo(mutableSetOf()) { it.id }
        orderRecords.forEach { rec ->
          if (rec.id in mergedIds || !rec.canCancel) return@forEach
          val isRecent = runCatching { LocalDate.parse(rec.date.take(10)) }.getOrNull()?.let { !it.isBefore(cutoff) } == true
          if (isRecent || rec.orderStatus == 2) {
            activeMerged.add(rec)
          }
        }
        return activeMerged.sortedByDescending { it.date }
      }

      return activeMerged
    }

    /**
     * 兼容 uni.$u.http 拦截器解包后的 2/3 层嵌套分页结构：
     * - { code: 1, data: [...] }
     * - { code: 1, data: { data: [...] } }
     * - { code: 1, data: { data: { current_page: 1, data: [...] } } }  (tycg api/Pay/getMyOrder 实测结构)
     * - 同样兼容 list / rows 键名。
     */
    private fun extractRecordsArray(el: JsonElement?, depth: Int = 0): JsonArray {
      if (el == null || depth > 4) return JsonArray(emptyList())
      return when (el) {
        is JsonArray -> el
        is JsonObject -> {
          val nested = el["data"] ?: el["list"] ?: el["rows"]
          if (nested is JsonArray) nested else extractRecordsArray(nested, depth + 1)
        }
        else -> JsonArray(emptyList())
      }
    }

    fun parseMyOrdersPayload(obj: JsonObject): List<MyBookingRecord> {
      val arr = extractRecordsArray(obj["data"])
      return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val orderType = (o["order_type"] as? JsonPrimitive)?.intOrNull ?: 3
        if (orderType != 3) return@mapNotNull null
        val id = (o["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val orderItemId = (o["order_item_id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val title = (o["goods_name"] as? JsonPrimitive)?.contentOrNull?.trim()
          ?.ifBlank { null }
          ?: (o["court_name"] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null }
          ?: "场地预约"
        val venueName = (o["venue_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val rawCourtField = (o["court_field"] as? JsonPrimitive)?.contentOrNull?.trim()
          ?.ifBlank { null }
          ?: (o["field_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val courtField = if (rawCourtField.isNotBlank()) formatCourtNumber(rawCourtField) else ""
        val date = (o["choose_date"] as? JsonPrimitive)?.contentOrNull?.trim()
          ?.ifBlank { null }
          ?: (o["pay_complete"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val timeText = (o["time_text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val statusText = (o["status_text"] as? JsonPrimitive)?.contentOrNull?.trim()
          ?.ifBlank { null }
          ?: (o["status"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val orderStatus = (o["order_status"] as? JsonPrimitive)?.intOrNull ?: -1
        MyBookingRecord(
          id = id,
          orderItemId = orderItemId,
          title = title,
          venueName = venueName,
          courtField = courtField,
          date = date,
          timeText = timeText,
          statusText = statusText,
          orderStatus = orderStatus,
          orderType = orderType,
          canCancel = isStatusCancelable(statusText, orderStatus, id, orderItemId),
        )
      }
    }

    fun parseMyCourtsPayload(obj: JsonObject): List<MyBookingRecord> {
      val arr = extractRecordsArray(obj["data"])
      return arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        val id = (o["id"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val title = (o["court_name"] as? JsonPrimitive)?.contentOrNull?.trim()
          ?.ifBlank { null }
          ?: (o["goods_name"] as? JsonPrimitive)?.contentOrNull?.trim()?.ifBlank { null }
          ?: "场地预约"
        val venueName = (o["venue_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val fieldName = (o["field_name"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val start = (o["start_time"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val end = (o["end_time"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val range = if (start.isNotBlank() && end.isNotBlank()) "$start ~ $end" else start.ifBlank { end }
        val courtNo = (o["court_no"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        val statusText = (o["status_text"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty().ifBlank { "已预约" }
        MyBookingRecord(
          id = id,
          title = title,
          venueName = venueName,
          courtField = if (fieldName.isNotBlank()) formatCourtNumber(fieldName) else "",
          timeText = range,
          statusText = statusText,
          courtNo = courtNo,
          canCancel = false,
        )
      }
    }

    fun buildCancelBookingRequest(record: MyBookingRecord): Pair<String, String> {
      return if (record.orderStatus == 2 && record.orderItemId.isNotBlank()) {
        val body = buildJsonObject {
          put("order_id", JsonPrimitive(record.orderItemId))
        }
        "api/court/cancelOrder" to Json.encodeToString(JsonObject.serializer(), body)
      } else {
        require(record.id.isNotBlank()) { "缺少订单 ID，无法发起退场" }
        val body = buildJsonObject {
          put("app_id", JsonPrimitive("11111"))
          put("project_id", JsonPrimitive("10072"))
          put("open_id", JsonPrimitive("22222"))
          put("order_item_id", JsonPrimitive(record.id))
          put("refund_reason", JsonPrimitive("11"))
        }
        "api/pay/moniRefund" to Json.encodeToString(JsonObject.serializer(), body)
      }
    }

    fun extractTokenFromFragment(fragment: String): String? {
      val query = fragment.substringAfter("?", "")
      if (query.isEmpty()) return null
      for (pair in query.split("&")) {
        val (k, v) = pair.split("=", limit = 2).let { it[0] to it.getOrElse(1) { "" } }
        if (k == "token" && v.isNotBlank()) return v
      }
      return null
    }

    fun buildCreateOrderPreview(
      tycgBaseUrl: String,
      selected: List<SelectedBookingCell>,
      maxCourts: Int,
      maxSlotsPerCourt: Int,
      payWay: String = "0",
    ): OrderPreview {
      require(selected.isNotEmpty()) { "至少需要选择一个空闲时段" }
      val first = selected.first()
      val warnings = mutableListOf<String>()
      val byField = selected.groupingBy { it.cell.fieldId }.eachCount()
      if (byField.size > maxCourts) {
        warnings.add("所选场地数 (${byField.size}) 超过限额 ($maxCourts)")
      }
      byField.forEach { (fid, cnt) ->
        if (cnt > maxSlotsPerCourt) {
          warnings.add("场地 $fid 所选时段数 ($cnt) 超过单场限额 ($maxSlotsPerCourt)")
        }
      }

      val otherParam = buildJsonObject {
        put("price_ids", JsonPrimitive(selected.joinToString(",") { it.cell.priceId.toString() }))
        put("time_ids", JsonPrimitive(selected.joinToString(",") { it.cell.timeId.toString() }))
        put("field_ids", JsonPrimitive(selected.joinToString(",") { it.cell.fieldId }))
        put("price", JsonPrimitive(selected.joinToString(",") { it.cell.timePrice }))
        put("court_id", JsonPrimitive(first.venue.id))
        put("meal_id", JsonPrimitive(first.cell.mealId))
        put("field_type", JsonPrimitive(first.cell.fieldType))
      }
      val otherParamStr = Json.encodeToString(JsonObject.serializer(), otherParam)
      val body = buildJsonObject {
        put("goods_id", JsonPrimitive(first.venue.id))
        put("order_type", JsonPrimitive(3))
        put("pay_way", JsonPrimitive(payWay))
        put("other_param", JsonPrimitive(otherParamStr))
        put("choose_date", JsonPrimitive(first.date))
        put("member_id", JsonPrimitive(""))
        put("member_type", JsonPrimitive(""))
      }
      val total = selected.sumOf { it.cell.timePrice.toDoubleOrNull() ?: 0.0 }
      val url = tycgBaseUrl.toHttpUrl().resolve("api/pay/CreateOrder")!!.toString()
      return OrderPreview(
        url = url,
        jsonBody = Json.encodeToString(JsonObject.serializer(), body),
        totalPrice = "%.2f".format(total),
        warnings = warnings,
      )
    }
  }
}
