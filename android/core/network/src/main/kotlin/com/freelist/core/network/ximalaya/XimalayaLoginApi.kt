package com.freelist.core.network.ximalaya

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class XmQrTicket(val qrId: String, val imageBase64: String)

enum class XmQrState { WAITING, SCANNED, CONFIRMED, EXPIRED }

data class XmQrPollResult(
    val state: XmQrState,
    val message: String? = null,
    val token: String? = null,
    val deviceId: String? = null
)

data class XmLoginResult(
    val success: Boolean,
    val message: String? = null,
    val token: String? = null,
    val deviceId: String? = null
)

/** 极验 v4（Geetest）验证结果，由 WebView 完成滑块验证后回传 */
data class XmCaptcha(
    val captchaId: String,
    val lotNumber: String,
    val passToken: String,
    val genTime: String,
    val captchaOutput: String
) {
    fun toFieldMap(): Map<String, String> = mapOf(
        "captcha_id" to captchaId,
        "lot_number" to lotNumber,
        "pass_token" to passToken,
        "gen_time" to genTime,
        "captcha_output" to captchaOutput
    )
}

/** 短信验证码发送结果（challengeId 用于绑定后续的验证码校验） */
data class XmSmsSendResult(
    val success: Boolean,
    val challengeId: String? = null,
    val retryAfterSeconds: Int = 180,
    val expiresInSeconds: Int = 600,
    val message: String? = null
)

/**
 * 喜马拉雅登录客户端：
 *
 * 1. 手机号 + 短信验证码登录（参考开源项目 XMGO 的 xmly_login 实现，移植自 xmly/login.py）：
 *    - GET  https://passport.ximalaya.com/mobile/nonce/{ts}
 *    - POST https://passport.ximalaya.com/mobile/sms/v3/send        （手机号 RSA 加密 + 极验 fdsOtp + signature）
 *    - POST https://passport.ximalaya.com/mobile/sms/v2/verify       （换取 bizKey / smsKey）
 *    - POST https://passport.ximalaya.com/mobile/login/quick/v2     （换取 uid + token）
 *    发送短信前必须完成官方极验 v4 滑块（由界面层 WebView 完成，captcha_id 固定）。
 *
 * 2. 网页扫码登录（passport.ximalaya.com/web/qrCode/gen + check）。
 *
 * 3. 账号密码登录：喜马拉雅未开放网页密码登录接口，返回明确提示。
 */
