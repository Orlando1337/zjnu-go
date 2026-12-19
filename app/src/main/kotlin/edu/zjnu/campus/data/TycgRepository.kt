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
      val url = tycgBase.toHttpUrl().resolve("api/court/getMyCourt")!!.toString()
      val obj = executeJsonObject(
        requestBuilder = { tk ->
          Request.Builder()
            .url(url)
            .applyHeaders(authHeaders(tk.ifBlank { token }))
            .post("""{"page":1,"limit":20}""".toRequestBody(jsonMediaType))
            .build()
        },
        allowTokenRefresh = true,
      )
      if (obj.int("code") != 1) {
        throw IllegalStateException(obj.str("info") ?: "获取预约记录失败")
      }
      val dataEl = obj["data"]
      val arr = when (dataEl) {
        is JsonArray -> dataEl
        is JsonObject -> dataEl["data"] as? JsonArray ?: JsonArray(emptyList())
        else -> JsonArray(emptyList())
      }
      arr.mapNotNull { el ->
        val o = el as? JsonObject ?: return@mapNotNull null
        MyBookingRecord(
          title = o.str("court_name") ?: o.str("goods_name") ?: o.str("title") ?: "场地预约",
          date = o.str("choose_date") ?: o.str("date") ?: "",
          timeText = o.str("time_text") ?: o.str("time") ?: "",
          statusText = o.str("status_text") ?: o.str("status") ?: "",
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
