package com.freelist.player.controller

import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.QueueEntry
import com.freelist.player.model.PlaybackMode
import com.freelist.player.model.PlayerUiState
import com.freelist.player.model.SleepTimer
import kotlinx.coroutines.flow.StateFlow

/**
 * 播放控制器：业务模块只依赖该接口，不直接操作 ExoPlayer 实例。
 * 实现见 [ExoPlayerController]。
 */
interface PlayerController {

    /** 播放器 UI 状态流 */
    val state: StateFlow<PlayerUiState>

    /** 播放单个条目，可从断点位置续播 */
    fun playItem(item: PlayableItem, resumePositionMs: Long = 0)

    /**
     * 以 [items] 作为播放列表，从 [startIndex] 开始播放。
     * 播放列表中缺少播放地址的条目会被忽略；若起始条目本身没有地址则进入错误态。
     */
    fun playPlaylist(items: List<PlayableItem>, startIndex: Int = 0, resumePositionMs: Long = 0)

    /** 播放列表内切换到指定下标，可从 [resumePositionMs] 断点续播 */
    fun playAt(index: Int, resumePositionMs: Long = 0)

    fun play()

    fun pause()

    fun togglePlayPause()

    fun seekTo(positionMs: Long)

    /** 按比例定位（0f..1f），供波浪进度条拖动使用 */
    fun seekToFraction(fraction: Float) {
        val duration = state.value.durationMs
        if (duration > 0L) seekTo((duration * fraction.coerceIn(0f, 1f)).toLong())
    }

    /** 快进 [seconds] 秒（步长来自设置） */
    fun skipForward(seconds: Int)

    /** 快退 [seconds] 秒（步长来自设置） */
    fun skipBack(seconds: Int)

    /** 下一集（受播放模式影响：列表循环 / 随机会按对应顺序切换） */
    fun next()

    /** 上一集（没有上一集时回到本集开头） */
    fun previous()

    /** 设置播放列表播放模式（顺序 / 列表循环 / 单曲循环 / 随机） */
    fun setPlaybackMode(mode: PlaybackMode)

    /** 加入队列；playNext=true 时插入当前条目之后 */
    fun addToQueue(entry: QueueEntry, playNext: Boolean = false)

    fun removeFromQueue(entry: QueueEntry)

    /** 倍速 0.5x – 3.0x，保持音调 */
    fun setSpeed(rate: Float)

    /** 设置播放器音量（0f – 1f） */
    fun setVolume(volume: Float)

    fun setSleepTimer(timer: SleepTimer?)

    /** 出错后重试当前条目 */
    fun retry()

    /** 释放播放器资源 */
    fun release()
}