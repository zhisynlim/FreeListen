package com.freelist.player.controller

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.SkipPreference
import com.freelist.domain.model.QueueEntry
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.PlayUrlResolver
import com.freelist.domain.repository.ResolvedAudio
import com.freelist.player.model.PlaybackMode
import com.freelist.player.model.PlayerState
import com.freelist.player.model.PlayerUiState
import com.freelist.player.model.SleepTimer
import com.freelist.player.service.PlayerService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 基于 Media3 ExoPlayer 的播放控制器实现（对照官方 `androidx/media` demos 整理）。
 *
 * 职责：
 * - 构建并持有 [ExoPlayer]，[PlayerService] 复用同一实例挂载 [MediaSession]（通知栏 / 锁屏 / 耳机 / 蓝牙）；
 * - 通过 [Player.Listener] 监听播放状态、是否在播放、条目切换与错误；位置 / 缓冲由轻量轮询同步；
 * - 播放列表、四种播放模式（顺序 / 列表循环 / 单曲循环 / 随机）、断点续播、倍速、睡眠定时；
 * - 自动跳过片头 / 片尾：读取 [AppSettingsRepository.playbackPreferences] 中的开关与秒数；
 * - 队列与进度的持久化由上层 Repository 观察 [state] 完成，本类不直接写库。
 */
