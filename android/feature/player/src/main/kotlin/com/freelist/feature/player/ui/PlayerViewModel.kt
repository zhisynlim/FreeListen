package com.freelist.feature.player.ui

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.ItemType
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SkipPreference
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.BilibiliRepository
import com.freelist.domain.repository.BookmarkRepository
import com.freelist.domain.repository.DownloadRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.domain.repository.OtherSourcesRepository
import com.freelist.domain.repository.XimalayaRepository
import com.freelist.player.controller.PlayerController
import com.freelist.player.model.PlayerState
import com.freelist.player.model.PlayerUiState
import com.freelist.player.model.SleepTimer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val ximalayaRepository: XimalayaRepository,
    private val bilibiliRepository: BilibiliRepository,
    private val otherSourcesRepository: OtherSourcesRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val downloadRepository: DownloadRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val playerController: PlayerController,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerScreenState())
    val uiState: StateFlow<PlayerScreenState> = _uiState.asStateFlow()

    private var observedItemId: String? = null
    private var observedCollectionId: String? = null
    private var skipMap: Map<String, SkipPreference> = emptyMap()
    private var remoteCollection: ContentCollection? = null
    private var bookmarksJob: Job? = null
    private var collectionBookmarksJob: Job? = null
    private var collectionJob: Job? = null

    // 预缓存状态：进入新书后累计前台播放时长，达到「首次预缓存延迟」再触发
    private var precacheCollectionId: String? = null
    private var precacheAccumulatedMs = 0L
    private var lastPlaybackTickAt = 0L
    private var precacheInFlight = false
    private var precacheLastAttemptAt = 0L
    private var precacheTriggerKey: String? = null

    init {
        viewModelScope.launch {
            playerController.state.collect { playback ->
                _uiState.update { state ->
                    val collectionId = playback.currentItem?.collectionId
                    state.copy(
                        playback = playback,
                        download = playback.currentItem?.let { state.downloads[it.id] },
                        skipPreference = collectionId?.let { skipMap[it] } ?: SkipPreference()
                    )
                }
                onPlaybackChanged(playback)
                persistProgress(playback)
            }
        }
        viewModelScope.launch {
            appSettingsRepository.playbackPreferences.collect { prefs ->
                _uiState.update { it.copy(preferences = prefs) }
            }
        }
        viewModelScope.launch {
            appSettingsRepository.skipByCollection.collect { map ->
                skipMap = map
                _uiState.update { state ->
                    val collectionId = state.playback.currentItem?.collectionId
                    state.copy(skipPreference = collectionId?.let { map[it] } ?: SkipPreference())
                }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeAllDownloads()
                .catch { /* 数据库异常时保持现状 */ }
                .collect { list ->
                    val map = list.associateBy { it.itemId }
                    _uiState.update { state ->
                        state.copy(
                            downloads = map,
                            download = state.playback.currentItem?.let { map[it.id] }
                        )
                    }
                }
        }
        viewModelScope.launch {
            libraryRepository.observeAllProgress()
                .catch { /* 数据库异常时保持现状 */ }
                .collect { rows ->
                    _uiState.update { state ->
                        state.copy(progressMap = rows.associateBy { it.itemId })
                    }
                }
        }
    }

    /** 播放中每 2 秒落盘一次；暂停 / 播完 / 切后台时立即落盘 */
    private var progressSavedAt = 0L
    private var progressSavedItemId: String? = null

    private fun persistProgress(playback: PlayerUiState) {
        val item = playback.currentItem ?: return
        val position = playback.positionMs
        if (position <= 0L || playback.durationMs <= 0L) return
        val playing = playback.isPlaying ||
            playback.state == PlayerState.PAUSED ||
            playback.state == PlayerState.COMPLETED
        if (!playing) return
        val now = System.currentTimeMillis()
        // 暂停 / 播完属于关键状态，不受节流限制，确保退出前最后位置一定落盘
        val isCritical = playback.state == PlayerState.PAUSED ||
            playback.state == PlayerState.COMPLETED
        if (!isCritical && item.id == progressSavedItemId &&
            now - progressSavedAt < PROGRESS_SAVE_INTERVAL_MS
        ) return
        progressSavedItemId = item.id
        progressSavedAt = now
        viewModelScope.launch {
            runCatching {
                libraryRepository.saveProgress(
                    PlaybackProgress(
                        itemType = ItemType.EPISODE,
                        itemId = item.id,
                        positionMs = if (playback.state == PlayerState.COMPLETED) 0L else position,
                        durationMs = playback.durationMs,
                        updatedAt = now
                    )
                )
            }
        }
    }

    private var recentRecordedItemId: String? = null

    private fun recordRecent(item: PlayableItem) {
        val collection = _uiState.value.collection?.takeIf { it.id == item.collectionId }
            ?: remoteCollection?.takeIf { it.id == item.collectionId }
        viewModelScope.launch {
            runCatching { libraryRepository.recordRecentPlay(item, collection) }
        }
    }

    private fun onPlaybackChanged(playback: PlayerUiState) {
        val item = playback.currentItem
        if (item == null) {
            if (observedItemId != null) {
                observedItemId = null
                bookmarksJob?.cancel()
                collectionBookmarksJob?.cancel()
                observedCollectionId = null
                _uiState.update { it.copy(bookmarks = emptyList(), collectionBookmarks = emptyList()) }
            }
            return
        }
        if (item.id != observedItemId) {
            val previousItemId = observedItemId
            observedItemId = item.id
            // 「保留预缓存」关闭时，听过去后自动删除上一集的预缓存（不会删除手动下载）
            if (previousItemId != null && !_uiState.value.preferences.precacheKeep) {
                viewModelScope.launch {
                    runCatching { downloadRepository.removePrecache(previousItemId) }
                }
            }
            if (recentRecordedItemId != item.id) {
                recentRecordedItemId = item.id
                recordRecent(item)
            }
            bookmarksJob?.cancel()
            bookmarksJob = viewModelScope.launch {
                bookmarkRepository.observeBookmarks(item.id).collect { list ->
                    _uiState.update { it.copy(bookmarks = list) }
                }
            }
        }
        if (item.collectionId.isNotBlank() && item.collectionId != observedCollectionId) {
            observeCollection(item.collectionId)
        }

        // 预缓存累计计时与触发
        val now = System.currentTimeMillis()
        if (item.collectionId != precacheCollectionId) {
            precacheCollectionId = item.collectionId
            precacheAccumulatedMs = 0L
            lastPlaybackTickAt = 0L
            precacheTriggerKey = null
        }
        if (playback.isPlaying) {
            val last = lastPlaybackTickAt
            if (last > 0L) precacheAccumulatedMs += (now - last).coerceIn(0L, 5_000L)
            lastPlaybackTickAt = now
            maybeTriggerPrecache(playback, now)
        } else {
            lastPlaybackTickAt = 0L
        }
    }

    /** 按「缓存后面几集 / 首次预缓存延迟 / Wi-Fi / 仅书架作品」自动预缓存后续章节 */
    private fun maybeTriggerPrecache(playback: PlayerUiState, now: Long) {
        val prefs = _uiState.value.preferences
        val count = prefs.precacheNextCount
        if (count <= 0) return
        val item = playback.currentItem ?: return
        val collectionId = item.collectionId.takeIf { it.isNotBlank() } ?: return
        if (playback.currentIndex < 0) return
        val nextItems = playback.playlist.drop(playback.currentIndex + 1).take(count)
        if (nextItems.isEmpty()) return
        val delayMs = prefs.precacheDelayMinutes.coerceAtLeast(0) * 60_000L
        if (delayMs > 0L && precacheAccumulatedMs < delayMs) return
        if (prefs.precacheWifiOnly && !isOnWifi()) return
        val key = "$collectionId:${item.id}:$count"
        if (key == precacheTriggerKey || precacheInFlight) return
        if (now - precacheLastAttemptAt < 15_000L) return
        precacheLastAttemptAt = now
        precacheInFlight = true
        viewModelScope.launch {
            try {
                if (prefs.precacheShelfOnly) {
                    val inShelf = runCatching {
                        libraryRepository.observeIsInBookshelf(collectionId).first()
                    }.getOrDefault(false)
                    if (!inShelf) return@launch
                }
                precacheTriggerKey = key
                for (target in nextItems) {
                    val status = _uiState.value.downloads[target.id]?.status
                    if (status == DownloadStatus.COMPLETED ||
                        status == DownloadStatus.DOWNLOADING ||
                        status == DownloadStatus.PENDING
                    ) continue
                    val ready = resolvePlayable(target) ?: continue
                    runCatching { downloadRepository.startPrecache(ready) }
                }
            } finally {
                precacheInFlight = false
            }
        }
    }

    private fun isOnWifi(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val capabilities = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    /** 观察当前条目的所属专辑：书架状态实时更新，未加入书架时从平台补全标题 / 封面 / 简介 */
    private fun observeCollection(collectionId: String) {
        observedCollectionId = collectionId
        remoteCollection = null
        collectionJob?.cancel()
        collectionBookmarksJob?.cancel()
        _uiState.update { it.copy(inBookshelf = false, collectionBookmarks = emptyList()) }
        collectionBookmarksJob = viewModelScope.launch {
            bookmarkRepository.observeBookmarksByCollection(collectionId)
                .catch { /* 书签读取异常时保留当前列表 */ }
                .collect { list ->
                    _uiState.update { state ->
                        if (state.playback.currentItem?.collectionId == collectionId) {
                            state.copy(collectionBookmarks = list)
                        } else {
                            state
                        }
                    }
                }
        }
        collectionJob = viewModelScope.launch {
            launch {
                libraryRepository.observeCollection(collectionId).collect { local ->
                    if (local != null) {
                        _uiState.update { it.copy(collection = local, inBookshelf = true) }
                    } else {
                        _uiState.update { state ->
                            state.copy(
                                inBookshelf = false,
                                collection = remoteCollection?.takeIf { it.id == collectionId }
                                    ?: state.collection?.takeIf { it.id == collectionId }
                            )
                        }
                    }
                }
            }
            val localFirst = runCatching { libraryRepository.observeCollection(collectionId).first() }.getOrNull()
            if (localFirst == null) {
                val remote = runCatching { fetchRemoteCollection(collectionId) }.getOrNull()
                if (remote != null) {
                    remoteCollection = remote
                    _uiState.update { state ->
                        if (!state.inBookshelf) state.copy(collection = remote) else state
                    }
                    playerController.state.value.currentItem
                        ?.takeIf { it.collectionId == remote.id }
                        ?.let { recordRecent(it) }
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 播放控制
    // ---------------------------------------------------------------------

    fun togglePlayPause() = playerController.togglePlayPause()

    fun next() = playerController.next()

    fun previous() = playerController.previous()

    fun seekToFraction(fraction: Float) = playerController.seekToFraction(fraction)

    fun seekTo(positionMs: Long) = playerController.seekTo(positionMs)

    /**
     * 点击章节列表中的某一集：
     * - 当前集：播放中保持不动，暂停则从实时位置继续，异常则重试
     * - 其它集：读取该集单独保存的播放进度，从断点续播；无进度则从头播放
     */
    fun playAt(index: Int) {
        val screenState = _uiState.value
        val playback = screenState.playback
        val track = playback.playlist.getOrNull(index) ?: return
        val isCurrent = index == playback.currentIndex && playback.currentItem?.id == track.id
        if (isCurrent) {
            when {
                playback.state == PlayerState.ERROR -> playerController.retry()
                !playback.isPlaying -> playerController.play()
            }
            return
        }
        val savedPosition = screenState.progressMap[track.id]?.positionMs ?: track.positionMs
        playerController.playAt(index, savedPosition.coerceAtLeast(0L))
    }

    fun setSpeed(rate: Float) = playerController.setSpeed(rate)

    fun setVolume(volume: Float) = playerController.setVolume(volume)

    fun setSleepTimer(timer: SleepTimer?) = playerController.setSleepTimer(timer)

    /** 快退（秒数来自设置） */
    fun skipBack() = playerController.skipBack(_uiState.value.preferences.rewindSeconds)

    /** 快进（秒数来自设置） */
    fun skipForward() = playerController.skipForward(_uiState.value.preferences.forwardSeconds)

    /** 切换播放模式：顺序播放 → 列表循环 → 单曲循环 → 随机播放 → 顺序播放 */
    fun cyclePlaybackMode() {
        val next = _uiState.value.playback.playbackMode.next()
        playerController.setPlaybackMode(next)
        _uiState.update { it.copy(message = "播放模式：${playbackModeLabel(next)}") }
    }

    fun retry() = playerController.retry()

    // ---------------------------------------------------------------------
    // 播放设置：跳过片头片尾（仅对当前书籍生效，按 collectionId 独立保存）
    // ---------------------------------------------------------------------

    private fun currentSkipCollectionId(): String? =
        _uiState.value.playback.currentItem?.collectionId ?: _uiState.value.collection?.id

    private fun updateCurrentSkip(transform: (SkipPreference) -> SkipPreference) {
        val collectionId = currentSkipCollectionId()?.takeIf { it.isNotBlank() } ?: return
        val updated = transform(_uiState.value.skipPreference)
        skipMap = skipMap + (collectionId to updated)
        _uiState.update { it.copy(skipPreference = updated) }
        viewModelScope.launch { appSettingsRepository.setCollectionSkip(collectionId, updated) }
    }

    fun setSkipIntroEnabled(enabled: Boolean) {
        updateCurrentSkip { it.copy(introEnabled = enabled) }
    }

    fun setSkipIntroSeconds(seconds: Int) {
        // 选择时长即视为开启跳过片头
        updateCurrentSkip { it.copy(introSeconds = seconds.coerceIn(0, 600), introEnabled = true) }
    }

    fun setSkipOutroEnabled(enabled: Boolean) {
        updateCurrentSkip { it.copy(outroEnabled = enabled) }
    }

    fun setSkipOutroSeconds(seconds: Int) {
        updateCurrentSkip { it.copy(outroSeconds = seconds.coerceIn(0, 600), outroEnabled = true) }
    }

    /** 切换「播放时保持屏幕常亮」，并在状态提示中反馈开关结果 */
    fun toggleKeepScreenOn() {
        val next = !_uiState.value.preferences.keepScreenOn
        viewModelScope.launch {
            appSettingsRepository.setKeepScreenOn(next)
            _uiState.update {
                it.copy(message = if (next) "播放时不息屏已开启" else "已恢复自动息屏")
            }
        }
    }

    // ---------------------------------------------------------------------
    // 加入书架
    // ---------------------------------------------------------------------

    fun toggleBookshelf() {
        val playback = _uiState.value.playback
        val item = playback.currentItem ?: return
        val collectionId = item.collectionId
        if (collectionId.isBlank()) return
        viewModelScope.launch {
            if (_uiState.value.inBookshelf) {
                runCatching { libraryRepository.removeFromBookshelf(collectionId) }
                    .onSuccess { _uiState.update { it.copy(inBookshelf = false, message = "已从书架移除") } }
                    .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "移出书架失败") } }
            } else {
                val collection = _uiState.value.collection?.takeIf { it.id == collectionId }
                    ?: runCatching { fetchRemoteCollection(collectionId) }.getOrNull()
                    ?: buildFallbackCollection(item, playback.playlist.size)
                val items = playback.playlist.ifEmpty { listOf(item) }
                runCatching { libraryRepository.addToBookshelf(collection, items) }
                    .onSuccess {
                        _uiState.update { it.copy(collection = collection, inBookshelf = true, message = "已加入书架") }
                    }
                    .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "加入书架失败") } }
            }
        }
    }

    /** 未加入书架时向对应平台补全合集信息（B 站 / 喜马拉雅） */
    private suspend fun fetchRemoteCollection(collectionId: String): ContentCollection? = when {
        collectionId.startsWith("bili:") -> bilibiliRepository.collectionDetail(collectionId.removePrefix("bili:"))
        collectionId.startsWith("rss:") -> otherSourcesRepository.feedDetail(collectionId.removePrefix("rss:"))
        else -> ximalayaRepository.albumDetail(collectionId)
    }

    private fun buildFallbackCollection(item: PlayableItem, itemCount: Int): ContentCollection =
        ContentCollection(
            id = item.collectionId,
            sourceType = item.sourceType,
            title = item.collectionTitle ?: item.title,
            author = item.author,
            coverUrl = item.coverUrl,
            description = null,
            category = null,
            updatedAt = null,
            itemCount = itemCount,
            platformRef = if (item.sourceType == SourceType.EXTERNAL_PLATFORM) {
                PlatformRef(platform = item.platform, platformId = item.collectionId.substringAfter(':'))
            } else {
                null
            }
        )

    private val PlayableItem.platform: String
        get() = collectionId.substringBefore(':').takeIf { it != collectionId } ?: "ximalaya"

    // ---------------------------------------------------------------------
    // 书签
    // ---------------------------------------------------------------------

    fun addBookmark() {
        val item = _uiState.value.playback.currentItem ?: return
        val position = _uiState.value.playback.positionMs
        viewModelScope.launch {
            runCatching { bookmarkRepository.addBookmark(item, position) }
                .onSuccess { _uiState.update { it.copy(message = "已添加书签 ${formatPlaybackTime(position)}") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "添加书签失败") } }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            runCatching { bookmarkRepository.deleteBookmark(id) }
                .onSuccess { _uiState.update { it.copy(message = "已删除书签") } }
        }
    }

    fun updateBookmarkNote(id: Long, note: String?) {
        viewModelScope.launch {
            runCatching { bookmarkRepository.updateBookmarkNote(id, note) }
                .onSuccess {
                    _uiState.update {
                        it.copy(message = if (note.isNullOrBlank()) "已清除书签备注" else "已保存书签备注")
                    }
                }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "保存备注失败") } }
        }
    }

    fun jumpToBookmark(bookmark: Bookmark) {
        playerController.seekTo(bookmark.positionMs)
        _uiState.update { it.copy(message = "已跳转到 ${formatPlaybackTime(bookmark.positionMs)}") }
    }

    /** 合集详情页「书签」面板：切到书签所在章节并跳到书签位置 */
    fun jumpToCollectionBookmark(bookmark: Bookmark) {
        val playback = _uiState.value.playback
        val index = playback.playlist.indexOfFirst { it.id == bookmark.itemId }
        if (index < 0) {
            _uiState.update { it.copy(message = "书签所在章节已不在当前播放列表中") }
            return
        }
        val position = bookmark.positionMs.coerceAtLeast(0L)
        if (index == playback.currentIndex && playback.currentItem?.id == bookmark.itemId) {
            playerController.seekTo(position)
        } else {
            playerController.playPlaylist(playback.playlist, index, position)
        }
        _uiState.update { it.copy(message = "已跳转到书签 ${formatPlaybackTime(position)}") }
    }

    // ---------------------------------------------------------------------
    // 下载（单集 / 批量）
    // ---------------------------------------------------------------------

    /** 开始下载单集（当前播放条目或节目列表中的任意一集） */
    fun startDownload(item: PlayableItem) {
        viewModelScope.launch {
            val existing = _uiState.value.downloads[item.id]
            if (existing?.status == DownloadStatus.COMPLETED ||
                existing?.status == DownloadStatus.DOWNLOADING ||
                existing?.status == DownloadStatus.PENDING
            ) {
                return@launch
            }
            val ready = resolvePlayable(item)
            if (ready == null) {
                _uiState.update { it.copy(message = "《${item.title}》暂无公开音源，无法下载") }
                return@launch
            }
            runCatching { downloadRepository.startDownload(ready) }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "无法开始下载") } }
        }
    }

    /** 批量下载多集：跳过已完成 / 下载中 / 无公开音源的条目 */
    fun downloadItems(items: List<PlayableItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val statuses = _uiState.value.downloads
            var started = 0
            var already = 0
            var skipped = 0
            for (item in items) {
                when (statuses[item.id]?.status) {
                    DownloadStatus.COMPLETED, DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> {
                        already++
                        continue
                    }
                    else -> Unit
                }
                val ready = resolvePlayable(item)
                if (ready == null) {
                    skipped++
                    continue
                }
                val ok = runCatching { downloadRepository.startDownload(ready) }.isSuccess
                if (ok) started++ else skipped++
            }
            val parts = buildList {
                if (started > 0) add("已开始下载 $started 集")
                if (already > 0) add("$already 集已下载或正在下载")
                if (skipped > 0) add("$skipped 集暂无公开音源已跳过")
            }
            _uiState.update {
                it.copy(message = parts.joinToString("，").ifEmpty { "没有可下载的条目" })
            }
        }
    }

    fun cancelDownload(itemId: String) {
        viewModelScope.launch {
            runCatching { downloadRepository.cancelDownload(itemId) }
        }
    }

    fun removeDownload(itemId: String) {
        viewModelScope.launch {
            runCatching { downloadRepository.removeDownload(itemId) }
                .onSuccess { _uiState.update { it.copy(message = "已删除本地下载") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "删除失败") } }
        }
    }

    /** 条目缺播放地址时先向平台解析（付费或下架内容返回 null） */
    private suspend fun resolvePlayable(item: PlayableItem): PlayableItem? {
        if (item.id.startsWith("plugin:")) {
            val resolved = runCatching { otherSourcesRepository.resolveAudio(item) }.getOrNull() ?: return null
            return item.copy(audioUrl = resolved.url, audioHeaders = resolved.headers)
        }
        val direct = item.audioUrl
        if (!direct.isNullOrBlank() &&
            (direct.startsWith("file://") || direct.startsWith("content://"))) {
            return item
        }
        val isXimalaya = item.collectionId.startsWith("ximalaya:") || item.id.startsWith("ximalaya:")
        if (!isXimalaya && !direct.isNullOrBlank()) return item
        val rawId = item.platformItemId ?: item.id.substringAfter(':')
        val resolved = runCatching {
            if (item.id.startsWith("bili:")) {
                bilibiliRepository.playUrl(item.collectionId.substringAfter(':'), rawId)
            } else {
                // 喜马拉雅：始终现取带签名/听时授权的播放地址，下载也使用完整音频
                ximalayaRepository.playUrl(rawId)
            }
        }.getOrNull()
        if (resolved.isNullOrBlank()) return null
        return item.copy(audioUrl = resolved)
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private companion object {
        const val PROGRESS_SAVE_INTERVAL_MS = 2_000L
    }
}