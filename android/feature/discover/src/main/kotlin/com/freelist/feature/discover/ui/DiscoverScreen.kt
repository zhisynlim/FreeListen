package com.freelist.feature.discover.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.freelist.common.AppFeedback
import com.freelist.core.ui.PredictiveBackPage
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.SourcePlatform

@Composable
fun DiscoverScreen(
    selectionRequest: Int = 0,
    selectionPlatform: SourcePlatform? = null,
    viewModel: DiscoverViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    // 在设置页选择默认内容源后立即回到发现页并切换到该来源
    LaunchedEffect(selectionRequest) {
        if (selectionRequest > 0 && selectionPlatform != null) {
            viewModel.closeAlbum()
            viewModel.setSource(selectionPlatform)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            AppFeedback.show(message)
            viewModel.consumeMessage()
        }
    }

    // 详情页覆盖在发现列表之上：返回时直接使用 Google 预测性返回缩放动效，底层列表保持不透明
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        DiscoverListView(state = state, viewModel = viewModel)
        PredictiveBackPage(
            value = state.selectedAlbum,
            onBack = { viewModel.closeAlbum() }
        ) { album ->
            ProgramDetailView(
                state = state,
                viewModel = viewModel,
                onBack = { viewModel.closeAlbum() },
                albumOverride = album
            )
        }
    }
}

@Composable
private fun DiscoverListView(
    state: DiscoverUiState,
    viewModel: DiscoverViewModel
) {
    var searchActive by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }

    val showingSearch = state.searchResults != null
    val albums = state.searchResults.orEmpty().ifEmpty { state.platformAlbums }

    val categories = remember(albums) {
        albums.flatMap { it.category.orEmpty().split(",", "，") }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }
    val filtered = albums.filter { item ->
        category.isBlank() || item.category.orEmpty().contains(category, ignoreCase = true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 去掉「发现」大标题，直接用醒目的内容来源胶囊作为页面标题（点击切换来源）
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { menuExpanded = true },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 8.dp)
                        ) {
                            Text(
                                text = sourceTitle(state),
                                // 来源名在 headlineSmall 基础上缩小 20%（24sp → 19.2sp）
                                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 19.2.sp, lineHeight = 25.sp),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = "切换来源",
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        SourcePlatform.entries.forEach { platform ->
                            DropdownMenuItem(
                                text = { Text(if (platform == state.sourcePlatform) sourceTitle(state) else sourceLabel(platform)) },
                                onClick = {
                                    viewModel.setSource(platform)
                                    category = ""
                                    menuExpanded = false
                                }
                            )
                        }
                    }
                }
                IconButton(onClick = { searchActive = !searchActive }) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = "搜索",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = viewModel::refreshPlatformAlbums) {
                    Icon(
                        Icons.Outlined.Refresh,
                        contentDescription = "刷新",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (searchActive) {
            item {
                OutlinedTextField(
                    value = state.keyword,
                    onValueChange = viewModel::onKeywordChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = CircleShape,
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = {
                        Text(
                            if (state.sourcePlatform == SourcePlatform.OTHER) "搜索已导入的订阅源"
                            else "搜索${sourceLabel(state.sourcePlatform)}内容"
                        )
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.search() })
                )
            }
        }

        if (categories.isNotEmpty()) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        CategoryChip(
                            label = "全部",
                            selected = category.isBlank(),
                            onClick = { category = "" }
                        )
                    }
                    categories.forEach { c ->
                        item {
                            CategoryChip(
                                label = c,
                                selected = category == c,
                                onClick = { category = if (category == c) "" else c }
                            )
                        }
                    }
                }
            }
        }

        if (showingSearch) {
            val searchError = state.searchError
            if (searchError != null) {
                item { ErrorCard(searchError) { viewModel.search() } }
            }
            if (filtered.isEmpty() && searchError == null) {
                item { EmptyHint("没有找到相关内容，换个关键词试试") }
            }
            items(filtered, key = { it.id }) { album ->
                AlbumRow(album = album, onClick = { viewModel.openAlbum(album) })
            }
        } else {
            if (state.isLoadingPlatform) {
                item { LoadingRow("正在加载${sourceLabel(state.sourcePlatform)}推荐…") }
            }
            val platformError = state.platformError
            if (platformError != null) {
                item { ErrorCard(platformError) { viewModel.refreshPlatformAlbums() } }
            }
            if (!state.isLoadingPlatform && platformError == null && filtered.isEmpty()) {
                item {
                    EmptyHint(
                        if (state.sourcePlatform == SourcePlatform.OTHER)
                            "还没有导入内容源，请前往「设置 → 内容管理」添加 RSS / OPML 或插件"
                        else "暂时没有获取到${sourceLabel(state.sourcePlatform)}推荐内容"
                    )
                }
            }
            items(filtered, key = { it.id }) { album ->
                AlbumRow(album = album, onClick = { viewModel.openAlbum(album) })
            }
        }

    }
}

