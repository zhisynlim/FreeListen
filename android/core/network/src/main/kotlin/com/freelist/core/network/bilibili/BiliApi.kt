package com.freelist.core.network.bilibili

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** B 站接口业务异常（风控 / 失败码） */
class BiliApiException(message: String, val code: Int = -1) : Exception(message)

/**
 * B 站 Web 端公开内容客户端。
 *
 * 匿名游客态：
 * - 预热首页拿 Set-Cookie（buvid3 等），本地补全 buvid3 / buvid4 并上报激活
 * - 访客请求最小间隔 450ms；命中 -412 / -352 / -509 风控码时退避重试，首次命中重新预热补全 buvid
 * - 搜索 / 取流走 WBI 签名，img_key / sub_key 当日有效，过期刷新
 */
@Singleton
class BiliApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json
) {
    private val cookies = mutableMapOf<String, String>()
    private val sessionMutex = Mutex()

    private var imgKeyUrl: String? = null
    private var subKeyUrl: String? = null
    private var wbiFetchedAt = 0L

    private var lastRequestAt = 0L
    private var warmedUp = false

    companion object {
        private const val MIN_REQUEST_INTERVAL_MS = 450L
        private const val WBI_TTL_MS = 30 * 60 * 1000L
        private val RISK_CODES = setOf(-412, -352, -509)
        private val BACKOFF_MS = longArrayOf(1200, 2600, 5000)
    }

    // ---------------------------------------------------------------------
    // 登录态（由账号模块在登录 / 退出 / 启动恢复时注入）
    // ---------------------------------------------------------------------

    /** 合并登录 Cookie（SESSDATA / bili_jct / DedeUserID 等），后续请求自动携带 */
    fun applyLoginCookies(loginCookies: Map<String, String>) {
        loginCookies.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) cookies[key] = value
        }
    }

    /** 退出登录：移除登录相关 Cookie，保留游客 buvid */
    fun clearLoginCookies() {
        listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid").forEach { cookies.remove(it) }
    }

    // ---------------------------------------------------------------------
    // 公开方法
    // ---------------------------------------------------------------------

    /** 视频搜索（search_type=video），返回原始结果列表 */
    suspend fun searchVideo(
        keyword: String,
        page: Int = 1,
        pageSize: Int = 20,
        order: String? = null
    ): List<JsonObject> = withContext(Dispatchers.IO) {
        val params = buildMap {
            put("search_type", "video")
            put("keyword", keyword)
            put("page", page.toString())
            put("page_size", pageSize.toString())
            put("platform", "pc")
            put("web_location", "1430654")
            if (!order.isNullOrBlank()) put("order", order)
        }
        val referer = "${BiliEndpoints.SEARCH_HOME}/video?keyword=" +
            java.net.URLEncoder.encode(keyword, "UTF-8")
        val body = request(
            url = BiliEndpoints.SEARCH_TYPE,
            query = params,
            wbi = true,
            referer = referer,
            origin = BiliEndpoints.SEARCH_HOME
        )
        body?.obj("data")?.arr("result")?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    /** 视频详情（返回 data 节点，内含分P列表 pages） */
    suspend fun view(bvid: String): JsonObject? = withContext(Dispatchers.IO) {
        request(
            url = BiliEndpoints.VIEW,
            query = mapOf("bvid" to bvid),
            wbi = false,
            referer = "${BiliEndpoints.HOME}/video/$bvid"
        )?.obj("data")
    }

    /** 分P列表 */
    suspend fun pageList(bvid: String): List<JsonObject> = withContext(Dispatchers.IO) {
        request(
            url = BiliEndpoints.PAGE_LIST,
            query = mapOf("bvid" to bvid),
            wbi = false,
            referer = "${BiliEndpoints.HOME}/video/$bvid"
        )?.obj("data")?.arr("data")?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    /**
     * 取流，返回首选音频轨（AAC 优先，其次无损/杜比）的播放地址。
     * 与 abts 一致：响应里没有可用音轨时重试，避免播放页拿到空地址。
     */
    suspend fun audioUrl(bvid: String, cid: String): String? = withContext(Dispatchers.IO) {
        val params = mapOf(
            "bvid" to bvid,
            "cid" to cid,
            "qn" to "80",
            "fnval" to "4048",
            "fnver" to "0",
            "fourk" to "1",
            "try_look" to "1",
            "gaia_source" to "prefer-ua"
        )
        var lastException: Throwable? = null
        repeat(3) { attempt ->
            if (attempt > 0) delay(1500L * attempt)
            try {
                val body = request(BiliEndpoints.PLAY_URL, params, wbi = true)
                val candidates = body?.obj("data")
                    ?.let { BiliAudioFactory.fromMap(it) }
                    ?.pickPreferredCandidates()
                    .orEmpty()
                if (candidates.isNotEmpty()) return@withContext candidates.first()
            } catch (t: Throwable) {
                lastException = t
            }
        }
        if (lastException is BiliApiException) throw lastException
        null
    }

    // ---------------------------------------------------------------------
    // 会话预热 / WBI / 风控
    // ---------------------------------------------------------------------

    private suspend fun request(
        url: String,
        query: Map<String, String>,
        wbi: Boolean,
        referer: String? = null,
        origin: String? = null
    ): JsonObject? = sessionMutex.withLock {
        ensureWarmedUp()
        var currentQuery = query
        var backoffIndex = 0
        var mitigated = false
        var result: JsonObject? = null
        var done = false

        while (!done) {
            throttle()
            if (wbi) {
                ensureWbiKeys()
                val img = imgKeyUrl ?: return@withLock null
                val sub = subKeyUrl ?: return@withLock null
                currentQuery = BiliWbiSigner.sign(currentQuery, img, sub)
            }
            val body = executeGet(url, currentQuery, referer ?: BiliEndpoints.HOME, origin)?.body
            if (body == null) {
                if (backoffIndex >= BACKOFF_MS.size) {
                    done = true
                    continue
                }
                delay(BACKOFF_MS[backoffIndex])
                backoffIndex++
                continue
            }
            val code = body.int("code") ?: 0
            if (code == 0) {
                result = body
                done = true
                continue
            }

            val message = body.str("message") ?: body.str("msg") ?: "请求失败（code=$code）"
            val isRisk = code in RISK_CODES
            Timber.w("Bili request risk code=%s message=%s", code, message)

            if (isRisk && backoffIndex < BACKOFF_MS.size) {
                if (!mitigated) {
                    mitigated = true
                    ensureWarmedUp(force = true)
                }
                delay(BACKOFF_MS[backoffIndex])
                backoffIndex++
                continue
            }
            throw BiliApiException(message, code)
        }
        result
    }

    private suspend fun ensureWarmedUp(force: Boolean = false) {
        if (warmedUp && !force) return
        // 预热首页，收集 Set-Cookie
        executeGet(BiliEndpoints.HOME, emptyMap(), null, null)
        // 本地补全游客 buvid
        if (!cookies.containsKey("buvid3")) cookies["buvid3"] = generateBuvid3()
        if (!cookies.containsKey("buvid4")) cookies["buvid4"] = generateBuvid4()
        activateBuvid()
        warmedUp = true
    }

    private suspend fun ensureWbiKeys() {
        val now = System.currentTimeMillis()
        if (imgKeyUrl != null && subKeyUrl != null && now - wbiFetchedAt < WBI_TTL_MS) return
        val body = executeGet(BiliEndpoints.NAV, emptyMap(), null, null)?.body ?: return
        val wbi = body.obj("data")?.obj("wbi_img") ?: return
        imgKeyUrl = wbi.str("img_url")
        subKeyUrl = wbi.str("sub_url")
        wbiFetchedAt = now
    }

    private suspend fun activateBuvid() {
        val payload = buildJsonObject {
            put("3064", 1)
            put("39c8", "333.1387.fp.risk")
            put("3c43", buildJsonObject {
                put("adca", "Linux")
                put("bfe9", "")
            })
        }
        executePost(BiliEndpoints.ACTIVATE_BUVID, payload)
    }

    private fun generateBuvid3(): String {
        val uuid = UUID.randomUUID().toString().uppercase().replace("-", "")
        return "$uuid${(10000..99999).random()}infoc"
    }

    private fun generateBuvid4(): String =
        UUID.randomUUID().toString().uppercase().replace("-", "")

    private fun throttle() {
        val now = System.currentTimeMillis()
        val elapsed = now - lastRequestAt
        if (elapsed < MIN_REQUEST_INTERVAL_MS) {
            Thread.sleep(MIN_REQUEST_INTERVAL_MS - elapsed)
        }
        lastRequestAt = System.currentTimeMillis()
    }

    // ---------------------------------------------------------------------
    // HTTP 执行
    // ---------------------------------------------------------------------

    private data class RawResponse(val body: JsonObject?, val httpCode: Int)

    private fun executeGet(
        url: String,
        query: Map<String, String>,
        referer: String?,
        origin: String?
    ): RawResponse? {
        val builder = url.toHttpUrl().newBuilder()
        query.forEach { (key, value) -> builder.addQueryParameter(key, value) }

        val request = Request.Builder()
            .url(builder.build())
            .get()
            .header("Accept", "application/json")
            .header("User-Agent", BiliEndpoints.USER_AGENT)
            .header("Cookie", cookieHeader())
        if (referer != null) request.header("Referer", referer)
        if (origin != null) request.header("Origin", origin)

        client.newCall(request.build()).execute().use { response ->
            val setCookies = response.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) mergeCookies(setCookies)
            val body = response.body?.string()
            val parsed = runCatching { json.parseToJsonElement(body ?: "") as? JsonObject }.getOrNull()
            if (!response.isSuccessful) {
                Timber.w("Bili GET %s -> HTTP %s", url, response.code)
            }
            return RawResponse(parsed, response.code)
        }
    }

    private fun executePost(url: String, payload: JsonObject) {
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("Accept", "application/json")
            .header("User-Agent", BiliEndpoints.USER_AGENT)
            .header("Cookie", cookieHeader())
        client.newCall(request.build()).execute().use { response ->
            Timber.d("Bili activate buvid HTTP %s", response.code)
        }
    }

    private fun cookieHeader(): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun mergeCookies(setCookies: List<String>) {
        setCookies.forEach { entry ->
            val pair = entry.substringBefore(';')
            val eq = pair.indexOf('=')
            if (eq > 0) {
                cookies[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
            }
        }
    }
}
