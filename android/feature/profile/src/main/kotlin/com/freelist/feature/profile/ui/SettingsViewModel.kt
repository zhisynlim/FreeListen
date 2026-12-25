package com.freelist.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.domain.model.AppIconBackground
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.SourcePlatform
import com.freelist.domain.model.ThemeColorOption
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.domain.repository.XimalayaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val ximalayaRepository: XimalayaRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            appSettingsRepository.appearance.collect { appearance ->
                _uiState.update { it.copy(appearance = appearance) }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.playbackPreferences.collect { prefs ->
                _uiState.update { it.copy(playbackPreferences = prefs) }
            }
        }
        viewModelScope.launch {
            libraryRepository.observeGroups().collect { groups ->
                _uiState.update { it.copy(shelfGroups = groups) }
            }
        }
        viewModelScope.launch {
            ximalayaRepository.observeCredential().collect { credential ->
                _uiState.update { state ->
                    state.copy(
                        welfare = state.welfare.copy(
                            loggedIn = credential.loggedIn,
                            uid = credential.uid,
                            quotaSeconds = if (credential.loggedIn) state.welfare.quotaSeconds else null
                        )
                    )
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 外观与主题
    // ---------------------------------------------------------------------

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { appSettingsRepository.setDynamicColorEnabled(enabled) }
    }

    fun setThemeColor(option: ThemeColorOption) {
        viewModelScope.launch { appSettingsRepository.setThemeColor(option) }
    }

    fun setFontSizeScale(scale: Float) {
        viewModelScope.launch { appSettingsRepository.setFontSizeScale(scale) }
    }

    fun setUiScale(scale: Float) {
        viewModelScope.launch { appSettingsRepository.setUiScale(scale) }
    }

    fun setTabHidden(tab: BottomNavItem, hidden: Boolean) {
        viewModelScope.launch { appSettingsRepository.setTabHidden(tab, hidden) }
    }

    /** 上移 / 下移底栏 Tab（delta = -1 上移，+1 下移） */
    fun moveNavItem(index: Int, delta: Int) {
        val order = _uiState.value.appearance.navOrder.toMutableList()
        val target = index + delta
        if (index !in order.indices || target !in order.indices) return
        val tmp = order[index]
        order[index] = order[target]
        order[target] = tmp
        viewModelScope.launch { appSettingsRepository.setNavOrder(order) }
    }

    fun setSplashEnabled(enabled: Boolean) {
        viewModelScope.launch { appSettingsRepository.setSplashEnabled(enabled) }
    }

    fun setSplashDurationMs(durationMs: Long) {
        viewModelScope.launch { appSettingsRepository.setSplashDurationMs(durationMs) }
    }

    fun setDefaultTab(tab: BottomNavItem) {
        viewModelScope.launch {
            // 设为默认页的 Tab 若被隐藏则自动恢复显示，避免启动后无对应入口
            if (tab != BottomNavItem.SETTINGS) appSettingsRepository.setTabHidden(tab, false)
            appSettingsRepository.setDefaultTab(tab)
        }
    }

    /** 设置书架默认打开分组；null = 全部 */
    fun setDefaultGroupId(groupId: String?) {
        viewModelScope.launch { appSettingsRepository.setDefaultGroupId(groupId) }
    }

    /** 设置发现默认打开内容源 */
    fun setDefaultSourcePlatform(platform: SourcePlatform) {
        viewModelScope.launch { appSettingsRepository.setDefaultSourcePlatform(platform) }
    }

    /** 自定义桌面应用图标背景色 */
    fun setIconBackground(option: AppIconBackground) {
        viewModelScope.launch { appSettingsRepository.setIconBackground(option) }
    }

    // ---------------------------------------------------------------------
    // 播放设置
    // ---------------------------------------------------------------------

    fun setRewindSeconds(seconds: Int) {
        viewModelScope.launch { appSettingsRepository.setRewindSeconds(seconds) }
    }

    fun setForwardSeconds(seconds: Int) {
        viewModelScope.launch { appSettingsRepository.setForwardSeconds(seconds) }
    }

    fun setPlaylistRangeSize(size: Int) {
        viewModelScope.launch { appSettingsRepository.setPlaylistRangeSize(size) }
    }

    fun setPrecacheNextCount(count: Int) {
        val normalized = listOf(0, 1, 2, 3, 5, 10).minByOrNull { kotlin.math.abs(it - count) } ?: 1
        // 先更新 UI 选中态，确保面板数值点击后立即变化
        _uiState.update {
            it.copy(playbackPreferences = it.playbackPreferences.copy(precacheNextCount = normalized))
        }
        viewModelScope.launch { appSettingsRepository.setPrecacheNextCount(normalized) }
    }

    fun setPrecacheDelayMinutes(minutes: Int) {
        val normalized = listOf(0, 1, 2, 3, 5).minByOrNull { kotlin.math.abs(it - minutes) } ?: 2
        _uiState.update {
            it.copy(playbackPreferences = it.playbackPreferences.copy(precacheDelayMinutes = normalized))
        }
        viewModelScope.launch { appSettingsRepository.setPrecacheDelayMinutes(normalized) }
    }

    fun setPrecacheWifiOnly(enabled: Boolean) {
        _uiState.update {
            it.copy(playbackPreferences = it.playbackPreferences.copy(precacheWifiOnly = enabled))
        }
        viewModelScope.launch { appSettingsRepository.setPrecacheWifiOnly(enabled) }
    }

    fun setPrecacheShelfOnly(enabled: Boolean) {
        _uiState.update {
            it.copy(playbackPreferences = it.playbackPreferences.copy(precacheShelfOnly = enabled))
        }
        viewModelScope.launch { appSettingsRepository.setPrecacheShelfOnly(enabled) }
    }

    fun setPrecacheKeep(enabled: Boolean) {
        _uiState.update {
            it.copy(playbackPreferences = it.playbackPreferences.copy(precacheKeep = enabled))
        }
        viewModelScope.launch { appSettingsRepository.setPrecacheKeep(enabled) }
    }

    // ---------------------------------------------------------------------
    // 听时奖励（喜马拉雅）
    // ---------------------------------------------------------------------

    /** 查询剩余听时 */
    fun queryQuota() {
        viewModelScope.launch {
            updateWelfare { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = ximalayaRepository.queryQuota()) {
                is Result.Success -> updateWelfare {
                    it.copy(
                        isBusy = false,
                        quotaSeconds = result.data.remainingSeconds,
                        message = "剩余听时：${formatSeconds(result.data.remainingSeconds)}",
                        isError = false
                    )
                }

                is Result.Failure -> updateWelfare {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    /** 查询听时奖励任务（queryVipDurationTask） */
    fun queryRewardTasks() {
        viewModelScope.launch {
            updateWelfare { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = ximalayaRepository.queryRewardTasks()) {
                is Result.Success -> updateWelfare {
                    it.copy(isBusy = false, message = "听时任务：${result.data.message}", isError = !result.data.successful)
                }

                is Result.Failure -> updateWelfare {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    /** 领取听时奖励（rewardDuration） */
    fun claimReward() {
        viewModelScope.launch {
            updateWelfare { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = ximalayaRepository.claimReward()) {
                is Result.Success -> updateWelfare {
                    val latest = result.data.remainingSeconds
                    it.copy(
                        isBusy = false,
                        quotaSeconds = latest ?: it.quotaSeconds,
                        message = if (latest != null) {
                            "领取结果：${result.data.message}（当前可用听时：${formatSeconds(latest)}）"
                        } else {
                            "领取结果：${result.data.message}"
                        },
                        isError = !result.data.successful
                    )
                }

                is Result.Failure -> updateWelfare {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    private fun updateWelfare(transform: (WelfareUiState) -> WelfareUiState) {
        _uiState.update { state -> state.copy(welfare = transform(state.welfare)) }
    }
}

internal fun formatSeconds(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> "${hours} 小时 ${minutes} 分钟"
        minutes > 0 -> "${minutes} 分钟"
        else -> "${seconds} 秒"
    }
}