@Singleton
class XimalayaLoginApi @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json
) {

    private data class PendingSms(
        val id: String,
        val encryptedMobile: String,
        val deviceId: String,
        val expiresAt: Long,
        var attempts: Int = 0
    )

    private val cookies = mutableMapOf<String, String>()
    private val lastSmsAt = mutableMapOf<String, Long>()
    private val usedLots = mutableMapOf<String, Long>()
    private var pendingSms: PendingSms? = null

    /** 短信登录使用的设备标识（与 Cookie 登录的 1&_device 同格式） */
    private val smsDeviceId: String = UUID.randomUUID().toString()
    private val secureRandom = SecureRandom()

    private companion object {
        const val PASSPORT = "https://passport.ximalaya.com"
        const val REFERER = "https://www.ximalaya.com/"
        const val UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        /** 喜马拉雅 App 登录接口使用的 UA（参考 XMGO） */
        const val SMS_UA = "ting_9.5.1(M2102J2SC,Android31)"

        const val CAPTCHA_ID = "3723312ce42a04b5c0b40e605a882037"
        const val SIGN_SALT =
            "MOBILE-V1-PRODUCT-7D74899B338B4F348E2383970CC09991E8E8D8F2BC744EF0BEE94D76D718C089"
        const val RSA_MODULUS_HEX =
            "9585a4773abeecb949701d49762f2dfab9599ba19dfe1e1a2fa200e32e0444f426da528912" +
                "d9ea8669515f6f1014c454e1343b97abf7c10fe49d520a6999c66b230e0730c3f8" +
                "02d136a892501ff2b13d699b5c7ecbbfef428ac36d3d83a5bd627f18746a7fdc77" +
                "4c12a38de2760a3b95c653c10d7eb7f84722976251f649556b"
        const val RSA_EXPONENT = 65537L

        const val SMS_COOLDOWN_MS = 180_000L
        const val SMS_EXPIRE_MS = 600_000L
        const val LOT_REUSE_WINDOW_MS = 600_000L
        const val MAX_VERIFY_ATTEMPTS = 5

        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val FIELD_REGEX = Regex("^[\\x21-\\x7e]{1,8192}$")
        val PHONE_REGEX = Regex("^\\+?[0-9]{6,18}$")
    }

    // ---------------------------------------------------------------------
    // 网页扫码登录
    // ---------------------------------------------------------------------

    suspend fun createQr(): XmQrTicket = withContext(Dispatchers.IO) {
        val body = get("$PASSPORT/web/qrCode/gen?level=L")
        val qrId = body?.str("qrId")
        val img = body?.str("img")
        if (qrId == null || img == null) {
            throw IllegalStateException(body?.str("msg")?.takeIf { it.isNotBlank() } ?: "获取登录二维码失败")
        }
        XmQrTicket(qrId = qrId, imageBase64 = img)
    }

    suspend fun pollQr(qrId: String): XmQrPollResult = withContext(Dispatchers.IO) {
        val body = get("$PASSPORT/web/qrCode/check/$qrId/${System.currentTimeMillis()}")
        val token = cookies["1&_token"]?.takeIf { it.isNotBlank() }
        if (token != null) {
            val device = parseDeviceId(cookies["1&_device"]) ?: generateDeviceHex()
            return@withContext XmQrPollResult(XmQrState.CONFIRMED, token = token, deviceId = device)
        }
        val ret = body?.str("ret")?.toIntOrNull() ?: -1
        val msg = body?.str("msg")
        when (ret) {
            0, 200 -> {
                // 部分账号会延迟下发 Cookie，交给上层继续轮询一次；没有 token 时继续等待
                XmQrPollResult(XmQrState.CONFIRMED, message = msg ?: "请在手机上确认登录")
            }
            32000 -> XmQrPollResult(XmQrState.WAITING, message = msg)
            32001 -> XmQrPollResult(XmQrState.EXPIRED, message = msg ?: "二维码已失效")
            32002, 32003 -> XmQrPollResult(XmQrState.SCANNED, message = msg)
            else -> XmQrPollResult(XmQrState.WAITING, message = msg)
        }
    }

    // ---------------------------------------------------------------------
    // 短信验证码登录（手机号 + 极验 v4）
    // ---------------------------------------------------------------------

    /** 距离下次可发送短信的剩余秒数（同一手机号 180 秒冷却） */
    fun smsCooldownSeconds(phone: String): Int {
        val last = lastSmsAt[phoneKey(phone)] ?: return 0
        val remaining = SMS_COOLDOWN_MS - (System.currentTimeMillis() - last)
        return if (remaining > 0) ((remaining + 999) / 1000).toInt() else 0
    }

    /**
     * 发送短信验证码。[captcha] 必须是由极验 v4 WebView 完成滑块验证后的结果。
     */
    suspend fun sendSms(phone: String, captcha: XmCaptcha?): XmSmsSendResult = withContext(Dispatchers.IO) {
        val mobile = phone.trim()
        if (!PHONE_REGEX.matches(mobile)) {
            return@withContext XmSmsSendResult(false, message = "手机号格式无效（6–18 位数字，可含国际区号 +）")
        }
        if (captcha == null) {
            return@withContext XmSmsSendResult(false, message = "请先完成安全验证")
        }
        val fields = captcha.toFieldMap()
        if (fields.values.any { !FIELD_REGEX.matches(it) } || captcha.captchaId.lowercase(Locale.ROOT) != CAPTCHA_ID) {
            return@withContext XmSmsSendResult(false, message = "安全验证字段无效，请重新完成验证")
        }
        val lot = sha256Hex(captcha.lotNumber)
        val now = System.currentTimeMillis()
        usedLots.entries.removeAll { now - it.value >= LOT_REUSE_WINDOW_MS }
        if (usedLots.containsKey(lot)) {
            return@withContext XmSmsSendResult(false, message = "本次安全验证已使用，请重新完成验证")
        }
        if (now - (lastSmsAt[phoneKey(mobile)] ?: 0L) < SMS_COOLDOWN_MS) {
            return@withContext XmSmsSendResult(
                false,
                message = "请在 ${smsCooldownSeconds(mobile)} 秒后重新发送短信"
            )
        }
        if (usedLots.size >= 128) usedLots.clear()

        return@withContext try {
            val encrypted = encryptMobile(mobile)
            val nonce = fetchNonce(smsDeviceId)
            val fdsOtp = buildJsonObject {
                put("captcha_id", captcha.captchaId)
                put("lot_number", captcha.lotNumber)
                put("pass_token", captcha.passToken)
                put("gen_time", captcha.genTime)
                put("captcha_output", captcha.captchaOutput)
            }.toString()
            val values = mapOf(
                "mobile" to encrypted,
                "sendType" to "1",
                "biz" to "1",
                "nonce" to nonce,
                "fdsOtp" to fdsOtp
            )
            // 每次真正发出 POST 都开始新的冷却，并记录该次验证已消费
            lastSmsAt[phoneKey(mobile)] = System.currentTimeMillis()
            usedLots[lot] = System.currentTimeMillis()
            pendingSms = null
            val response = postJson("mobile/sms/v3/send", smsDeviceId, values)
            checkRet(response, "发送短信")
            val challengeId = generateChallengeId()
            pendingSms = PendingSms(
                id = challengeId,
                encryptedMobile = encrypted,
                deviceId = smsDeviceId,
                expiresAt = System.currentTimeMillis() + SMS_EXPIRE_MS
            )
            XmSmsSendResult(
                success = true,
                challengeId = challengeId,
                retryAfterSeconds = 180,
                expiresInSeconds = 600
            )
        } catch (t: Throwable) {
            XmSmsSendResult(false, message = t.message ?: "验证码发送失败，请稍后重试")
        }
    }

    /** 校验短信验证码并完成登录，成功后返回 "uid&token" 与 deviceId */
    suspend fun loginWithSms(phone: String, code: String): XmLoginResult = withContext(Dispatchers.IO) {
        val pending = pendingSms
            ?: return@withContext XmLoginResult(false, "请先获取短信验证码")
        val smsCode = code.trim()
        if (!Regex("^[0-9]{4,8}$").matches(smsCode)) {
            return@withContext XmLoginResult(false, "短信验证码必须为 4 至 8 位数字")
        }
        if (pending.expiresAt < System.currentTimeMillis()) {
            pendingSms = null
            return@withContext XmLoginResult(false, "短信验证已过期，请重新发送")
        }
        try {
            val nonce1 = fetchNonce(pending.deviceId)
            pending.attempts++
            val verify = postJson(
                "mobile/sms/v2/verify",
                pending.deviceId,
                mapOf("mobile" to pending.encryptedMobile, "code" to smsCode, "nonce" to nonce1)
            )
            checkRet(verify, "验证码校验")
            val primary = verify["bizKey"].strContent()
            val key = if (primary == null || primary == "" || primary == "false" || primary == "0") {
                verify["smsKey"].strContent()
            } else {
                primary
            }
            if (key.isNullOrBlank() || key.length > 8192) {
                return@withContext XmLoginResult(false, "登录响应缺少有效短信密钥")
            }

            val nonce2 = fetchNonce(pending.deviceId)
            val login = postJson(
                "mobile/login/quick/v2",
                pending.deviceId,
                mapOf("mobile" to pending.encryptedMobile, "smsKey" to key, "nonce" to nonce2)
            )
            checkRet(login, "快捷登录")
            val nested = login["data"] as? JsonObject
            val uid = pickValue(login["uid"], nested?.get("uid"))
            val token = pickValue(login["token"], nested?.get("token"))
            if (uid == null || !Regex("^[1-9][0-9]{0,19}$").matches(uid) ||
                token == null || !Regex("^[A-Za-z0-9._~+/=\\-]{1,8192}$").matches(token)
            ) {
                return@withContext XmLoginResult(false, "登录响应缺少有效账号凭据")
            }
            pendingSms = null
            XmLoginResult(success = true, token = "$uid&$token", deviceId = pending.deviceId)
        } catch (t: Throwable) {
            if (pending.attempts >= MAX_VERIFY_ATTEMPTS) pendingSms = null
            XmLoginResult(false, t.message ?: "验证码登录失败，请稍后重试")
        }
    }

    suspend fun loginWithPassword(account: String, password: String): XmLoginResult =
        XmLoginResult(false, "喜马拉雅未开放账号密码登录接口，请使用「验证码登录」或「扫码登录」")

    // ---------------------------------------------------------------------
    // 登录协议内部实现（移植自 XMGO xmly_login.dart / xmly login.py）
    // ---------------------------------------------------------------------

    private suspend fun fetchNonce(deviceId: String): String {
        val body = requestJson(
            Request.Builder()
                .url("$PASSPORT/mobile/nonce/${System.currentTimeMillis()}")
                .get()
                .smsHeaders(deviceId)
                .build()
        ) ?: throw IllegalStateException("获取登录 nonce 失败，请检查网络")
        val retRaw = body["ret"].strContent()
        if (retRaw != null && retRaw != "0") {
            throw IllegalStateException("登录请求未成功（错误码 $retRaw）")
        }
        val nonce = body["nonce"].strContent()
        if (nonce.isNullOrEmpty() || nonce.length > 1024) {
            throw IllegalStateException("登录响应缺少有效 nonce")
        }
        return nonce
    }

    private suspend fun postJson(path: String, deviceId: String, values: Map<String, String>): JsonObject {
        val body = buildJsonObject {
            values.forEach { (k, v) -> put(k, JsonPrimitive(v)) }
            put("signature", JsonPrimitive(signature(values)))
        }
        return requestJson(
            Request.Builder()
                .url("$PASSPORT/$path")
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .smsHeaders(deviceId)
                .build()
        ) ?: throw IllegalStateException("登录服务返回无效数据")
    }

    private suspend fun requestJson(request: Request): JsonObject? = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("登录服务请求失败（HTTP ${response.code}）")
                }
                val text = response.body?.string().orEmpty()
                json.parseToJsonElement(text) as? JsonObject
            }
        }.getOrElse { t ->
            Timber.w(t, "Ximalaya login request failed: %s", request.url)
            if (t is IllegalStateException) throw t
            throw IllegalStateException("登录连接失败或超时：${t.message ?: "网络异常"}")
        }
    }

    private fun Request.Builder.smsHeaders(deviceId: String): Request.Builder {
        header("User-Agent", SMS_UA)
        header(
            "Cookie",
            "1&_device=android&$deviceId&9.5.1;channel=and-d10;impl=com.ximalaya.ting.android;" +
                "qimei36=;osversion=31;device_model=M2102J2SC;XIM=;net-mode=WIFI;manufacturer=Xiaomi;"
        )
        header("Accept", "application/json, text/plain, */*")
        header("Cookie2", "\$version=1")
        header("Content-Type", "application/json")
        return this
    }

    private fun checkRet(body: JsonObject, operation: String) {
        val raw = body["ret"].strContent()
        if (raw == null || !Regex("^-?[0-9]{1,9}$").matches(raw)) {
            throw IllegalStateException("登录响应状态无效")
        }
        if (raw != "0") {
            throw IllegalStateException("${operation}未成功（错误码 $raw），请重新验证")
        }
    }

    /** 签名：参数按 key 排序拼成 k=v& 并转大写，追加盐后取 SHA-1（小写 hex） */
    fun signature(values: Map<String, String>): String {
        val canonical = values.keys.sorted().joinToString("") { key -> "$key=${values[key]}&" }.uppercase(Locale.ROOT)
        return sha1Hex(canonical + SIGN_SALT)
    }

    /** 手机号 RSA/ECB/PKCS1Padding 加密（自行填充随机非零字节，公钥指数 65537） */
    private fun encryptMobile(mobile: String): String {
        val message = mobile.toByteArray(Charsets.UTF_8)
        val block = ByteArray(128)
        block[0] = 0
        block[1] = 2
        // PKCS#1 v1.5：0x00 || 0x02 || PS || 0x00 || M，总长 128 字节
        // PS 长度 = 128 - 3 - M，消息必须贴齐块尾，否则 arraycopy 会越界
        val padLength = 128 - 3 - message.size
        require(padLength >= 8) { "手机号过长" }
        val pad = ByteArray(padLength)
        secureRandom.nextBytes(pad)
        for (i in 0 until padLength) {
            val v = (pad[i].toInt() and 0xFF) % 255
            block[2 + i] = (v + 1).toByte()
        }
        block[2 + padLength] = 0
        System.arraycopy(message, 0, block, 3 + padLength, message.size)

        val value = BigInteger(1, block)
        val result = value.modPow(BigInteger.valueOf(RSA_EXPONENT), BigInteger(RSA_MODULUS_HEX, 16))
        val raw = result.toByteArray()
        val out = ByteArray(128)
        val copyLen = minOf(raw.size, 128)
        val srcStart = raw.size - copyLen
        System.arraycopy(raw, srcStart, out, 128 - copyLen, copyLen)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun generateChallengeId(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun phoneKey(phone: String): String = sha256Hex(phone.replaceFirst(Regex("^\\+"), ""))

    private fun sha1Hex(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun pickValue(primary: JsonElement?, fallback: JsonElement?): String? {
        val first = primary.strContent()
        if (first != null && first.isNotEmpty() && first != "false" && first != "0") return first
        return fallback.strContent()
    }

    private fun JsonElement?.strContent(): String? {
        val el = this ?: return null
        if (el is JsonNull) return null
        val content = (el as? JsonPrimitive)?.content ?: return null
        return content.takeIf { it.isNotBlank() && it != "null" }
    }

    // ---------------------------------------------------------------------
    // 网页扫码 / 通用 GET
    // ---------------------------------------------------------------------

    private fun get(url: String): JsonObject? {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", REFERER)
            .header("Cookie", cookieHeader())
            .build()
        return runCatching {
            client.newCall(request).execute().use { response ->
                response.headers("Set-Cookie").forEach { mergeCookie(it) }
                val text = response.body?.string().orEmpty()
                json.parseToJsonElement(text) as? JsonObject
            }
        }.getOrElse {
            Timber.w(it, "Ximalaya login request failed: %s", url)
            null
        }
    }

    private fun cookieHeader(): String =
        cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    private fun mergeCookie(setCookie: String) {
        val pair = setCookie.substringBefore(';')
        val eq = pair.indexOf('=')
        if (eq > 0) cookies[pair.substring(0, eq).trim()] = pair.substring(eq + 1).trim()
    }

    private fun parseDeviceId(raw: String?): String? {
        val value = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val parts = value.split("&")
        val candidate = if (parts.size > 1) parts[1] else parts[0]
        return candidate.takeIf { it.isNotBlank() && Regex("^[A-Za-z0-9_.:\\-]{4,128}$").matches(it) }
    }

    private fun generateDeviceHex(): String {
        val chars = "abcdef0123456789"
        return (1..32).map { chars.random() }.joinToString("")
    }
}

private fun JsonObject.str(key: String): String? {
    val element = this[key] ?: return null
    if (element is JsonNull) return null
    return (element as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it != "null" }
}