package com.freelist.feature.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.episodeNumberFromTitle
import com.freelist.player.model.PlayerUiState
import kotlinx.coroutines.launch

/**
 * 播放页「节目列表」底部面板：
 * - 复用书籍详情页的分段筛选（全部 / 1-50 / 51-100 …）与节目行样式
 * - 顶部：左侧共 N 集，右侧定位当前 / 正序倒序 / 关闭
 * - 每行右侧提供下载状态按钮：未下载可下载、下载中可取消、已下载可删除
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistSheet(
    playback: PlayerUiState,
    progressMap: Map<String, PlaybackProgress>,
    downloads: Map<String, DownloadInfo>,
    rangeSize: Int,
    onSelect: (Int) -> Unit,
    onDownloadItem: (PlayableItem) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRemoveDownload: (PlayableItem) -> Unit,
    onDismiss: () -> Unit
) {
    val playlist = playback.playlist
    var descending by rememberSaveable { mutableStateOf(false) }
    var selectedRangeIndex by rememberSaveable { mutableStateOf(-1) }

    val step = rangeSize.coerceAtLeast(1)
    // 统一按听书正序建立基准顺序（与详情页 / 书架一致），再按用户选择倒序展示
    val canonicalOrder = remember(playlist) {
        val numbers = playlist.map { episodeNumberFromTitle(it.title) }
        val validCount = numbers.count { it != null }
        val distinctCount = numbers.filterNotNull().distinct().size
        when {
            validCount * 5 >= playlist.size * 4 && distinctCount >= 2 ->
                playlist.indices.sortedWith(
                    compareBy(
                        { numbers[it] ?: Int.MAX_VALUE },
                        { playlist[it].publishedAt ?: Long.MAX_VALUE },
                        { it }
                    )
                )
            playlist.all { it.publishedAt != null } ->
                playlist.indices.sortedBy { playlist[it].publishedAt }
            else -> playlist.indices.toList()
        }
    }
    val ranges = remember(playlist.size, step) {
        (0 until playlist.size step step).map { start -> start until minOf(start + step, playlist.size) }
    }

    val displayedOrder = remember(playlist, canonicalOrder, selectedRangeIndex, descending, ranges) {
        val positions = if (selectedRangeIndex in ranges.indices) {
            ranges[selectedRangeIndex].toList()
        } else {
            playlist.indices.toList()
        }
        val base = positions.map { canonicalOrder[it] }
        if (descending) base.reversed() else base
    }
    // 打开节目列表时直接定位到当前播放章节；在当前章节上方保留约 2 行上下文
    val currentDisplayedIndex = remember(displayedOrder, playlist, playback.currentIndex) {
        val currentId = playlist.getOrNull(playback.currentIndex)?.id
        if (currentId == null) 0 else displayedOrder.indexOfFirst { playlist[it].id == currentId }.coerceAtLeast(0)
    }
    val initialFirstVisibleItemIndex = remember(currentDisplayedIndex) {
        (currentDisplayedIndex - 2).coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialFirstVisibleItemIndex)
    LaunchedEffect(Unit) {
        if (initialFirstVisibleItemIndex > 0) {
            listState.scrollToItem(initialFirstVisibleItemIndex)
        }
    }
    val scope = rememberCoroutineScope()

    fun locateCurrent() {
        val current = playlist.getOrNull(playback.currentIndex) ?: return
        val target = displayedOrder.indexOfFirst { playlist[it].id == current.id }
        if (target >= 0) {
            scope.launch { listState.animateScrollToItem(target.coerceAtLeast(0)) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp)
        ) {
            // 标题与工具行：左侧「共 N 集」单行显示，右侧定位 / 排序 / 关闭
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "共 ${playlist.size} 集",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { locateCurrent() }) {
                    Icon(
                        Icons.Rounded.MyLocation,
                        contentDescription = "定位当前播放",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { descending = !descending }) {
                    Icon(
                        Icons.Rounded.SwapVert,
                        contentDescription = if (descending) "切换为正序" else "切换为倒序",
                        tint = if (descending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭节目列表")
                }
            }

            // 集数范围筛选：全部 / 1-50 / 51-100 ...，与书籍详情页一致
            LazyRow(
                modifier = Modifier.padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedRangeIndex < 0,
                        onClick = { selectedRangeIndex = -1 },
                        label = { Text("全部") }
                    )
                }
                itemsIndexed(ranges) { index, range ->
                    FilterChip(
                        selected = selectedRangeIndex == index,
                        onClick = { selectedRangeIndex = index },
                        label = { Text("${range.first + 1}-${range.last + 1}") }
                    )
                }
            }
            HorizontalDivider()

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
            ) {
                items(displayedOrder, key = { index -> playlist[index].id }) { originalIndex ->
                    val track = playlist[originalIndex]
                    val download = downloads[track.id]
                    ProgramTrackRow(
                        index = originalIndex,
                        track = track,
                        progress = progressMap[track.id],
                        download = download,
                        isCurrent = originalIndex == playback.currentIndex,
                        isPlaying = playback.isPlaying && originalIndex == playback.currentIndex,
                        onClick = { onSelect(originalIndex) },
                        onDownload = {
                            when (download?.status) {
                                DownloadStatus.COMPLETED -> onRemoveDownload(track)
                                DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> onCancelDownload(track.id)
                                else -> onDownloadItem(track)
                            }
                        }
                    )
                }
            }
        }
    }
}
