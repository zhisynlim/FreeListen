package com.freelist.feature.player.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.freelist.common.AppFeedback
import com.freelist.core.ui.PredictiveBackPage
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.SkipPreference
import com.freelist.domain.model.SourceType
import com.freelist.player.model.PlaybackMode
import com.freelist.player.model.PlayerState
import com.freelist.player.model.PlayerUiState
import com.freelist.player.model.SleepTimer
import java.text.SimpleDateFormat
import java.util.Date
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.roundToInt

/** 播放页封面占屏幕宽度的比例 */
private const val COVER_WIDTH_FRACTION = 0.60f

/** 封面占可用高度的上限比例：横屏 / 小窗等高度不足时等比缩小，避免下方内容被挤出 */
private const val COVER_MAX_HEIGHT_FRACTION = 0.40f

/**
 * 全屏播放页（M3 / 原生安卓风格）：
 * - 顶栏：返回、居中节目来源、更多
 * - 正方形封面
 * - 居中大字当前音频标题，居中小字所属节目 / 合集
 * - 第一行快捷：循环模式、加入书架、节目列表（当前第几集）
 * - 进度条 + 时间
 * - 主控：上一集 / 播放暂停 / 下一集
 * - 底部快捷：音量、倍速、片头尾、睡眠定时（与屏幕底部留出操作间距）
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    viewModel: PlayerViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsState()

    var showSpeedSheet by rememberSaveable { mutableStateOf(false) }
    var showTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showPlaylistSheet by rememberSaveable { mutableStateOf(false) }
    var showBookmarkSheet by rememberSaveable { mutableStateOf(false) }
    var showSkipSheet by rememberSaveable { mutableStateOf(false) }
    var showCollectionDetail by rememberSaveable { mutableStateOf(false) }
    var showMoreSheet by rememberSaveable { mutableStateOf(false) }
    var showDescriptionSheet by rememberSaveable { mutableStateOf(false) }
    var showVolumeSheet by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveDownload by remember { mutableStateOf<PlayableItem?>(null) }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            AppFeedback.show(message)
            viewModel.consumeMessage()
        }
    }

    val playback = state.playback
    val item = playback.currentItem

    if (item == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                }
                Text("正在播放", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.weight(1f))
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(112.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("还没有正在播放的内容", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "去「发现」挑一张专辑，点击声音即可开始播放",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.weight(1f))
        }
    } else {
        Box(modifier = Modifier.fillMaxSize()) {
        PlayerContent(
            state = state,
            onBack = onBack,
            onToggleBookshelf = viewModel::toggleBookshelf,
            onCyclePlaybackMode = viewModel::cyclePlaybackMode,
            onTogglePlayPause = viewModel::togglePlayPause,
            onNext = viewModel::next,
            onPrevious = viewModel::previous,
            onSkipBack = viewModel::skipBack,
            onSkipForward = viewModel::skipForward,
            onRetry = viewModel::retry,
            onSeekFraction = viewModel::seekToFraction,
            onOpenSpeed = { showSpeedSheet = true },
            onOpenTimer = { showTimerSheet = true },
            onOpenPlaylist = { showPlaylistSheet = true },
            onOpenBookmarks = {
                if (state.bookmarks.isEmpty()) viewModel.addBookmark() else showBookmarkSheet = true
            },
            onOpenSkip = { showSkipSheet = true },
            onOpenVolume = { showVolumeSheet = true },
            onSetVolume = viewModel::setVolume,
            onOpenCollection = { showCollectionDetail = true },
            onOpenMore = { showMoreSheet = true },
            onOpenDescription = { showDescriptionSheet = true },
            onToggleKeepScreenOn = viewModel::toggleKeepScreenOn,
            onDownloadAction = {
                when (state.download?.status) {
                    DownloadStatus.COMPLETED -> pendingRemoveDownload = item
                    DownloadStatus.DOWNLOADING, DownloadStatus.PENDING -> viewModel.cancelDownload(item.id)
                    else -> viewModel.startDownload(item)
                }
            }
        )

        if (showSpeedSheet) {
            SpeedSheet(
                currentSpeed = playback.playbackSpeed,
                onSelect = { viewModel.setSpeed(it) },
                onDismiss = { showSpeedSheet = false }
            )
        }

        if (showTimerSheet) {
            TimerSheet(
                playback = playback,
                onSelect = { viewModel.setSleepTimer(it) },
                onDismiss = { showTimerSheet = false }
            )
        }

        if (showVolumeSheet) {
            VolumeSheet(
                volume = playback.volume,
                onSetVolume = viewModel::setVolume,
                onDismiss = { showVolumeSheet = false }
            )
        }

        if (showPlaylistSheet) {
            PlaylistSheet(
                playback = playback,
                progressMap = state.progressMap,
                downloads = state.downloads,
                rangeSize = state.preferences.playlistRangeSize,
                onSelect = { index ->
                    viewModel.playAt(index)
                },
                onDownloadItem = viewModel::startDownload,
                onCancelDownload = viewModel::cancelDownload,
                onRemoveDownload = { pendingRemoveDownload = it },
                onDismiss = { showPlaylistSheet = false }
            )
        }

        if (showBookmarkSheet) {
            BookmarkSheet(
                playback = playback,
                bookmarks = state.bookmarks,
                onAdd = {
                    viewModel.addBookmark()
                    showBookmarkSheet = false
                },
                onJump = {
                    viewModel.jumpToBookmark(it)
                    showBookmarkSheet = false
                },
                onDelete = viewModel::deleteBookmark,
                onUpdateNote = viewModel::updateBookmarkNote,
                onDismiss = { showBookmarkSheet = false }
            )
        }

        if (showSkipSheet) {
            SkipSheet(
                skip = state.skipPreference,
                onSetIntroEnabled = viewModel::setSkipIntroEnabled,
                onSetIntroSeconds = viewModel::setSkipIntroSeconds,
                onSetOutroEnabled = viewModel::setSkipOutroEnabled,
                onSetOutroSeconds = viewModel::setSkipOutroSeconds,
                onDismiss = { showSkipSheet = false }
            )
        }

        if (showMoreSheet) {
            MoreSheet(
                inBookshelf = state.inBookshelf,
                skipActive = state.skipPreference.introEnabled || state.skipPreference.outroEnabled,
                skipSummary = skipSummary(state.skipPreference),
                onToggleBookshelf = {
                    viewModel.toggleBookshelf()
                    showMoreSheet = false
                },
                onOpenCollection = {
                    showCollectionDetail = true
                    showMoreSheet = false
                },
                onOpenSkip = {
                    showSkipSheet = true
                    showMoreSheet = false
                },
                onDismiss = { showMoreSheet = false }
            )
        }

        if (showDescriptionSheet) {
            DescriptionSheet(
                description = item.description ?: state.collection?.description,
                onDismiss = { showDescriptionSheet = false }
            )
        }

        pendingRemoveDownload?.let { target ->
            AlertDialog(
                onDismissRequest = { pendingRemoveDownload = null },
                title = { Text("删除已下载文件？") },
                text = { Text("将删除《${target.title}》的本地音频文件，之后需要重新下载。") },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.removeDownload(target.id)
                        pendingRemoveDownload = null
                    }) { Text("删除") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingRemoveDownload = null }) { Text("取消") }
                }
            )
        }

            // 合集详情覆盖在播放页之上：返回手势与左上角返回统一走 Google 预测性返回动效
            PredictiveBackPage(
                value = if (showCollectionDetail) true else null,
                onBack = { showCollectionDetail = false }
            ) {
                CollectionDetailView(
                    state = state,
                    onToggleBookshelf = viewModel::toggleBookshelf,
                    onSelectTrack = viewModel::playAt,
                    onTogglePlayPause = viewModel::togglePlayPause,
                    onDownloadItem = viewModel::startDownload,
                    onCancelDownload = viewModel::cancelDownload,
                    onRemoveDownload = viewModel::removeDownload,
                    onDownloadItems = viewModel::downloadItems,
                    collectionBookmarks = state.collectionBookmarks,
                    onJumpBookmark = viewModel::jumpToCollectionBookmark,
                    onDeleteBookmark = viewModel::deleteBookmark,
                    onUpdateBookmarkNote = viewModel::updateBookmarkNote,
                    onBack = { showCollectionDetail = false }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayerContent(
    state: PlayerScreenState,
    onBack: () -> Unit,
    onToggleBookshelf: () -> Unit,
    onCyclePlaybackMode: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onRetry: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onOpenSpeed: () -> Unit,
    onOpenTimer: () -> Unit,
    onOpenPlaylist: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenSkip: () -> Unit,
    onOpenVolume: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onOpenCollection: () -> Unit,
    onOpenMore: () -> Unit,
    onOpenDescription: () -> Unit,
    onToggleKeepScreenOn: () -> Unit,
    onDownloadAction: () -> Unit
) {
    val playback = state.playback
    val item = playback.currentItem ?: return
    val preferences = state.preferences
    val collection = state.collection

    // 播放时保持屏幕常亮开关；离开播放页时复位
    val keepScreenOn = preferences.keepScreenOn
    val keepScreenView = LocalView.current
    LaunchedEffect(keepScreenOn) { keepScreenView.keepScreenOn = keepScreenOn }
    DisposableEffect(Unit) { onDispose { keepScreenView.keepScreenOn = false } }
    val seriesLine = listOfNotNull(collection?.title ?: item.collectionTitle, item.author)
        .filter { !it.isNullOrBlank() }
        .joinToString(" · ")
    // 播放异常弹窗：记录用户已关闭 / 重试过的错误文案，避免同一错误反复弹出
    var dismissedError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(playback.state) {
        if (playback.state != PlayerState.ERROR) dismissedError = null
    }

    val mode = playback.playbackMode
    val speed = playback.playbackSpeed
    val speedActive = abs(speed - 1f) > 0.01f
    val timer = playback.sleepTimer
    val volume = playback.volume
    val skip = state.skipPreference
    val skipActive = skip.introEnabled || skip.outroEnabled
    val episodeLabel = if (playback.currentIndex >= 0) {
        "${playback.currentIndex + 1}/${playback.playlist.size}"
    } else {
        "节目列表"
    }

    // 根容器占满全屏（不受左右 24dp 内边距限制），用于按「屏幕宽度」计算封面尺寸
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val screenWidth = maxWidth
        val coverSize = minOf(screenWidth * COVER_WIDTH_FRACTION, maxHeight * COVER_MAX_HEIGHT_FRACTION)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶栏：返回 + 居中节目来源 + 更多
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = sourceLabel(item, collection),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onToggleKeepScreenOn) {
                    Icon(
                        imageVector = if (keepScreenOn) Icons.Rounded.Lightbulb else Icons.Outlined.Lightbulb,
                        contentDescription = if (keepScreenOn) "关闭播放时不息屏" else "开启播放时不息屏",
                        tint = if (keepScreenOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // 节目封面：紧贴顶栏下方，宽度为屏幕宽度的 60%、正方形；点击进入合集 / 节目详情。
            // 高度不足（长标题换行 / 大字号 / 横屏）时按可用高度上限缩小，保证下方内容不被挤出屏幕。
            // 左右滑动封面切换上/下一集：本集封面随手指飞走，目标集封面从对侧飞入。
            PlayerCoverArea(
                item = item,
                playlist = playback.playlist,
                collectionCoverUrl = collection?.coverUrl,
                currentIndex = playback.currentIndex,
                playbackMode = mode,
                coverSize = coverSize,
                screenWidth = screenWidth,
                onNext = onNext,
                onPrevious = onPrevious,
                onOpenCollection = onOpenCollection
            )

            // 封面与标题之间留出呼吸空间；标题整体再靠上一些
            Spacer(Modifier.height(18.dp))

            // 点击当前节目标题 → 打开全部节目列表（紧跟封面下方）
            // 标题区高度固定：章节标题固定单行，超出时滚动显示；系列行始终占位，避免换行挤压下方按钮
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenPlaylist),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .basicMarquee(iterations = 3)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().height(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (seriesLine.isNotBlank()) {
                        Text(
                            text = seriesLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            // 弹性留白：屏幕高度富余时均分到各组之间，避免内容挤在一起
            Spacer(Modifier.weight(1f))

        // 第一行快捷：循环模式 / 加入书架 / 书签 / 节目列表（图标 + 文字，无底色卡片）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickPlain(
                modifier = Modifier.weight(1f),
                icon = playbackModeIcon(mode),
                label = playbackModeShortLabel(mode),
                active = mode != PlaybackMode.SEQUENTIAL,
                onClick = onCyclePlaybackMode
            )
            QuickPlain(
                modifier = Modifier.weight(1f),
                icon = if (state.inBookshelf) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                label = if (state.inBookshelf) "已在书架" else "加入书架",
                active = state.inBookshelf,
                onClick = onToggleBookshelf
            )
            val hasBookmark = state.bookmarks.isNotEmpty()
            QuickPlain(
                modifier = Modifier.weight(1f),
                icon = if (hasBookmark) Icons.Rounded.BookmarkAdded else Icons.Rounded.BookmarkAdd,
                label = if (hasBookmark) "查看书签" else "添加书签",
                active = hasBookmark,
                onClick = onOpenBookmarks
            )
            QuickPlain(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.QueueMusic,
                label = episodeLabel,
                active = false,
                onClick = onOpenPlaylist
            )
        }

        Spacer(Modifier.height(12.dp))

        // 进度条 + 左右时间
        SlimSeekBar(
            progress = playback.progress,
            enabled = playback.durationMs > 0L,
            playing = playback.isPlaying,
            onSeek = onSeekFraction
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatPlaybackTime(playback.positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (playback.durationMs > 0L) formatPlaybackTime(playback.durationMs) else "--:--",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(Modifier.height(10.dp))
        Spacer(Modifier.weight(1.1f))

        // 主控：上一集 / 快退 15 秒 / 播放暂停 / 快进 15 秒 / 下一集
        // 五等分对称：左右各两个等宽触控单元，中心播放钮居中，整体左右对称不拥挤
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlainControl(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.SkipPrevious,
                description = "上一集",
                enabled = playback.canSkipPrevious,
                onClick = onPrevious
            )
            PlainControl(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.FastRewind,
                description = "快退 ${preferences.rewindSeconds} 秒",
                enabled = playback.durationMs > 0L,
                onClick = onSkipBack
            )
            // 两侧对称留出间距，快进 / 快退不贴近中央播放钮
            Spacer(Modifier.width(18.dp))
            PlayPauseButton(
                state = playback.state,
                isPlaying = playback.isPlaying,
                onClick = onTogglePlayPause
            )
            Spacer(Modifier.width(18.dp))
            PlainControl(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.FastForward,
                description = "快进 ${preferences.forwardSeconds} 秒",
                enabled = playback.durationMs > 0L,
                onClick = onSkipForward
            )
            PlainControl(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.SkipNext,
                description = "下一集",
                enabled = playback.canSkipNext,
                onClick = onNext
            )
        }

        Spacer(Modifier.height(14.dp))
        Spacer(Modifier.weight(1f))

        // 底部快捷：数值直接显示在对应图标下方（音量百分比 / 倍速 / 片头尾秒数 / 定时剩余）
        val introSec = if (skip.introEnabled) skip.introSeconds else 0
        val outroSec = if (skip.outroEnabled) skip.outroSeconds else 0
        val timerLabel = when (val t = timer) {
            null -> "定时关闭"
            is SleepTimer.Countdown -> {
                val remainingMs = playback.sleepTimerRemainingMs ?: t.durationMs
                val minutes = ceil(remainingMs.coerceAtLeast(0L) / 60_000.0).toInt().coerceAtLeast(1)
                "${minutes}min"
            }
            is SleepTimer.EpisodeCountdown -> "${t.episodesLeft} 集"
            is SleepTimer.UntilEnd -> "本集完"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = if (volume <= 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                label = "${(volume * 100f).roundToInt().coerceIn(0, 100)}%",
                active = volume < 0.99f,
                onClick = onOpenVolume
            )
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.FastForward,
                // 始终同时显示片头/片尾秒数：仅设置其中一项时另一项按 0s 展示，如 15s/0s
                label = if (skipActive) "${introSec}s/${outroSec}s" else "片头尾",
                active = skipActive,
                onClick = onOpenSkip
            )
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Speed,
                label = formatSpeed(speed),
                active = speedActive,
                onClick = onOpenSpeed
            )
            QuickAction(
                modifier = Modifier.weight(1f),
                icon = if (timer != null) Icons.Rounded.Alarm else Icons.Outlined.Alarm,
                label = timerLabel,
                active = timer != null,
                onClick = onOpenTimer
            )
        }

            // 底部固定留白：整组底部控件整体抬高，避免贴边误触
            Spacer(Modifier.height(64.dp))
        }
    }

    // Material You 弹窗提示：空间充足、不受字数限制，显示完整常用提示语
    val errorText = playback.error
        ?.takeIf { playback.state == PlayerState.ERROR && it.isNotBlank() }
    if (errorText != null && dismissedError != errorText) {
        val isNetworkError = errorText.contains("网络") || errorText.contains("超时") ||
            errorText.contains("连接")
        AlertDialog(
            onDismissRequest = { dismissedError = errorText },
            icon = {
                Icon(
                    imageVector = if (isNetworkError) Icons.Rounded.WifiOff else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text(if (isNetworkError) "网络异常" else "播放失败") },
            text = { Text(errorDialogMessage(errorText)) },
            confirmButton = {
                TextButton(onClick = {
                    dismissedError = errorText
                    onRetry()
                }) { Text("重试") }
            },
            dismissButton = {
                TextButton(onClick = { dismissedError = errorText }) { Text("关闭") }
            }
        )
    }
}

private fun playbackModeIcon(mode: PlaybackMode): ImageVector = when (mode) {
    PlaybackMode.SEQUENTIAL -> Icons.Rounded.TrendingFlat
    PlaybackMode.LIST_LOOP -> Icons.Rounded.Repeat
    PlaybackMode.SINGLE_LOOP -> Icons.Rounded.RepeatOne
    PlaybackMode.SHUFFLE -> Icons.Rounded.Shuffle
}

private fun skipSummary(skip: SkipPreference): String =
    "片头 ${if (skip.introEnabled) skip.introSeconds else 0}s · 片尾 ${if (skip.outroEnabled) skip.outroSeconds else 0}s"

/** 节目来源文案：按 collectionId 前缀与来源类型判定 */
private fun sourceLabel(item: PlayableItem, collection: ContentCollection?): String {
    val id = item.collectionId
    return when {
        id.startsWith("bili:") -> "哔哩哔哩"
        id.startsWith("rss:") -> "其他来源"
        item.sourceType == SourceType.LOCAL -> "本地"
        else -> "喜马拉雅"
    }
}

