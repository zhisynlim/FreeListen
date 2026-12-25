package com.freelist.feature.library.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.freelist.common.AppFeedback
import com.freelist.core.ui.PredictiveBackPage
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.RecentBook
import com.freelist.domain.model.ShelfGroup
import com.freelist.feature.discover.ui.DiscoverViewModel
import com.freelist.feature.discover.ui.ProgramDetailView

private const val UNGROUPED_FOLDER_KEY = "__ungrouped__"

/**
 * 书架页（Material 3 / AntennaPod 式信息架构）：
 * - 顶部四 Tab：书架 / 最近收听 / 书签 / 已下载（无大标题）
 * - 书架：顶部横滑分组筛选筹码（全部 + 各文件夹），下方平铺节目列表；长按条目出操作面板，长按分组筹码管理分组
 * - 节目行：封面 + 标题 + 来源筹码 + 作者 + 集数信息 + 圆形播放按钮
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenPlayer: () -> Unit = {},
    defaultGroupKey: String? = null,
    selectionRequest: Int = 0,
    selectionGroupKey: String? = null,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val openPlayerRequest by viewModel.openPlayerRequest.collectAsState()

    var selectedGroupKey by rememberSaveable { mutableStateOf<String?>(defaultGroupKey) }
    // 在设置页选择默认分组后立即跳转并切到对应分组；null 表示「全部」
    LaunchedEffect(selectionRequest) {
        if (selectionRequest > 0) {
            selectedGroupKey = selectionGroupKey
            viewModel.switchTab(LibraryTab.SHELF)
        }
    }
    // 默认/已选分组被删除时回退到「全部」，避免出现空书架
    LaunchedEffect(state.groups, selectedGroupKey) {
        val key = selectedGroupKey
        if (key != null && key != UNGROUPED_FOLDER_KEY && state.groups.isNotEmpty() &&
            state.groups.none { it.id == key }
        ) {
            selectedGroupKey = null
        }
    }
    var recentActionFor by remember { mutableStateOf<RecentBook?>(null) }
    var recentSelectionMode by remember { mutableStateOf(false) }
    var recentSelectedIds by remember { mutableStateOf(setOf<String>()) }
    var showClearRecentConfirm by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ShelfGroup?>(null) }
    var renameCollectionTarget by remember { mutableStateOf<ContentCollection?>(null) }
    var folderSheetTarget by remember { mutableStateOf<ShelfGroup?>(null) }
    var showGroupSort by remember { mutableStateOf(false) }
    // 书架点击书籍卡片统一进入与发现页一致的书籍详情页
    var openedBook by remember { mutableStateOf<ContentCollection?>(null) }
    val context = LocalContext.current
    var pendingExport by remember { mutableStateOf<List<DownloadInfo>>(emptyList()) }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null && pendingExport.isNotEmpty()) {
            viewModel.exportDownloads(context.contentResolver, treeUri, pendingExport)
        }
        pendingExport = emptyList()
    }

    LaunchedEffect(state.message) {
        state.message?.let { text ->
            AppFeedback.show(text)
            viewModel.consumeMessage()
        }
    }

    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest > 0L) {
            viewModel.consumeOpenPlayerEvent()
            onOpenPlayer()
        }
    }

    BackHandler(enabled = recentSelectionMode) {
        recentSelectionMode = false
        recentSelectedIds = emptySet()
    }

    val pagerState = rememberPagerState(
        initialPage = state.tab.ordinal,
        pageCount = { LibraryTab.entries.size }
    )
    // 顶栏标签切换由 ViewModel 状态驱动；Pager 跟随状态做平滑滚动，避免双向同步回弹
    var syncingTabFromState by remember { mutableStateOf(false) }
    LaunchedEffect(state.tab) {
        val target = state.tab.ordinal
        if (pagerState.currentPage != target) {
            syncingTabFromState = true
            try {
                pagerState.animateScrollToPage(target)
            } finally {
                if (state.tab.ordinal == target) syncingTabFromState = false
            }
        } else if (!pagerState.isScrollInProgress) {
            syncingTabFromState = false
        }
    }
    // 左右滑动切换顶栏标签：书架 — 最近播放 — 书签 — 已下载
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            if (syncingTabFromState) return@collect
            val tab = LibraryTab.entries.getOrNull(page) ?: return@collect
            if (tab != state.tab) {
                recentSelectionMode = false
                recentSelectedIds = emptySet()
                viewModel.switchTab(tab)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            LibraryTabRow(
                current = state.tab,
                onSelect = { tab ->
                    if (tab != state.tab) {
                        recentSelectionMode = false
                        recentSelectedIds = emptySet()
                        syncingTabFromState = true
                        viewModel.switchTab(tab)
                    }
                }
            )

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                beyondViewportPageCount = 1,
                key = { page -> LibraryTab.entries[page] }
            ) { page ->
                val tab = LibraryTab.entries[page]
                Box(modifier = Modifier.fillMaxSize()) {
                    when (tab) {
                        LibraryTab.SHELF -> ShelfContent(
                            state = state,
                            viewModel = viewModel,
                            query = "",
                            selectedGroupKey = selectedGroupKey,
                            onSelectGroup = { selectedGroupKey = it },
                            onFolderMenu = { folderSheetTarget = it },
                            onOpenGroupSort = { showGroupSort = true },
                            onOpenCollection = { openedBook = it }
                        )

                        LibraryTab.RECENT -> RecentContent(
                            state = state,
                            query = "",
                            selectionMode = recentSelectionMode,
                            selectedIds = recentSelectedIds,
                            onToggleSelect = { id ->
                                recentSelectedIds = if (id in recentSelectedIds) recentSelectedIds - id else recentSelectedIds + id
                            },
                            onOpenCollection = { openedBook = it },
                            onPlay = { viewModel.openRecent(it) },
                            onLongClick = { recentActionFor = it },
                            onExitSelection = {
                                recentSelectionMode = false
                                recentSelectedIds = emptySet()
                            },
                            onSelectAll = {
                                recentSelectedIds = state.recent.map { it.collection.id }.toSet()
                            },
                            onDeleteSelected = {
                                viewModel.removeRecentBooks(recentSelectedIds.toList())
                                recentSelectionMode = false
                                recentSelectedIds = emptySet()
                            }
                        )
                        LibraryTab.BOOKMARKS -> BookmarksContent(state, viewModel, query = "")
                        LibraryTab.DOWNLOADS -> DownloadsContent(
                            state = state,
                            viewModel = viewModel,
                            query = "",
                            onRequestExport = { infos ->
                                pendingExport = infos
                                exportLauncher.launch(null)
                            }
                        )
                    }
                }
            }
        }

        state.actionFor?.let { collection ->
            ActionSheet(
                collection = collection,
                onDismiss = viewModel::dismissAction,
                onRemoveFromShelf = { viewModel.removeCollection(collection) },
                onPickGroup = { viewModel.showGroupPicker(collection) },
                onGroupSort = {
                    viewModel.dismissAction()
                    showGroupSort = true
                },
                onRename = {
                    renameCollectionTarget = collection
                    viewModel.dismissAction()
                }
            )
        }

        renameCollectionTarget?.let { target ->
            RenameCollectionDialog(
                collection = target,
                onDismiss = { renameCollectionTarget = null },
                onConfirm = { newTitle ->
                    viewModel.renameCollection(target, newTitle)
                    renameCollectionTarget = null
                }
            )
        }

        recentActionFor?.let { recent ->
            RecentActionSheet(
                recent = recent,
                inBookshelf = state.collections.any { it.id == recent.collection.id },
                onDismiss = { recentActionFor = null },
                onAddToShelf = {
                    viewModel.addRecentToBookshelf(recent)
                    recentActionFor = null
                },
                onDeleteRecord = {
                    viewModel.removeRecentBook(recent.collection.id)
                    recentActionFor = null
                },
                onMultiSelect = {
                    recentActionFor = null
                    recentSelectedIds = emptySet()
                    recentSelectionMode = true
                },
                onClearAll = {
                    recentActionFor = null
                    showClearRecentConfirm = true
                }
            )
        }

        if (showClearRecentConfirm) {
            AlertDialog(
                onDismissRequest = { showClearRecentConfirm = false },
                title = { Text("清空最近播放？") },
                text = { Text("将清空所有最近播放记录，不影响书架收藏和收听进度。") },
                confirmButton = {
                    TextButton(onClick = {
                        showClearRecentConfirm = false
                        viewModel.clearRecentBooks()
                    }) { Text("清空") }
                },
                dismissButton = {
                    TextButton(onClick = { showClearRecentConfirm = false }) { Text("取消") }
                }
            )
        }

        state.groupPickerFor?.let { collection ->
            GroupPickerSheet(
                collection = collection,
                groups = state.groups,
                onDismiss = viewModel::dismissGroupPicker,
                onAssign = { groupTag -> viewModel.assignGroup(collection, groupTag) },
                onCreate = { name -> viewModel.createGroup(name) }
            )
        }

        if (state.newGroupVisible) {
            NewGroupDialog(
                onDismiss = viewModel::dismissNewGroup,
                onCreate = { name -> viewModel.createGroup(name) }
            )
        }

        renameTarget?.let { group ->
            RenameGroupDialog(
                group = group,
                onDismiss = { renameTarget = null },
                onConfirm = { newName ->
                    viewModel.renameGroup(group.id, newName)
                    renameTarget = null
                }
            )
        }

        folderSheetTarget?.let { group ->
            val index = state.groups.indexOfFirst { it.id == group.id }
            FolderActionSheet(
                group = group,
                count = state.collections.count { it.groupTag == group.id },
                canUp = index > 0,
                canDown = index >= 0 && index < state.groups.lastIndex,
                onDismiss = { folderSheetTarget = null },
                onRename = {
                    folderSheetTarget = null
                    renameTarget = group
                },
                onMoveUp = {
                    viewModel.moveGroup(group.id, -1)
                    folderSheetTarget = null
                },
                onMoveDown = {
                    viewModel.moveGroup(group.id, 1)
                    folderSheetTarget = null
                },
                onDelete = {
                    viewModel.deleteGroup(group.id)
                    folderSheetTarget = null
                }
            )
        }

        if (showGroupSort) {
            GroupSortSheet(
                groups = state.groups,
                onDismiss = { showGroupSort = false },
                onMoveUp = { id -> viewModel.moveGroup(id, -1) },
                onMoveDown = { id -> viewModel.moveGroup(id, 1) },
                onDelete = { id -> viewModel.deleteGroup(id) }
            )
        }

        // 书架内节目详情覆盖页：支持系统预测性返回手势，底层列表保持不透明
        PredictiveBackPage(
            value = state.detailFor,
            onBack = viewModel::closeDetail
        ) { collection ->
            CollectionDetailOverlay(
                collection = collection,
                playing = state.isPlaying && state.currentCollectionId == collection.id,
                onBack = viewModel::closeDetail,
                onPlay = { viewModel.playCollectionBackground(collection) }
            )
        }

        // 书籍详情页（与发现页共用 ProgramDetailView），进入/返回均走预测性返回动效
        PredictiveBackPage(
            value = openedBook,
            onBack = { openedBook = null }
        ) { book ->
            BookDetailFromLibrary(
                collection = book,
                onClose = { openedBook = null }
            )
        }
    }
}

// ---------------------------------------------------------------------
// 顶部 Tab 行
// ---------------------------------------------------------------------

@Composable
private fun LibraryTabRow(
    current: LibraryTab,
    onSelect: (LibraryTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 0.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 不同字号标签底部对齐（基线统一）
        Row(verticalAlignment = Alignment.Bottom) {
            LibraryTab.entries.forEach { tab ->
                val selected = tab == current
                Text(
                    text = tab.label(),
                    // 选中态 24sp 加粗突出，未选中 14sp
                    style = if (selected) {
                        MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp)
                    } else {
                        MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 30.sp)
                    },
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .alignByBaseline()
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------
// 书架：分组筛选 + 平铺节目列表
// ---------------------------------------------------------------------

@Composable
private fun ShelfContent(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
    query: String,
    selectedGroupKey: String?,
    onSelectGroup: (String?) -> Unit,
    onFolderMenu: (ShelfGroup) -> Unit,
    onOpenGroupSort: () -> Unit,
    onOpenCollection: (ContentCollection) -> Unit
) {
    val groups = state.groups

    val filtered = state.collections.filter { c ->
        val inGroup = when (selectedGroupKey) {
            null -> true
            UNGROUPED_FOLDER_KEY -> c.groupTag == null
            else -> c.groupTag == selectedGroupKey
        }
        inGroup && (query.isBlank() ||
            c.title.contains(query, ignoreCase = true) ||
            (c.author?.contains(query, ignoreCase = true) == true))
    }

    var showAllMenu by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        // 分组筛选筹码：全部 + 各分组（长按「全部」弹出新建分组 / 编辑分组）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box {
                FilterChip(
                    selected = selectedGroupKey == null,
                    onClick = { onSelectGroup(null) },
                    label = { Text("全部 ${state.collections.size}", fontSize = 14.sp) },
                    shape = FilterChipDefaults.shape,
                    modifier = Modifier.combinedClickable(
                        onClick = { onSelectGroup(null) },
                        onLongClick = { showAllMenu = true }
                    )
                )
                DropdownMenu(
                    expanded = showAllMenu,
                    onDismissRequest = { showAllMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("新建分组") },
                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                        onClick = {
                            showAllMenu = false
                            viewModel.showNewGroup()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("编辑分组") },
                        leadingIcon = { Icon(Icons.Outlined.List, contentDescription = null) },
                        onClick = {
                            showAllMenu = false
                            onOpenGroupSort()
                        }
                    )
                }
            }
            groups.forEach { group ->
                FilterChip(
                    selected = selectedGroupKey == group.id,
                    onClick = { onSelectGroup(group.id) },
                    label = { Text(group.name, fontSize = 14.sp) },
                    shape = FilterChipDefaults.shape,
                    modifier = Modifier.combinedClickable(
                        onClick = { onSelectGroup(group.id) },
                        onLongClick = { onFolderMenu(group) }
                    )
                )
            }
        }

        if (state.collections.isEmpty()) {
            EmptyState(
                icon = Icons.Outlined.MusicNote,
                text = "书架还是空的。去「发现」打开专辑，在播放页点击「加入书架」即可收藏到这里。"
            )
            return@Column
        }

        if (filtered.isEmpty()) {
            EmptyState(icon = Icons.Outlined.Search, text = "没有找到匹配的节目")
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(filtered, key = { it.id }) { collection ->
                val isCurrent = state.currentCollectionId == collection.id
                Box(modifier = Modifier.animateItem()) {
                    CollectionRow(
                        collection = collection,
                        isCurrent = isCurrent,
                        playing = isCurrent && state.isPlaying,
                        progressLine = shelfProgressLine(state, collection),
                        onClick = { onOpenCollection(collection) },
                        onPlay = { viewModel.playCollectionBackground(collection) },
                        onLongClick = { viewModel.showAction(collection) }
                    )
                }
            }
        }
    }
}

/** 节目行：封面（右下角叠放播放按钮）+ 标题 + 来源筹码 + 作者 + 书籍信息 + 进度小字（单击卡片进详情，按钮后台播放） */
@Composable
private fun CollectionRow(
    collection: ContentCollection,
    isCurrent: Boolean,
    playing: Boolean,
    progressLine: String,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    onLongClick: () -> Unit,
    showPlay: Boolean = true
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                AspectCoverImage(
                    url = collection.coverUrl,
                    height = 76.dp,
                    shape = MaterialTheme.shapes.medium,
                    square = isBiliCollection(collection)
                )
                // 播放按钮叠放在封面右下角
                if (showPlay) {
                    FilledIconButton(
                        onClick = onPlay,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(32.dp)
                    ) {
                        Icon(
                            if (isCurrent && playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = if (playing) "暂停" else "播放",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = collection.title.ifBlank { "未命名节目" },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceBadge(sourceLabel(collection))
                    Text(
                        text = collection.author ?: "未署名",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = progressLine,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** 书籍信息行：连载中 / 已完结 · 共 N 集 / 已更新至 N 集 · 免费 / 付费 */
private fun bookMetaLine(collection: ContentCollection, includeCount: Boolean = true): String {
    val parts = mutableListOf<String>()
    when (collection.isFinished) {
        true -> parts += "已完结"
        false -> parts += "连载中"
        null -> Unit
    }
    if (includeCount && collection.itemCount > 0) {
        parts += if (collection.isFinished == false) {
            "已更新至 ${collection.itemCount} 集"
        } else {
            "共 ${collection.itemCount} 集"
        }
    }
    collection.isPaid?.let { parts += if (it) "付费" else "免费" }
    return parts.joinToString(" · ")
}

/** 书架条目进度小字：第 N/M 集 · 时长 · 已听百分比 */
private fun shelfProgressLine(state: LibraryUiState, collection: ContentCollection): String {
    val recent = state.recent.firstOrNull { it.collection.id == collection.id }?.item
    val progress = recent?.let { state.progressMap[it.id] }
    val parts = mutableListOf<String>()
    if (state.currentCollectionId == collection.id && state.currentIndex >= 0 && collection.itemCount > 0) {
        parts.add("第 ${state.currentIndex + 1}/${collection.itemCount} 集")
    }
    val dur = progress?.durationMs?.takeIf { it > 0L } ?: recent?.durationMs ?: 0L
    if (dur > 0L) parts.add(formatDuration(dur))
    val pos = progress?.positionMs ?: recent?.positionMs ?: 0L
    if (dur > 0L && pos > 0L) {
        val pct = (pos * 100 / dur).toInt().coerceIn(0, 100)
        parts.add("已听 $pct%")
    }
    return parts.joinToString(" · ").ifBlank { "尚未播放" }
}

@Composable
private fun SourceBadge(label: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

// ---------------------------------------------------------------------
// 最近收听 / 书签 / 已下载
// ---------------------------------------------------------------------

@Composable
private fun RecentContent(
    state: LibraryUiState,
    query: String,
    selectionMode: Boolean,
    selectedIds: Set<String>,
    onToggleSelect: (String) -> Unit,
    onOpenCollection: (ContentCollection) -> Unit,
    onPlay: (RecentBook) -> Unit,
    onLongClick: (RecentBook) -> Unit,
    onExitSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    // 最近播放按书籍聚合：同一本书只显示一张卡片，记录所有播放过的书籍
    val grouped = state.recent
        .distinctBy { it.collection.id }
        .filter { recent ->
            val collection = recent.collection
            query.isBlank() ||
                collection.title.contains(query, ignoreCase = true) ||
                recent.item.title.contains(query, ignoreCase = true) ||
                (collection.author?.contains(query, ignoreCase = true) == true)
        }
    if (grouped.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.MusicNote,
            text = if (query.isBlank()) "暂无最近播放记录" else "没有找到匹配的播放记录"
        )
        return
    }
    Column(modifier = Modifier.fillMaxSize()) {
        if (selectionMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "已选 ${selectedIds.size} / ${grouped.size} 本",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onSelectAll) { Text("全选") }
                TextButton(onClick = onDeleteSelected, enabled = selectedIds.isNotEmpty()) { Text("删除") }
                TextButton(onClick = onExitSelection) { Text("取消") }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(grouped, key = { it.collection.id }) { recent ->
                val collection = recent.collection
                val isCurrent = state.currentCollectionId == collection.id
                if (selectionMode) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = collection.id in selectedIds,
                            onCheckedChange = { onToggleSelect(collection.id) }
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            CollectionRow(
                                collection = collection,
                                isCurrent = isCurrent,
                                playing = isCurrent && state.isPlaying,
                                progressLine = shelfProgressLine(state, collection),
                                onClick = { onToggleSelect(collection.id) },
                                onPlay = { onToggleSelect(collection.id) },
                                onLongClick = { onToggleSelect(collection.id) },
                                showPlay = false
                            )
                        }
                    }
                } else {
                    CollectionRow(
                        collection = collection,
                        isCurrent = isCurrent,
                        playing = isCurrent && state.isPlaying,
                        progressLine = shelfProgressLine(state, collection),
                        onClick = { onOpenCollection(collection) },
                        onPlay = { onPlay(recent) },
                        onLongClick = { onLongClick(recent) }
                    )
                }
            }
        }
    }
}

private fun PlayableItem.toSyntheticCollection(): ContentCollection = ContentCollection(
    id = collectionId,
    sourceType = sourceType,
    title = collectionTitle?.takeIf { it.isNotBlank() } ?: title.ifBlank { "未命名节目" },
    author = author,
    coverUrl = coverUrl,
    description = description,
    category = null,
    updatedAt = publishedAt,
    itemCount = 0,
    platformRef = null
)

@Composable
private fun BookmarksContent(state: LibraryUiState, viewModel: LibraryViewModel, query: String) {
    var openKey by remember { mutableStateOf<String?>(null) }
    // 书签按书籍聚合：卡片只显示书籍，章节书签收进二级面板
    val grouped = state.bookmarks
        .groupBy { it.collectionId }
        .map { (cid, list) ->
            val collection = state.collections.firstOrNull { it.id == cid } ?: ContentCollection(
                id = cid,
                sourceType = com.freelist.domain.model.SourceType.LOCAL,
                title = list.first().collectionTitle?.takeIf { it.isNotBlank() } ?: "未命名书籍",
                author = null,
                coverUrl = list.first().coverUrl,
                description = null,
                category = null,
                updatedAt = null,
                itemCount = list.size,
                platformRef = null
            )
            Triple(cid, collection, list)
        }
        .filter { (_, collection, list) ->
            query.isBlank() ||
                collection.title.contains(query, ignoreCase = true) ||
                list.any { it.itemTitle.contains(query, ignoreCase = true) } ||
                list.any { it.note?.contains(query, ignoreCase = true) == true }
        }
    if (grouped.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.List,
            text = if (query.isBlank()) "暂无书签，播放时可在控制页添加时间点书签" else "没有找到匹配的书签"
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(grouped, key = { it.first }) { (key, collection, list) ->
            val notePreview = list.mapNotNull { it.note?.takeIf(String::isNotBlank) }.firstOrNull()
            GroupedBookCard(
                collection = collection,
                supporting = if (notePreview != null) {
                    "${list.size} 个书签 · 备注：$notePreview"
                } else {
                    "${list.size} 个书签 · 长按章节书签可添加备注"
                },
                onClick = { openKey = key }
            )
        }
    }
    val active = openKey?.let { k -> grouped.firstOrNull { it.first == k } }
    if (active != null) {
        BookmarkGroupSheet(
            title = active.second.title.ifBlank { "未命名书籍" },
            bookmarks = active.third,
            onDismiss = { openKey = null },
            onOpen = { bookmark ->
                openKey = null
                viewModel.openBookmark(bookmark)
            },
            onDelete = { bookmark -> viewModel.deleteBookmark(bookmark) },
            onUpdateNote = { bookmark, note -> viewModel.updateBookmarkNote(bookmark, note) }
        )
    }
}

@Composable
private fun DownloadsContent(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
    query: String,
    onRequestExport: (List<DownloadInfo>) -> Unit
) {
    var openKey by remember { mutableStateOf<String?>(null) }
    // 已下载按书籍聚合：按条目所属合集归组，章节列表收进二级面板
    val grouped = state.downloads
        .groupBy { info ->
            info.collectionId
                ?: state.itemCollectionMap[info.itemId]
                ?: "unknown:${info.coverUrl ?: info.title ?: info.itemId}"
        }
        .map { (cid, list) ->
            val collection = state.collections.firstOrNull { it.id == cid } ?: ContentCollection(
                id = cid,
                sourceType = com.freelist.domain.model.SourceType.LOCAL,
                title = list.first().collectionTitle?.takeIf { it.isNotBlank() }
                    ?: list.first().title?.takeIf { it.isNotBlank() } ?: "未归属书籍",
                author = null,
                coverUrl = list.first().coverUrl,
                description = null,
                category = null,
                updatedAt = null,
                itemCount = list.size,
                platformRef = null
            )
            Triple(cid, collection, list)
        }
        .filter { (_, collection, list) ->
            query.isBlank() ||
                collection.title.contains(query, ignoreCase = true) ||
                list.any { it.title?.contains(query, ignoreCase = true) == true }
        }
    if (grouped.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.MusicNote,
            text = if (query.isBlank()) "暂无已下载的音频" else "没有找到匹配的下载"
        )
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(grouped, key = { it.first }) { (key, collection, list) ->
            val done = list.count { it.status == com.freelist.domain.model.DownloadStatus.COMPLETED }
            val activeCount = list.count {
                it.status == com.freelist.domain.model.DownloadStatus.DOWNLOADING ||
                    it.status == com.freelist.domain.model.DownloadStatus.PENDING
            }
            val summary = buildList {
                add("${list.size} 个章节")
                if (done > 0) add("已下载 $done")
                if (activeCount > 0) add("下载中 $activeCount")
            }.joinToString(" · ")
            Box(modifier = Modifier.animateItem()) {
                GroupedBookCard(
                    collection = collection,
                    supporting = summary,
                    onClick = { openKey = key }
                )
            }
        }
    }
    val active = openKey?.let { k -> grouped.firstOrNull { it.first == k } }
    if (active != null) {
        DownloadGroupSheet(
            title = active.second.title.ifBlank { "未命名书籍" },
            downloads = active.third,
            onDismiss = { openKey = null },
            onOpen = { info ->
                openKey = null
                viewModel.openDownload(info)
            },
            onDelete = { info -> viewModel.removeDownload(info) },
            onExport = onRequestExport
        )
    }
}

/** 按书籍聚合后的卡片：与书架卡片同一版式，右侧不叠播放键、改放进入二级列表的箭头 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupedBookCard(
    collection: ContentCollection,
    supporting: String,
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
                url = collection.coverUrl,
                height = 76.dp,
                shape = MaterialTheme.shapes.medium,
                square = isBiliCollection(collection)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = collection.title.ifBlank { "未命名书籍" },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, lineHeight = 20.sp),
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val author = collection.author?.takeIf { it.isNotBlank() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourceBadge(sourceLabel(collection))
                    if (author != null) {
                        Text(
                            text = author,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val meta = bookMetaLine(collection, includeCount = false)
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** 书签二级面板：显示同一本书下各章节的书签时间点与备注，点击跳转、长按编辑备注 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BookmarkGroupSheet(
    title: String,
    bookmarks: List<Bookmark>,
    onDismiss: () -> Unit,
    onOpen: (Bookmark) -> Unit,
    onDelete: (Bookmark) -> Unit,
    onUpdateNote: (Bookmark, String?) -> Unit
) {
    var noteTarget by remember { mutableStateOf<Bookmark?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "共 ${bookmarks.size} 个书签 · 点击跳转，长按可编辑备注",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                items(bookmarks, key = { "sheet-bm-${it.id}" }) { bookmark ->
                    val hasNote = !bookmark.note.isNullOrBlank()
                    ListItem(
                        leadingContent = {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (hasNote) Icons.Outlined.Edit else Icons.Outlined.List,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        },
                        headlineContent = {
                            Text(
                                text = bookmark.itemTitle.ifBlank { "未命名书签" },
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                if (hasNote) {
                                    Text(
                                        text = bookmark.note.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "书签位置 ${formatDuration(bookmark.positionMs)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        trailingContent = {
                            IconButton(onClick = { onDelete(bookmark) }) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "删除书签",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier
                            .animateItem()
                            .combinedClickable(
                                onClick = { onOpen(bookmark) },
                                onLongClick = { noteTarget = bookmark }
                            )
                    )
                }
            }
        }
    }

    noteTarget?.let { target ->
        BookmarkNoteDialog(
            bookmark = target,
            positionLabel = formatDuration(target.positionMs),
            onDismiss = { noteTarget = null },
            onSave = { note ->
                onUpdateNote(target, note)
                noteTarget = null
            }
        )
    }
}

@Composable
private fun BookmarkNoteDialog(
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
                    text = "${bookmark.itemTitle.ifBlank { "未命名书签" }} · $positionLabel",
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

@Composable
private fun RenameCollectionDialog(
    collection: ContentCollection,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    // 默认填入原书籍名称，弹窗按 collection.id 重置
    var text by remember(collection.id) { mutableStateOf(collection.title) }
    val trimmed = text.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑书名", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(60) },
                    singleLine = true,
                    label = { Text("书名") },
                    supportingText = { Text("${text.length}/60") },
                    isError = trimmed.isEmpty(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (trimmed.isNotEmpty()) onConfirm(trimmed) },
                enabled = trimmed.isNotEmpty()
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

/** 已下载二级面板：沿用书签弹窗版式，整张弹层仅使用一个 LazyColumn，避免嵌套滚动导致拉顶抖动 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadGroupSheet(
    title: String,
    downloads: List<DownloadInfo>,
    onDismiss: () -> Unit,
    onOpen: (DownloadInfo) -> Unit,
    onDelete: (DownloadInfo) -> Unit,
    onExport: (List<DownloadInfo>) -> Unit
) {
    val completed = remember(downloads) { downloads.filter { it.status == DownloadStatus.COMPLETED } }
    var selectedIds by remember(downloads) { mutableStateOf(setOf<String>()) }
    val selected = completed.filter { it.itemId in selectedIds }
    val completedBytes = completed.sumOf { it.sizeBytes.coerceAtLeast(0L) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            item(key = "download-header") {
                Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "已下载 ${completed.size} 集 · 共 ${formatFileSize(completedBytes)} · 勾选后可导出",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            item(key = "download-actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "已选 ${selected.size} / ${completed.size} 集",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { selectedIds = completed.map { it.itemId }.toSet() },
                        enabled = completed.any { it.itemId !in selectedIds }
                    ) { Text("全选") }
                    TextButton(
                        onClick = { selectedIds = emptySet() },
                        enabled = selectedIds.isNotEmpty()
                    ) { Text("清空") }
                }
            }
            if (downloads.isEmpty()) {
                item(key = "download-empty") {
                    Text(
                        text = "暂无已下载章节",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                    )
                }
            }
            items(downloads, key = { "sheet-dl-${it.itemId}" }) { info ->
                val isDone = info.status == DownloadStatus.COMPLETED
                val checked = info.itemId in selectedIds
                ListItem(
                    leadingContent = {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { value ->
                                if (value) selectedIds = selectedIds + info.itemId else selectedIds = selectedIds - info.itemId
                            },
                            enabled = isDone
                        )
                    },
                    headlineContent = {
                        Text(
                            text = info.title?.takeIf { it.isNotBlank() } ?: "未命名条目",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    supportingContent = {
                        Text(
                            text = downloadStatusLabel(info),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isDone) {
                                IconButton(
                                    onClick = { onOpen(info) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.PlayArrow,
                                        contentDescription = "播放已下载内容",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            IconButton(
                                onClick = { onDelete(info) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    Icons.Outlined.Delete,
                                    contentDescription = "删除下载",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier
                        .animateItem()
                        .clickable(enabled = isDone) {
                            selectedIds = if (checked) selectedIds - info.itemId else selectedIds + info.itemId
                        }
                )
            }
            item(key = "download-footer") {
                Column(
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onExport(completed) },
                            enabled = completed.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("导出整本") }
                        Button(
                            onClick = { onExport(selected) },
                            enabled = selected.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text(if (selected.isEmpty()) "导出所选" else "导出所选 (${selected.size})") }
                    }
                    Text(
                        text = "导出时可选择保存目录；已下载的音频会复制到该目录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }
            }
        }
    }
}

/** 从书架进入的书籍详情页：复用发现页同一套 ProgramDetailView，返回时回到书架 */
@Composable
private fun BookDetailFromLibrary(
    collection: ContentCollection,
    onClose: () -> Unit
) {
    val discoverViewModel: DiscoverViewModel = hiltViewModel()
    val discoverState by discoverViewModel.uiState.collectAsState()
    LaunchedEffect(collection.id) { discoverViewModel.openAlbum(collection) }
    if (discoverState.selectedAlbum == null && discoverState.albumTracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在加载书籍详情…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    } else {
        ProgramDetailView(
            state = discoverState,
            viewModel = discoverViewModel,
            onBack = {
                discoverViewModel.closeAlbum()
                onClose()
            },
            albumOverride = collection
        )
    }
}

/** M3 列表项：Card(surfaceContainerLow) 内嵌行，透明容器避免色块叠加 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryListItem(
    overline: String?,
    title: String,
    supporting: String,
    coverUrl: String?,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        ListItem(
            overlineContent = overline?.let {
                {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            headlineContent = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            supportingContent = {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingContent = {
                CoverImage(
                    url = coverUrl,
                    size = 48.dp,
                    shape = MaterialTheme.shapes.small
                )
            },
            trailingContent = trailing,
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
    }
}

// ---------------------------------------------------------------------
// 底部操作面板 / 对话框
// ---------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActionSheet(
    collection: ContentCollection,
    onDismiss: () -> Unit,
    onRemoveFromShelf: () -> Unit,
    onPickGroup: () -> Unit,
    onGroupSort: () -> Unit,
    onRename: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = collection.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = { Text("编辑书名") },
                leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onRename)
            )
            ListItem(
                headlineContent = { Text("移至分组") },
                leadingContent = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onPickGroup)
            )
            ListItem(
                headlineContent = { Text("编辑分组") },
                leadingContent = { Icon(Icons.Outlined.SwapVert, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onGroupSort)
            )
            ListItem(
                headlineContent = {
                    Text("移出书架", color = MaterialTheme.colorScheme.error)
                },
                leadingContent = {
                    Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onRemoveFromShelf)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentActionSheet(
    recent: RecentBook,
    inBookshelf: Boolean,
    onDismiss: () -> Unit,
    onAddToShelf: () -> Unit,
    onDeleteRecord: () -> Unit,
    onMultiSelect: () -> Unit,
    onClearAll: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = recent.collection.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = {
                    Text(if (inBookshelf) "已在书架" else "加入书架", color = if (inBookshelf) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified)
                },
                leadingContent = {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = null,
                        tint = if (inBookshelf) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(enabled = !inBookshelf, onClick = onAddToShelf)
            )
            ListItem(
                headlineContent = { Text("删除记录") },
                leadingContent = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onDeleteRecord)
            )
            ListItem(
                headlineContent = { Text("多选删除") },
                leadingContent = { Icon(Icons.Outlined.List, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onMultiSelect)
            )
            ListItem(
                headlineContent = { Text("清空最近播放", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Outlined.Close, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onClearAll)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupPickerSheet(
    collection: ContentCollection,
    groups: List<ShelfGroup>,
    onDismiss: () -> Unit,
    onAssign: (String?) -> Unit,
    onCreate: (String) -> Unit
) {
    var newGroupName by remember { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = "移至分组",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )
            Text(
                text = collection.title,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
            )
            Column(
                modifier = Modifier
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                GroupRadioRow(
                    label = "未分组",
                    selected = collection.groupTag == null,
                    onClick = { onAssign(null) }
                )
                groups.forEach { group ->
                    GroupRadioRow(
                        label = group.name,
                        selected = collection.groupTag == group.id,
                        onClick = { onAssign(group.id) }
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = newGroupName,
                    onValueChange = { newGroupName = it },
                    singleLine = true,
                    label = { Text("新建分组") },
                    modifier = Modifier.weight(1f)
                )
                FilledTonalButton(
                    onClick = {
                        val trimmed = newGroupName.trim()
                        if (trimmed.isNotEmpty()) {
                            onCreate(trimmed)
                            newGroupName = ""
                        }
                    },
                    enabled = newGroupName.isNotBlank()
                ) { Text("创建并移入") }
            }
        }
    }
}

@Composable
private fun GroupRadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyLarge) },
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick)
    )
}

/** 编辑分组面板：列出全部分组，支持上移 / 下移调整顺序，或删除分组 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupSortSheet(
    groups: List<ShelfGroup>,
    onDismiss: () -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var deleteTarget by remember { mutableStateOf<ShelfGroup?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(
                    text = "编辑分组",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "调整分组显示顺序，或删除不再需要的分组",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (groups.isEmpty()) {
                Text(
                    text = "暂无分组，可先在长按「全部」或书籍菜单中新建分组",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                )
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 460.dp)) {
                    itemsIndexed(groups, key = { _, group -> "edit-group-${group.id}" }) { index, group ->
                        ListItem(
                            leadingContent = {
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Outlined.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text(
                                    text = group.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = "第 ${index + 1} 个分组",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { onMoveUp(group.id) },
                                        enabled = index > 0,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.KeyboardArrowUp,
                                            contentDescription = "上移",
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onMoveDown(group.id) },
                                        enabled = index < groups.lastIndex,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.KeyboardArrowDown,
                                            contentDescription = "下移",
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = { deleteTarget = group },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            Icons.Outlined.Delete,
                                            contentDescription = "删除分组",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除分组？") },
            text = { Text("「${target.name}」将被删除，其中的节目仍会保留在书架中。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteTarget = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }
}

/** 节目详情介绍覆盖页（书架内打开，不跳转播放页） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CollectionDetailOverlay(
    collection: ContentCollection,
    playing: Boolean,
    onBack: () -> Unit,
    onPlay: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
            }
            Text(
                text = "节目详情",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.width(48.dp))
        }
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            // 封面按内容来源原始比例显示，不裁剪成正方形
            AspectCoverImage(
                url = collection.coverUrl,
                height = 200.dp,
                shape = RoundedCornerShape(24.dp),
                square = isBiliCollection(collection)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = collection.title.ifBlank { "未命名节目" },
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        val author = collection.author
        if (!author.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = author,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InfoTag(sourceLabel(collection))
            Spacer(Modifier.width(8.dp))
            InfoTag("共 ${collection.itemCount} 集")
        }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onPlay,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (playing) "暂停" else "播放",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(text = "简介", style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp))
        Spacer(Modifier.height(6.dp))
        val desc = collection.description
        Text(
            text = desc?.takeIf { it.isNotBlank() } ?: "暂无简介",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = if (desc.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun InfoTag(text: String) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/** 分组筹码长按操作面板：重命名 / 上移 / 下移 / 删除 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderActionSheet(
    group: ShelfGroup,
    count: Int,
    canUp: Boolean,
    canDown: Boolean,
    onDismiss: () -> Unit,
    onRename: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$count 个节目",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            ListItem(
                headlineContent = { Text("重命名") },
                leadingContent = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onRename)
            )
            ListItem(
                headlineContent = { Text("上移") },
                leadingContent = { Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(enabled = canUp, onClick = onMoveUp)
            )
            ListItem(
                headlineContent = { Text("下移") },
                leadingContent = { Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(enabled = canDown, onClick = onMoveDown)
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            ListItem(
                headlineContent = { Text("删除分组", color = MaterialTheme.colorScheme.error) },
                leadingContent = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onDelete)
            )
        }
    }
}

@Composable
private fun NewGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
        title = { Text("新建分组") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                placeholder = { Text("输入分组名称") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { if (name.isNotBlank()) onCreate(name.trim()) },
                enabled = name.isNotBlank()
            ) { Text("创建") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun RenameGroupDialog(
    group: ShelfGroup,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(group.id) { mutableStateOf(group.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
        title = { Text("重命名分组") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                label = { Text("分组名称") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name) },
                enabled = name.isNotBlank() && name.trim() != group.name
            ) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

// ---------------------------------------------------------------------
// 辅助
// ---------------------------------------------------------------------

/** 按封面原始宽高比显示（不再裁成正方形），限制最大宽高比避免挤占文字区域 */
@Composable
private fun AspectCoverImage(url: String?, height: Dp, shape: Shape, square: Boolean = false) {
    var rawRatio by remember(url) { mutableStateOf(1f) }
    val ratio = rawRatio.coerceIn(0.75f, 1.6f)
    Box(
        modifier = if (square) {
            Modifier
                .size(height)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        } else {
            Modifier
                .height(height)
                .width(height * ratio)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        },
        contentAlignment = Alignment.Center
    ) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(height / 2)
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

private fun isBiliCollection(collection: ContentCollection): Boolean =
    collection.id.startsWith("bili:") || collection.platformRef?.platform == "bilibili"

@Composable
private fun CoverImage(url: String?, size: Dp, shape: Shape) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNullOrBlank()) {
            Icon(
                Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size / 2)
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
private fun EmptyState(
    icon: ImageVector,
    text: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun recentSupporting(item: PlayableItem): String = buildString {
    if (item.positionMs > 0) {
        append("播放至 ").append(formatDuration(item.positionMs))
        item.durationMs?.takeIf { it > 0 }?.let { append(" / ").append(formatDuration(it)) }
    } else {
        append("时长 ").append(formatDuration(item.durationMs))
    }
    item.author?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
}

private fun downloadStatusLabel(info: DownloadInfo): String = when (info.status) {
    com.freelist.domain.model.DownloadStatus.COMPLETED -> "已下载"
    com.freelist.domain.model.DownloadStatus.DOWNLOADING,
    com.freelist.domain.model.DownloadStatus.PENDING -> "下载中 ${info.progress}%"
    com.freelist.domain.model.DownloadStatus.FAILED -> "下载失败"
    com.freelist.domain.model.DownloadStatus.PAUSED -> "已暂停"
    else -> "未下载"
}

private fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "0 MB"
    bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024))
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024))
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

private fun LibraryTab.label(): String = when (this) {
    LibraryTab.SHELF -> "书架"
    LibraryTab.RECENT -> "最近播放"
    LibraryTab.BOOKMARKS -> "书签"
    LibraryTab.DOWNLOADS -> "已下载"
}

private fun sourceLabel(collection: ContentCollection): String = when {
    collection.id.startsWith("bili:") -> "哔哩哔哩"
    collection.platformRef?.platform == "bilibili" -> "哔哩哔哩"
    collection.platformRef?.platform == "ximalaya" -> "喜马拉雅"
    collection.sourceType == com.freelist.domain.model.SourceType.EXTERNAL_PLATFORM -> "喜马拉雅"
    collection.sourceType == com.freelist.domain.model.SourceType.LOCAL -> "本地"
    else -> "RSS 订阅"
}
