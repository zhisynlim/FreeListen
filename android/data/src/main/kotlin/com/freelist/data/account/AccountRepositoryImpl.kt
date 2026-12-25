package com.freelist.data.account

import com.freelist.common.AppError
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.core.network.bilibili.BiliApi
import com.freelist.core.network.bilibili.BiliLoginApi
import com.freelist.core.network.ximalaya.XmCaptcha
import com.freelist.core.network.ximalaya.XimalayaLoginApi
import com.freelist.core.network.ximalaya.XmQrState
import com.freelist.data.ximalaya.XimalayaCredentialStore
import com.freelist.domain.model.AccountPlatform
import com.freelist.domain.model.AccountState
import com.freelist.domain.model.QrLoginPoll
import com.freelist.domain.model.QrLoginStatus
import com.freelist.domain.model.QrLoginTicket
import com.freelist.domain.model.SmsCaptcha
import com.freelist.domain.repository.AccountRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AccountRepositoryImpl @Inject constructor(
    private val ximalayaLoginApi: XimalayaLoginApi,
    private val biliLoginApi: BiliLoginApi,
    private val biliApi: BiliApi,
    private val ximalayaCredentialStore: XimalayaCredentialStore,
    private val biliCredentialStore: BiliCredentialStore,
    private val metaStore: AccountMetaStore
) : AccountRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        // 启动时把本机已保存的 B 站登录 Cookie 注入内容接口客户端
        scope.launch {
            runCatching { biliCredentialStore.get()?.let { biliApi.applyLoginCookies(it.cookieMap) } }
        }
    }

    override fun observeAccount(platform: AccountPlatform): Flow<AccountState> = when (platform) {
        AccountPlatform.XIMALAYA -> combine(
            ximalayaCredentialStore.credential,
            metaStore.observe(platform.key)
        ) { cred, meta -> stateOf(platform, cred != null, cred?.uid, meta) }

        AccountPlatform.BILIBILI -> combine(
            biliCredentialStore.credential,
            metaStore.observe(platform.key)
        ) { cred, meta -> stateOf(platform, cred != null, cred?.uid, meta) }
    }

    override fun observeAllAccounts(): Flow<List<AccountState>> = combine(
        observeAccount(AccountPlatform.XIMALAYA),
        observeAccount(AccountPlatform.BILIBILI)
    ) { xm, bili -> listOf(xm, bili) }

    // ---------------------------------------------------------------------
    // 短信验证码
    // ---------------------------------------------------------------------

    override suspend fun sendSmsCode(
        platform: AccountPlatform,
        phone: String,
        captcha: SmsCaptcha?
    ): Result<Unit> =
        when (platform) {
            AccountPlatform.XIMALAYA -> {
                val xmCaptcha = captcha?.let {
                    XmCaptcha(
                        captchaId = it.captchaId,
                        lotNumber = it.lotNumber,
                        passToken = it.passToken,
                        genTime = it.genTime,
                        captchaOutput = it.captchaOutput
                    )
                }
                val r = ximalayaLoginApi.sendSms(phone, xmCaptcha)
                if (r.success) Result.Success(Unit) else Result.Failure(AppError.Remote(r.message ?: "验证码发送失败"))
            }

            AccountPlatform.BILIBILI -> {
                val r = biliLoginApi.sendSms(phone)
                if (r.success) Result.Success(Unit) else Result.Failure(AppError.Remote(r.message ?: "验证码发送失败"))
            }
        }

    // ---------------------------------------------------------------------
    // 账号密码 / 验证码登录
    // ---------------------------------------------------------------------

    override suspend fun loginWithPassword(
        platform: AccountPlatform,
        account: String,
        password: String
    ): Result<AccountState> = when (platform) {
        AccountPlatform.XIMALAYA -> {
            val r = ximalayaLoginApi.loginWithPassword(account, password)
            Result.Failure(AppError.Remote(r.message ?: "账号密码登录失败"))
        }

        AccountPlatform.BILIBILI -> {
            val r = biliLoginApi.loginWithPassword(account, password)
            if (r.success) saveBiliLogin(r.cookies, "password")
            else Result.Failure(AppError.Remote(r.message ?: "账号密码登录失败"))
        }
    }

    override suspend fun loginWithSms(
        platform: AccountPlatform,
        phone: String,
        code: String
    ): Result<AccountState> = when (platform) {
        AccountPlatform.XIMALAYA -> {
            val r = ximalayaLoginApi.loginWithSms(phone, code)
            val token = r.token
            if (r.success && !token.isNullOrBlank()) {
                val device = r.deviceId ?: ("sms" + System.currentTimeMillis().toString(16))
                ximalayaCredentialStore.saveDirect(token, device)
                metaStore.save(
                    AccountPlatform.XIMALAYA.key,
                    AccountMeta(loginMethod = "sms", loggedInAt = System.currentTimeMillis())
                )
                Result.Success(
                    stateOf(
                        AccountPlatform.XIMALAYA,
                        true,
                        token.substringBefore("&"),
                        metaStore.get(AccountPlatform.XIMALAYA.key)
                    )
                )
            } else {
                Result.Failure(AppError.Remote(r.message ?: "验证码登录失败"))
            }
        }

        AccountPlatform.BILIBILI -> {
            val r = biliLoginApi.loginWithSms(phone, code)
            if (r.success) saveBiliLogin(r.cookies, "sms")
            else Result.Failure(AppError.Remote(r.message ?: "验证码登录失败"))
        }
    }

    // ---------------------------------------------------------------------
    // 扫码登录
    // ---------------------------------------------------------------------

    override suspend fun createQrTicket(platform: AccountPlatform): Result<QrLoginTicket> = try {
        when (platform) {
            AccountPlatform.BILIBILI -> {
                val ticket = biliLoginApi.createQr()
                Result.Success(
                    QrLoginTicket(
                        platform = platform,
                        key = ticket.key,
                        content = ticket.url,
                        expiresInMs = 180_000L
                    )
                )
            }

            AccountPlatform.XIMALAYA -> {
                val ticket = ximalayaLoginApi.createQr()
                Result.Success(
                    QrLoginTicket(
                        platform = platform,
                        key = ticket.qrId,
                        imageBase64 = ticket.imageBase64,
                        expiresInMs = 180_000L
                    )
                )
            }
        }
    } catch (t: Throwable) {
        Result.Failure(AppError.Remote(t.message ?: "获取登录二维码失败"))
    }

    override suspend fun pollQr(platform: AccountPlatform, key: String): Result<QrLoginPoll> =
        runCatching {
            when (platform) {
                AccountPlatform.BILIBILI -> pollBiliQr(key)
                AccountPlatform.XIMALAYA -> pollXimalayaQr(key)
            }
        }.getOrElse { t ->
            Result.Failure(AppError.Remote(t.message ?: "扫码状态查询失败"))
        }

    private suspend fun pollBiliQr(key: String): Result<QrLoginPoll> {
        val poll = biliLoginApi.pollQr(key)
        return when (poll.status) {
            0 -> {
                val saved = saveBiliLogin(poll.cookies, "qr")
                when (saved) {
                    is Result.Success -> Result.Success(
                        QrLoginPoll(QrLoginStatus.CONFIRMED, account = saved.data)
                    )

                    is Result.Failure -> Result.Success(
                        QrLoginPoll(QrLoginStatus.ERROR, message = saved.error.displayMessage())
                    )
                }
            }

            86101 -> Result.Success(QrLoginPoll(QrLoginStatus.WAITING))
            86090 -> Result.Success(QrLoginPoll(QrLoginStatus.SCANNED))
            86038 -> Result.Success(QrLoginPoll(QrLoginStatus.EXPIRED, message = "二维码已失效，请刷新"))
            else -> Result.Success(
                QrLoginPoll(QrLoginStatus.ERROR, message = poll.message ?: "扫码登录失败（${poll.status}）")
            )
        }
    }

    private suspend fun pollXimalayaQr(key: String): Result<QrLoginPoll> {
        val poll = ximalayaLoginApi.pollQr(key)
        return when (poll.state) {
            XmQrState.WAITING -> Result.Success(QrLoginPoll(QrLoginStatus.WAITING))
            XmQrState.SCANNED -> Result.Success(QrLoginPoll(QrLoginStatus.SCANNED))
            XmQrState.EXPIRED -> Result.Success(QrLoginPoll(QrLoginStatus.EXPIRED, message = "二维码已失效，请刷新"))
            XmQrState.CONFIRMED -> {
                val token = poll.token
                if (token.isNullOrBlank()) {
                    Result.Success(QrLoginPoll(QrLoginStatus.WAITING))
                } else {
                    val device = poll.deviceId ?: ("qr" + System.currentTimeMillis().toString(16))
                    ximalayaCredentialStore.saveDirect(token, device)
                    metaStore.save(
                        AccountPlatform.XIMALAYA.key,
                        AccountMeta(loginMethod = "qr", loggedInAt = System.currentTimeMillis())
                    )
                    val state = stateOf(
                        AccountPlatform.XIMALAYA,
                        true,
                        token.substringBefore("&"),
                        metaStore.get(AccountPlatform.XIMALAYA.key)
                    )
                    Result.Success(QrLoginPoll(QrLoginStatus.CONFIRMED, account = state))
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // Cookie 导入
    // ---------------------------------------------------------------------

    override suspend fun importCookie(platform: AccountPlatform, raw: String): Result<AccountState> {
        val text = raw.trim()
        if (text.isEmpty()) return Result.Failure(AppError.Remote("请粘贴登录信息"))

        return when (platform) {
            AccountPlatform.XIMALAYA -> try {
                val cred = ximalayaCredentialStore.save(text)
                metaStore.save(
                    AccountPlatform.XIMALAYA.key,
                    AccountMeta(loginMethod = "cookie", loggedInAt = System.currentTimeMillis())
                )
                Result.Success(
                    stateOf(
                        AccountPlatform.XIMALAYA,
                        true,
                        cred.uid,
                        metaStore.get(AccountPlatform.XIMALAYA.key)
                    )
                )
            } catch (e: IllegalArgumentException) {
                Result.Failure(AppError.Remote(e.message ?: "登录信息格式不正确"))
            }

            AccountPlatform.BILIBILI -> {
                val map = parseCookiePairs(text)
                val sess = map["SESSDATA"]
                val dede = map["DedeUserID"]
                if (sess.isNullOrBlank() || dede.isNullOrBlank()) {
                    Result.Failure(AppError.Remote("未识别到 SESSDATA / DedeUserID，请粘贴哔哩哔哩完整 Cookie"))
                } else {
                    saveBiliLogin(map, "cookie")
                }
            }
        }
    }

    override suspend fun logout(platform: AccountPlatform) {
        when (platform) {
            AccountPlatform.XIMALAYA -> ximalayaCredentialStore.clear()
            AccountPlatform.BILIBILI -> {
                biliCredentialStore.clear()
                biliApi.clearLoginCookies()
            }
        }
        metaStore.clear(platform.key)
    }

    // ---------------------------------------------------------------------
    // 内部
    // ---------------------------------------------------------------------

    private suspend fun saveBiliLogin(cookies: Map<String, String>, method: String): Result<AccountState> {
        val sess = cookies["SESSDATA"]?.takeIf { it.isNotBlank() }
        val dede = cookies["DedeUserID"]?.takeIf { it.isNotBlank() }
        if (sess == null || dede == null) {
            return Result.Failure(AppError.Remote("登录凭据不完整（缺少 SESSDATA / DedeUserID），请重试"))
        }
        val credential = BiliCredential(
            uid = dede,
            sessData = sess,
            biliJct = cookies["bili_jct"].orEmpty(),
            dedeUserId = dede
        )
        biliCredentialStore.save(credential)
        biliApi.applyLoginCookies(credential.cookieMap)

        val nav = runCatching { biliLoginApi.fetchNav(credential.cookieMap) }.getOrNull()
        val meta = AccountMeta(
            nickname = nav?.uname,
            avatarUrl = nav?.face,
            loginMethod = method,
            loggedInAt = System.currentTimeMillis()
        )
        metaStore.save(AccountPlatform.BILIBILI.key, meta)
        return Result.Success(
            stateOf(AccountPlatform.BILIBILI, true, credential.uid, metaStore.get(AccountPlatform.BILIBILI.key))
        )
    }

    private fun stateOf(
        platform: AccountPlatform,
        loggedIn: Boolean,
        uid: String?,
        meta: AccountMeta
    ): AccountState = AccountState(
        platform = platform,
        loggedIn = loggedIn,
        uid = uid,
        nickname = if (loggedIn) meta.nickname else null,
        avatarUrl = if (loggedIn) meta.avatarUrl else null,
        loginMethod = if (loggedIn) meta.loginMethod else null,
        loggedInAt = if (loggedIn) meta.loggedInAt else null
    )

    /** 解析浏览器复制的 Cookie 字符串（`k=v; k2=v2` 或每行一个 `k=v`） */
    private fun parseCookiePairs(raw: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        raw.split(';', '\n', '\r').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val key = part.substring(0, eq).trim()
                val value = part.substring(eq + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) result[key] = value
            }
        }
        return result
    }
}