/** 发布时间 →「12月21日」；缺失返回 null */
private fun formatDateLine(timestamp: Long?): String? {
    if (timestamp == null || timestamp <= 0L) return null
    return SimpleDateFormat("M月d日", Locale.getDefault()).format(Date(timestamp))
}

/** 播放异常弹窗文案：使用常见提示语，去掉内部前缀，弹窗内不受字数限制 */
private fun errorDialogMessage(error: String): String = when {
    error.contains("网络") || error.contains("超时") || error.contains("连接") ->
        "网络不可用或连接超时，请检查网络后重试。"
    error.contains("公开播放地址") || error.contains("付费") || error.contains("会员") || error.contains("下架") ->
        "该内容暂无可播放地址，可能为付费、会员专享或已下架内容。"
    else -> error.removePrefix("播放失败：").ifBlank { "当前内容暂时无法播放，请稍后重试。" }
}

/** 原生 Material 3 波浪进度条（LinearWavyProgressIndicator）：可点击 / 拖动定位，松手 seek */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SlimSeekBar(
    progress: Float,
    enabled: Boolean,
    playing: Boolean,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val displayProgress = (dragFraction ?: progress).coerceIn(0f, 1f)
    val isDragging = dragFraction != null

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val width = size.width.toFloat().coerceAtLeast(1f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun fractionAt(x: Float): Float = (x / width).coerceIn(0f, 1f)
                    var last = fractionAt(down.position.x)
                    dragFraction = last
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        last = fractionAt(change.position.x)
                        dragFraction = last
                        change.consume()
                        if (!change.pressed) break
                    }
                    dragFraction = null
                    onSeek(last)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        LinearWavyProgressIndicator(
            progress = { displayProgress },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            amplitude = { if (isDragging) 1.6f else 1f },
            wavelength = 28.dp,
            // 播放时每秒流动一个波长；暂停（或缓冲停止）时 waveSpeed = 0.dp，波浪保持静止
            waveSpeed = if (playing) 28.dp else 0.dp,
            gapSize = 4.dp,
            // 去掉进度条末端的停止圆点（stopSize = 0 时不绘制）
            stopSize = 0.dp
        )
    }
}