@OptIn(UnstableApi::class)
@Singleton
class ExoPlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val appSettingsRepository: AppSettingsRepository,
    private val urlResolver: PlayUrlResolver
) : PlayerController {

    /** 缺直链条目登记表（条目 id → 条目），供 DataSource 开播时惰性解析真实地址 */
    private val pendingItems = ConcurrentHashMap<String, PlayableItem>()

    /** 已解析地址的短期缓存（平台直链带时效签名，避免每次 seek / 重试都重新请求） */
    private val resolvedUrls = ConcurrentHashMap<String, ResolvedUrl>()

    /** 最近一次解析失败的条目 id（用于给出「付费 / 已下架」提示而不是内部错误码） */
    @Volatile
    private var lastResolveFailedId: String? = null

    /** 底层播放器；同模块的 [PlayerService] 通过它构建 MediaSession */
    val player: ExoPlayer = buildPlayer()

    private data class ResolvedUrl(val url: String, val headers: Map<String, String>, val at: Long)

    /** 惰性地址解析：把 `freelist-lazy://item?id=xxx` 换成真实可播放 URL */
    private inner class LazyUrlResolver : ResolvingDataSource.Resolver {
        override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
            val uri = dataSpec.uri
            if (uri.scheme != LAZY_SCHEME) return dataSpec
            val itemId = uri.getQueryParameter(LAZY_PARAM_ID) ?: throw IOException("惰性地址缺少条目 ID")
            val item = pendingItems[itemId]
            val cached = resolvedUrls[itemId]
            val resolved = if (cached != null && System.currentTimeMillis() - cached.at < URL_CACHE_TTL_MS) {
                ResolvedAudio(cached.url, cached.headers)
            } else {
                resolveBlocking(itemId)
            }
            if (resolved == null || resolved.url.isBlank()) {
                lastResolveFailedId = itemId
                throw IOException("该集暂无公开播放地址：$itemId")
            }
            val builder = dataSpec.buildUpon().setUri(Uri.parse(resolved.url))
            val headers = mutableMapOf<String, String>()
            // B 站 CDN 校验 Referer / UA，缺失或使用 ExoPlayer UA 会返回 403；参考 abts 的流请求头
            if (item?.isBilibili() == true) {
                headers["User-Agent"] = BILI_WEB_USER_AGENT
                headers["Referer"] = BILI_REFERER
            } else {
                headers.putAll(resolved.headers)
            }
            if (headers.isNotEmpty()) builder.setHttpRequestHeaders(headers)
            return builder.build()
        }
    }

    private fun resolveBlocking(itemId: String): ResolvedAudio? {
        val item = pendingItems[itemId] ?: return null
        val resolved = runBlocking(Dispatchers.IO) {
            runCatching { urlResolver.resolveAudio(item) }.getOrNull()
        }?.takeIf { it.url.isNotBlank() }
        if (resolved != null) {
            resolvedUrls[itemId] = ResolvedUrl(resolved.url, resolved.headers, System.currentTimeMillis())
            lastResolveFailedId = null
        }
        return resolved
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(PlayerUiState())
    override val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    /** 当前播放列表（包含缺少直链的条目，后者在开播时惰性解析地址） */
    private var playlist: List<PlayableItem> = emptyList()

    /** 当前条目在 [playlist] 中的下标 */
    private var currentIndex: Int = -1

    /** 当前正在播放的条目（用于状态快照） */
    private var currentItem: PlayableItem? = null

    /** 当前播放模式 */
    private var playbackMode: PlaybackMode = PlaybackMode.SEQUENTIAL

    /** 当前播放器音量（0f – 1f） */
    private var volume: Float = 1f

    /** 按节目记忆的音量（collectionId → 0f–1f） */
    private var volumeMap: Map<String, Float> = emptyMap()

    /** 播放偏好（快进快退步长）；由 DataStore 流持续更新 */
    private var preferences: PlaybackPreferences = PlaybackPreferences()

    /** 按书籍独立保存的跳过片头 / 片尾配置（collectionId → SkipPreference） */
    private var skipMap: Map<String, SkipPreference> = emptyMap()

    /** 自动跳过片头 / 片尾的「已处理」标记（按条目重置） */
    private var autoSkipItemId: String? = null
    private var introSkippedForItem: Boolean = false
    private var outroSkippedForItem: Boolean = false

    private val queue = mutableListOf<QueueEntry>()

    private var tickerJob: Job? = null
    private var sleepJob: Job? = null
    private var retryJob: Job? = null

    /** 用户/定时器主动暂停的意图：此时断网恢复不得自动续播 */
    @Volatile
    private var pausedByUser: Boolean = false

    /** 网络类错误等待恢复：保持进度并自动重试，不弹“播放失败” */
    @Volatile
    private var waitingForNetwork: Boolean = false
    private var retryAttempt: Int = 0

    /** 最近一次有效播放位置：出错后 ExoPlayer 可能把位置归零，重试时用它恢复断点 */
    @Volatile
    private var lastKnownPositionMs: Long = 0L

    private val connectivityManager: ConnectivityManager? by lazy {
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    }
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        attachListener()
        startTicker()
        registerNetworkCallback()
        scope.launch {
            appSettingsRepository.playbackPreferences.collect { prefs ->
                preferences = prefs
            }
        }
        scope.launch {
            appSettingsRepository.skipByCollection.collect { map ->
                skipMap = map
            }
        }
        scope.launch {
            appSettingsRepository.volumeByCollection.collect { map ->
                volumeMap = map
            }
        }
    }

    // ---------------------------------------------------------------------
    // 播放器构建与监听（对照官方 demos/main、demos/session_service）
    // ---------------------------------------------------------------------

    private fun buildPlayer(): ExoPlayer {
        // 喜马拉雅 CDN 对浏览器 UA 返回 403，对 ExoPlayer 默认 UA 返回 206；
        // 显式指定 UA 并允许跨协议重定向，避免 http -> https 等跳转失败。
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(HTTP_USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
            .setReadTimeoutMs(READ_TIMEOUT_MS)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        // 缺直链的条目（B 站分 P、喜马拉雅会员 / 付费声音等）在真正开播时才解析真实地址
        val resolvingFactory = ResolvingDataSource.Factory(
            dataSourceFactory,
            LazyUrlResolver()
        )
        // 弱网 / 断网时先由 ExoPlayer 自行重试若干次，避免短暂抖动直接变成播放失败
        val mediaSourceFactory = DefaultMediaSourceFactory(resolvingFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(LOAD_ERROR_RETRY_COUNT))
        // 音频场景：降低起播门槛让切集更快出声，同时限制最大缓冲，兼顾弱网稳定性与内存占用
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
            )
            .build()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            // 后台息屏播放时持有局部唤醒锁，避免部分 ROM 休眠后进度卡顿；暂停/释放时由 ExoPlayer 自动归还
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    private fun attachListener() {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val error = player.playerError
                if (error != null) {
                    if (shouldWaitForNetwork(error)) {
                        beginWaitingForNetwork()
                    } else if (!waitingForNetwork) {
                        snapshot(state = PlayerState.ERROR)
                    }
                    return
                }
                if (waitingForNetwork && playbackState != Player.STATE_READY) {
                    snapshot(state = PlayerState.BUFFERING, clearError = true)
                    return
                }
                when (playbackState) {
                    Player.STATE_ENDED -> {
                        if (_state.value.sleepTimer is SleepTimer.UntilEnd ||
                            _state.value.sleepTimer is SleepTimer.EpisodeCountdown
                        ) clearSleepTimer()
                        snapshot(state = PlayerState.COMPLETED)
                    }
                    else -> {
                        if (playbackState == Player.STATE_READY) finishNetworkWaiting()
                        snapshot(
                            state = mapPlayerState(playbackState, player.isPlaying),
                            clearError = playbackState == Player.STATE_READY
                        )
                    }
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                val error = player.playerError
                if (isPlaying) {
                    lastKnownPositionMs = runCatching { player.currentPosition }.getOrDefault(lastKnownPositionMs)
                        .coerceAtLeast(0L)
                    finishNetworkWaiting()
                    snapshot(state = PlayerState.PLAYING, clearError = true)
                    return
                }
                if (waitingForNetwork) {
                    snapshot(state = PlayerState.BUFFERING, clearError = true)
                    return
                }
                if (error != null) {
                    if (shouldWaitForNetwork(error)) beginWaitingForNetwork()
                    return
                }
                snapshot(
                    state = mapPlayerState(player.playbackState, false),
                    clearError = false
                )
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val index = player.currentMediaItemIndex
                val previousId = currentItem?.id
                if (index in playlist.indices) {
                    currentIndex = index
                    currentItem = playlist[index]
                }
                if (currentItem?.id != previousId) {
                    resetAutoSkip()
                    lastKnownPositionMs = 0L
                }
                // 只有自然播完切集才消耗“按集定时”，切集 / 恢复播放列表 / 拖动定位都不应误暂停
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    handleEpisodeCountdownTimer()
                }
                snapshot()
            }

            override fun onPlayerError(error: PlaybackException) {
                Timber.e(error, "ExoPlayer playback error: %s", error.errorCodeName)
                val errorPosition = runCatching { player.currentPosition }.getOrDefault(0L)
                if (errorPosition > 0L) lastKnownPositionMs = errorPosition
                if (shouldWaitForNetwork(error)) {
                    beginWaitingForNetwork()
                } else {
                    waitingForNetwork = false
                    retryJob?.cancel()
                    snapshot(state = PlayerState.ERROR, error = friendlyError(error))
                }
            }
        })
    }

    /**
     * 仅在实际播放 / 缓冲时每 500ms 同步一次位置并驱动定时、跳过片头片尾；
     * 暂停、播完或空闲时停止无效轮询，避免常驻唤醒与重复状态计算。
     */
    private fun startTicker() {
        tickerJob = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (playlist.isEmpty()) continue
                val playbackState = player.playbackState
                val active = (playbackState == Player.STATE_READY && player.isPlaying) ||
                    playbackState == Player.STATE_BUFFERING
                if (!active) continue
                lastKnownPositionMs = runCatching { player.currentPosition }
                    .getOrDefault(lastKnownPositionMs)
                    .coerceAtLeast(0L)
                handleAutoSkip()
                handleUntilEndTimer()
                snapshot()
            }
        }
    }

    private fun mapPlayerState(playbackState: Int, isPlaying: Boolean): PlayerState = when (playbackState) {
        Player.STATE_IDLE -> PlayerState.IDLE
        Player.STATE_BUFFERING -> PlayerState.BUFFERING
        Player.STATE_READY -> if (isPlaying) PlayerState.PLAYING else PlayerState.PAUSED
        Player.STATE_ENDED -> PlayerState.COMPLETED
        else -> PlayerState.IDLE
    }

    private fun friendlyError(error: PlaybackException): String {
        val failedId = lastResolveFailedId
        if (failedId != null && currentItem?.id == failedId) {
            return "播放失败：该集暂无公开播放地址（可能为付费 / 会员内容或已下架）"
        }
        val reason = when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "网络不可用或连接超时，请检查网络后重试"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "音频地址无法访问（服务器返回错误），内容可能需要登录授权或已失效"
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                "音频文件不存在或已失效"
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED ->
                "音频格式不受支持或文件已损坏"
            else -> "播放器内部错误（${error.errorCodeName}）"
        }
        return "播放失败：$reason"
    }

    // ---------------------------------------------------------------------
    // 自动跳过片头 / 片尾与「播完本集」定时
    // ---------------------------------------------------------------------

    private fun currentSkipPreference(): SkipPreference {
        val collectionId = currentItem?.collectionId ?: return SkipPreference()
        return skipMap[collectionId] ?: SkipPreference()
    }

    private fun resetAutoSkip() {
        autoSkipItemId = null
        introSkippedForItem = false
        outroSkippedForItem = false
    }

    /**
     * 自动跳过片头 / 片尾：
     * - 片头：播放位置仍处于片头时长内且剩余时长充足时，跳到片头结束处（每集只跳一次）
     * - 片尾：播放位置进入片尾时长后切换到下一集（按当前播放模式）
     */
    private fun handleAutoSkip() {
        val item = currentItem ?: return
        if (item.id != autoSkipItemId) {
            autoSkipItemId = item.id
            introSkippedForItem = false
            outroSkippedForItem = false
        }
        val currentState = _state.value.state
        if (currentState == PlayerState.ERROR ||
            currentState == PlayerState.IDLE ||
            currentState == PlayerState.LOADING
        ) {
            return
        }
        if (!player.isPlaying) return
        val duration = currentDuration()
        if (duration <= 0L) return
        val position = runCatching { player.currentPosition }.getOrDefault(0L)
        val skip = currentSkipPreference()

        if (skip.introEnabled && !introSkippedForItem) {
            val introMs = skip.introSeconds * 1000L
            if (introMs > 0L && position < introMs) {
                if (duration > introMs + MIN_SKIP_REMAIN_MS) {
                    introSkippedForItem = true
                    runCatching { player.seekTo(introMs) }
                    return
                }
            } else if (position >= introMs) {
                introSkippedForItem = true
            }
        }

        if (skip.outroEnabled && !outroSkippedForItem) {
            val outroMs = skip.outroSeconds * 1000L
            val outroStart = duration - outroMs
            if (outroMs > 0L && outroStart > MIN_SKIP_REMAIN_MS && position >= outroStart) {
                outroSkippedForItem = true
                skipToNextForOutro()
            }
        }
    }

    /** 跳过片尾：按当前播放模式切换到下一集；顺序播放的最后一集直接结束 */
    private fun skipToNextForOutro() {
        if (playlist.isEmpty() || currentIndex !in playlist.indices) return
        val timer = _state.value.sleepTimer
        val stopAtEnd = timer is SleepTimer.UntilEnd ||
            (timer is SleepTimer.EpisodeCountdown && timer.episodesLeft <= 1)
        if (stopAtEnd) {
            pauseForStop()
            clearSleepTimer()
            snapshot(state = PlayerState.PAUSED)
            return
        }
        when (playbackMode) {
            PlaybackMode.LIST_LOOP, PlaybackMode.SHUFFLE -> {
                val moved = runCatching {
                    if (player.hasNextMediaItem()) {
                        player.seekToNextMediaItem()
                        true
                    } else false
                }.getOrDefault(false)
                if (moved) {
                    syncCurrentIndexFromPlayer()
                } else {
                    playAt(0)
                }
            }
            PlaybackMode.SINGLE_LOOP -> {
                if (currentIndex < playlist.lastIndex) playAt(currentIndex + 1) else playAt(currentIndex)
            }
            PlaybackMode.SEQUENTIAL -> {
                if (currentIndex < playlist.lastIndex) {
                    playAt(currentIndex + 1)
                } else {
                    runCatching { player.seekTo(currentDuration()) }
                }
            }
        }
        snapshot()
    }

    /** 「按集数定时」：每播完一集进入下一集前倒计时，播完指定集数后暂停 */
    private fun handleEpisodeCountdownTimer() {
        val timer = _state.value.sleepTimer as? SleepTimer.EpisodeCountdown ?: return
        val left = timer.episodesLeft - 1
        if (left <= 0) {
            pauseForStop()
            clearSleepTimer()
            snapshot(state = PlayerState.PAUSED)
        } else {
            snapshot(sleepTimer = SleepTimer.EpisodeCountdown(left))
        }
    }

    /** 「播完本集后停止」：临近结尾时直接暂停并清除定时（兼容列表循环 / 单曲循环 / 随机模式） */
    private fun handleUntilEndTimer() {
        val timer = _state.value.sleepTimer
        val stopAtEnd = timer is SleepTimer.UntilEnd ||
            (timer is SleepTimer.EpisodeCountdown && timer.episodesLeft <= 1)
        if (!stopAtEnd) return
        if (!player.isPlaying) return
        val duration = currentDuration()
        if (duration <= 0L) return
        val position = runCatching { player.currentPosition }.getOrDefault(0L)
        val speed = runCatching { player.playbackParameters.speed }.getOrDefault(1f).coerceAtLeast(0.5f)
        // 高倍速时两次 tick 之间内容位置前进更多，窗口随之放大
        val window = (speed * TICK_MS * 1.6f).toLong().coerceAtLeast(500L)
        if (duration - position <= window) {
            pauseForStop()
            clearSleepTimer()
            snapshot(state = PlayerState.PAUSED)
        }
    }

    // ---------------------------------------------------------------------
    // 播放控制
    // ---------------------------------------------------------------------

    override fun playItem(item: PlayableItem, resumePositionMs: Long) {
        playPlaylist(listOf(item), 0, resumePositionMs)
    }

    override fun playPlaylist(items: List<PlayableItem>, startIndex: Int, resumePositionMs: Long) {
        val startItem = items.getOrNull(startIndex)
        if (items.isEmpty() || startItem == null) {
            _state.value = _state.value.copy(
                state = PlayerState.ERROR,
                error = "播放失败：没有可播放的条目"
            )
            return
        }
        // 保留全部条目：缺直链的条目由 LazyUrlResolver 在真正开播时按内容源惰性解析，
        // 不再按 audioUrl 是否为空过滤播放列表（否则 B 站分 P / 喜马拉雅付费声音只会剩 1 集）。
        cancelNetworkWaiting()
        pausedByUser = false
        playlist = items
        currentIndex = startIndex.coerceIn(0, items.lastIndex)
        currentItem = playlist[currentIndex]
        lastKnownPositionMs = resumePositionMs.coerceAtLeast(0L)
        resetAutoSkip()
        lastResolveFailedId = null
        pendingItems.clear()
        resolvedUrls.clear()
        applySavedVolume(currentItem?.collectionId.orEmpty())
        items.forEach { item ->
            if (item.requiresLazyResolution()) pendingItems[item.id] = item
        }

        player.setMediaItems(items.map { it.toMediaItem() }, currentIndex, resumePositionMs.coerceAtLeast(0L))
        applyPlaybackModeToPlayer()
        player.prepare()
        player.play()
        ensureServiceStarted()
        snapshot(state = PlayerState.LOADING, clearError = true)
    }

    override fun playAt(index: Int, resumePositionMs: Long) {
        if (index !in playlist.indices) return
        cancelNetworkWaiting()
        pausedByUser = false
        currentIndex = index
        currentItem = playlist[index]
        lastKnownPositionMs = resumePositionMs.coerceAtLeast(0L)
        resetAutoSkip()
        val startPositionMs = resumePositionMs.coerceAtLeast(0L)
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            player.seekTo(index, startPositionMs)
            player.prepare()
        } else {
            player.seekTo(index, startPositionMs)
        }
        player.play()
        ensureServiceStarted()
        snapshot(clearError = true)
    }

    override fun play() {
        if (playlist.isEmpty() || currentIndex !in playlist.indices) return
        val st = _state.value.state
        if (st == PlayerState.ERROR) {
            retry()
            return
        }
        if (waitingForNetwork) {
            // 用户主动点播放：立即尝试恢复，不再等退避计时
            pausedByUser = false
            retryFromNetworkWaiting(force = true)
            return
        }
        pausedByUser = false
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
            val resumeAt = if (player.playbackState == Player.STATE_ENDED) 0L else lastKnownPositionMs.coerceAtLeast(0L)
            player.seekTo(currentIndex, resumeAt)
            resetAutoSkip()
            player.prepare()
            ensureServiceStarted()
        }
        player.play()
    }

    override fun pause() {
        pausedByUser = true
        cancelNetworkWaiting()
        player.pause()
        if (_state.value.state == PlayerState.BUFFERING) {
            snapshot(state = PlayerState.PAUSED, clearError = true)
        }
    }

    override fun togglePlayPause() {
        val playback = player
        if (playback.isPlaying || (waitingForNetwork && !pausedByUser)) {
            pause()
        } else {
            val st = _state.value.state
            if (st == PlayerState.ERROR) {
                retry()
            } else {
                play()
            }
        }
    }

    override fun seekTo(positionMs: Long) {
        val duration = _state.value.durationMs
        val target = positionMs.coerceAtLeast(0L).let { if (duration > 0L) it.coerceAtMost(duration) else it }
        // 用户手动定位后不再对当前条目自动跳片头 / 片尾
        introSkippedForItem = true
        outroSkippedForItem = false
        lastKnownPositionMs = target
        player.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
    }

    override fun skipForward(seconds: Int) {
        val step = seconds.coerceAtLeast(1).coerceAtMost(MAX_SKIP_SECONDS) * 1000L
        val duration = currentDuration()
        val target = (player.currentPosition + step).let {
            if (duration > 0L) it.coerceAtMost(duration) else it
        }
        introSkippedForItem = true
        lastKnownPositionMs = target
        player.seekTo(target)
        snapshot()
    }

    override fun skipBack(seconds: Int) {
        val step = seconds.coerceAtLeast(1).coerceAtMost(MAX_SKIP_SECONDS) * 1000L
        val target = (player.currentPosition - step).coerceAtLeast(0L)
        // 用户主动快退到片头内时尊重用户意图，不再自动跳片头
        introSkippedForItem = true
        lastKnownPositionMs = target
        player.seekTo(target)
        snapshot()
    }

    override fun next() {
        if (currentIndex !in playlist.indices || playlist.size <= 1) return
        val moved = runCatching {
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                true
            } else false
        }.getOrDefault(false)
        if (moved) {
            syncCurrentIndexFromPlayer()
        } else if (playbackMode != PlaybackMode.SEQUENTIAL) {
            // 单曲循环在最后一集按「下一集」/ 循环与随机模式兜底：回到第一集
            playAt(0)
        }
        snapshot()
    }

    override fun previous() {
        if (currentIndex !in playlist.indices) return
        if (playlist.size <= 1) {
            runCatching { player.seekTo(0L) }
            resetAutoSkip()
            snapshot()
            return
        }
        // 上一集按钮 / 右滑封面：始终切到上一集，不再按播放进度阈值先重播本集
        val moved = runCatching {
            if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
                true
            } else false
        }.getOrDefault(false)
        if (moved) {
            syncCurrentIndexFromPlayer()
        } else if (playbackMode != PlaybackMode.SEQUENTIAL) {
            // 循环 / 随机模式下在第一集按「上一集」：回到最后一集
            playAt(playlist.lastIndex)
        } else {
            runCatching { player.seekTo(0L) }
            resetAutoSkip()
        }
        snapshot()
    }

    override fun setPlaybackMode(mode: PlaybackMode) {
        if (playbackMode == mode) return
        playbackMode = mode
        runCatching { applyPlaybackModeToPlayer() }
        snapshot()
    }

    private fun applyPlaybackModeToPlayer() {
        player.repeatMode = when (playbackMode) {
            PlaybackMode.SEQUENTIAL -> Player.REPEAT_MODE_OFF
            PlaybackMode.LIST_LOOP -> Player.REPEAT_MODE_ALL
            PlaybackMode.SINGLE_LOOP -> Player.REPEAT_MODE_ONE
            PlaybackMode.SHUFFLE -> Player.REPEAT_MODE_ALL
        }
        player.shuffleModeEnabled = playbackMode == PlaybackMode.SHUFFLE
    }

    private fun syncCurrentIndexFromPlayer() {
        val index = runCatching { player.currentMediaItemIndex }.getOrDefault(-1)
        if (index in playlist.indices) {
            currentIndex = index
            currentItem = playlist[index]
            resetAutoSkip()
        }
    }

    override fun addToQueue(entry: QueueEntry, playNext: Boolean) {
        queue.removeAll { it.itemId == entry.itemId }
        if (playNext) {
            val index = (currentIndex + 1).coerceIn(0, queue.size)
            queue.add(index, entry)
        } else {
            queue.add(entry)
        }
        snapshot()
    }

    override fun removeFromQueue(entry: QueueEntry) {
        queue.removeAll { it.itemId == entry.itemId }
        snapshot()
    }

    override fun setSpeed(rate: Float) {
        val clamped = rate.coerceIn(MIN_SPEED, MAX_SPEED)
        player.setPlaybackSpeed(clamped)
        snapshot()
    }

    override fun setVolume(volume: Float) {
        this.volume = volume.coerceIn(0f, 1f)
        runCatching { player.volume = this.volume }
        val collectionId = currentItem?.collectionId.orEmpty()
        if (collectionId.isNotBlank()) {
            scope.launch {
                runCatching { appSettingsRepository.setCollectionVolume(collectionId, this@ExoPlayerController.volume) }
            }
        }
        snapshot()
    }

    /** 恢复该节目上次记忆的音量；无记录时回到默认 1f */
    private fun applySavedVolume(collectionId: String) {
        val saved = volumeMap[collectionId] ?: 1f
        volume = saved
        runCatching { player.volume = saved }
    }

    override fun setSleepTimer(timer: SleepTimer?) {
        sleepJob?.cancel()
        sleepJob = null
        when (timer) {
            null -> snapshot(sleepTimer = null, sleepRemainingMs = null)
            is SleepTimer.UntilEnd -> snapshot(sleepTimer = timer, sleepRemainingMs = null)
            is SleepTimer.EpisodeCountdown -> snapshot(sleepTimer = timer, sleepRemainingMs = null)
            is SleepTimer.Countdown -> {
                val deadline = System.currentTimeMillis() + timer.durationMs
                snapshot(sleepTimer = timer, sleepRemainingMs = timer.durationMs)
                sleepJob = scope.launch {
                    while (isActive) {
                        val remaining = deadline - System.currentTimeMillis()
                        if (remaining <= 0L) {
                            pauseForStop()
                            snapshot(
                                state = PlayerState.PAUSED,
                                sleepTimer = null,
                                sleepRemainingMs = null
                            )
                            break
                        }
                        snapshot(sleepTimer = timer, sleepRemainingMs = remaining)
                        delay(500L)
                    }
                }
            }
        }
    }

    override fun retry() {
        if (playlist.isEmpty() || currentIndex !in playlist.indices) return
        val wasError = _state.value.state == PlayerState.ERROR
        pausedByUser = false
        cancelNetworkWaiting()
        resetAutoSkip()
        snapshot(state = PlayerState.LOADING, clearError = true)
        val failedAt = lastKnownPositionMs.coerceAtLeast(0L)
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED || wasError) {
            runCatching { player.seekTo(currentIndex, failedAt) }
        }
        player.prepare()
        player.play()
        ensureServiceStarted()
    }

    override fun release() {
        tickerJob?.cancel()
        sleepJob?.cancel()
        retryJob?.cancel()
        unregisterNetworkCallback()
        scope.cancel()
        runCatching { player.release() }
        queue.clear()
        pendingItems.clear()
        resolvedUrls.clear()
        playlist = emptyList()
        currentIndex = -1
        currentItem = null
        _state.value = PlayerUiState()
    }

    // ---------------------------------------------------------------------
    // 辅助
    // ---------------------------------------------------------------------

    private fun clearSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
    }

    /** 定时到点 / 片尾停止等由播放器自身发起的暂停：不触发断网自动续播 */
    private fun pauseForStop() {
        pausedByUser = true
        cancelNetworkWaiting()
        runCatching { player.pause() }
    }

    private fun shouldWaitForNetwork(error: PlaybackException): Boolean {
        if (pausedByUser) return false
        if (lastResolveFailedId != null && lastResolveFailedId == currentItem?.id) return false
        return isTransientNetworkError(error)
    }

    private fun isTransientNetworkError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> true
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> {
                val cause = error.cause
                val code = (cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                code == null || code == 408 || code == 429 || code >= 500
            }
            else -> false
        }
    }

    private fun beginWaitingForNetwork() {
        if (waitingForNetwork) return
        waitingForNetwork = true
        retryAttempt = 0
        retryJob?.cancel()
        snapshot(state = PlayerState.BUFFERING, clearError = true)
        scheduleNetworkRetry()
    }

    private fun scheduleNetworkRetry() {
        retryJob?.cancel()
        retryJob = scope.launch {
            while (isActive && waitingForNetwork) {
                val delayMs = minOf(NETWORK_RETRY_MAX_DELAY_MS, NETWORK_RETRY_BASE_DELAY_MS shl retryAttempt.coerceAtMost(4))
                delay(delayMs)
                if (!waitingForNetwork) break
                retryAttempt++
                if (!isNetworkAvailable()) continue
                retryFromNetworkWaiting(force = false)
                if (!waitingForNetwork) break
            }
        }
    }

    private fun retryFromNetworkWaiting(force: Boolean) {
        if (!waitingForNetwork) return
        if (!force && !isNetworkAvailable()) return
        if (playlist.isEmpty() || currentIndex !in playlist.indices) {
            cancelNetworkWaiting()
            return
        }
        waitingForNetwork = false
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
        val resumeAt = lastKnownPositionMs.coerceAtLeast(0L)
        runCatching {
            player.seekTo(currentIndex, resumeAt)
            player.prepare()
            player.play()
        }.onFailure {
            waitingForNetwork = true
            scheduleNetworkRetry()
            return
        }
        snapshot(state = PlayerState.LOADING, clearError = true)
        ensureServiceStarted()
    }

    private fun finishNetworkWaiting() {
        if (waitingForNetwork) {
            waitingForNetwork = false
            retryJob?.cancel()
            retryJob = null
            retryAttempt = 0
        }
    }

    private fun cancelNetworkWaiting() {
        waitingForNetwork = false
        retryJob?.cancel()
        retryJob = null
        retryAttempt = 0
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = connectivityManager ?: return true
        return runCatching {
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun registerNetworkCallback() {
        val cm = connectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (!waitingForNetwork) return
                scope.launch {
                    if (waitingForNetwork && !pausedByUser && isNetworkAvailable()) {
                        retryFromNetworkWaiting(force = true)
                    }
                }
            }
        }
        networkCallback = callback
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        }.onFailure {
            Timber.w(it, "网络状态监听注册失败，改用退避重试")
        }
    }

    private fun unregisterNetworkCallback() {
        val cm = connectivityManager ?: return
        val callback = networkCallback ?: return
        networkCallback = null
        runCatching { cm.unregisterNetworkCallback(callback) }
    }

    private fun currentDuration(): Long {
        val duration = runCatching { player.duration }.getOrDefault(C.TIME_UNSET)
        return if (duration != C.TIME_UNSET && duration > 0L) duration else (currentItem?.durationMs ?: 0L)
    }

    private fun ensureServiceStarted() {
        val intent = Intent(context, PlayerService::class.java)
        // 优先以前台服务方式启动，让 MediaSessionService 尽快进入前台并发布媒体通知；
        // 后台受限（如 Android 12+ 后台启动限制）时回退普通 startService。
        runCatching { ContextCompat.startForegroundService(context, intent) }
            .recoverCatching { context.startService(intent) }
            .onFailure { Timber.w(it, "PlayerService 启动失败") }
    }

    private fun snapshot(
        state: PlayerState = _state.value.state,
        error: String? = _state.value.error,
        clearError: Boolean = false,
        sleepTimer: SleepTimer? = _state.value.sleepTimer,
        sleepRemainingMs: Long? = _state.value.sleepTimerRemainingMs
    ) {
        val rawDuration = runCatching { player.duration }.getOrDefault(C.TIME_UNSET)
        val duration = if (rawDuration != C.TIME_UNSET && rawDuration > 0L) {
            rawDuration
        } else {
            currentItem?.durationMs ?: 0L
        }
        val position = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
        val buffered = runCatching { player.bufferedPosition }.getOrDefault(0L).coerceAtLeast(0L)
        _state.value = _state.value.copy(
            state = state,
            currentItem = currentItem,
            playlist = playlist,
            currentIndex = currentIndex,
            queue = if (queue.isEmpty()) emptyList() else queue.toList(),
            positionMs = if (duration > 0L) position.coerceAtMost(duration) else position,
            durationMs = duration,
            bufferedPositionMs = if (duration > 0L) buffered.coerceAtMost(duration) else buffered,
            playbackSpeed = runCatching { player.playbackParameters.speed }.getOrDefault(1f),
            volume = volume,
            playbackMode = playbackMode,
            sleepTimer = sleepTimer,
            sleepTimerRemainingMs = sleepRemainingMs,
            error = if (clearError) null else error
        )
    }

    private fun PlayableItem.toMediaItem(): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(author ?: collectionTitle ?: "随心听书")
            .setAlbumTitle(collectionTitle)
            .apply { coverUrl?.takeIf { it.isNotBlank() }?.let { setArtworkUri(Uri.parse(it)) } }
            .build()
        // B 站需要惰性解析以附加 CDN 请求头；喜马拉雅需要每次开播现取带时效签名的地址
        // （会员/听时取流也在这里统一处理），已下载到本地的 file:// 条目则直接播放
        val localFile = audioUrl?.takeIf { it.isNotBlank() && it.isLocalMediaUri() }?.let { Uri.parse(it) }
        val uri = when {
            localFile != null -> localFile
            isBilibili() || isXimalaya() || isPlugin() -> lazyUri(id)
            else -> audioUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) } ?: lazyUri(id)
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()
    }

    /** 本地文件与非平台直链无需登记到惰性解析表 */
    private fun PlayableItem.requiresLazyResolution(): Boolean {
        val url = audioUrl
        if (!url.isNullOrBlank() && url.isLocalMediaUri()) return false
        return isBilibili() || isXimalaya() || isPlugin() || url.isNullOrBlank()
    }

    /** 惰性解析占位 URI：真正的播放地址在 DataSource 打开时由 [LazyUrlResolver] 解析 */
    private fun PlayableItem.isBilibili(): Boolean =
        collectionId.startsWith(BILI_PREFIX) || id.startsWith(BILI_PREFIX)

    private fun PlayableItem.isXimalaya(): Boolean =
        collectionId.startsWith(XIMALAYA_PREFIX) || id.startsWith(XIMALAYA_PREFIX)

    /** 插件源条目：每次开播按章节地址现取音频与请求头（JS 插件 audio()） */
    private fun PlayableItem.isPlugin(): Boolean = id.startsWith(PLUGIN_PREFIX)

    private fun String.isLocalMediaUri(): Boolean =
        startsWith("file://") || startsWith("content://")

    private fun lazyUri(itemId: String): Uri = Uri.Builder()
        .scheme(LAZY_SCHEME)
        .authority("item")
        .appendQueryParameter(LAZY_PARAM_ID, itemId)
        .build()

    companion object {
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 3.0f
        const val MAX_SKIP_SECONDS = 600

        private const val LAZY_SCHEME = "freelist-lazy"
        private const val LAZY_PARAM_ID = "id"
        private const val URL_CACHE_TTL_MS = 5 * 60_000L
        private const val TICK_MS = 500L
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 20_000
        private const val MIN_SKIP_REMAIN_MS = 10_000L
        private const val MIN_BUFFER_MS = 15_000
        private const val MAX_BUFFER_MS = 60_000
        private const val BUFFER_FOR_PLAYBACK_MS = 1_500
        private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 4_000
        private const val LOAD_ERROR_RETRY_COUNT = 8
        private const val NETWORK_RETRY_BASE_DELAY_MS = 1_000L
        private const val NETWORK_RETRY_MAX_DELAY_MS = 15_000L

        /** 喜马拉雅 CDN 对浏览器 UA 返回 403，ExoPlayer 风格 UA 可正常返回音频流 */
        private const val HTTP_USER_AGENT = "ExoPlayerLib/1.4.1 (Linux; Android 13) ExoPlayerLib/1.4.1"

        /** B 站 CDN 需要网页 UA + 主站 Referer 才允许匿名访问音频流 */
        private const val BILI_WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        private const val BILI_REFERER = "https://www.bilibili.com/"
        private const val BILI_PREFIX = "bili:"
        private const val XIMALAYA_PREFIX = "ximalaya:"
        private const val PLUGIN_PREFIX = "plugin:"
    }
}
