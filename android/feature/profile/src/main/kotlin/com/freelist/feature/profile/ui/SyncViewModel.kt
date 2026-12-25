package com.freelist.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.domain.model.SyncConfig
import com.freelist.domain.model.SyncSummary
import com.freelist.domain.repository.SyncRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SyncUiState(
    val config: SyncConfig = SyncConfig(),
    val lastSyncAt: Long? = null,
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val lastSummary: SyncSummary? = null,
    val loaded: Boolean = false
)

@HiltViewModel
class SyncViewModel @Inject constructor(
    private val syncRepository: SyncRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SyncUiState())
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    private var configTouched = false

    init {
        viewModelScope.launch {
            syncRepository.config.collect { cfg ->
                if (!configTouched) {
                    _uiState.update { it.copy(config = cfg, loaded = true) }
                }
            }
        }
        viewModelScope.launch {
            syncRepository.lastSyncAt.collect { at ->
                _uiState.update { it.copy(lastSyncAt = at) }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 配置编辑（即时持久化）
    // ---------------------------------------------------------------------

    fun updateServer(value: String) = updateConfig { it.copy(server = value) }

    fun updateUsername(value: String) = updateConfig { it.copy(username = value) }

    fun updateAppPassword(value: String) = updateConfig { it.copy(appPassword = value) }

    fun updateRemoteDir(value: String) = updateConfig { it.copy(remoteDir = value) }

    private fun updateConfig(transform: (SyncConfig) -> SyncConfig) {
        configTouched = true
        val updated = transform(_uiState.value.config)
        _uiState.update { it.copy(config = updated) }
        viewModelScope.launch { syncRepository.saveConfig(updated) }
    }

    // ---------------------------------------------------------------------
    // 操作
    // ---------------------------------------------------------------------

    fun testConnection() {
        val cfg = _uiState.value.config
        if (!cfg.configured) {
            _uiState.update { it.copy(message = "请先填写坚果云账号与应用密码", isError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = syncRepository.testConnection(cfg)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "连接成功，可以上传或恢复备份", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun upload() {
        val cfg = _uiState.value.config
        if (!cfg.configured) {
            _uiState.update { it.copy(message = "请先填写坚果云账号与应用密码", isError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = syncRepository.upload()) {
                is Result.Success -> _uiState.update {
                    it.copy(
                        isBusy = false,
                        isError = false,
                        lastSummary = result.data,
                        message = summaryText("已上传到云端", result.data)
                    )
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun download() {
        val cfg = _uiState.value.config
        if (!cfg.configured) {
            _uiState.update { it.copy(message = "请先填写坚果云账号与应用密码", isError = true) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = syncRepository.download()) {
                is Result.Success -> _uiState.update {
                    it.copy(
                        isBusy = false,
                        isError = false,
                        lastSummary = result.data,
                        message = summaryText("已从云端恢复并合并到本机", result.data)
                    )
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    private fun summaryText(prefix: String, summary: SyncSummary): String {
        val parts = buildList {
            if (summary.collections > 0) add("书架 ${summary.collections} 项")
            if (summary.items > 0) add("分集 ${summary.items} 条")
            if (summary.progress > 0) add("进度 ${summary.progress} 条")
            if (summary.bookmarks > 0) add("书签 ${summary.bookmarks} 条")
            if (summary.feeds > 0) add("订阅源 ${summary.feeds} 个")
            if (summary.accounts > 0) add("账号 ${summary.accounts} 个")
        }
        return if (parts.isEmpty()) prefix else "$prefix：${parts.joinToString("、")}"
    }
}