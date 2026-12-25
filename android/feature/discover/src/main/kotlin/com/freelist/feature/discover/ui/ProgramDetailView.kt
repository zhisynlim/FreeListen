package com.freelist.feature.discover.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SourcePlatform
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 有声书 / 节目详情页：官方元信息 + 显眼的续播按钮 + 可搜索、定位、排序和分段的完整节目单。
 * 单集点击后后台播放，页面保留下方全局迷你播放条与波浪进度条。
 */
@Composable
fun ProgramDetailView(
    state: DiscoverUiState,
    viewModel: DiscoverViewModel,
    onBack: () -> Unit = viewModel::closeAlbum,
    albumOverride: ContentCollection? = null
) {
    // albumOverride 用于预测性返回退场动画期间保持页面内容完整
    val album = albumOverride ?: state.selectedAlbum ?: return
    val tracks = state.albumTracks
    val totalCount = maxOf(album.itemCount, tracks.size)
    val isCurrentAlbum = state.currentCollectionId == album.id
    val inBookshelf = state.subscribedCollections.any { it.id == album.id }
    val rangeSize = state.playbackPreferences.playlistRangeSize.coerceIn(5, 500)

    var showSearch by rememberSaveable(album.id) { mutableStateOf(false) }
    var query by rememberSaveable(album.id) { mutableStateOf("") }
    var descending by rememberSaveable(album.id) { mutableStateOf(false) }
    var selectedRangeStart by rememberSaveable(album.id) { mutableStateOf(-1) }
    var pendingLocate by rememberSaveable(album.id) { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<PlayableItem?>(null) }
    var showRangeDialog by rememberSaveable(album.id) { mutableStateOf(false) }
    var showBookmarks by rememberSaveable(album.id) { mutableStateOf(false) }
    var showConfirmDownloadAll by rememberSaveable(album.id) { mutableStateOf(false) }
    var showDownloadProgress by rememberSaveable(album.id) { mutableStateOf(false) }
    var showConfirmDeleteAll by rememberSaveable(album.id) { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val indexedTracks = tracks.mapIndexed { index, track -> IndexedValue(index, track) }
    val lastListened = indexedTracks
        .filter { (state.progressMap[it.value.id]?.positionMs ?: 0L) > 0L }
        .maxByOrNull { state.progressMap[it.value.id]?.updatedAt ?: 0L }
    val locateTargetId = if (isCurrentAlbum) state.currentItemId else lastListened?.value?.id

    // 整本下载进度统计：已下载 / 下载中 / 已暂停，菜单项据此显示「下载进度 %」
    val albumDownloadInfos = tracks.mapNotNull { state.downloads[it.id] }
    val completedCount = albumDownloadInfos.count { it.status == DownloadStatus.COMPLETED }
    val activeDownloadCount = albumDownloadInfos.count {
        it.status == DownloadStatus.DOWNLOADING || it.status == DownloadStatus.PENDING
    }
    val pausedDownloadCount = albumDownloadInfos.count { it.status == DownloadStatus.PAUSED }
    val downloadTotalCount = maxOf(totalCount, tracks.size).coerceAtLeast(1)
    val downloadStarted = albumDownloadInfos.any {
        it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.DOWNLOADING ||
            it.status == DownloadStatus.PENDING || it.status == DownloadStatus.PAUSED ||
            it.status == DownloadStatus.FAILED
    }
    val overallDownloadPercent = if (tracks.isEmpty()) 0 else {
        val sum = tracks.sumOf { track ->
            val info = state.downloads[track.id]
            when (info?.status) {
                DownloadStatus.COMPLETED -> 100
                DownloadStatus.DOWNLOADING -> info.progress.coerceIn(0, 100)
                else -> 0
            }
        }
        (sum / downloadTotalCount).coerceIn(0, 100)
    }

    val filteredTracks = indexedTracks.filter { indexed ->
        val keywordMatches = query.isBlank() || indexed.value.title.contains(query.trim(), ignoreCase = true)
        val rangeMatches = query.isNotBlank() || selectedRangeStart < 0 ||
            indexed.index in selectedRangeStart until selectedRangeStart + rangeSize
        keywordMatches && rangeMatches
    }
    val displayedTracks = if (descending) filteredTracks.asReversed() else filteredTracks
    val rangeStarts = (0 until totalCount step rangeSize).toList()
    val trackHeaderCount = if (showSearch) 7 else 6

    LaunchedEffect(album.id) {
        if (state.sourcePlatform == SourcePlatform.XIMALAYA) {
            viewModel.ensureAllTracksLoaded()
        }
    }

    LaunchedEffect(pendingLocate, tracks, query, selectedRangeStart, descending) {
        if (!pendingLocate) return@LaunchedEffect
        val targetId = locateTargetId
        val targetOriginalIndex = tracks.indexOfFirst { it.id == targetId }
        if (targetOriginalIndex >= 0) {
            query = ""
            selectedRangeStart = (targetOriginalIndex / rangeSize) * rangeSize
            val visibleIndex = displayedTracks.indexOfFirst { it.value.id == targetId }
            if (visibleIndex >= 0) {
                listState.animateScrollToItem(trackHeaderCount + visibleIndex)
                pendingLocate = false
            }
        } else if (state.allTracksLoaded) {
            pendingLocate = false
        } else {
            viewModel.ensureAllTracksLoaded()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回上一级")
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = viewModel::toggleSelectedBookshelf) {
                Icon(
                    imageVector = if (inBookshelf) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (inBookshelf) "移出书架" else "加入书架",
                    tint = if (inBookshelf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { moreExpanded = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多功能")
                }
                DropdownMenu(expanded = moreExpanded, onDismissRequest = { moreExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text(if (downloadStarted) "下载进度 $overallDownloadPercent%" else "下载全部章节") },
                        leadingIcon = {
                            Icon(
                                if (downloadStarted) Icons.Rounded.DownloadDone else Icons.Rounded.Download,
                                null
                            )
                        },
                        onClick = {
                            moreExpanded = false
                            if (downloadStarted) showDownloadProgress = true else showConfirmDownloadAll = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("按区间下载") },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                        onClick = {
                            moreExpanded = false
                            showRangeDialog = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("书签") },
                        leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, null) },
                        onClick = {
                            moreExpanded = false
                            showBookmarks = true
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("刷新官方节目信息") },
                        leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                        onClick = {
                            moreExpanded = false
                            viewModel.refreshSelectedAlbum()
                        }
                    )
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp)
        ) {
            item(key = "program-header") {
                ProgramHeader(state = state)
                Spacer(Modifier.height(16.dp))
            }

            item(key = "program-description") {
                Text(
                    text = album.description?.takeIf { it.isNotBlank() } ?: "暂无节目简介",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (album.description.isNullOrBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    lineHeight = 22.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(16.dp))
            }

            item(key = "program-play") {
                Button(
                    onClick = viewModel::playOrPauseSelectedAlbum,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = CircleShape,
                    enabled = tracks.isNotEmpty() || isCurrentAlbum
                ) {
                    Icon(
                        if (isCurrentAlbum && state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isCurrentAlbum && state.isPlaying -> "暂停"
                            isCurrentAlbum || lastListened != null -> "继续播放"
                            else -> "开始播放"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                val resume = if (isCurrentAlbum) {
                    indexedTracks.firstOrNull { it.value.id == state.currentItemId }
                } else {
                    lastListened
                }
                if (resume != null) {
                    val progress = state.progressMap[resume.value.id]
                    Text(
                        text = buildString {
                            append(if (isCurrentAlbum) "正在收听：" else "上次听到：")
                            append(resume.value.title)
                            if (progress != null && progress.positionMs > 0L) {
                                append(" · ").append(formatListenedPosition(progress.positionMs))
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
            }

            item(key = "list-controls") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "共 $totalCount 集",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    if (locateTargetId != null) {
                        IconButton(onClick = { pendingLocate = true }) {
                            Icon(
                                Icons.Rounded.MyLocation,
                                contentDescription = if (isCurrentAlbum) "定位当前播放集数" else "定位上次收听集数",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) query = "" else viewModel.ensureAllTracksLoaded()
                    }) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = if (showSearch) "关闭搜索" else "搜索集名",
                            tint = if (showSearch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { descending = !descending }) {
                        Icon(
                            Icons.Rounded.SwapVert,
                            contentDescription = if (descending) "切换为正序" else "切换为倒序",
                            tint = if (descending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showSearch) {
                item(key = "list-search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            selectedRangeStart = -1
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        singleLine = true,
                        shape = CircleShape,
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清空搜索")
                                }
                            }
                        },
                        placeholder = { Text("输入集名关键词快速定位") }
                    )
                }
            }

            item(key = "list-ranges") {
                LazyRow(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedRangeStart < 0,
                            onClick = {
                                selectedRangeStart = -1
                                query = ""
                                viewModel.ensureAllTracksLoaded()
                            },
                            label = { Text("全部", fontSize = 14.sp) }
                        )
                    }
                    items(rangeStarts) { start ->
                        val end = minOf(start + rangeSize, totalCount)
                        FilterChip(
                            selected = selectedRangeStart == start && query.isBlank(),
                            onClick = {
                                selectedRangeStart = start
                                query = ""
                                viewModel.ensureAllTracksLoaded()
                            },
                            label = { Text("${start + 1}-$end", fontSize = 14.sp) }
                        )
                    }
                }
                HorizontalDivider()
            }

            item(key = "list-status") {
                when {
                    state.isLoadingTracks -> Row(
                        modifier = Modifier.padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            text = if (tracks.isEmpty()) "正在加载官方节目单…" else "正在补全剩余集数…",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    state.trackError != null -> Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.trackError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::ensureAllTracksLoaded) { Text("重试") }
                    }
                    displayedTracks.isEmpty() -> Text(
                        text = if (query.isBlank()) "暂无节目" else "没有找到包含“${query.trim()}”的集名",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                    else -> Spacer(Modifier.height(4.dp))
                }
            }

            items(displayedTracks, key = { it.value.id }) { indexed ->
                val track = indexed.value
                val download = state.downloads[track.id]
                ProgramTrackRow(
                    index = indexed.index,
                    track = track,
                    progress = state.progressMap[track.id],
                    download = download,
                    isCurrent = isCurrentAlbum && track.id == state.currentItemId,
                    isPlaying = isCurrentAlbum && state.isPlaying && track.id == state.currentItemId,
                    onClick = { viewModel.playTrack(track) },
                    onDownload = {
                        when (download?.status) {
                            DownloadStatus.COMPLETED -> pendingRemove = track
                            DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> viewModel.cancelDownload(track.id)
                            else -> viewModel.startDownload(track)
                        }
                    }
                )
            }

            if (!state.isLoadingTracks && state.hasMoreTracks && tracks.isNotEmpty()) {
                item(key = "load-more") {
                    TextButton(
                        onClick = viewModel::loadMoreTracks,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("加载更多") }
                }
            }
        }
    }

    if (showRangeDialog) {
        RangeDownloadDialog(
            totalCount = totalCount,
            onConfirm = { start, end ->
                showRangeDialog = false
                viewModel.downloadSelectedRange(start, end)
            },
            onDismiss = { showRangeDialog = false }
        )
    }

    if (showBookmarks) {
        CollectionBookmarksSheet(
            bookmarks = state.bookmarks,
            onJump = { bookmark ->
                showBookmarks = false
                viewModel.jumpToBookmark(bookmark)
            },
            onDelete = viewModel::deleteBookmark,
            onUpdateNote = viewModel::updateBookmarkNote,
            onDismiss = { showBookmarks = false }
        )
    }

    if (showConfirmDownloadAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDownloadAll = false },
            icon = { Icon(Icons.Rounded.Download, contentDescription = null) },
            title = { Text("下载全部章节？") },
            text = {
                Text("将下载《${album.title}》全部 $downloadTotalCount 集音频到本地，可能占用较多存储空间。确认后可在「下载进度」里暂停、取消或删除。")
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDownloadAll = false
                    viewModel.downloadAllSelectedAlbum()
                }) { Text("开始下载") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDownloadAll = false }) { Text("取消") }
            }
        )
    }

    if (showDownloadProgress) {
        AlertDialog(
            onDismissRequest = { showDownloadProgress = false },
            icon = { Icon(Icons.Rounded.DownloadDone, contentDescription = null) },
            title = { Text("下载进度 $overallDownloadPercent%") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = buildString {
                            append("已完成 $completedCount / $downloadTotalCount 集")
                            if (activeDownloadCount > 0) append(" · 下载中 $activeDownloadCount 集")
                            if (pausedDownloadCount > 0) append(" · 已暂停 $pausedDownloadCount 集")
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { overallDownloadPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (activeDownloadCount > 0) {
                            TextButton(onClick = { viewModel.pauseAlbumDownloads() }) { Text("暂停") }
                        }
                        if (pausedDownloadCount > 0 || (activeDownloadCount == 0 && completedCount < downloadTotalCount)) {
                            TextButton(onClick = { viewModel.downloadAllSelectedAlbum() }) { Text("继续下载") }
                        }
                        if (activeDownloadCount > 0 || pausedDownloadCount > 0) {
                            TextButton(onClick = {
                                viewModel.cancelAlbumDownloads()
                                showDownloadProgress = false
                            }) { Text("取消下载") }
                        }
                    }
                    if (completedCount > 0 || activeDownloadCount > 0 || pausedDownloadCount > 0) {
                        TextButton(onClick = { showConfirmDeleteAll = true }) {
                            Text("删除所有已下载章节", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDownloadProgress = false }) { Text("关闭") }
            }
        )
    }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("删除所有已下载章节？") },
            text = { Text("将删除《${album.title}》全部已下载及进行中的音频文件，之后需要重新下载。") },
            confirmButton = {
                TextButton(onClick = {
                    showConfirmDeleteAll = false
                    showDownloadProgress = false
                    viewModel.removeAllAlbumDownloads()
                }) { Text("全部删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) { Text("取消") }
            }
        )
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("删除已下载文件？") },
            text = { Text("将删除《${target.title}》的本地音频文件，之后需要重新下载。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeDownload(target.id)
                    pendingRemove = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingRemove = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ProgramHeader(state: DiscoverUiState) {
    val album = state.selectedAlbum ?: return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        val isBili = album.id.startsWith("bili:") || album.platformRef?.platform == "bilibili"
        var rawCoverRatio by remember(album.coverUrl) { mutableStateOf(1f) }
        val coverRatio = rawCoverRatio.coerceIn(0.75f, 1.6f)
        Box(
            modifier = if (isBili) {
                Modifier
                    .size(128.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            } else {
                Modifier
                    .height(128.dp)
                    .width(128.dp * coverRatio)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            },
            contentAlignment = Alignment.Center
        ) {
            if (album.coverUrl.isNullOrBlank()) {
                Icon(
                    Icons.Rounded.Headphones,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                AsyncImage(
                    model = album.coverUrl,
                    contentDescription = "《${album.title}》封面",
                    contentScale = if (isBili) ContentScale.Crop else ContentScale.Fit,
                    onSuccess = { state ->
                        if (!isBili) {
                            val drawable = state.result.drawable
                            if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                                rawCoverRatio = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = album.title.ifBlank { "未命名节目" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            ProgramMetaRow("作者 / 演播", album.author?.takeIf { it.isNotBlank() } ?: "未署名")
            ProgramMetaRow("状态", if (album.itemCount > 0) "更新至 ${album.itemCount} 集" else "集数待更新")
            album.category?.takeIf { it.isNotBlank() }?.let { ProgramMetaRow("分类", it) }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Text(
                    text = programSourceLabel(state.sourcePlatform),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ProgramMetaRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ProgramTrackRow(
    index: Int,
    track: PlayableItem,
    progress: PlaybackProgress?,
    download: DownloadInfo?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 不再显示客户端推导的序号；章节顺序沿用内容源官方顺序（orderNo）
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val position = progress?.positionMs ?: track.positionMs
                val duration = progress?.durationMs?.takeIf { it > 0L } ?: track.durationMs ?: 0L
                if (position > 0L && duration > 0L) {
                    val percent = (position * 100 / duration).toInt().coerceIn(0, 100)
                    Text(
                        text = "听至 ${formatListenedPosition(position)} · $percent%",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isSystemInDarkTheme()) Color(0xFF9EC2FF) else Color(0xFF0D47A1),
                        modifier = Modifier.padding(top = 3.dp)
                    )
                } else {
                    Text(
                        text = buildString {
                            append(formatTrackDuration(track.durationMs))
                            if (isCurrent) append(if (isPlaying) " · 正在播放" else " · 当前集")
                            when (download?.status) {
                                DownloadStatus.FAILED -> append(" · 下载失败，点击重试")
                                DownloadStatus.PAUSED -> append(" · 下载已暂停")
                                else -> Unit
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (download?.status == DownloadStatus.FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(top = 3.dp)
                    )
                }
            }
            if (isCurrent) {
                Icon(
                    Icons.Rounded.Equalizer,
                    contentDescription = if (isPlaying) "正在播放" else "当前播放集数",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            when (download?.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> IconButton(onClick = onDownload) {
                    CircularProgressIndicator(
                        progress = { ((download?.progress ?: 0).coerceIn(0, 100)) / 100f },
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                }
                else -> IconButton(onClick = onDownload) {
                    Icon(
                        imageVector = if (download?.status == DownloadStatus.COMPLETED) {
                            Icons.Rounded.DownloadDone
                        } else {
                            Icons.Rounded.Download
                        },
                        contentDescription = when (download?.status) {
                            DownloadStatus.COMPLETED -> "已下载，点击删除"
                            DownloadStatus.FAILED -> "下载失败，点击重试"
                            else -> "下载第 ${index + 1} 集"
                        },
                        tint = when (download?.status) {
                            DownloadStatus.COMPLETED -> MaterialTheme.colorScheme.primary
                            DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

/** 更多菜单 →「按区间下载」：输入起始集 / 结束集后下载这一段章节 */
@Composable
private fun RangeDownloadDialog(
    totalCount: Int,
    onConfirm: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var startText by remember { mutableStateOf("") }
    var endText by remember { mutableStateOf("") }
    val start = startText.toIntOrNull()
    val end = endText.toIntOrNull()
    val startValid = start != null && start in 1..totalCount
    val endValid = end != null && end in 1..totalCount
    val valid = startValid && endValid && start!! <= end!!
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("按区间下载") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "当前共 $totalCount 集，请输入要下载的起始集与结束集。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = startText,
                        onValueChange = { startText = it.filter(Char::isDigit).take(5) },
                        label = { Text("起始集") },
                        placeholder = { Text("如 1") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                        isError = startText.isNotEmpty() && !startValid,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = endText,
                        onValueChange = { endText = it.filter(Char::isDigit).take(5) },
                        label = { Text("结束集") },
                        placeholder = { Text("如 50") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        isError = endText.isNotEmpty() && !endValid,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (startValid && endValid && start!! > end!!) {
                    Text(
                        text = "起始集不能大于结束集",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (valid) onConfirm(start!!, end!!) }, enabled = valid) { Text("开始下载") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 更多菜单 →「书签」：查看这本书下的全部书签，点击跳转、长按备注、可删除 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CollectionBookmarksSheet(
    bookmarks: List<Bookmark>,
    onJump: (Bookmark) -> Unit,
    onDelete: (Long) -> Unit,
    onUpdateNote: (Long, String?) -> Unit,
    onDismiss: () -> Unit
) {
    var noteTarget by remember { mutableStateOf<Bookmark?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "书签",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (bookmarks.isNotEmpty()) {
                    Text(
                        text = "共 ${bookmarks.size} 个",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = "点击跳到对应位置，长按可添加 / 修改备注",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(10.dp))
            if (bookmarks.isEmpty()) {
                Text(
                    text = "这本书还没有书签。播放时在播放页点「添加书签」，想记住的位置就会出现在这里。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(bookmarks, key = { it.id }) { bookmark ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .combinedClickable(
                                    onClick = { onJump(bookmark) },
                                    onLongClick = { noteTarget = bookmark }
                                )
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (bookmark.note.isNullOrBlank()) {
                                            Icons.Rounded.BookmarkAdd
                                        } else {
                                            Icons.Rounded.Edit
                                        },
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bookmark.itemTitle.ifBlank { "未命名章节" },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!bookmark.note.isNullOrBlank()) {
                                    Text(
                                        text = bookmark.note.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                Text(
                                    text = "${formatBookmarkPosition(bookmark.positionMs)} · 添加于 ${formatBookmarkDate(bookmark.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                            IconButton(onClick = { onDelete(bookmark.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "删除书签")
                            }
                        }
                    }
                }
            }
        }
    }

    noteTarget?.let { target ->
        DetailBookmarkNoteDialog(
            bookmark = target,
            positionLabel = formatBookmarkPosition(target.positionMs),
            onDismiss = { noteTarget = null },
            onSave = { note ->
                onUpdateNote(target.id, note)
                noteTarget = null
            }
        )
    }
}

@Composable
private fun DetailBookmarkNoteDialog(
    bookmark: Bookmark,
    positionLabel: String,
    onDismiss: () -> Unit,
    onSave: (String?) -> Unit
) {
    var text by remember(bookmark.id, bookmark.note) { mutableStateOf(bookmark.note.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("书签备注", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "${bookmark.itemTitle.ifBlank { "未命名章节" }} · $positionLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(80) },
                    maxLines = 3,
                    label = { Text("备注（选填）") },
                    placeholder = { Text("例如：重点观点 / 想回顾的片段") },
                    supportingText = { Text("${text.length}/80 · 留空保存可清除备注") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text.trim().takeIf { it.isNotEmpty() }) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

private fun formatBookmarkPosition(positionMs: Long): String {
    val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}

private fun formatBookmarkDate(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun programSourceLabel(platform: SourcePlatform): String = when (platform) {
    SourcePlatform.XIMALAYA -> "喜马拉雅"
    SourcePlatform.BILIBILI -> "哔哩哔哩"
    SourcePlatform.OTHER -> "其他来源"
}

private fun formatListenedPosition(positionMs: Long): String {
    val totalSeconds = (positionMs / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "${hours}小时${minutes}分${seconds}秒" else "${minutes}分${seconds}秒"
}

private fun formatTrackDuration(durationMs: Long?): String {
    if (durationMs == null || durationMs <= 0L) return "时长未知"
    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
