package com.freelist.feature.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.InstalledPlugin
import com.freelist.domain.model.RssFeed
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.DownloadRepository
import com.freelist.domain.repository.OtherSourcesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ContentManagementUiState(
    val feeds: List<RssFeed> = emptyList(),
    val plugins: List<InstalledPlugin> = emptyList(),
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    /** 已下载内容占用（字节）与已完成集数 */
    val cacheBytes: Long = 0L,
    val cacheCount: Int = 0,
    /** 最大缓存上限（MB，0 表示不限制） */
    val maxCacheMb: Long = 2048L
)

@HiltViewModel
class ContentManagementViewModel @Inject constructor(
    private val otherSourcesRepository: OtherSourcesRepository,
    private val downloadRepository: DownloadRepository,
    private val appSettingsRepository: AppSettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ContentManagementUiState())
    val uiState: StateFlow<ContentManagementUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            otherSourcesRepository.observeFeeds().collect { feeds ->
                _uiState.update { it.copy(feeds = feeds) }
            }
        }
        viewModelScope.launch {
            otherSourcesRepository.observePlugins().collect { plugins ->
                _uiState.update { it.copy(plugins = plugins) }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeAllDownloads().collect { downloads ->
                val completed = downloads.filter { it.status == DownloadStatus.COMPLETED }
                _uiState.update {
                    it.copy(
                        cacheBytes = completed.sumOf { info -> info.sizeBytes.coerceAtLeast(0L) },
                        cacheCount = completed.size
                    )
                }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.maxCacheSizeMb.collect { limit ->
                _uiState.update { it.copy(maxCacheMb = limit) }
            }
        }
    }

    /** 设置最大缓存上限（MB，0 表示不限制），立即按新上限清理最早的预缓存内容 */
    fun setMaxCacheMb(mb: Long) {
        val normalized = mb.coerceAtLeast(0L)
        val previous = _uiState.value.maxCacheMb
        // 先同步刷新选中态，保证点击后立即有反馈，不依赖 DataStore 异步回写
        _uiState.update { it.copy(maxCacheMb = normalized, message = null, isError = false) }
        viewModelScope.launch {
            runCatching {
                appSettingsRepository.setMaxCacheSizeMb(normalized)
                downloadRepository.enforceCacheLimit()
            }.onSuccess {
                val label = if (normalized <= 0L) "不限制"
                else if (normalized >= 1024L && normalized % 1024L == 0L) "${normalized / 1024} GB"
                else "${normalized} MB"
                _uiState.update { it.copy(maxCacheMb = normalized, message = "最大缓存已设为 $label", isError = false) }
            }.onFailure {
                _uiState.update {
                    it.copy(maxCacheMb = previous, message = "设置缓存上限失败", isError = true)
                }
            }
        }
    }

    /** 清理全部已下载缓存 */
    fun clearCache() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true) }
            runCatching { downloadRepository.clearAllDownloads() }
                .onSuccess {
                    _uiState.update {
                        it.copy(isBusy = false, message = "已清理缓存", isError = false)
                    }
                }
                .onFailure { t ->
                    _uiState.update {
                        it.copy(isBusy = false, message = t.message ?: "清理缓存失败", isError = true)
                    }
                }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    fun reportError(message: String) {
        _uiState.update { it.copy(isBusy = false, message = message, isError = true) }
    }

    fun addFeed(url: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.addFeed(url)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "已添加「${result.data.title}」，共 ${result.data.itemCount} 集", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun importOpml(content: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.importOpml(content)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "OPML 导入完成：成功导入 ${result.data} 个订阅源", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun importPlugin(content: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.importPlugin(content)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "插件导入完成：成功导入 ${result.data} 个订阅源", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    /** 导入本地 ZIP 插件包（ShunSources 的 manifest.json + JS 脚本）或旧 JSON feeds 插件 */
    fun importPluginBytes(bytes: ByteArray, fallbackName: String?) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.importPluginZip(bytes, fallbackName)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = result.data, isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    /** 通过网址下载并导入 ZIP 插件包 */
    fun importPluginUrl(url: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.importPluginUrl(url)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = result.data, isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun removePlugin(plugin: InstalledPlugin) {
        viewModelScope.launch {
            otherSourcesRepository.removePlugin(plugin.id)
            _uiState.update { it.copy(message = "已移除插件「${plugin.name}」", isError = false) }
        }
    }

    fun refreshFeed(id: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, message = null, isError = false) }
            when (val result = otherSourcesRepository.refreshFeed(id)) {
                is Result.Success -> _uiState.update {
                    it.copy(isBusy = false, message = "已刷新「${result.data.title}」，共 ${result.data.itemCount} 集", isError = false)
                }

                is Result.Failure -> _uiState.update {
                    it.copy(isBusy = false, message = result.error.displayMessage(), isError = true)
                }
            }
        }
    }

    fun removeFeed(feed: RssFeed) {
        viewModelScope.launch {
            otherSourcesRepository.removeFeed(feed.id)
            _uiState.update { it.copy(message = "已移除「${feed.title}」", isError = false) }
        }
    }
}