package com.freelist.feature.discover.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.ItemType
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.inListeningOrder
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SourcePlatform
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.BookmarkRepository
import com.freelist.domain.repository.BilibiliRepository
import com.freelist.domain.repository.DownloadRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.domain.repository.OtherSourcesRepository
import com.freelist.domain.repository.ResolvedAudio
import com.freelist.domain.repository.XimalayaRepository
import com.freelist.player.controller.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val ximalayaRepository: XimalayaRepository,
    private val bilibiliRepository: BilibiliRepository,
    private val downloadRepository: DownloadRepository,
    private val otherSourcesRepository: OtherSourcesRepository,
    private val appSettingsRepository: AppSettingsRepository,
    private val playerController: PlayerController
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()
    private val tracksMutex = Mutex()
    private var bookmarksJob: Job? = null

    init {
        viewModelScope.launch {
            libraryRepository.observeCollections()
                .catch { throwable ->
                    _uiState.update { it.copy(message = throwable.message ?: "订阅列表加载失败") }
                }
                .collect { collections ->
                    _uiState.update { it.copy(subscribedCollections = collections) }
                }
        }
        viewModelScope.launch {
            downloadRepository.observeAllDownloads()
                .catch { /* 下载状态异常时保留当前列表 */ }
                .collect { downloads ->
                    _uiState.update { it.copy(downloads = downloads.associateBy(DownloadInfo::itemId)) }
                }
        }
        viewModelScope.launch {
            libraryRepository.observeAllProgress()
                .catch { /* 进度异常时保留当前列表 */ }
                .collect { progress ->
                    _uiState.update { it.copy(progressMap = progress.associateBy(PlaybackProgress::itemId)) }
                }
        }
        viewModelScope.launch {
            appSettingsRepository.playbackPreferences.collect { preferences ->
                _uiState.update { it.copy(playbackPreferences = preferences) }
            }
        }
        viewModelScope.launch {
            // 播放进度每 500ms 更新，这里只订阅合集 / 条目 / 播放状态变化，减少整页无谓重组
            playerController.state
                .map { playback ->
                    Triple(
                        playback.currentItem?.collectionId,
                        playback.currentItem?.id,
                        playback.isPlaying
                    )
                }
                .distinctUntilChanged()
                .collect { (collectionId, itemId, playing) ->
                    _uiState.update {
                        it.copy(
                            currentCollectionId = collectionId,
                            currentItemId = itemId,
                            isPlaying = playing
                        )
                    }
                }
        }
        // 启动时先读取「发现默认内容源」，再加载对应平台的推荐榜
        viewModelScope.launch {
            val defaultSource = runCatching {
                appSettingsRepository.appearance.first().defaultSourcePlatform
            }.getOrDefault(SourcePlatform.XIMALAYA)
            _uiState.update { it.copy(sourcePlatform = defaultSource) }
            refreshPlatformAlbums()
        }
    }

    /** 切换内容源（喜马拉雅 / 哔哩哔哩 / 其他来源），清空搜索与详情后重新加载列表 */
    fun setSource(platform: SourcePlatform) {
        if (_uiState.value.sourcePlatform == platform) return
        _uiState.update {
            it.copy(
                sourcePlatform = platform,
                searchResults = null,
                searchKeyword = "",
                searchError = null,
                selectedAlbum = null,
                albumTracks = emptyList(),
                trackError = null,
                isLoadingTracks = false,
                trackPage = 0,
                hasMoreTracks = true,
                allTracksLoaded = false,
                bookmarks = emptyList()
            )
        }
        bookmarksJob?.cancel()
        refreshPlatformAlbums()
    }

    /** 刷新当前内容源的热播榜 */
    fun refreshPlatformAlbums() {
        val platform = _uiState.value.sourcePlatform
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPlatform = true, platformError = null) }
            runCatching { currentHot(platform) }
                .onSuccess { albums ->
                    _uiState.update { it.copy(isLoadingPlatform = false, platformAlbums = albums) }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isLoadingPlatform = false,
                            platformError = throwable.message ?: "${sourceLabel(platform)}内容加载失败，请稍后重试"
                        )
                    }
                }
        }
    }

    fun onKeywordChange(value: String) {
        _uiState.update { it.copy(keyword = value) }
    }

    /** 搜索当前内容源 */
    fun search() {
        val keyword = _uiState.value.keyword.trim()
        if (keyword.isEmpty()) return
        val platform = _uiState.value.sourcePlatform
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, searchError = null) }
            runCatching { currentSearch(platform, keyword) }
                .onSuccess { results ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchResults = results,
                            searchKeyword = keyword
                        )
                    }
                }
                .onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchError = throwable.message ?: "搜索失败，请稍后重试"
                        )
                    }
                }
        }
    }

    /** 退出搜索结果，回到热播榜 */
    fun clearSearch() {
        _uiState.update { it.copy(searchResults = null, searchKeyword = "", searchError = null) }
    }

    /** 打开合集详情并加载第一页声音 */
    fun openAlbum(collection: ContentCollection) {
        val platform = platformOf(collection.id)
        _uiState.update {
            it.copy(
                sourcePlatform = platform,
                selectedAlbum = collection,
                albumTracks = emptyList(),
                trackPage = 0,
                hasMoreTracks = true,
                allTracksLoaded = false,
                trackError = null,
                bookmarks = emptyList()
            )
        }
        observeCollectionBookmarks(collection.id)
        viewModelScope.launch {
            val detail = runCatching { currentDetail(collection.id) }.getOrNull()
            if (detail != null) {
                _uiState.update { state ->
                    if (state.selectedAlbum?.id == collection.id) {
                        state.copy(selectedAlbum = detail)
                    } else {
                        state
                    }
                }
            }
            if (_uiState.value.sourcePlatform == SourcePlatform.XIMALAYA) {
                loadAllTracks()
            } else {
                loadTracks(page = 1, replace = true)
            }
        }
    }

    fun closeAlbum() {
        bookmarksJob?.cancel()
        // 保留 albumTracks / bookmarks 供预测性返回退场动画继续绘制，下次 openAlbum 时会重新初始化
        _uiState.update {
            it.copy(
                selectedAlbum = null,
                trackError = null,
                isLoadingTracks = false
            )
        }
    }

    /** 详情页「书签」面板：实时观察这本书下的全部书签 */
    private fun observeCollectionBookmarks(collectionId: String) {
        bookmarksJob?.cancel()
        bookmarksJob = viewModelScope.launch {
            bookmarkRepository.observeBookmarksByCollection(collectionId)
                .catch { /* 书签读取异常时保留当前列表 */ }
                .collect { list ->
                    _uiState.update { state ->
                        if (state.selectedAlbum?.id == collectionId) state.copy(bookmarks = list) else state
                    }
                }
        }
    }

    fun loadMoreTracks() {
        val state = _uiState.value
        if (state.isLoadingTracks || !state.hasMoreTracks || state.selectedAlbum == null) return
        viewModelScope.launch {
            loadTracks(page = state.trackPage + 1, replace = false)
        }
    }

    private suspend fun loadTracks(page: Int, replace: Boolean) = tracksMutex.withLock {
        val album = _uiState.value.selectedAlbum ?: return@withLock
        val platform = _uiState.value.sourcePlatform
        _uiState.update { it.copy(isLoadingTracks = true, trackError = null) }
        runCatching { currentTracks(platform, album.id, page) }
            .onSuccess { tracks ->
                _uiState.update { state ->
                    if (state.selectedAlbum?.id != album.id) return@update state
                    val merged = if (replace) tracks else state.albumTracks + tracks
                    state.copy(
                        isLoadingTracks = false,
                        albumTracks = merged.distinctBy { it.id }.inListeningOrder(),
                        trackPage = page,
                        hasMoreTracks = when (platform) {
                            SourcePlatform.BILIBILI, SourcePlatform.OTHER -> false
                            SourcePlatform.XIMALAYA ->
                                tracks.size >= TRACK_PAGE_SIZE && page < MAX_TRACK_PAGES
                        },
                        allTracksLoaded = platform != SourcePlatform.XIMALAYA
                    )
                }
            }
            .onFailure { throwable ->
                _uiState.update { state ->
                    if (state.selectedAlbum?.id != album.id) return@update state
                    state.copy(
                        isLoadingTracks = false,
                        trackError = throwable.message ?: "声音列表加载失败，请稍后重试"
                    )
                }
            }
    }

    /** 详情页搜索、范围筛选与开播前共用：确保整张官方节目单已加载。 */
    fun ensureAllTracksLoaded() {
        viewModelScope.launch { loadAllTracks() }
    }

    private suspend fun loadAllTracks() = tracksMutex.withLock {
        val album = _uiState.value.selectedAlbum ?: return@withLock
        if (_uiState.value.allTracksLoaded) return@withLock
        val platform = _uiState.value.sourcePlatform
        if (platform != SourcePlatform.XIMALAYA) {
            _uiState.update { it.copy(allTracksLoaded = true, hasMoreTracks = false) }
            return@withLock
        }
        _uiState.update { it.copy(isLoadingTracks = true, trackError = null) }
        runCatching { ximalayaRepository.albumTracksAll(album.id) }
            .onSuccess { all ->
                _uiState.update { state ->
                    if (state.selectedAlbum?.id != album.id) return@update state
                    if (all.isEmpty() && state.albumTracks.isEmpty()) {
                        state.copy(isLoadingTracks = false, trackError = "未获取到完整节目单，请稍后重试")
                    } else {
                        state.copy(
                            isLoadingTracks = false,
                            // 全量节目单统一归一化为听书正序（集数升序 / 发布时间升序）
                            albumTracks = all.inListeningOrder(),
                            hasMoreTracks = false,
                            allTracksLoaded = true
                        )
                    }
                }
            }
            .onFailure { throwable ->
                _uiState.update { state ->
                    if (state.selectedAlbum?.id != album.id) return@update state
                    state.copy(
                        isLoadingTracks = false,
                        trackError = throwable.message ?: "完整节目单加载失败，请稍后重试"
                    )
                }
            }
    }

    /**
     * 点击声音：以当前合集（喜马拉雅会先补全整张专辑的分页）作为播放列表，从点击的条目开始播放。
     * - 其余缺少播放地址的条目由播放内核在真正开播时按内容源惰性解析
     * - 已下载的条目优先使用本地文件
     * - 读取上次保存的续播进度
     */
    fun playTrack(track: PlayableItem) {
        viewModelScope.launch { startTracksPlayback(track, startAtMs = null) }
    }

    /**
     * 以整张专辑为播放列表，从 [track] 开始播放。
     * [startAtMs] 非空时（书签跳转）直接从该位置开始，否则读取上次保存的续播进度。
     */
    private suspend fun startTracksPlayback(track: PlayableItem, startAtMs: Long?) {
        val album = _uiState.value.selectedAlbum
        val platform = _uiState.value.sourcePlatform
        loadAllTracks()
        val tracks = _uiState.value.albumTracks
        var tapped = tracks.firstOrNull { it.id == track.id } ?: track
        val tappedLocal = runCatching { downloadRepository.localUri(tapped.id) }.getOrNull()
        val needsFreshResolve = platform == SourcePlatform.XIMALAYA || tapped.id.startsWith("plugin:") || tapped.audioUrl.isNullOrBlank()
        if (tappedLocal == null && needsFreshResolve) {
            val resolved = runCatching { resolvePlayMedia(platform, tapped) }.getOrNull()
            if (resolved == null && tapped.audioUrl.isNullOrBlank()) {
                _uiState.update {
                    it.copy(message = "《${tapped.title}》为付费或已下架内容，暂无公开播放地址")
                }
                return
            }
            if (resolved != null) tapped = tapped.copy(audioUrl = resolved.url, audioHeaders = resolved.headers)
        }
        val baseList = tracks.ifEmpty { listOf(tapped) }.map { item ->
            val source = if (item.id == tapped.id) tapped else item
            source.copy(
                collectionTitle = source.collectionTitle ?: album?.title,
                author = source.author ?: album?.author,
                coverUrl = source.coverUrl ?: album?.coverUrl
            )
        }
        val withLocal = baseList.map { item ->
            val localUri = runCatching { downloadRepository.localUri(item.id) }.getOrNull()
            if (localUri != null) item.copy(audioUrl = localUri) else item
        }
        val startIndex = withLocal.indexOfFirst { it.id == tapped.id }
        if (startIndex < 0) {
            _uiState.update { it.copy(message = "播放失败：未找到该声音") }
            return
        }
        val resumeMs = startAtMs ?: runCatching {
            libraryRepository.getProgress(ItemType.EPISODE.name, tapped.id)?.positionMs ?: 0L
        }.getOrDefault(0L)
        playerController.playPlaylist(withLocal, startIndex, resumeMs)
        _uiState.update {
            it.copy(
                message = if (startAtMs != null) {
                    "已跳转到书签 ${formatBookmarkPosition(startAtMs)}"
                } else {
                    "正在播放：${tapped.title}"
                }
            )
        }
    }

    /** 详情页「书签」面板：点击书签，切到对应章节并跳到书签位置 */
    fun jumpToBookmark(bookmark: Bookmark) {
        val track = _uiState.value.albumTracks.firstOrNull { it.id == bookmark.itemId }
        if (track == null) {
            _uiState.update { it.copy(message = "书签所在章节已不在当前节目单中") }
            return
        }
        viewModelScope.launch { startTracksPlayback(track, startAtMs = bookmark.positionMs) }
    }

    /** 详情页「书签」面板：删除书签 */
    fun deleteBookmark(id: Long) {
        viewModelScope.launch {
            runCatching { bookmarkRepository.deleteBookmark(id) }
                .onSuccess { _uiState.update { it.copy(message = "已删除书签") } }
                .onFailure { _uiState.update { it.copy(message = "删除书签失败") } }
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

    /** 详情页主按钮：本合集播放中则暂停，否则从上次收听位置或第一集开始。 */
    fun playOrPauseSelectedAlbum() {
        val state = _uiState.value
        val album = state.selectedAlbum ?: return
        if (state.currentCollectionId == album.id && state.currentItemId != null) {
            playerController.togglePlayPause()
            return
        }
        val lastListened = state.albumTracks
            .filter { (state.progressMap[it.id]?.positionMs ?: 0L) > 0L }
            .maxByOrNull { state.progressMap[it.id]?.updatedAt ?: 0L }
        val target = lastListened ?: state.albumTracks.firstOrNull()
        if (target == null) {
            ensureAllTracksLoaded()
            _uiState.update { it.copy(message = "节目单加载完成后再开始播放") }
        } else {
            playTrack(target)
        }
    }

    /** 详情页右上角加入 / 移出书架，保存当前官方元信息和完整节目单。 */
    fun toggleSelectedBookshelf() {
        val album = _uiState.value.selectedAlbum ?: return
        val inBookshelf = _uiState.value.subscribedCollections.any { it.id == album.id }
        viewModelScope.launch {
            if (inBookshelf) {
                runCatching { libraryRepository.removeFromBookshelf(album.id) }
                    .onSuccess { _uiState.update { it.copy(message = "已移出书架") } }
                    .onFailure { _uiState.update { it.copy(message = "移出书架失败") } }
            } else {
                loadAllTracks()
                val items = _uiState.value.albumTracks
                if (items.isEmpty()) {
                    _uiState.update { it.copy(message = "节目单为空，暂时无法加入书架") }
                    return@launch
                }
                runCatching { libraryRepository.addToBookshelf(album, items) }
                    .onSuccess { _uiState.update { it.copy(message = "已加入书架") } }
                    .onFailure { _uiState.update { it.copy(message = "加入书架失败") } }
            }
        }
    }

    /** 更多菜单：重新捞取官方详情和节目单。 */
    fun refreshSelectedAlbum() {
        _uiState.value.selectedAlbum?.let(::openAlbum)
    }

    /** 下载单集；无播放地址时按当前内容源先解析官方音源。 */
    fun startDownload(track: PlayableItem) {
        viewModelScope.launch {
            val status = _uiState.value.downloads[track.id]?.status
            if (status == DownloadStatus.COMPLETED || status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PENDING) {
                return@launch
            }
            val album = _uiState.value.selectedAlbum
            var ready = track.copy(
                collectionTitle = track.collectionTitle ?: album?.title,
                author = track.author ?: album?.author,
                coverUrl = track.coverUrl ?: album?.coverUrl
            )
            if (ready.audioUrl.isNullOrBlank() || ready.id.startsWith("plugin:")) {
                val resolved = runCatching { resolvePlayMedia(_uiState.value.sourcePlatform, ready) }.getOrNull()
                if (resolved == null || resolved.url.isBlank()) {
                    _uiState.update { it.copy(message = "《${track.title}》暂无公开音源，无法下载") }
                    return@launch
                }
                ready = ready.copy(audioUrl = resolved.url, audioHeaders = resolved.headers)
            }
            runCatching { downloadRepository.startDownload(ready) }
                .onFailure { _uiState.update { it.copy(message = "无法开始下载") } }
        }
    }

    /** 更多菜单：下载整本书的全部章节（自动跳过已下载 / 下载中 / 无公开音源的条目）。 */
    fun downloadAllSelectedAlbum() {
        viewModelScope.launch {
            loadAllTracks()
            val tracks = _uiState.value.albumTracks
            if (tracks.isEmpty()) {
                _uiState.update { it.copy(message = "节目单为空，暂时无法下载") }
                return@launch
            }
            downloadBatch(tracks)
        }
    }

    /** 更多菜单：按集数区间下载。[start]、[end] 为从 1 开始的闭区间，超出范围自动收敛。 */
    fun downloadSelectedRange(start: Int, end: Int) {
        viewModelScope.launch {
            loadAllTracks()
            val tracks = _uiState.value.albumTracks
            if (tracks.isEmpty()) {
                _uiState.update { it.copy(message = "节目单为空，暂时无法下载") }
                return@launch
            }
            val from = start.coerceIn(1, tracks.size)
            val to = end.coerceIn(from, tracks.size)
            downloadBatch(tracks.subList(from - 1, to))
        }
    }

    private suspend fun downloadBatch(items: List<PlayableItem>) {
        val platform = _uiState.value.sourcePlatform
        val album = _uiState.value.selectedAlbum
        val statuses = _uiState.value.downloads
        var started = 0
        var already = 0
        var skipped = 0
        for (track in items) {
            when (statuses[track.id]?.status) {
                DownloadStatus.COMPLETED, DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> {
                    already++
                    continue
                }
                else -> Unit
            }
            var ready = track.copy(
                collectionTitle = track.collectionTitle ?: album?.title,
                author = track.author ?: album?.author,
                coverUrl = track.coverUrl ?: album?.coverUrl
            )
            if (ready.audioUrl.isNullOrBlank() || ready.id.startsWith("plugin:")) {
                val resolved = runCatching { resolvePlayMedia(platform, ready) }.getOrNull()
                if (resolved == null || resolved.url.isBlank()) {
                    skipped++
                    continue
                }
                ready = ready.copy(audioUrl = resolved.url, audioHeaders = resolved.headers)
            }
            val ok = runCatching { downloadRepository.startDownload(ready) }.isSuccess
            if (ok) started++ else skipped++
        }
        val parts = buildList {
            if (started > 0) add("已开始下载 $started 集")
            if (already > 0) add("$already 集已下载或正在下载")
            if (skipped > 0) add("$skipped 集暂无公开音源已跳过")
        }
        _uiState.update { it.copy(message = parts.joinToString("，").ifEmpty { "没有可下载的章节" }) }
    }

    fun cancelDownload(itemId: String) {
        viewModelScope.launch { downloadRepository.cancelDownload(itemId) }
    }

    /** 暂停整本书当前下载中的任务（保留已下载完成与暂停记录） */
    fun pauseAlbumDownloads() {
        viewModelScope.launch {
            val tracks = _uiState.value.albumTracks
            val downloads = _uiState.value.downloads
            tracks.forEach { track ->
                val status = downloads[track.id]?.status
                if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PENDING) {
                    runCatching { downloadRepository.pauseDownload(track.id) }
                }
            }
            _uiState.update { it.copy(message = "已暂停下载") }
        }
    }

    /** 取消整本书未完成的下载（下载中 / 排队中 / 已暂停），已下载完成的保留 */
    fun cancelAlbumDownloads() {
        viewModelScope.launch {
            val tracks = _uiState.value.albumTracks
            val downloads = _uiState.value.downloads
            tracks.forEach { track ->
                val status = downloads[track.id]?.status
                if (status == DownloadStatus.DOWNLOADING || status == DownloadStatus.PENDING || status == DownloadStatus.PAUSED) {
                    runCatching { downloadRepository.cancelDownload(track.id) }
                }
            }
            _uiState.update { it.copy(message = "已取消未完成的下载") }
        }
    }

    /** 删除当前书籍全部已下载章节（含进行中的任务） */
    fun removeAllAlbumDownloads() {
        viewModelScope.launch {
            val tracks = _uiState.value.albumTracks
            val downloads = _uiState.value.downloads
            var removed = 0
            tracks.forEach { track ->
                if (downloads[track.id] != null) {
                    runCatching { downloadRepository.removeDownload(track.id) }.onSuccess { removed++ }
                }
            }
            _uiState.update { it.copy(message = if (removed > 0) "已删除 $removed 集已下载内容" else "没有可删除的下载") }
        }
    }

    fun removeDownload(itemId: String) {
        viewModelScope.launch {
            runCatching { downloadRepository.removeDownload(itemId) }
                .onSuccess { _uiState.update { it.copy(message = "已删除下载文件") } }
                .onFailure { _uiState.update { it.copy(message = "删除下载失败") } }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------------
    // 内容源分发
    // ---------------------------------------------------------------------

    private suspend fun currentHot(platform: SourcePlatform): List<ContentCollection> = when (platform) {
        SourcePlatform.XIMALAYA -> ximalayaRepository.hotAlbums()
        SourcePlatform.BILIBILI -> bilibiliRepository.hotAudiobooks()
        // 其他来源：RSS 订阅 + 已导入插件源的分类首屏书籍
        SourcePlatform.OTHER -> otherSourcesRepository.hotCollections()
    }

    private suspend fun currentSearch(platform: SourcePlatform, keyword: String): List<ContentCollection> = when (platform) {
        SourcePlatform.XIMALAYA -> ximalayaRepository.searchAlbums(keyword)
        SourcePlatform.BILIBILI -> bilibiliRepository.searchAudiobooks(keyword)
        SourcePlatform.OTHER -> otherSourcesRepository.search(keyword)
    }

    private suspend fun currentDetail(collectionId: String): ContentCollection? = when (platformOf(collectionId)) {
        SourcePlatform.BILIBILI -> bilibiliRepository.collectionDetail(rawId(collectionId, BILI_PREFIX))
        SourcePlatform.OTHER -> otherSourcesRepository.feedDetail(rawId(collectionId, RSS_PREFIX))
        SourcePlatform.XIMALAYA -> ximalayaRepository.albumDetail(collectionId)
    }

    private suspend fun currentTracks(
        platform: SourcePlatform,
        collectionId: String,
        page: Int
    ): List<PlayableItem> = when (platform) {
        SourcePlatform.XIMALAYA -> ximalayaRepository.albumTracks(collectionId, page)
        SourcePlatform.BILIBILI -> bilibiliRepository.chapters(rawId(collectionId, BILI_PREFIX))
        SourcePlatform.OTHER -> otherSourcesRepository.feedItems(rawId(collectionId, RSS_PREFIX))
    }

    private suspend fun resolvePlayMedia(platform: SourcePlatform, track: PlayableItem): ResolvedAudio? = when (platform) {
        SourcePlatform.XIMALAYA -> ximalayaRepository.playUrl(track.platformItemId ?: track.id)
            ?.takeIf { it.isNotBlank() }?.let { ResolvedAudio(it) }
        SourcePlatform.BILIBILI -> bilibiliRepository.playUrl(
            rawId(track.collectionId, BILI_PREFIX),
            track.platformItemId ?: rawId(track.id, BILI_PREFIX)
        )?.takeIf { it.isNotBlank() }?.let { ResolvedAudio(it) }
        SourcePlatform.OTHER -> when {
            track.id.startsWith("plugin:") -> otherSourcesRepository.resolveAudio(track)
            else -> track.audioUrl?.takeIf { it.isNotBlank() }?.let {
                ResolvedAudio(it, track.audioHeaders.orEmpty())
            }
        }
    }

    private fun platformOf(collectionId: String): SourcePlatform = when {
        collectionId.startsWith(BILI_PREFIX) -> SourcePlatform.BILIBILI
        collectionId.startsWith(RSS_PREFIX) -> SourcePlatform.OTHER
        else -> SourcePlatform.XIMALAYA
    }

    private fun rawId(id: String, prefix: String): String = id.removePrefix(prefix)

    companion object {
        const val BILI_PREFIX = "bili:"
        const val RSS_PREFIX = "rss:"

        private fun sourceLabel(platform: SourcePlatform): String = when (platform) {
            SourcePlatform.XIMALAYA -> "喜马拉雅"
            SourcePlatform.BILIBILI -> "哔哩哔哩"
            SourcePlatform.OTHER -> "其他来源"
        }

        const val TRACK_PAGE_SIZE = 30
        const val MAX_TRACK_PAGES = 50

        fun formatBookmarkPosition(positionMs: Long): String {
            val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
        }
    }
}
