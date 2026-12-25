package com.freelist.core.network.bilibili

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.security.KeyFactory
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton

/** 扫码登录票据：key 用于轮询，url 用于本地生成二维码 */
data class BiliQrTicket(val key: String, val url: String)

/** 扫码轮询结果：status 对应 data.code（0 成功 / 86101 未扫码 / 86090 已扫码待确认 / 86038 已失效） */
data class BiliQrPollResult(
    val status: Int,
    val message: String?,
    val cookies: Map<String, String> = emptyMap()
)

data class BiliLoginResult(
    val success: Boolean,
    val message: String? = null,
    val cookies: Map<String, String> = emptyMap()
)

data class BiliNavUser(val mid: String, val uname: String, val face: String?)

/**
 * B 站网页端 Passport 登录客户端。
 *
 * - 扫码登录：/x/passport-login/web/qrcode/generate + /qrcode/poll（无需验证码，推荐）
 * - 账号密码登录：RSA 加密密码后提交 /x/passport-login/web/login（可能触发极客验证）
 * - 短信验证码登录：/sms/send + /login/sms（可能触发极客验证）
 */
@Singleton
class BiliLoginApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json
) {

    private val sessionCookies = mutableMapOf<String, String>()

    private companion object {
        const val PASSPORT = "https://passport.bilibili.com"
        const val REFERER = "https://www.bilibili.com/"
        const val PASSPORT_REFERER = "https://passport.bilibili.com/login"
        val AUTH_COOKIE_KEYS = listOf("SESSDATA", "bili_jct", "DedeUserID", "DedeUserID__ckMd5", "sid")
    }

    // ---------------------------------------------------------------------
    // 扫码登录
    // ---------------------------------------------------------------------

    suspend fun createQr(): BiliQrTicket = withContext(Dispatchers.IO) {
        val body = get("$PASSPORT/x/passport-login/web/qrcode/generate?source=main-fe-header", PASSPORT_REFERER)
        val code = body?.int("code") ?: -1
        val data = body?.obj("data")
        val key = data?.str("qrcode_key")
        val url = data?.str("url")
        if (code != 0 || key == null || url == null) {
            throw BiliApiException(body?.str("message") ?: "获取登录二维码失败", code)
        }
        BiliQrTicket(key = key, url = url)
    }

    suspend fun pollQr(key: String): BiliQrPollResult = withContext(Dispatchers.IO) {
        val url = "$PASSPORT/x/passport-login/web/qrcode/poll?qrcode_key=$key&source=main-fe-header"
        val response = execute(Request.Builder().url(url).get().headers(), PASSPORT_REFERER)
        val data = response.body?.obj("data")
        val status = data?.int("code") ?: -1
        val message = data?.str("message")
        val cookies = if (status == 0) {
            val collected = authCookies().toMutableMap()
            // 兜底：成功响应里的 data.url 也带有 SESSDATA 等参数
            data?.str("url")?.let { mergeFromUrl(it, collected) }
            collected
        } else {
            emptyMap()
        }
        BiliQrPollResult(status = status, message = message, cookies = cookies)
    }

    // ---------------------------------------------------------------------
    // 账号密码登录（RSA 加密）
    // ---------------------------------------------------------------------

    suspend fun loginWithPassword(account: String, password: String): BiliLoginResult =
        withContext(Dispatchers.IO) {
            if (account.isBlank() || password.isBlank()) {
                return@withContext BiliLoginResult(false, "请输入账号和密码")
            }
            val keyBody = get("$PASSPORT/x/passport-login/web/key?main_version=3", PASSPORT_REFERER)
            val hash = keyBody?.obj("data")?.str("hash")
            val pem = keyBody?.obj("data")?.str("key")
            if (hash == null || pem == null) {
                return@withContext BiliLoginResult(false, "获取加密公钥失败，请稍后重试")
            }
            val encrypted = runCatching { rsaEncrypt(hash + password, pem) }.getOrNull()
                ?: return@withContext BiliLoginResult(false, "密码加密失败")

            val form = FormBody.Builder()
                .add("username", account.trim())
                .add("password", encrypted)
                .add("source", "main-fe-header")
                .add("go_url", "https://www.bilibili.com/")
                .add("from_spm_id", "")
                .build()
            val result = postForm("$PASSPORT/x/passport-login/web/login", form)
            interpretLoginResponse(result)
        }

    // ---------------------------------------------------------------------
    // 短信验证码登录
    // ---------------------------------------------------------------------

    suspend fun sendSms(phone: String): BiliLoginResult = withContext(Dispatchers.IO) {
        if (phone.isBlank()) return@withContext BiliLoginResult(false, "请输入手机号")
        val form = FormBody.Builder()
            .add("cid", "1")
            .add("tel", phone.trim())
            .add("source", "main-fe-header")
            .add("token", "")
            .add("platform", "web")
            .build()
        val body = postForm("$PASSPORT/x/passport-login/web/sms/send", form)
        val code = body?.int("code") ?: -1
        if (code == 0) BiliLoginResult(true, "验证码已发送")
        else BiliLoginResult(false, friendlyError(code, body?.str("message")))
    }

    suspend fun loginWithSms(phone: String, codeText: String): BiliLoginResult = withContext(Dispatchers.IO) {
        if (phone.isBlank() || codeText.isBlank()) {
            return@withContext BiliLoginResult(false, "请输入手机号和验证码")
        }
        val form = FormBody.Builder()
            .add("cid", "1")
            .add("tel", phone.trim())
            .add("code", codeText.trim())
            .add("source", "main-fe-header")
            .add("platform", "web")
            .build()
        val body = postForm("$PASSPORT/x/passport-login/web/login/sms", form)
        interpretLoginResponse(body)
    }

    // ---------------------------------------------------------------------
    // 登录用户信息
    // ---------------------------------------------------------------------

    suspend fun fetchNav(extraCookies: Map<String, String>): BiliNavUser? = withContext(Dispatchers.IO) {
        val cookieHeader = (sessionCookies + extraCookies).entries.joinToString("; ") { "${it.key}=${it.value}" }
        val request = Request.Builder()
            .url("https://api.bilibili.com/x/web-interface/nav")
            .get()
            .header("User-Agent", BiliEndpoints.USER_AGENT)
            .header("Referer", REFERER)
            .header("Cookie", cookieHeader)
            .build()
        runCatching {
            client.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val body = json.parseToJsonElement(text) as? JsonObject ?: return@use null
                val data = body.obj("data") ?: return@use null
                val mid = data.long("mid")?.takeIf { it > 0 }?.toString()
                val uname = data.str("uname")
                if (mid == null || uname == null) null
                else BiliNavUser(mid = mid, uname = uname, face = data.str("face"))
            }
        }.getOrNull()
    }

    // ---------------------------------------------------------------------
    // 解析与 HTTP
    // ---------------------------------------------------------------------

    private fun interpretLoginResponse(body: JsonObject?): BiliLoginResult {
        val code = body?.int("code") ?: -1
        if (code == 0) {
            val cookies = authCookies()
            if (cookies["SESSDATA"].isNullOrBlank()) {
                return BiliLoginResult(false, "登录响应缺少凭据，请稍后重试")
            }
            return BiliLoginResult(true, null, cookies)
        }
        return BiliLoginResult(false, friendlyError(code, body?.str("message")))
    }

    private fun friendlyError(code: Int, rawMessage: String?): String = when (code) {
        -105 -> "哔哩哔哩要求完成滑块验证码（极客验证），网页接口暂不支持，请改用扫码登录"
        -629 -> "账号或密码错误次数过多，请稍后再试或改用扫码登录"
        -400 -> rawMessage ?: "请求参数有误，请检查输入"
        -626 -> "账号不存在"
        -627 -> "账号或密码错误"
        -653 -> "账号已被封禁"
        else -> rawMessage?.takeIf { it.isNotBlank() } ?: "登录失败（code=$code）"
    }

    private fun rsaEncrypt(plain: String, pem: String): String {
        val cleaned = pem
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replace("\\n", "")
            .replace(Regex("\\s"), "")
        val keyBytes = Base64.decode(cleaned, Base64.DEFAULT)
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, publicKey)
        return Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun get(url: String, referer: String): JsonObject? = execute(Request.Builder().url(url).get().headers(), referer).body

    private fun postForm(url: String, form: FormBody): JsonObject? =
        execute(Request.Builder().url(url).post(form).headers(), PASSPORT_REFERER).body

    /** 表单 POST 的 Content-Type 由 FormBody 自带；headers() 只补通用头 */
    private fun Request.Builder.headers(): Request.Builder = this
        .header("User-Agent", BiliEndpoints.USER_AGENT)
        .header("Accept", "application/json, text/plain, */*")
        .header("Referer", PASSPORT_REFERER)
        .header("Origin", "https://www.bilibili.com")
        .header("Cookie", cookieHeader())

    private data class Raw(val body: JsonObject?)

    private fun execute(builder: Request.Builder, referer: String): Raw {
        val request = builder.header("Referer", referer).build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                response.headers("Set-Cookie").forEach { mergeCookie(it) }
                val text = response.body?.string().orEmpty()
                val parsed = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                if (parsed == null) Timber.w("Bili login HTTP %s: %s", response.code, text.take(120))
                Raw(parsed)
            }
        }.getOrElse {
            Timber.w(it, "Bili login request failed: %s", request.url)
            Raw(null)
        }
    }

    private fun cookieHeader(): String =
        sessionCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun mergeCookie(setCookie: String) {
        val pair = setCookie.substringBefore(';')
        val eq = pair.indexOf('=')
        if (eq > 0) sessionCookies[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
    }

    private fun authCookies(): Map<String, String> =
        AUTH_COOKIE_KEYS.mapNotNull { key -> sessionCookies[key]?.let { key to it } }.toMap()

    private fun mergeFromUrl(url: String, target: MutableMap<String, String>) {
        val parsed = url.toHttpUrlOrNull() ?: return
        AUTH_COOKIE_KEYS.forEach { key ->
            if (target[key].isNullOrBlank()) {
                parsed.queryParameter(key)?.takeIf { it.isNotBlank() }?.let { target[key] = it }
            }
        }
    }
}
