package com.freelist.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.domain.model.AccountPlatform
import com.freelist.domain.model.AccountState
import com.freelist.domain.model.QrLoginPoll
import com.freelist.domain.model.QrLoginStatus
import com.freelist.domain.model.QrLoginTicket
import com.freelist.domain.model.SmsCaptcha
import com.freelist.domain.repository.AccountRepository
import com.freelist.domain.repository.XimalayaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 账号页 UI 状态 */
data class AccountUiState(
    val ximalaya: AccountState = AccountState(AccountPlatform.XIMALAYA),
    val bilibili: AccountState = AccountState(AccountPlatform.BILIBILI),
    /** 登录请求进行中 */
    val isBusy: Boolean = false,
    /** 登录 / 登出结果提示 */
    val message: String? = null,
    val isError: Boolean = false,
    /** 短信验证码倒计时（秒），0 表示可发送 */
    val smsCountdown: Int = 0,
    /** 当前扫码票据 */
    val qrTicket: QrLoginTicket? = null,
    val qrStatus: QrLoginStatus? = null,
    val qrMessage: String? = null,
    val isQrLoading: Boolean = false
) {
    fun stateOf(platform: AccountPlatform): AccountState = when (platform) {
        AccountPlatform.XIMALAYA -> ximalaya
        AccountPlatform.BILIBILI -> bilibili
    }
}

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val ximalayaRepository: XimalayaRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(AccountUiState())
    val uiState: StateFlow<AccountUiState> = _uiState.asStateFlow()

    private var qrJob: Job? = null
    private var countdownJob: Job? = null

    init {
        viewModelScope.launch {
            accountRepository.observeAllAccounts().collect { list ->
                val xm = list.firstOrNull { it.platform == AccountPlatform.XIMALAYA } ?: AccountState(AccountPlatform.XIMALAYA)
                val bili = list.firstOrNull { it.platform == AccountPlatform.BILIBILI } ?: AccountState(AccountPlatform.BILIBILI)
                _uiState.update { it.copy(ximalaya = xm, bilibili = bili) }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------------
    // 账号密码登录
    // ---------------------------------------------------------------------

    fun loginWithPassword(platform: AccountPlatform, account: String, password: String) {
        if (account.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(message = "请填写账号和密码", isError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = accountRepository.loginWithPassword(platform, account.trim(), password)) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(isBusy = false, message = "登录成功，欢迎 ${result.data.displayName}", isError = false)
                    }
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 短信验证码登录
    // ---------------------------------------------------------------------

    fun sendSmsCode(platform: AccountPlatform, phone: String, captcha: SmsCaptcha? = null) {
        if (phone.isBlank()) {
            _uiState.update { it.copy(message = "请填写手机号", isError = true) }
            return
        }
        if (_uiState.value.smsCountdown > 0 || _uiState.value.isBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = accountRepository.sendSmsCode(platform, phone.trim(), captcha)) {
                is Result.Success -> {
                    _uiState.update { it.copy(isBusy = false, message = "验证码已发送，请查收短信", isError = false) }
                    startCountdown(if (platform == AccountPlatform.XIMALAYA) 180 else 60)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    private fun startCountdown(seconds: Int) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (second in seconds downTo 1) {
                _uiState.update { it.copy(smsCountdown = second) }
                delay(1_000)
            }
            _uiState.update { it.copy(smsCountdown = 0) }
        }
    }

    /** 极验验证失败/取消时向界面反馈 */
    fun notifyCaptchaError(message: String) {
        _uiState.update { it.copy(message = message, isError = true) }
    }

    fun loginWithSms(platform: AccountPlatform, phone: String, code: String) {
        if (phone.isBlank() || code.isBlank()) {
            _uiState.update { it.copy(message = "请填写手机号和验证码", isError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = accountRepository.loginWithSms(platform, phone.trim(), code.trim())) {
                is Result.Success -> {
                    _uiState.update {
                        it.copy(isBusy = false, message = "登录成功，欢迎 ${result.data.displayName}", isError = false)
                    }
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 扫码登录
    // ---------------------------------------------------------------------

    /** 创建（刷新）二维码并开始每 2 秒轮询扫码状态 */
    fun startQrLogin(platform: AccountPlatform) {
        qrJob?.cancel()
        qrJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    qrTicket = null,
                    qrStatus = null,
                    qrMessage = null,
                    isQrLoading = true,
                    isError = false
                )
            }
            when (val ticketResult = accountRepository.createQrTicket(platform)) {
                is Result.Failure -> {
                    _uiState.update {
                        it.copy(
                            isQrLoading = false,
                            qrStatus = QrLoginStatus.ERROR,
                            qrMessage = ticketResult.error.displayMessage()
                        )
                    }
                    return@launch
                }

                is Result.Success -> {
                    val ticket = ticketResult.data
                    _uiState.update {
                        it.copy(qrTicket = ticket, qrStatus = QrLoginStatus.WAITING, isQrLoading = false, qrMessage = null)
                    }
                    val deadline = System.currentTimeMillis() + ticket.expiresInMs
                    while (System.currentTimeMillis() < deadline) {
                        delay(QR_POLL_INTERVAL_MS)
                        val poll = accountRepository.pollQr(platform, ticket.key)
                        val data: QrLoginPoll = when (poll) {
                            is Result.Success -> poll.data
                            is Result.Failure -> QrLoginPoll(QrLoginStatus.ERROR, message = poll.error.displayMessage())
                        }
                        when (data.status) {
                            QrLoginStatus.WAITING -> _uiState.update { it.copy(qrStatus = QrLoginStatus.WAITING) }
                            QrLoginStatus.SCANNED -> _uiState.update {
                                it.copy(qrStatus = QrLoginStatus.SCANNED, qrMessage = "已扫码，请在手机上确认登录")
                            }

                            QrLoginStatus.CONFIRMED -> {
                                _uiState.update {
                                    it.copy(
                                        qrStatus = QrLoginStatus.CONFIRMED,
                                        qrMessage = "扫码登录成功",
                                        qrTicket = null,
                                        isError = false,
                                        message = "登录成功，欢迎 ${data.account?.displayName ?: platform.label}用户"
                                    )
                                }
                                return@launch
                            }

                            QrLoginStatus.EXPIRED -> {
                                _uiState.update {
                                    it.copy(qrStatus = QrLoginStatus.EXPIRED, qrMessage = data.message ?: "二维码已失效，请刷新")
                                }
                                return@launch
                            }

                            QrLoginStatus.ERROR -> {
                                _uiState.update {
                                    it.copy(qrStatus = QrLoginStatus.ERROR, qrMessage = data.message ?: "扫码登录失败")
                                }
                                return@launch
                            }
                        }
                    }
                    _uiState.update {
                        it.copy(qrStatus = QrLoginStatus.EXPIRED, qrMessage = "二维码已过期，请刷新重试")
                    }
                }
            }
        }
    }

    fun stopQrLogin() {
        qrJob?.cancel()
        qrJob = null
        _uiState.update {
            it.copy(qrTicket = null, qrStatus = null, qrMessage = null, isQrLoading = false)
        }
    }

    // ---------------------------------------------------------------------
    // Cookie 导入 / 退出登录
    // ---------------------------------------------------------------------

    fun importCookie(platform: AccountPlatform, raw: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = accountRepository.importCookie(platform, raw)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "已导入${platform.label}登录信息（仅保存在本机）", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun logout(platform: AccountPlatform) {
        qrJob?.cancel()
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            accountRepository.logout(platform)
            if (platform == AccountPlatform.XIMALAYA) {
                runCatching { ximalayaRepository.clearCredential() }
            }
            _uiState.update {
                it.copy(
                    isBusy = false,
                    message = "已退出${platform.label}账号",
                    isError = false,
                    qrTicket = null,
                    qrStatus = null,
                    qrMessage = null
                )
            }
        }
    }

    companion object {
        private const val QR_POLL_INTERVAL_MS = 2_000L
    }
}