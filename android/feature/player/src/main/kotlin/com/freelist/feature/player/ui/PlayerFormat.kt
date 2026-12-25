package com.freelist.feature.player.ui

import com.freelist.player.model.PlaybackMode
import com.freelist.player.model.PlayerUiState
import com.freelist.player.model.SleepTimer

/** 毫秒 → mm:ss / h:mm:ss */
internal fun formatPlaybackTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

/** 0.75f → "0.75x"，1.0f → "1.0x" */
internal fun formatSpeed(rate: Float): String = "${rate}x"

/** 定时关闭按钮文案：未开启显示「定时关闭」，开启后显示「本集结束」/ 剩余集数 / 倒计时 */
internal fun sleepTimerLabel(playback: PlayerUiState): String = when (val timer = playback.sleepTimer) {
    null -> "定时关闭"
    is SleepTimer.UntilEnd -> "本集结束"
    is SleepTimer.EpisodeCountdown -> "剩 ${timer.episodesLeft} 集"
    is SleepTimer.Countdown -> {
        val remaining = playback.sleepTimerRemainingMs ?: timer.durationMs
        formatPlaybackTime(remaining)
    }
}

/** 按集数定时：可选播完集数 */
internal val SLEEP_EPISODE_OPTIONS = listOf(1, 2, 3, 4, 5)

/** 按时间定时：可选分钟数 */
internal val SLEEP_MINUTE_OPTIONS = listOf(30, 60, 90, 120, 150)

/** 倍速可选项（两行四列） */
internal val SPEED_OPTIONS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 3.0f)

/** 播放模式中文名（完整，用于设置 / 无障碍说明） */
internal fun playbackModeLabel(mode: PlaybackMode): String = when (mode) {
    PlaybackMode.SEQUENTIAL -> "顺序播放"
    PlaybackMode.LIST_LOOP -> "列表循环"
    PlaybackMode.SINGLE_LOOP -> "单曲循环"
    PlaybackMode.SHUFFLE -> "随机播放"
}

/** 播放模式短文案（播放页信息行，图标旁的简练文字） */
internal fun playbackModeShortLabel(mode: PlaybackMode): String = when (mode) {
    PlaybackMode.SEQUENTIAL -> "顺序"
    PlaybackMode.LIST_LOOP -> "循环"
    PlaybackMode.SINGLE_LOOP -> "单曲"
    PlaybackMode.SHUFFLE -> "随机"
}

/** 节目列表分段范围 N 可选项 */
internal val RANGE_SIZE_OPTIONS = listOf(50, 100, 250, 500)