/** 主控制图标按钮（纯图标、无填充容器，加大触控面积） */
@Composable
private fun PlainControl(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.height(60.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(34.dp)
        )
    }
}

/**
 * 播放页封面区域：
 * - 左滑切下一集、右滑切上一集；封面跟随手指移动
 * - 拖动时在背面预加载相邻集封面并从对侧滑入
 * - 松手超过阈值后本集封面飞出屏幕、目标集封面落到正中并切集；未超过阈值则弹回
 */
@Composable
private fun PlayerCoverArea(
    item: PlayableItem,
    playlist: List<PlayableItem>,
    collectionCoverUrl: String?,
    currentIndex: Int,
    playbackMode: PlaybackMode,
    coverSize: Dp,
    screenWidth: Dp,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onOpenCollection: () -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val coverOffset = remember { Animatable(0f) }
    var switching by remember { mutableStateOf(false) }
    val flyDistance = with(density) { screenWidth.toPx() }.coerceAtLeast(1f)
    val incomingStartOffset = with(density) { (coverSize + 28.dp).toPx() }
    val switchThreshold = with(density) { 56.dp.toPx() }

    val canGoNext = currentIndex in playlist.indices && (
        currentIndex < playlist.lastIndex || playbackMode != PlaybackMode.SEQUENTIAL
        )
    val canGoPrevious = currentIndex in playlist.indices && (
        currentIndex > 0 || playbackMode != PlaybackMode.SEQUENTIAL
        )
    val latestCanGoNext by rememberUpdatedState(canGoNext)
    val latestCanGoPrevious by rememberUpdatedState(canGoPrevious)
    val latestOnNext by rememberUpdatedState(onNext)
    val latestOnPrevious by rememberUpdatedState(onPrevious)

    // 切到新集后，新封面直接回正到屏幕中央
    LaunchedEffect(item.id) {
        switching = false
        coverOffset.snapTo(0f)
    }

    val dragOffset = coverOffset.value
    val direction = when {
        dragOffset < -0.5f -> 1   // 左滑：下一集
        dragOffset > 0.5f -> -1   // 右滑：上一集
        else -> 0
    }
    val incomingItem = remember(playlist, currentIndex, playbackMode, direction) {
        when (direction) {
            1 -> when {
                currentIndex !in playlist.indices -> null
                currentIndex < playlist.lastIndex -> playlist.getOrNull(currentIndex + 1)
                playbackMode != PlaybackMode.SEQUENTIAL -> playlist.firstOrNull()
                else -> null
            }
            -1 -> when {
                currentIndex !in playlist.indices -> null
                currentIndex > 0 -> playlist.getOrNull(currentIndex - 1)
                playbackMode != PlaybackMode.SEQUENTIAL -> playlist.lastOrNull()
                else -> null
            }
            else -> null
        }
    }
    val progress = (abs(dragOffset) / flyDistance).coerceIn(0f, 1f)
    val currentScale = 1f - 0.05f * progress
    val currentRotation = (dragOffset / flyDistance).coerceIn(-1f, 1f) * -7f
    val incomingScale = 0.92f + 0.08f * progress
    val incomingRotation = (if (direction > 0) 6f else -6f) * (1f - progress)
    val incomingTranslation = if (direction > 0) {
        incomingStartOffset * (1f - progress)
    } else {
        -incomingStartOffset * (1f - progress)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(coverSize)
            .pointerInput(Unit) {
                var accumulated = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        accumulated = 0f
                        if (!switching) {
                            scope.launch { coverOffset.snapTo(0f) }
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!switching) {
                            accumulated = (accumulated + dragAmount).coerceIn(-flyDistance, flyDistance)
                            scope.launch { coverOffset.snapTo(accumulated) }
                            change.consume()
                        }
                    },
                    onDragEnd = {
                        if (!switching) {
                            when {
                                accumulated <= -switchThreshold && latestCanGoNext -> {
                                    switching = true
                                    scope.launch {
                                        coverOffset.animateTo(
                                            targetValue = -flyDistance,
                                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                                        )
                                        latestOnNext()
                                        // 兜底：若目标集未切换成功，让封面回到原位，避免停在屏幕外
                                        delay(350)
                                        if (switching) {
                                            switching = false
                                            coverOffset.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                                        }
                                    }
                                }
                                accumulated >= switchThreshold && latestCanGoPrevious -> {
                                    switching = true
                                    scope.launch {
                                        coverOffset.animateTo(
                                            targetValue = flyDistance,
                                            animationSpec = tween(220, easing = FastOutSlowInEasing)
                                        )
                                        latestOnPrevious()
                                        delay(350)
                                        if (switching) {
                                            switching = false
                                            coverOffset.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
                                        }
                                    }
                                }
                                else -> scope.launch {
                                    coverOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        )
                                    )
                                }
                            }
                        }
                    },
                    onDragCancel = {
                        if (!switching) {
                            scope.launch {
                                coverOffset.animateTo(
                                    targetValue = 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        incomingItem?.let { incoming ->
            PlayerCoverArtwork(
                coverUrl = incoming.coverUrl ?: collectionCoverUrl,
                collectionId = incoming.collectionId,
                itemId = incoming.id,
                coverSize = coverSize,
                contentDescription = null,
                onClick = null,
                modifier = Modifier
                    .requiredSize(coverSize)
                    .graphicsLayer {
                        translationX = incomingTranslation
                        scaleX = incomingScale
                        scaleY = incomingScale
                        rotationZ = incomingRotation
                    }
            )
        }
        PlayerCoverArtwork(
            coverUrl = collectionCoverUrl ?: item.coverUrl,
            collectionId = item.collectionId,
            itemId = item.id,
            coverSize = coverSize,
            contentDescription = "节目封面",
            onClick = onOpenCollection,
            modifier = Modifier
                .requiredSize(coverSize)
                .graphicsLayer {
                    translationX = dragOffset
                    scaleX = currentScale
                    scaleY = currentScale
                    rotationZ = currentRotation
                }
        )
    }
}

@Composable
private fun PlayerCoverArtwork(
    coverUrl: String?,
    collectionId: String,
    itemId: String,
    coverSize: Dp,
    contentDescription: String?,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val surfaceModifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shadowElevation = 8.dp,
        modifier = surfaceModifier
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (coverUrl.isNullOrBlank()) {
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(coverSize * 0.28f),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                // 哔哩哔哩封面多为宽幅长方形：播放页裁切填充满正方形，不留上下色块
                val isBilibiliCover = collectionId.startsWith("bili:") || itemId.startsWith("bili:")
                AsyncImage(
                    model = coverUrl,
                    contentDescription = contentDescription,
                    contentScale = if (isBilibiliCover) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/** 播放 / 暂停大按钮（主色圆底，突出主控） */
@Composable
private fun PlayPauseButton(
    state: PlayerState,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val loading = state == PlayerState.BUFFERING || state == PlayerState.LOADING
        AnimatedContent(
            targetState = if (loading) null else isPlaying,
            transitionSpec = {
                (fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                    scaleIn(tween(180, easing = FastOutSlowInEasing), initialScale = 0.8f)) togetherWith
                    (fadeOut(tween(110)) + scaleOut(tween(110), targetScale = 0.8f))
            },
            label = "play-pause-icon"
        ) { playing ->
            if (playing == null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(30.dp),
                    strokeWidth = 3.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "暂停" else "播放",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

/** 上行快捷按钮：与底部快捷按钮同规格，四列等宽、图标与文字纵向居中对齐 */
@Composable
private fun QuickPlain(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 底部快捷按钮：图标 + 小标签，激活态主色，与上行快捷按钮同规格、触控面积一致 */
@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier
            .heightIn(min = 72.dp)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// -------------------------------------------------------------------------
// 更多面板
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoreSheet(
    inBookshelf: Boolean,
    skipActive: Boolean,
    skipSummary: String,
    onToggleBookshelf: () -> Unit,
    onOpenCollection: () -> Unit,
    onOpenSkip: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            ListItem(
                headlineContent = { Text(if (inBookshelf) "移出书架" else "加入书架") },
                leadingContent = {
                    Icon(
                        if (inBookshelf) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = null
                    )
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onToggleBookshelf)
            )
            ListItem(
                headlineContent = { Text("合集详情") },
                leadingContent = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onOpenCollection)
            )
            ListItem(
                headlineContent = { Text("跳过片头片尾") },
                supportingContent = if (skipActive) {
                    { Text(skipSummary, style = MaterialTheme.typography.bodySmall) }
                } else null,
                leadingContent = { Icon(Icons.Rounded.FastForward, contentDescription = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable(onClick = onOpenSkip)
            )
        }
    }
}

/** 单集说明面板 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DescriptionSheet(
    description: String?,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("单集说明", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Text(
                text = description?.takeIf { it.isNotBlank() } ?: "暂无简介",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// -------------------------------------------------------------------------
// 底部面板
// -------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VolumeSheet(
    volume: Float,
    onSetVolume: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val percent = (volume * 100).roundToInt().coerceIn(0, 100)
    val step = 5

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text("音量", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = "当前节目独立音量，调整后自动记住",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                IconButton(
                    onClick = { onSetVolume(((percent - step) / 100f).coerceIn(0f, 1f)) },
                    enabled = percent > 0
                ) {
                    Icon(Icons.Rounded.Remove, contentDescription = "降低音量 5%")
                }

                VolumeRing(
                    percent = percent,
                    onPercentChange = { onSetVolume(it / 100f) },
                    modifier = Modifier.size(180.dp)
                )

                IconButton(
                    onClick = { onSetVolume(((percent + step) / 100f).coerceIn(0f, 1f)) },
                    enabled = percent < 100
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "提高音量 5%")
                }
            }

            Spacer(Modifier.height(24.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { onSetVolume(0f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("静音", maxLines = 1)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("完成", maxLines = 1)
                }
            }
        }
    }
}

/** 环形音量盘：底色圆环 + 进度弧，环心显示当前百分比；可在圆环上按住拖动直接调整音量 */
@Composable
private fun VolumeRing(
    percent: Int,
    onPercentChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary
    // 拖动过程中的即时数值（手指按住时优先显示），松手后回到由播放状态驱动的 percent
    var dragPercent by remember { mutableStateOf<Int?>(null) }
    val displayPercent = dragPercent ?: percent
    Box(
        modifier = modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                fun percentAt(position: Offset): Int {
                    val dx = position.x - size.width / 2f
                    val dy = position.y - size.height / 2f
                    // 屏幕坐标 y 向下：atan2 以正右方为 0°、顺时针为正；换算成「从 12 点方向顺时针」的角度
                    val degrees = atan2(dy, dx) * 180f / PI.toFloat()
                    val fromTop = ((degrees + 90f) % 360f + 360f) % 360f
                    return (fromTop / 360f * 100f).roundToInt().coerceIn(0, 100)
                }
                var value = percentAt(down.position)
                dragPercent = value
                onPercentChange(value)
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    val next = percentAt(change.position)
                    if (next != value) {
                        value = next
                        dragPercent = value
                        onPercentChange(value)
                    }
                    change.consume()
                    if (!change.pressed) break
                }
                dragPercent = null
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 12.dp.toPx()
            val diameter = size.minDimension - stroke
            val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
            val arcSize = Size(diameter, diameter)
            drawArc(
                color = trackColor,
                topLeft = topLeft,
                size = arcSize,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
            drawArc(
                color = progressColor,
                topLeft = topLeft,
                size = arcSize,
                startAngle = -90f,
                sweepAngle = displayPercent / 100f * 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            )
        }
        Text(
            text = "$displayPercent%",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedSheet(
    currentSpeed: Float,
    onSelect: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "播放速度",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "当前 ${formatSpeed(currentSpeed)}，点选后立即生效",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            SPEED_OPTIONS.chunked(4).forEach { rowOptions ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowOptions.forEach { speed ->
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            SelectableChip(
                                text = formatSpeed(speed),
                                selected = abs(currentSpeed - speed) < 0.01f,
                                onClick = { onSelect(speed) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    // 只恢复 1.0x，不关闭面板；点「完成」才退出
                    onClick = { onSelect(1.0f) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("恢复默认 1.0x", maxLines = 1)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("完成", maxLines = 1)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimerSheet(
    playback: PlayerUiState,
    onSelect: (SleepTimer?) -> Unit,
    onDismiss: () -> Unit
) {
    var mode by rememberSaveable { mutableStateOf("episodes") }
    val current = playback.sleepTimer
    var customEpisodes by rememberSaveable { mutableStateOf("") }
    var customMinutes by rememberSaveable { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = "定时关闭",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = if (current == null) "当前未开启定时" else "当前：${sleepTimerLabel(playback)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SelectableChip(
                    text = "按集数",
                    selected = mode == "episodes",
                    onClick = { mode = "episodes" },
                    modifier = Modifier.weight(1f)
                )
                SelectableChip(
                    text = "按时间",
                    selected = mode == "time",
                    onClick = { mode = "time" },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(16.dp))

            val chipPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)
            if (mode == "episodes") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SLEEP_EPISODE_OPTIONS.forEach { episodes ->
                        val selected = current is SleepTimer.EpisodeCountdown &&
                            current.episodesLeft == episodes
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SelectableChip(
                                text = "$episodes 集",
                                selected = selected,
                                onClick = { onSelect(SleepTimer.EpisodeCountdown(episodes)) },
                                contentPadding = chipPadding,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                CustomTimerInput(
                    value = customEpisodes,
                    onValueChange = { digits ->
                        customEpisodes = digits
                        digits.toIntOrNull()?.let { n ->
                            if (n in 1..50) onSelect(SleepTimer.EpisodeCountdown(n))
                        }
                    },
                    onDone = onDismiss
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SLEEP_MINUTE_OPTIONS.forEach { minutes ->
                        val selected = current is SleepTimer.Countdown &&
                            current.durationMs == minutes * 60_000L
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            SelectableChip(
                                text = "${minutes}min",
                                selected = selected,
                                onClick = { onSelect(SleepTimer.Countdown(minutes * 60_000L)) },
                                contentPadding = chipPadding,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                CustomTimerInput(
                    value = customMinutes,
                    onValueChange = { digits ->
                        customMinutes = digits
                        digits.toIntOrNull()?.let { n ->
                            if (n in 1..600) onSelect(SleepTimer.Countdown(n * 60_000L))
                        }
                    },
                    onDone = onDismiss
                )
            }

            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = { onSelect(null) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("关闭定时", maxLines = 1)
                }
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text("完成", maxLines = 1)
                }
            }
        }
    }
}

/** 定时关闭面板的自定义输入行：自定义 [ 空输入框 ] 集/min；输入数字后按键盘完成键即可关闭面板 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomTimerInput(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "自定义",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = value,
            onValueChange = { raw -> onValueChange(raw.filter { ch: Char -> ch.isDigit() }) },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.width(104.dp)
        )
        Text(
            text = "集/min",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 顶部「跳过片头片尾」设置面板：两段开关 + 时长筹码（写入 DataStore，与「设置 → 播放设置」同步） */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkipSheet(
    skip: SkipPreference,
    onSetIntroEnabled: (Boolean) -> Unit,
    onSetIntroSeconds: (Int) -> Unit,
    onSetOutroEnabled: (Boolean) -> Unit,
    onSetOutroSeconds: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(text = "跳过片头片尾", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                text = "开启后，播放到片头时长会自动跳到正文；进度进入片尾时长会自动切到下一集。该配置仅对当前书籍生效，每本书独立保存。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            SkipSection(
                title = "跳过片头",
                subtitle = "每集开头自动跳到正文",
                enabled = skip.introEnabled,
                seconds = skip.introSeconds,
                onToggle = onSetIntroEnabled,
                onSelectSeconds = onSetIntroSeconds
            )
            Spacer(Modifier.height(14.dp))
            SkipSection(
                title = "跳过片尾",
                subtitle = "临近结尾自动切到下一集",
                enabled = skip.outroEnabled,
                seconds = skip.outroSeconds,
                onToggle = onSetOutroEnabled,
                onSelectSeconds = onSetOutroSeconds
            )
        }
    }
}

@Composable
private fun SkipSection(
    title: String,
    subtitle: String,
    enabled: Boolean,
    seconds: Int,
    onToggle: (Boolean) -> Unit,
    onSelectSeconds: (Int) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (enabled) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (enabled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (enabled) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = enabled, onCheckedChange = onToggle)
            }
            Spacer(Modifier.height(8.dp))
            SkipSecondsField(seconds = seconds, onSelectSeconds = onSelectSeconds)
        }
    }
}

/** 片头 / 片尾秒数自定义输入：步进按钮（每次 ±1 秒）+ 居中数字输入框（圆角矩形），可精确到 1 秒 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SkipSecondsField(
    seconds: Int,
    onSelectSeconds: (Int) -> Unit
) {
    var text by remember(seconds) { mutableStateOf(seconds.toString()) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = {
                val next = (seconds - 1).coerceIn(0, 600)
                text = next.toString()
                onSelectSeconds(next)
            },
            enabled = seconds > 0,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "减少 1 秒")
        }
        OutlinedTextField(
            value = text,
            onValueChange = { raw: String ->
                val digits = raw.filter { ch: Char -> ch.isDigit() }
                text = digits
                digits.toIntOrNull()?.let { v -> onSelectSeconds(v.coerceIn(0, 600)) }
            },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium.copy(
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            ),
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Number
            ),
            modifier = Modifier.width(104.dp)
        )
        Text(
            text = "秒",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        IconButton(
            onClick = {
                val next = (seconds + 1).coerceIn(0, 600)
                text = next.toString()
                onSelectSeconds(next)
            },
            enabled = seconds < 600,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "增加 1 秒")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun BookmarkSheet(
    playback: PlayerUiState,
    bookmarks: List<Bookmark>,
    onAdd: () -> Unit,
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
                text = "当前播放到 ${formatPlaybackTime(playback.positionMs)} · 长按书签可添加备注",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAdd,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("在 ${formatPlaybackTime(playback.positionMs)} 添加书签")
            }
            Spacer(Modifier.height(10.dp))
            if (bookmarks.isEmpty()) {
                Text(
                    text = "还没有书签。播放到想记住的位置，点上面的按钮即可添加；长按书签可以写备注，之后能快速确认或删除。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp),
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
                                    text = formatPlaybackTime(bookmark.positionMs),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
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
                                    text = "添加于 ${formatDateTime(bookmark.createdAt)}",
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
        BookmarkNoteDialog(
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

/** 书签备注编辑弹窗：默认展示当前备注，留空保存即清除备注 */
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
                    text = "${bookmark.itemTitle.ifBlank { "未命名章节" }} · $positionLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(80) },
                    singleLine = false,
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

private fun formatDateTime(timestamp: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(timestamp))