@Composable
private fun CategoryChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 14.sp, maxLines = 1) }
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun AlbumRow(
    album: ContentCollection,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AspectCoverImage(
                url = album.coverUrl,
                height = 76.dp,
                square = album.id.startsWith("bili:") || album.platformRef?.platform == "bilibili"
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(album.author ?: "未署名")
                        album.category?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = bookMetaLine(album)
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumDetailView(
    album: ContentCollection,
    tracks: List<PlayableItem>,
    isLoading: Boolean,
    error: String?,
    hasMore: Boolean,
    platformLabel: String,
    onBack: () -> Unit,
    onTrackClick: (PlayableItem) -> Unit,
    onLoadMore: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        TextButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(4.dp))
            Text("返回发现")
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    CoverImage(url = album.coverUrl, size = 96.dp)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(text = album.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "${album.author ?: "未署名"} · ${album.itemCount} 集 · $platformLabel",
                            style = MaterialTheme.typography.bodySmall
                        )
                        album.category?.takeIf { it.isNotBlank() }?.let { category ->
                            Text(
                                text = "分类：$category",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            album.description?.takeIf { it.isNotBlank() }?.let { description ->
                item {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item { HorizontalDivider() }

            item {
                Text(
                    text = "声音列表（已加载 ${tracks.size} 条）",
                    style = MaterialTheme.typography.titleMedium
                )
            }

            items(tracks, key = { it.id }) { track ->
                TrackRow(track = track, onClick = { onTrackClick(track) })
            }

            if (isLoading) {
                item { LoadingRow("正在加载声音…") }
            }
            if (error != null) {
                item { ErrorCard(error) { onLoadMore() } }
            }
            if (!isLoading && error == null && hasMore && tracks.isNotEmpty()) {
                item {
                    TextButton(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("加载更多") }
                }
            }
            if (!isLoading && error == null && tracks.isEmpty()) {
                item { EmptyHint("暂无可播放的声音") }
            }
        }
    }
}

@Composable
private fun TrackRow(
    track: PlayableItem,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(formatDuration(track.durationMs))
                        if (track.audioUrl.isNullOrBlank()) append(" · 需授权")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Outlined.PlayArrow,
                contentDescription = "播放",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** 按封面原始宽高比显示（不再裁成正方形），与书架卡片保持一致 */
@Composable
private fun AspectCoverImage(url: String?, height: Dp = 76.dp, square: Boolean = false) {
    var rawRatio by remember(url) { mutableStateOf(1f) }
    val ratio = rawRatio.coerceIn(0.75f, 1.6f)
    Box(
        modifier = if (square) {
            Modifier
                .size(height)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        } else {
            Modifier
                .height(height)
                .width(height * ratio)
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        },
        contentAlignment = Alignment.Center
    ) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Outlined.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = if (square) ContentScale.Crop else ContentScale.Fit,
                onSuccess = { state ->
                    if (!square) {
                        val drawable = state.result.drawable
                        if (drawable.intrinsicWidth > 0 && drawable.intrinsicHeight > 0) {
                            rawRatio = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight.toFloat()
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun CoverImage(url: String?, size: Dp = 64.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Outlined.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun LoadingRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Text(text = text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = message,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
            TextButton(onClick = onRetry) { Text("重试") }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun sourceLabel(platform: SourcePlatform): String = when (platform) {
    SourcePlatform.XIMALAYA -> "喜马拉雅"
    SourcePlatform.BILIBILI -> "哔哩哔哩"
    SourcePlatform.OTHER -> "其他来源"
}

/** 页面标题处的来源名：其他来源优先显示导入的插件源名（如某某插件） */
private fun sourceTitle(state: DiscoverUiState): String {
    if (state.sourcePlatform != SourcePlatform.OTHER) return sourceLabel(state.sourcePlatform)
    val plugins = state.subscribedCollections
        .mapNotNull { it.category?.trim()?.takeIf { name -> name.isNotBlank() && name != "RSS" } }
        .distinct()
    return plugins.singleOrNull() ?: "其他来源"
}

/** 书籍信息行：连载中 / 已完结 · 共 N 集 / 已更新至 N 集 · 免费 / 付费 */
private fun bookMetaLine(collection: ContentCollection): String {
    val parts = mutableListOf<String>()
    when (collection.isFinished) {
        true -> parts += "已完结"
        false -> parts += "连载中"
        null -> Unit
    }
    if (collection.itemCount > 0) {
        parts += if (collection.isFinished == false) {
            "已更新至 ${collection.itemCount} 集"
        } else {
            "共 ${collection.itemCount} 集"
        }
    }
    collection.isPaid?.let { parts += if (it) "付费" else "免费" }
    return parts.joinToString(" · ")
}

private fun formatDuration(durationMs: Long?): String {
    if (durationMs == null || durationMs <= 0L) return "--:--"
    val totalSeconds = durationMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
