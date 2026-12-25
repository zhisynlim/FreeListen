package com.freelist.feature.library.ui

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.ItemType
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.RecentBook
import com.freelist.domain.repository.BookmarkRepository
import com.freelist.domain.repository.DownloadRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.player.controller.PlayerController
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val downloadRepository: DownloadRepository,
    private val playerController: PlayerController
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    /** 打开播放页的请求计数；跳转后由 [consumeOpenPlayerEvent] 复位 */
    private val _openPlayerRequest = MutableStateFlow(0L)
    val openPlayerRequest: StateFlow<Long> = _openPlayerRequest.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepository.observeCollections()
                .catch { throwable -> _uiState.update { it.copy(message = throwable.message ?: "书架加载失败") } }
                .collect { collections -> _uiState.update { it.copy(collections = collections) } }
        }
        viewModelScope.launch {
            libraryRepository.observeGroups().collect { groups ->
                _uiState.update { it.copy(groups = groups) }
            }
        }
        viewModelScope.launch {
            libraryRepository.observeRecentBooks().collect { recent ->
                _uiState.update { it.copy(recent = recent) }
            }
        }
        viewModelScope.launch {
            libraryRepository.observeItemCollectionMap().collect { map ->
                _uiState.update { it.copy(itemCollectionMap = map) }
            }
        }
        viewModelScope.launch {
            bookmarkRepository.observeAll().collect { bookmarks ->
                _uiState.update { it.copy(bookmarks = bookmarks) }
            }
        }
        viewModelScope.launch {
            downloadRepository.observeAllDownloads().collect { downloads ->
                _uiState.update { it.copy(downloads = downloads) }
            }
        }
        viewModelScope.launch {
            // 只关心当前合集 / 集数 / 播放状态，避免播放进度每 500ms 刷新时无意义地重建书架状态
            playerController.state
                .map { playback ->
                    Triple(
                        playback.currentItem?.collectionId,
                        playback.currentIndex,
                        playback.isPlaying
                    )
                }
                .distinctUntilChanged()
                .collect { (collectionId, index, playing) ->
                    _uiState.update {
                        it.copy(
                            currentCollectionId = collectionId,
                            currentIndex = index,
                            isPlaying = playing
                        )
                    }
                }
        }
        viewModelScope.launch {
            libraryRepository.observeAllProgress()
                .catch { /* 进度异常保持现状 */ }
                .collect { rows ->
                    _uiState.update { it.copy(progressMap = rows.associateBy { row -> row.itemId }) }
                }
        }
    }

    fun switchTab(tab: LibraryTab) {
        _uiState.update { it.copy(tab = tab, actionFor = null, groupPickerFor = null) }
    }

    // ---- 播放 ----

    /** 点击书架节目：加载其条目并按顺序开始播放 */
    fun openCollection(collection: ContentCollection) {
        viewModelScope.launch {
            val items = runCatching { libraryRepository.observeItems(collection.id).first() }
                .getOrDefault(emptyList())
            if (items.isEmpty()) {
                _uiState.update { it.copy(message = "《${collection.title}》暂无可播放的条目，请到「发现」重新打开") }
                return@launch
            }
            val (targetIndex, resumeMs) = shelfResumeTarget(collection.id, items)
            playItems(collection, items, startIndex = targetIndex, resumeMs = resumeMs)
            _openPlayerRequest.value = _openPlayerRequest.value + 1
        }
    }

    /** 书架播放按钮：后台播放，不离开书架；若正在播本合集则暂停 / 继续切换 */
    fun playCollectionBackground(collection: ContentCollection) {
        if (_uiState.value.currentCollectionId == collection.id) {
            playerController.togglePlayPause()
            return
        }
        viewModelScope.launch {
            val items = runCatching { libraryRepository.observeItems(collection.id).first() }
                .getOrDefault(emptyList())
            if (items.isEmpty()) {
                _uiState.update { it.copy(message = "《${collection.title}》暂无可播放的条目，请到「发现」重新打开") }
                return@launch
            }
            val (targetIndex, resumeMs) = shelfResumeTarget(collection.id, items)
            playItems(collection, items, startIndex = targetIndex, resumeMs = resumeMs)
        }
    }

    /** 打开节目详情介绍（书架内覆盖页，不跳转播放页） */
    fun openCollectionDetail(collection: ContentCollection) {
        _uiState.update { it.copy(detailFor = collection) }
    }

    fun closeDetail() {
        _uiState.update { it.copy(detailFor = null) }
    }

    /** 点击最近播放条目：优先用书架 / 已存条目的完整节目单续播；非书架书籍用最近条目快照直接播放 */
    fun openRecent(recent: RecentBook) {
        viewModelScope.launch {
            val item = recent.item
            val collection = _uiState.value.collections.firstOrNull { it.id == item.collectionId }
                ?: recent.collection
            val items = runCatching { libraryRepository.observeItems(item.collectionId).first() }
                .getOrDefault(emptyList())
            val targetIndex = items.indexOfFirst { it.id == item.id }
            if (targetIndex >= 0) {
                playItems(collection, items, startIndex = targetIndex, resumeMs = item.positionMs)
            } else {
                val snapshot = item.copy(
                    collectionTitle = item.collectionTitle ?: collection.title,
                    author = item.author ?: collection.author,
                    coverUrl = item.coverUrl ?: collection.coverUrl
                )
                if (snapshot.audioUrl.isNullOrBlank()) {
                    _uiState.update { it.copy(message = "该条目的播放地址已失效，请打开详情页重新播放") }
                    return@launch
                }
                playItems(collection, listOf(snapshot), startIndex = 0, resumeMs = item.positionMs)
            }
            _openPlayerRequest.value = _openPlayerRequest.value + 1
        }
    }

    // ---- 最近播放管理 ----

    /** 把最近播放的书加入书架（非书架书籍用最近条目快照建一份可播放条目） */
    fun addRecentToBookshelf(recent: RecentBook) {
        viewModelScope.launch {
            val collection = recent.collection
            val items = runCatching { libraryRepository.observeItems(collection.id).first() }
                .getOrDefault(emptyList())
            val toSave = items.ifEmpty {
                listOf(
                    recent.item.copy(
                        collectionTitle = recent.item.collectionTitle ?: collection.title,
                        author = recent.item.author ?: collection.author,
                        coverUrl = recent.item.coverUrl ?: collection.coverUrl
                    )
                )
            }
            runCatching { libraryRepository.addToBookshelf(collection, toSave) }
                .onSuccess { _uiState.update { it.copy(message = "已加入书架") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "加入书架失败") } }
        }
    }

    fun removeRecentBook(collectionId: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.removeRecentBook(collectionId) }
                .onSuccess { _uiState.update { it.copy(message = "已删除播放记录") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "删除记录失败") } }
        }
    }

    fun removeRecentBooks(collectionIds: List<String>) {
        if (collectionIds.isEmpty()) return
        viewModelScope.launch {
            runCatching { libraryRepository.removeRecentBooks(collectionIds) }
                .onSuccess { _uiState.update { it.copy(message = "已删除 ${collectionIds.size} 条记录") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "删除记录失败") } }
        }
    }

    fun clearRecentBooks() {
        viewModelScope.launch {
            runCatching { libraryRepository.clearRecentBooks() }
                .onSuccess { _uiState.update { it.copy(message = "已清空最近播放") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "清空失败") } }
        }
    }

    /** 点击书签：定位到对应条目并从书签位置开始播放 */
    fun openBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            val items = runCatching { libraryRepository.observeItems(bookmark.collectionId).first() }
                .getOrDefault(emptyList())
            val target = items.firstOrNull { it.id == bookmark.itemId }
            if (target == null) {
                _uiState.update { it.copy(message = "书签对应的条目已不存在") }
                return@launch
            }
            val collection = _uiState.value.collections.firstOrNull { it.id == bookmark.collectionId }
            playItems(collection, items, startIndex = items.indexOf(target), resumeMs = bookmark.positionMs)
            _openPlayerRequest.value = _openPlayerRequest.value + 1
        }
    }

    /** 点击已下载条目：优先本地文件播放 */
    fun openDownload(info: DownloadInfo) {
        viewModelScope.launch {
            for (collection in _uiState.value.collections) {
                val items = runCatching { libraryRepository.observeItems(collection.id).first() }
                    .getOrDefault(emptyList())
                val target = items.firstOrNull { it.id == info.itemId }
                if (target != null) {
                    playItems(collection, items, startIndex = items.indexOf(target), localOverride = info.localUri)
                    _openPlayerRequest.value = _openPlayerRequest.value + 1
                    return@launch
                }
            }
            _uiState.update { it.copy(message = "未找到该下载条目") }
        }
    }

    /**
     * 书架启动播放时恢复该书籍退出前的章节与进度：
     * 优先使用最近播放表记录的最后一集，位置取进度表最新 positionMs；无记录则从第一集开始。
     */
    private suspend fun shelfResumeTarget(
        collectionId: String,
        items: List<PlayableItem>
    ): Pair<Int, Long> {
        if (items.isEmpty()) return 0 to 0L
        val ids = items.map { it.id }.toSet()
        val progressRows = runCatching { libraryRepository.observeAllProgress().first() }
            .getOrDefault(emptyList())
            .filter { it.itemId in ids }
        val recentItemId = _uiState.value.recent
            .firstOrNull { it.collection.id == collectionId }
            ?.item?.id
            ?.takeIf { it in ids }
        val latestProgressItemId = progressRows
            .filter { it.positionMs > 0L }
            .maxByOrNull { it.updatedAt }
            ?.itemId
        val targetId = recentItemId ?: latestProgressItemId ?: items.first().id
        val index = items.indexOfFirst { it.id == targetId }.takeIf { it >= 0 } ?: 0
        val position = progressRows.firstOrNull { it.itemId == items[index].id }?.positionMs ?: 0L
        return index to position.coerceAtLeast(0L)
    }

    private suspend fun playItems(
        collection: ContentCollection?,
        items: List<PlayableItem>,
        startIndex: Int,
        resumeMs: Long = 0L,
        localOverride: String? = null
    ) {
        val enriched = items.map { item ->
            val local = localOverride ?: runCatching { downloadRepository.localUri(item.id) }.getOrNull()
            item.copy(
                collectionTitle = item.collectionTitle ?: collection?.title,
                author = item.author ?: collection?.author,
                coverUrl = item.coverUrl ?: collection?.coverUrl,
                audioUrl = local ?: item.audioUrl
            )
        }
        val resume = if (resumeMs > 0L) resumeMs else runCatching {
            libraryRepository.getProgress(ItemType.EPISODE.name, enriched[startIndex].id)?.positionMs ?: 0L
        }.getOrDefault(0L)
        playerController.playPlaylist(enriched, startIndex, resume)
    }

    // ---- 长按操作 ----

    fun showAction(collection: ContentCollection) {
        _uiState.update { it.copy(actionFor = collection, groupPickerFor = null) }
    }

    fun dismissAction() {
        _uiState.update { it.copy(actionFor = null) }
    }

    fun showGroupPicker(collection: ContentCollection) {
        _uiState.update { it.copy(groupPickerFor = collection, actionFor = null) }
    }

    fun dismissGroupPicker() {
        _uiState.update { it.copy(groupPickerFor = null) }
    }

    /** 把当前条目分配到指定分组；groupTag 为 null 表示移出分组 */
    fun assignGroup(collection: ContentCollection, groupTag: String?) {
        viewModelScope.launch {
            runCatching { libraryRepository.assignGroup(collection.id, groupTag) }
                .onSuccess { _uiState.update { it.copy(groupPickerFor = null, actionFor = null) } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "分组设置失败") } }
        }
    }

    /** 新建分组并把当前条目移入（无选中条目时仅创建空分组） */
    fun createGroup(name: String) {
        val target = _uiState.value.groupPickerFor
        viewModelScope.launch {
            runCatching { libraryRepository.createGroup(name) }
                .onSuccess { group ->
                    if (target != null) assignGroup(target, group.id)
                    _uiState.update { it.copy(newGroupVisible = false, groupPickerFor = null) }
                }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "新建分组失败") } }
        }
    }

    fun showNewGroup() {
        _uiState.update { it.copy(newGroupVisible = true, actionFor = null) }
    }

    fun dismissNewGroup() {
        _uiState.update { it.copy(newGroupVisible = false) }
    }

    /** 刷新书架（数据来自数据库观察流，此处仅复位临时提示） */
    fun refresh() {
        _uiState.update { it.copy(message = null) }
    }

    /** 从书架移除条目（同时清理其下条目） */
    fun removeCollection(collection: ContentCollection) {
        viewModelScope.launch {
            runCatching { libraryRepository.removeFromBookshelf(collection.id) }
                .onSuccess { _uiState.update { it.copy(actionFor = null, message = "已移出书架") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "移除失败") } }
        }
    }

    /** 把选中的已下载音频复制到用户选择的目录（SAF 目录树） */
    fun exportDownloads(resolver: ContentResolver, treeUri: Uri, infos: List<DownloadInfo>) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
                    val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                    var exported = 0
                    infos.forEachIndexed { index, info ->
                        val path = info.filePath ?: return@forEachIndexed
                        val src = File(path)
                        if (!src.exists()) return@forEachIndexed
                        val ext = src.extension.takeIf { it.isNotBlank() } ?: "mp3"
                        val baseName = sanitizeExportName(info.title ?: info.itemId)
                        val mime = when (ext.lowercase()) {
                            "mp3" -> "audio/mpeg"
                            "m4a", "aac" -> "audio/mp4"
                            "ogg" -> "audio/ogg"
                            "wav" -> "audio/wav"
                            "flac" -> "audio/flac"
                            else -> "audio/*"
                        }
                        var doc = DocumentsContract.createDocument(resolver, parent, mime, "${index + 1}_$baseName.$ext")
                        if (doc == null) {
                            doc = DocumentsContract.createDocument(
                                resolver, parent, "application/octet-stream", "${index + 1}_$baseName.$ext"
                            )
                        }
                        if (doc != null) {
                            resolver.openOutputStream(doc)?.use { out ->
                                src.inputStream().use { input -> input.copyTo(out) }
                            }
                            exported++
                        }
                    }
                    exported
                }
            }
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(message = if (count > 0) "已导出 $count 个文件到所选目录" else "没有可导出的文件")
                }
            }.onFailure { t ->
                _uiState.update { it.copy(message = t.message ?: "导出失败") }
            }
        }
    }

    private fun sanitizeExportName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(60).ifBlank { "audio" }

    fun removeDownload(info: DownloadInfo) {
        viewModelScope.launch {
            runCatching { downloadRepository.removeDownload(info.itemId) }
                .onSuccess { _uiState.update { it.copy(message = "已删除下载文件") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "删除下载失败") } }
        }
    }

    fun deleteBookmark(bookmark: Bookmark) {
        viewModelScope.launch {
            runCatching { bookmarkRepository.deleteBookmark(bookmark.id) }
                .onSuccess { _uiState.update { it.copy(message = "已删除书签") } }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "删除书签失败") } }
        }
    }

    fun updateBookmarkNote(bookmark: Bookmark, note: String?) {
        viewModelScope.launch {
            runCatching { bookmarkRepository.updateBookmarkNote(bookmark.id, note) }
                .onSuccess {
                    _uiState.update {
                        it.copy(message = if (note.isNullOrBlank()) "已清除书签备注" else "已保存书签备注")
                    }
                }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "保存备注失败") } }
        }
    }

    /** 编辑书架书籍显示名称（本地生效，弹窗输入框默认填入当前名称） */
    fun renameCollection(collection: ContentCollection, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(message = "书籍名称不能为空") }
            return
        }
        if (trimmed == collection.title) {
            _uiState.update { it.copy(actionFor = null) }
            return
        }
        viewModelScope.launch {
            runCatching { libraryRepository.renameCollection(collection.id, trimmed) }
                .onSuccess {
                    _uiState.update {
                        it.copy(actionFor = null, message = "已重命名为《$trimmed》")
                    }
                }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "重命名失败") } }
        }
    }

    fun moveGroup(groupId: String, direction: Int) {
        viewModelScope.launch {
            runCatching { libraryRepository.moveGroup(groupId, direction) }
        }
    }

    fun deleteGroup(groupId: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.deleteGroup(groupId) }
                .onSuccess { _uiState.update { it.copy(message = "分组已删除") } }
        }
    }

    fun renameGroup(groupId: String, newName: String) {
        viewModelScope.launch {
            runCatching { libraryRepository.renameGroup(groupId, newName) }
                .onFailure { t -> _uiState.update { it.copy(message = t.message ?: "重命名失败") } }
        }
    }

    fun consumeOpenPlayerEvent() {
        _openPlayerRequest.value = 0L
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private fun MutableStateFlow<LibraryUiState>.update(block: (LibraryUiState) -> LibraryUiState) {
        value = block(value)
    }
}
