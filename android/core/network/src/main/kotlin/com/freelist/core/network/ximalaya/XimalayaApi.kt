package com.freelist.core.network.ximalaya

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 喜马拉雅公开内容接口（协议参考 XMGO 项目所验证的端点和参数，未拷贝其源码）。
 *
 * - 推荐 / 榜单 / 分类 / 搜索 / 专辑 / 声音：无需登录
 * - 听时余额、听时奖励（queryVipDurationTask / rewardDuration）：需要用户自行导入的极速版登录凭据（Cookie）
 */
@Singleton
class XimalayaApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json
) {

    companion object {
        const val ORIGIN_MOBILE = "https://mobile.ximalaya.com"
        const val ORIGIN_WWW = "https://www.ximalaya.com"
        const val ORIGIN_WELFARE = "https://m.ximalaya.com"
        const val ORIGIN_PAY = "https://mpaywsa.ximalaya.com"

        private const val LITE_AGENT = "ting_3.4.10.3(Android,30)"
        private const val ALBUM_TRACKS_PAGE_SIZE = 30
    }

    // ---------------------------------------------------------------------
    // 内容接口（公开）
    // ---------------------------------------------------------------------

    /** 热播榜专辑列表（categoryId = 0 为全站热门） */
    suspend fun hotAlbums(categoryId: Int = 0): List<XmAlbum> = withContext(Dispatchers.IO) {
        val clusters = getJson(url(ORIGIN_WWW, "/revision/rank/v3/cluster"))
            ?: return@withContext emptyList()
        val groups = clusters.obj("data")?.objects("clusterType") ?: return@withContext emptyList()
        val hot = groups.firstOrNull {
            it.str("rankClusterTypeCode") == "hot" && it.int("rankType") == 2
        } ?: return@withContext emptyList()
        val typeId = hot.int("rankClusterTypeId") ?: return@withContext emptyList()
        val categories = hot.objects("rankClusterCategories")
        val selected = categories.firstOrNull { it.int("categoryId") == categoryId }
            ?: categories.firstOrNull { it.int("categoryId") == 0 }
            ?: return@withContext emptyList()
        val clusterId = selected.int("rankClusterId") ?: return@withContext emptyList()
        val rankId = selected.int("rankId") ?: return@withContext emptyList()

        val element = getJson(
            url(
                ORIGIN_WWW,
                "/revision/rank/v3/element",
                mapOf("typeId" to typeId.toString(), "clusterId" to clusterId.toString())
            )
        ) ?: return@withContext emptyList()
        val rank = element.obj("data")?.objects("rankList")
            ?.firstOrNull { it.int("rankId") == rankId }
            ?: return@withContext emptyList()
        rank.objects("albums").mapNotNull { parseAlbum(it) }.distinctBy { it.id }
    }

    /** 分类专辑分页（sort: 1 综合 2 最新 3 最热） */
    suspend fun categoryAlbums(
        categoryId: Int,
        page: Int = 1,
        pageSize: Int = 20,
        sort: Int = 1
    ): List<XmAlbum> = withContext(Dispatchers.IO) {
        val response = getJson(
            url(
                ORIGIN_WWW,
                "/revision/category/v2/albums",
                buildMap {
                    if (categoryId > 0) put("categoryId", categoryId.toString())
                    put("pageNum", page.toString())
                    put("pageSize", pageSize.toString())
                    put("sort", sort.toString())
                }
            )
        ) ?: return@withContext emptyList()
        response.obj("data")?.objects("albums").orEmpty()
            .mapNotNull { parseAlbum(it) }
            .distinctBy { it.id }
    }

    /** 关键词搜索专辑 */
    suspend fun searchAlbums(
        keyword: String,
        page: Int = 1,
        rows: Int = 20
    ): List<XmAlbum> = withContext(Dispatchers.IO) {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val response = getJson(
            url(
                ORIGIN_WWW,
                "/revision/search",
                mapOf(
                    "kw" to trimmed,
                    "core" to "album",
                    "page" to page.toString(),
                    "rows" to rows.toString(),
                    "device" to "iPhone",
                    "condition" to "relation",
                    "spellchecker" to "true"
                )
            )
        ) ?: return@withContext emptyList()
        val result = response.obj("data")?.obj("result") ?: return@withContext emptyList()
        val docs = result.obj("response")?.objects("docs").orEmpty()
        docs.mapNotNull { parseAlbum(it) }.distinctBy { it.id }
    }

    /** 专辑详情 */
    suspend fun albumInfo(albumId: String): XmAlbum? = withContext(Dispatchers.IO) {
        val response = getJson(
            url(
                ORIGIN_MOBILE,
                "/mobile/v1/album/info",
                mapOf("albumId" to albumId, "device" to "android")
            )
        ) ?: return@withContext null
        parseAlbum(response)?.copy(id = albumId)
    }

    /** 专辑声音分页 */
    suspend fun albumTracks(
        albumId: String,
        pageId: Int = 1,
        pageSize: Int = ALBUM_TRACKS_PAGE_SIZE,
        isAsc: Boolean = false
    ): XmTrackPage? = withContext(Dispatchers.IO) {
        val response = getJson(
            url(
                ORIGIN_MOBILE,
                "/mobile/v1/album/track/v2",
                mapOf(
                    "albumId" to albumId,
                    "pageId" to pageId.toString(),
                    "pageSize" to pageSize.toString(),
                    "isAsc" to isAsc.toString(),
                    "device" to "android"
                )
            )
        ) ?: return@withContext null
        val data = response.obj("data") ?: return@withContext null
        val tracks = data.objects("list").mapNotNull { row ->
            parseTrack(row)?.let { track ->
                if (track.albumId.isBlank()) track.copy(albumId = albumId) else track
            }
        }
        XmTrackPage(
            pageId = data.int("pageId") ?: pageId,
            totalCount = data.int("totalCount") ?: tracks.size,
            maxPageId = data.int("maxPageId") ?: pageId,
            tracks = tracks
        )
    }

    /** 单个声音信息（含公开播放地址；免费/已授权声音可直接取到地址） */
    suspend fun trackInfo(trackId: String, cookie: String? = null): XmTrack? = withContext(Dispatchers.IO) {
        val response = getJson(
            url(ORIGIN_MOBILE, "/mobile/track/$trackId", mapOf("device" to "android")),
            cookie = cookie,
            userAgent = LITE_AGENT
        ) ?: return@withContext null
        val ret = response.long("ret")
        if (ret != null && ret != 0L) {
            Timber.w("Ximalaya trackInfo %s rejected ret=%s msg=%s", trackId, ret, response.str("msg"))
            return@withContext null
        }
        val info = extractTrackObject(response) ?: response
        parseTrack(info)?.let { track -> track.copy(id = trackId) }
    }

    /**
     * 登录态下获取声音的完整信息（含听时/会员授权）。
     * 协议：POST /fmobile-track/fmobile/track/v2/baseInfo，body 为 {"data": AES(playKey, params)}，
     * 请求头需带 Cookie 与 x-tk（TAC ticket）；携带 a1/a2/a3 即使用听时授权。
     */
    suspend fun authorizedTrackInfo(
        trackId: String,
        cookie: String,
        uid: String,
        deviceId: String,
        quota: XmQuota
    ): XmTrack? = withContext(Dispatchers.IO) {
        val params = buildJsonObject {
            put("device", "android")
            put("trackId", trackId)
            put("a1", if (quota.newDevice) "1" else quota.remainingSeconds.coerceAtLeast(0).toString())
            put("a2", System.currentTimeMillis().toString())
            put("a3", "0")
        }
        val encrypted = XimalayaCrypto.encryptPlay(params.toString()) ?: return@withContext null
        val response = postJson(
            url(ORIGIN_MOBILE, "/fmobile-track/fmobile/track/v2/baseInfo"),
            buildJsonObject { put("data", encrypted) },
            cookie = cookie,
            userAgent = LITE_AGENT,
            extraHeaders = mapOf("x-tk" to XimalayaCrypto.freshTicket(uid, deviceId))
        ) ?: return@withContext null
        val ret = response.long("ret")
        if (ret != null && ret != 0L) {
            Timber.w("Ximalaya baseInfo %s rejected ret=%s msg=%s", trackId, ret, response.str("msg"))
            return@withContext null
        }
        val encryptedData = response.str("data") ?: return@withContext null
        val plain = XimalayaCrypto.decryptPlay(encryptedData) ?: return@withContext null
        val decoded = runCatching { json.parseToJsonElement(plain) as? JsonObject }.getOrNull()
            ?: return@withContext null
        val info = extractTrackObject(decoded) ?: decoded
        parseTrack(info)?.copy(id = trackId)
    }

    /**
     * 会员/付费声音的完整音频地址（/mobile/track/pay/{trackId}/ts-{ts}）。
     * 返回的 fileId / ep 需按协议解密后重组为带 buy_key / sign / uid 的下载地址。
     */
    suspend fun paidTrackUrl(trackId: String, cookie: String, uid: String): String? =
        withContext(Dispatchers.IO) {
            val response = getJson(
                url(
                    ORIGIN_PAY,
                    "/mobile/track/pay/$trackId/ts-${System.currentTimeMillis()}",
                    mapOf("device" to "android")
                ),
                cookie = cookie,
                userAgent = LITE_AGENT
            ) ?: return@withContext null
            val ret = response.long("ret")
            if (ret != null && ret != 0L) {
                Timber.w("Ximalaya paid track %s rejected ret=%s msg=%s", trackId, ret, response.str("msg"))
                return@withContext null
            }
            val respId = response.str("trackId") ?: response.str("id")
            if (respId != null && respId != trackId) return@withContext null
            if (response.bool("isAuthorized") != true) return@withContext null
            if (response.bool("isPreview") == true || response.bool("isTrial") == true) return@withContext null
            val fileId = response.str("fileId") ?: return@withContext null
            val ep = response.str("ep") ?: return@withContext null
            val domain = response.str("domain") ?: return@withContext null
            val apiVersion = response.str("apiVersion") ?: return@withContext null
            val duration = response.long("duration") ?: return@withContext null
            val url = XimalayaCrypto.paidMediaUrl(fileId, ep, domain, apiVersion, duration, uid)
            if (url != null && url.lowercase().contains("_preview_")) null else url
        }

    // ---------------------------------------------------------------------
    // 听时（rewards）接口：需要用户自行导入的极速版登录 Cookie
    // ---------------------------------------------------------------------

    /** 查询订阅听时任务（queryVipDurationTask） */
    suspend fun queryRewardTasks(cookie: String): XmWelfareResult = withContext(Dispatchers.IO) {
        val response = getJson(
            url(ORIGIN_WELFARE, "/lite-earn/ting/welfare/queryVipDurationTask/ts-${System.currentTimeMillis()}"),
            cookie = cookie,
            userAgent = LITE_AGENT
        )
        parseWelfare(response)
    }

    /**
     * 领取听时奖励（rewardDuration）。
     * 协议要求 requestId / uid / ts / signature / ticket 一起提交，缺任一项都会返回「参数异常」。
     */
    suspend fun claimReward(cookie: String, uid: String, deviceId: String): XmWelfareResult =
        withContext(Dispatchers.IO) {
            val uidLong = uid.toLongOrNull()
                ?: return@withContext XmWelfareResult(false, "登录信息缺少有效账号标识")
            val requestId = UUID.randomUUID().toString()
            val timestamp = System.currentTimeMillis()
            val payload = buildJsonObject {
                put("requestId", requestId)
                put("uid", uidLong)
                put("ts", timestamp)
                put("signature", XimalayaCrypto.rewardSignature(requestId, uid, timestamp))
                put("ticket", XimalayaCrypto.freshTicket(uid, deviceId, "b=lite&s=lite_time_reward&u=$uid"))
            }
            val response = postJson(
                url(ORIGIN_WELFARE, "/lite-earn/ting/welfare/rewardDuration/ts-$timestamp"),
                payload,
                cookie = cookie,
                userAgent = LITE_AGENT
            )
            parseWelfare(response)
        }

    /**
     * 查询剩余听时（/lite-mobile/audi/func/v1/config）。
     * 返回字段为 AES 加密串，明文格式为 "值|毫秒时间戳"。
     */
    suspend fun queryListenQuota(cookie: String, uid: String, deviceId: String): XmQuota? =
        withContext(Dispatchers.IO) {
            val timestamp = System.currentTimeMillis().toString()
            val signature = XimalayaCrypto.activitySignature(
                mapOf("deviceId" to deviceId, "timestamp" to timestamp, "uid" to uid)
            )
            val response = postJson(
                url(ORIGIN_MOBILE, "/lite-mobile/audi/func/v1/config"),
                buildJsonObject {
                    put("deviceId", deviceId)
                    put("timestamp", timestamp)
                    put("signature", signature)
                },
                cookie = cookie
            ) ?: return@withContext null
            val data = response.obj("data") ?: return@withContext null
            val newDevice = decodeDurationLabel(data, "newDevice") == "true"
            val remainingText = if (newDevice && data["availableListenDuration"] == null) {
                "0"
            } else {
                decodeDurationLabel(data, "availableListenDuration")
            }
            val remaining = remainingText?.toLongOrNull() ?: return@withContext null
            XmQuota(remainingSeconds = remaining, newDevice = newDevice)
        }

    // ---------------------------------------------------------------------
    // 解析辅助
    // ---------------------------------------------------------------------

    private fun parseWelfare(response: JsonObject?): XmWelfareResult {
        if (response == null) {
            return XmWelfareResult(false, "请求失败，请检查网络后重试")
        }
        val ret = response.long("ret")
        val errorCode = response.long("errorCode") ?: response.long("error_code")
        val data = response.obj("data")
        // 福利接口以 data.success 为准；失败原因通常在 data.msg / message 中
        val dataSuccess = data?.bool("success")
        val serverMessage = data?.str("msg")
            ?: data?.str("message")
            ?: response.str("msg")
            ?: response.str("message")
            ?: response.str("toast")
            ?: response.str("error")
        Timber.d("Welfare response ret=%s errorCode=%s dataSuccess=%s", ret, errorCode, dataSuccess)
        if (dataSuccess != true) {
            return XmWelfareResult(
                successful = false,
                message = serverMessage ?: "领取失败（错误码 ${errorCode ?: ret ?: "未知"}）"
            )
        }
        val dataObj = data ?: return XmWelfareResult(false, "领取失败：响应缺少数据")
        val remaining = pickRemainingSeconds(dataObj)
        val message = serverMessage
            ?: dataObj.str("toast")
            ?: if (remaining != null) "已获得听时：${formatDuration(remaining)}" else "操作成功"
        return XmWelfareResult(successful = true, message = message, remainingSeconds = remaining)
    }

    private fun pickRemainingSeconds(data: JsonObject): Long? {
        val keys = listOf(
            "availableListenDuration", "remainDuration", "remainingDuration",
            "rewardDuration", "duration", "todayDuration", "totalDuration"
        )
        for (key in keys) {
            val raw = data.str(key) ?: continue
            raw.toLongOrNull()?.let { return it }
            XimalayaCrypto.decryptDuration(raw)?.let { plain ->
                plain.substringBeforeLast('|').toLongOrNull()?.let { return it }
            }
        }
        return null
    }

    private fun decodeDurationLabel(data: JsonObject, field: String): String? {
        val raw = data.str(field) ?: return null
        val plain = XimalayaCrypto.decryptDuration(raw) ?: return null
        return plain.substringBeforeLast('|').trim().ifEmpty { null }
    }

    private fun parseAlbum(o: JsonObject): XmAlbum? {
        val id = o.str("id") ?: o.str("albumId") ?: return null
        val title = o.str("albumTitle") ?: o.str("title") ?: ""
        if (id.isBlank()) return null
        return XmAlbum(
            id = id,
            title = title,
            author = o.str("anchorName") ?: o.str("albumUserNickName") ?: o.str("nickname") ?: "",
            coverUrl = normalizeCover(
                o.str("cover") ?: o.str("albumCoverPath") ?: o.str("cover_path")
                    ?: o.str("coverLarge") ?: o.str("coverMiddle")
            ),
            description = o.str("description") ?: o.str("intro") ?: "",
            trackCount = o.int("trackCount") ?: o.int("albumTrackCount") ?: o.int("tracks") ?: 0,
            playCount = o.long("playCount") ?: o.long("albumPlayCount") ?: o.long("play") ?: 0,
            category = o.str("categoryTitle") ?: o.str("category_title"),
            isPaid = o.bool("isPaid") ?: o.bool("is_paid") ?: false,
            isFinished = o.bool("isFinished") ?: o.bool("is_finished") ?: o.bool("finished")
        )
    }

    private fun parseTrack(o: JsonObject): XmTrack? {
        val id = o.str("trackId") ?: o.str("id") ?: return null
        val playUrlList = parsePlayUrlList(o["playUrlList"])
        val playUrl64 = o.str("playUrl64")
        val playUrl32 = o.str("playUrl32")
        val playUrls = (playUrlList + listOfNotNull(playUrl64, playUrl32))
            .mapNotNull { normalizePlayUrl(it) }
            .distinct()
        return XmTrack(
            id = id,
            albumId = o.str("albumId") ?: o.str("album_id") ?: "",
            title = o.str("title") ?: "",
            durationSeconds = o.long("duration") ?: 0L,
            playUrl32 = playUrl32,
            playUrl64 = playUrl64,
            coverUrl = normalizeCover(o.str("coverLarge") ?: o.str("cover") ?: o.str("coverSmall")),
            createdAt = o.long("createdAt") ?: o.long("created_at"),
            isPaid = o.bool("isPaid") ?: o.bool("is_paid") ?: false,
            orderNo = o.int("orderNo") ?: o.int("order_no") ?: o.int("orderNum"),
            isAuthorized = o.bool("isAuthorized") ?: o.bool("is_authorized"),
            isPreview = o.bool("isPreview") ?: o.bool("is_preview") ?: false,
            isTrial = o.bool("isTrial") ?: o.bool("is_trial") ?: false,
            playUrls = playUrls
        )
    }

    /** 从响应 / 解密后的 trackInfo 中提取声音对象（兼容字符串化 JSON） */
    private fun extractTrackObject(o: JsonObject): JsonObject? {
        val raw: JsonElement? = o["trackInfo"] ?: o.obj("data")?.get("trackInfo")
        return when (raw) {
            is JsonObject -> raw
            is JsonPrimitive -> if (raw.content.trimStart().startsWith("{")) {
                runCatching { json.parseToJsonElement(raw.content) as? JsonObject }.getOrNull()
            } else {
                null
            }
            else -> null
        }
    }

    /** playUrlList 可能是数组或 JSON 字符串；url 未以 http 开头时用 playKey 解密 */
    private fun parsePlayUrlList(raw: JsonElement?): List<String> {
        val array: JsonArray? = when (raw) {
            is JsonArray -> raw
            is JsonPrimitive -> if (raw.content.trimStart().startsWith("[")) {
                runCatching { json.parseToJsonElement(raw.content) as? JsonArray }.getOrNull()
            } else {
                null
            }
            else -> null
        }
        if (array == null) return emptyList()
        val priority = listOf("m4a_128", "m4a_64", "mp3_64", "mp3_32", "m4a_24")
        return array.mapNotNull { it as? JsonObject }
            .mapNotNull { row ->
                val type = row.str("type")?.lowercase() ?: return@mapNotNull null
                val rawUrl = row.str("url") ?: return@mapNotNull null
                val url = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                    rawUrl
                } else {
                    XimalayaCrypto.decryptPlay(rawUrl) ?: return@mapNotNull null
                }
                val rank = priority.indexOf(type).let { if (it < 0) priority.size else it }
                rank to url
            }
            .sortedBy { it.first }
            .map { it.second }
    }

    private fun normalizePlayUrl(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") || value.startsWith("https://") -> value
            else -> null
        }
    }

    private fun normalizeCover(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim()
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") || value.startsWith("https://") -> value
            value.startsWith("storages/") || Regex("^group\\d+/").containsMatchIn(value) ->
                "https://imagev2.xmcdn.com/$value"
            else -> value
        }
    }

    private fun formatDuration(seconds: Long): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return when {
            h > 0 -> "${h} 小时 ${m} 分钟"
            m > 0 -> "${m} 分钟 ${s} 秒"
            else -> "${s} 秒"
        }
    }

    // ---------------------------------------------------------------------
    // HTTP 辅助
    // ---------------------------------------------------------------------

    private fun url(base: String, path: String, query: Map<String, String> = emptyMap()): String {
        val builder = (base + path).toHttpUrlOrNull()?.newBuilder() ?: return base + path
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }
        return builder.build().toString()
    }

    private fun getJson(
        url: String,
        cookie: String? = null,
        userAgent: String? = null
    ): JsonObject? {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
        if (cookie != null) builder.header("Cookie", cookie)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Timber.w("GET %s -> HTTP %s", url, response.code)
                return null
            }
            val body = response.body?.string() ?: return null
            return runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        }
    }

    private fun postJson(
        url: String,
        payload: JsonObject,
        cookie: String? = null,
        userAgent: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): JsonObject? {
        val builder = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
        if (cookie != null) builder.header("Cookie", cookie)
        if (userAgent != null) builder.header("User-Agent", userAgent)
        extraHeaders.forEach { (key, value) -> builder.header(key, value) }
        client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                Timber.w("POST %s -> HTTP %s", url, response.code)
                return null
            }
            val body = response.body?.string() ?: return null
            return runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
        }
    }
}

// -------------------------------------------------------------------------
// JsonObject 取值扩展
// -------------------------------------------------------------------------

private fun JsonObject.str(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    val content = primitive.content
    return content.takeIf { it.isNotBlank() && it != "null" }
}

private fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()

private fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()

private fun JsonObject.bool(key: String): Boolean? = when (str(key)?.lowercase()) {
    "true", "1" -> true
    "false", "0" -> false
    else -> null
}

private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

private fun JsonObject.objects(key: String): List<JsonObject> =
    (this[key] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()