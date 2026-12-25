package com.freelist.player.model

import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.QueueEntry

/** 播放状态机节点（见 TDD 7.2） */
enum class PlayerState {
    IDLE,
    LOADING,
    BUFFERING,
    PLAYING,
    PAUSED,
    COMPLETED,
    ERROR
}

/**
 * 播放列表的播放模式：
 * - SEQUENTIAL 顺序播放：按列表顺序播完即止
 * - LIST_LOOP 列表循环：播到最后一集自动回到第一集
 * - SINGLE_LOOP 单曲循环：当前集播完自动重播
 * - SHUFFLE 随机播放：按随机顺序循环播放
 */
enum class PlaybackMode {
    SEQUENTIAL,
    LIST_LOOP,
    SINGLE_LOOP,
    SHUFFLE;

    /** 点击按钮时的切换顺序：顺序 → 列表循环 → 单曲循环 → 随机 → 顺序 */
    fun next(): PlaybackMode = when (this) {
        SEQUENTIAL -> LIST_LOOP
        LIST_LOOP -> SINGLE_LOOP
        SINGLE_LOOP -> SHUFFLE
        SHUFFLE -> SEQUENTIAL
    }
}

/** 睡眠定时器模式 */
sealed interface SleepTimer {
    /** 倒计时毫秒后停止 */
    data class Countdown(val durationMs: Long) : SleepTimer
    /** 播完指定集数后停止（episodesLeft 为剩余待播完的集数） */
    data class EpisodeCountdown(val episodesLeft: Int) : SleepTimer
    /** 播完当前条目后停止 */
    data object UntilEnd : SleepTimer
}

/** 播放器对外暴露的 UI 状态 */
data class PlayerUiState(
    val state: PlayerState = PlayerState.IDLE,
    val currentItem: PlayableItem? = null,
    /** 当前播放列表（专辑声音 / 书籍章节），支持上一集 / 下一集 */
    val playlist: List<PlayableItem> = emptyList(),
    /** 当前条目在 [playlist] 中的下标，未知时为 -1 */
    val currentIndex: Int = -1,
    val queue: List<QueueEntry> = emptyList(),
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedPositionMs: Long = 0,
    val playbackSpeed: Float = 1f,
    /** 当前播放器音量（0f – 1f） */
    val volume: Float = 1f,
    /** 播放列表播放模式（顺序 / 列表循环 / 单曲循环 / 随机） */
    val playbackMode: PlaybackMode = PlaybackMode.SEQUENTIAL,
    val sleepTimer: SleepTimer? = null,
    /** 倒计时型定时器剩余毫秒 */
    val sleepTimerRemainingMs: Long? = null,
    val error: String? = null
) {
    val isPlaying: Boolean get() = state == PlayerState.PLAYING
    val hasNext: Boolean get() = currentIndex >= 0 && currentIndex < playlist.lastIndex
    val hasPrevious: Boolean get() = currentIndex > 0

    /** 「下一集」按钮是否可用：循环 / 随机模式下列表大于 1 集即可用 */
    val canSkipNext: Boolean
        get() = when (playbackMode) {
            PlaybackMode.SEQUENTIAL -> hasNext
            else -> playlist.size > 1
        }

    /** 「上一集」按钮是否可用 */
    val canSkipPrevious: Boolean
        get() = when (playbackMode) {
            PlaybackMode.SEQUENTIAL -> hasPrevious
            else -> playlist.size > 1
        }

    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val bufferedProgress: Float
        get() = if (durationMs > 0L) (bufferedPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}