package com.freelist.domain.repository

import com.freelist.common.Result
import com.freelist.domain.model.AccountPlatform
import com.freelist.domain.model.AccountState
import com.freelist.domain.model.QrLoginPoll
import com.freelist.domain.model.QrLoginTicket
import com.freelist.domain.model.SmsCaptcha
import kotlinx.coroutines.flow.Flow

/**
 * 外部平台账号仓库：喜马拉雅 / 哔哩哔哩 登录、登录态持久化与退出。
 *
 * - 账号密码登录、短信验证码登录、扫码登录
 * - 扫码登录通过 [createQrTicket] + 轮询 [pollQr] 完成，成功后自动落库凭据
 * - 也支持粘贴 Cookie 手动导入（兜底方式）
 * - 凭据仅保存在本机 DataStore，不主动上传任何服务器（用户开启坚果云同步时随备份上传）
 */
interface AccountRepository {

    fun observeAccount(platform: AccountPlatform): Flow<AccountState>

    fun observeAllAccounts(): Flow<List<AccountState>>

    /** 发送短信验证码；喜马拉雅需要先完成极验滑块（[captcha]） */
    suspend fun sendSmsCode(platform: AccountPlatform, phone: String, captcha: SmsCaptcha? = null): Result<Unit>

    /** 账号密码登录（账号为手机号 / 邮箱 / 用户名） */
    suspend fun loginWithPassword(platform: AccountPlatform, account: String, password: String): Result<AccountState>

    /** 短信验证码登录 */
    suspend fun loginWithSms(platform: AccountPlatform, phone: String, code: String): Result<AccountState>

    /** 创建扫码登录票据（二维码内容或图片） */
    suspend fun createQrTicket(platform: AccountPlatform): Result<QrLoginTicket>

    /** 轮询扫码状态；CONFIRMED 时会保存登录态并返回 account */
    suspend fun pollQr(platform: AccountPlatform, key: String): Result<QrLoginPoll>

    /** 粘贴 Cookie / 登录信息导入 */
    suspend fun importCookie(platform: AccountPlatform, raw: String): Result<AccountState>

    suspend fun logout(platform: AccountPlatform)
}