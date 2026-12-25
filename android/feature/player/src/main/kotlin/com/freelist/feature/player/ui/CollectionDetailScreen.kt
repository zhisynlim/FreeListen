package com.freelist.feature.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SourceType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * 播放页封面进入的节目 / 有声书详情：与发现页新版详情保持同一套 M3 结构。
 * 顶部返回、书架、更多；封面 + 官方元信息；显眼续播按钮；可搜索、定位、排序、分段的完整节目单。
 */
@Composable
internal fun CollectionDetailView(
    state: PlayerScreenState,
    onBack: () -> Unit,
    onToggleBookshelf: () -> Unit,
    onSelectTrack: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onDownloadItem: (PlayableItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onDownloadItems: (List<PlayableItem>) -> Unit,
    collectionBookmarks: List<Bookmark>,
    onJumpBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onUpdateBookmarkNote: (Long, String?) -> Unit = { _, _ -> }
) {
    val playback = state.playback
    val currentItem = playback.currentItem ?: return
    val collection = state.collection
    val tracks = playback.playlist
    val title = collection?.title ?: currentItem.collectionTitle ?: currentItem.title
    val author = collection?.author ?: currentItem.author
    val coverUrl = collection?.coverUrl ?: currentItem.coverUrl
    val description = collection?.description
    val category = collection?.category
    val totalCount = maxOf(collection?.itemCount ?: 0, tracks.size)
    val inBookshelf = state.inBookshelf
    val rangeSize = state.preferences.playlistRangeSize.coerceIn(5, 500)

    var showSearch by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var descending by rememberSaveable { mutableStateOf(false) }
    var selectedRangeStart by rememberSaveable { mutableStateOf(-1) }
    var pendingLocate by rememberSaveable { mutableStateOf(false) }
    var moreExpanded by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<PlayableItem?>(null) }
    var showRangeDialog by rememberSaveable { mutableStateOf(false) }
    var showBookmarks by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val indexedTracks = tracks.mapIndexed { index, track -> IndexedValue(index, track) }
    val lastListened = indexedTracks
        .filter { (state.progressMap[it.value.id]?.positionMs ?: 0L) > 0L }
        .maxByOrNull { state.progressMap[it.value.id]?.updatedAt ?: 0L }
    val locateTargetId = currentItem.id
    val resume = indexedTracks.firstOrNull { it.value.id == currentItem.id } ?: lastListened

    val filteredTracks = indexedTracks.filter { indexed ->
        val keywordMatches = query.isBlank() || indexed.value.title.contains(query.trim(), ignoreCase = true)
        val rangeMatches = query.isNotBlank() || selectedRangeStart < 0 ||
            indexed.index in selectedRangeStart until selectedRangeStart + rangeSize
        keywordMatches && rangeMatches
    }
    val displayedTracks = if (descending) filteredTracks.asReversed() else filteredTracks
    val rangeStarts = (0 until totalCount step rangeSize).toList()
    val trackHeaderCount = if (showSearch) 7 else 6

    LaunchedEffect(pendingLocate, tracks, query, selectedRangeStart, descending) {
        if (!pendingLocate) return@LaunchedEffect
        val targetOriginalIndex = tracks.indexOfFirst { it.id == locateTargetId }
        if (targetOriginalIndex >= 0) {
            query = ""
            selectedRangeStart = (targetOriginalIndex / rangeSize) * rangeSize
            val visibleIndex = displayedTracks.indexOfFirst { it.value.id == locateTargetId }
            if (visibleIndex >= 0) {
                listState.animateScrollToItem(trackHeaderCount + visibleIndex)
                pendingLocate = false
            }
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
            IconButton(onClick = onToggleBookshelf) {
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
                        text = { Text("下载全部章节") },
                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                        onClick = {
                            moreExpanded = false
                            onDownloadItems(tracks)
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
                        text = { Text("返回播放页") },
                        leadingIcon = { Icon(Icons.Rounded.Headphones, null) },
                        onClick = {
                            moreExpanded = false
                            onBack()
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
                ProgramHeader(
                    title = title,
                    author = author,
                    coverUrl = coverUrl,
                    category = category,
                    totalCount = totalCount,
                    sourceType = currentItem.sourceType,
                    collectionId = currentItem.collectionId
                )
                Spacer(Modifier.height(16.dp))
            }

            item(key = "program-description") {
                Text(
                    text = description?.takeIf { it.isNotBlank() } ?: "暂无节目简介",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (description.isNullOrBlank()) {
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
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = CircleShape,
                    enabled = tracks.isNotEmpty()
                ) {
                    Icon(
                        if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (playback.isPlaying) "暂停" else "继续播放",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                if (resume != null) {
                    val progress = state.progressMap[resume.value.id]
                    Text(
                        text = buildString {
                            append(if (resume.value.id == currentItem.id) "正在收听：" else "上次听到：")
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
                    IconButton(onClick = { pendingLocate = true }) {
                        Icon(
                            Icons.Rounded.MyLocation,
                            contentDescription = "定位当前播放集数",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { showSearch = !showSearch }) {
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
                            },
                            label = { Text("全部") }
                        )
                    }
                    items(rangeStarts) { start ->
                        val end = minOf(start + rangeSize, totalCount)
                        FilterChip(
                            selected = selectedRangeStart == start && query.isBlank(),
                            onClick = {
                                selectedRangeStart = start
                                query = ""
                            },
                            label = { Text("${start + 1}-$end") }
                        )
                    }
                }
                HorizontalDivider()
            }

            item(key = "list-status") {
                if (displayedTracks.isEmpty()) {
                    Text(
                        text = if (query.isBlank()) "暂无节目" else "没有找到包含“${query.trim()}”的集名",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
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
                    isCurrent = track.id == currentItem.id,
                    isPlaying = playback.isPlaying && track.id == currentItem.id,
                    onClick = { onSelectTrack(indexed.index) },
                    onDownload = {
                        when (download?.status) {
                            DownloadStatus.COMPLETED -> pendingRemove = track
                            DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> onCancelDownload(track.id)
                            else -> onDownloadItem(track)
                        }
                    }
                )
            }
        }
    }

    if (showRangeDialog) {
        RangeDownloadDialog(
            totalCount = totalCount,
            onConfirm = { start, end ->
                showRangeDialog = false
                if (tracks.isNotEmpty()) {
                    val from = start.coerceIn(1, tracks.size)
                    val to = end.coerceIn(from, tracks.size)
                    onDownloadItems(tracks.subList(from - 1, to))
                }
            },
            onDismiss = { showRangeDialog = false }
        )
    }

    if (showBookmarks) {
        CollectionBookmarksSheet(
            bookmarks = collectionBookmarks,
            onJump = { bookmark ->
                showBookmarks = false
                onJumpBookmark(bookmark)
            },
            onDelete = onDeleteBookmark,
            onUpdateNote = onUpdateBookmarkNote,
            onDismiss = { showBookmarks = false }
        )
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("删除已下载文件？") },
            text = { Text("将删除《${target.title}》的本地音频文件，之后需要重新下载。") },
            confirmButton = {
                TextButton(onClick = {
                    onRemoveDownload(target.id)
                    pendingRemove = null
                }) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingRemove = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun ProgramHeader(
    title: String,
    author: String?,
    coverUrl: String?,
    category: String?,
    totalCount: Int,
    sourceType: SourceType,
    collectionId: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(128.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (coverUrl.isNullOrBlank()) {
                Icon(
                    Icons.Rounded.Headphones,
                    contentDescription = null,
                    modifier = Modifier.size(52.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = "《$title》封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = title.ifBlank { "未命名节目" },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            ProgramMetaRow("作者 / 演播", author?.takeIf { it.isNotBlank() } ?: "未署名")
            ProgramMetaRow("状态", if (totalCount > 0) "更新至 $totalCount 集" else "集数待更新")
            category?.takeIf { it.isNotBlank() }?.let { ProgramMetaRow("分类", it) }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            ) {
                Text(
                    text = programSourceLabel(sourceType, collectionId),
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
internal fun ProgramTrackRow(
    index: Int,
    track: PlayableItem,
    progress: PlaybackProgress?,
    download: DownloadInfo?,
    isCurrent: Boolean,
    isPlaying: Boolean,
    selectionMode: Boolean = false,
    checked: Boolean = false,
    showDownload: Boolean = true,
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
            if (selectionMode) {
                Icon(
                    imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (checked) "取消选择第 ${index + 1} 集" else "选择第 ${index + 1} 集",
                    tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .size(22.dp)
                )
            }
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
                PlayingStatusIndicator(
                    isPlaying = isPlaying,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp)
                )
            }
            if (showDownload) when (download?.status) {
                DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> IconButton(onClick = onDownload) {
                    androidx.compose.material3.CircularProgressIndicator(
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

/**
 * 当前播放章节的播放状态指示器：
 * - 播放中：三根均衡器柱错相位上下律动，表达正在播放
 * - 暂停时：保持静态均衡器轮廓，不再动画
 */
@Composable
private fun PlayingStatusIndicator(
    isPlaying: Boolean,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val description = if (isPlaying) "正在播放" else "当前播放集数"
    Box(
        modifier = modifier
            .size(24.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        if (isPlaying) {
            val transition = rememberInfiniteTransition(label = "playingIndicator")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart
                ),
                label = "playingPhase"
            )
            EqualizerBars(phase = phase, tint = tint)
        } else {
            EqualizerBars(phase = null, tint = tint)
        }
    }
}

@Composable
private fun EqualizerBars(
    phase: Float?,
    tint: Color
) {
    Canvas(modifier = Modifier.size(width = 18.dp, height = 16.dp)) {
        val barCount = 3
        val barWidth = size.width * 0.24f
        val gap = (size.width - barWidth * barCount) / (barCount - 1)
        val fractions = if (phase == null) {
            // 暂停时的静态均衡器造型（与 Material Equalizer 视觉一致）
            listOf(0.45f, 1f, 0.68f)
        } else {
            List(barCount) { index ->
                val wave = sin(phase.toDouble() * 2.0 * PI + index * 2.1).toFloat()
                (0.28f + 0.72f * ((wave + 1f) / 2f)).coerceIn(0.28f, 1f)
            }
        }
        fractions.forEachIndexed { index, fraction ->
            val height = size.height * fraction
            val left = index * (barWidth + gap)
            val top = (size.height - height) / 2f
            drawRoundRect(
                color = tint,
                topLeft = Offset(left, top),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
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

/** 更多菜单 →「书签」：查看当前合集 / 书籍下的全部书签，点击跳转、长按备注、可删除 */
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
                    text = "还没有书签。播放时在播放页点「添加书签」，想记住的位置就会出现在这里。",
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
                                    text = "${formatPlaybackTime(bookmark.positionMs)} · 添加于 ${formatBookmarkDateTime(bookmark.createdAt)}",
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
        CollectionBookmarkNoteDialog(
            bookmark = target,
            positionLabel = formatPlaybackTime(target.positionMs),
            onDismiss = { noteTarget = null },
            onSave = { note ->
                onUpdateNote(target.id, note)
                noteTarget = null
            }
        )
    }
}

@Composable
private fun CollectionBookmarkNoteDialog(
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

private fun formatBookmarkDateTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun programSourceLabel(sourceType: SourceType, collectionId: String): String = when {
    collectionId.startsWith("bili:") -> "哔哩哔哩"
    collectionId.startsWith("rss:") -> "其他来源"
    sourceType == SourceType.LOCAL -> "本地"
    else -> "喜马拉雅"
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
