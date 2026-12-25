package com.freelist.domain.model

/** 可登录的外部账号平台 */
enum class AccountPlatform(val key: String, val label: String) {
    XIMALAYA("ximalaya", "喜马拉雅"),
    BILIBILI("bilibili", "哔哩哔哩");

    companion object {
        fun fromKey(key: String?): AccountPlatform? = entries.firstOrNull { it.key == key }
    }
}

/** 账号登录态 */
data class AccountState(
    val platform: AccountPlatform,
    val loggedIn: Boolean = false,
    val uid: String? = null,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    /** password / sms / qr / cookie */
    val loginMethod: String? = null,
    val loggedInAt: Long? = null
) {
    val displayName: String
        get() = nickname?.takeIf { it.isNotBlank() } ?: uid?.let { "UID $it" } ?: "已登录"

    val methodLabel: String
        get() = when (loginMethod) {
            "password" -> "账号密码登录"
            "sms" -> "验证码登录"
            "qr" -> "扫码登录"
            "cookie" -> "Cookie 导入"
            else -> "已登录"
        }
}

/** 极验 v4（Geetest）滑块验证结果，部分平台发送短信前需要 */
data class SmsCaptcha(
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

/** 一次扫码登录票据 */
data class QrLoginTicket(
    val platform: AccountPlatform,
    /** 轮询用凭证 */
    val key: String,
    /** 二维码内容（用于本地生成二维码图片）；部分平台直接返回图片 */
    val content: String? = null,
    /** 平台直接返回的二维码图片（Base64 PNG） */
    val imageBase64: String? = null,
    val expiresInMs: Long = 180_000L
)

enum class QrLoginStatus { WAITING, SCANNED, CONFIRMED, EXPIRED, ERROR }

data class QrLoginPoll(
    val status: QrLoginStatus,
    val message: String? = null,
    val account: AccountState? = null
)