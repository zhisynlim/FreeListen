package com.freelist.player.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.MediaSessionService.Listener
import com.freelist.player.R
import com.freelist.player.controller.ExoPlayerController
import com.freelist.player.controller.PlayerController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * 后台播放前台服务（MediaSessionService），对照官方 `androidx/media` demos/session_service 整理。
 *
 * 职责：
 * - 复用 [ExoPlayerController] 的 ExoPlayer 实例构建 [MediaSession]，承载通知栏 / 锁屏 / 耳机 / 蓝牙控制；
 * - 通过 [Listener] 处理 Android 12+ 后台启动前台服务受限的情况，降级发布一条播放通知；
 * - 服务类型为 mediaPlayback，已在 app 模块 Manifest 声明；
 * - 播放器生命周期由单例控制器持有，服务销毁时只释放 MediaSession，不释放播放器。
 */
@AndroidEntryPoint
class PlayerService : MediaSessionService() {

    @Inject
    lateinit var controller: PlayerController

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val exoPlayer = (controller as? ExoPlayerController)?.player ?: return

        // 自建播放通知通道：旧版本通道在部分 ROM 上被降级为低重要度，媒体卡片只出现在
        // 锁屏 / 控制中心而不进下拉通知列表；这里换用 v2 通道并以高重要度创建，保证媒体
        // 通知在通知中心常规列表中可见。
        ensureNotificationChannel(NotificationManagerCompat.from(this))
        val provider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.freelist_playback_channel_name)
            .build()
        setMediaNotificationProvider(provider)

        // 点击锁屏 / 通知栏的「正在播放」时打开应用主界面
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(packageName)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivity)
            .build()
        // 关键：应用内直接持有播放器、不通过 MediaController 绑定本服务，
        // 只有主动 addSession 才会把会话挂到服务的通知管理器上，
        // 否则不会产生媒体样式通知（锁屏 / 下拉通知栏 / 灵动岛媒体卡片都不显示）。
        mediaSession?.let { addSession(it) }
        setListener(MediaSessionServiceListener())
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player ?: run {
            stopSelf()
            return
        }
        if (!player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        clearListener()
        super.onDestroy()
    }

    /** Android 12+ 后台启动前台服务受限时的兜底通知（与官方 demo 一致） */
    @OptIn(UnstableApi::class)
    private inner class MediaSessionServiceListener : Listener {

        override fun onForegroundServiceStartNotAllowedException() {
            if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val notificationManager = NotificationManagerCompat.from(this@PlayerService)
            ensureNotificationChannel(notificationManager)
            val notification = NotificationCompat.Builder(this@PlayerService, CHANNEL_ID)
                .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
                .setContentTitle("随心听书")
                .setContentText("正在后台播放")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel(notificationManager: NotificationManagerCompat) {
        if (Build.VERSION.SDK_INT < 26) return
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.freelist_playback_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "后台播放时的节目信息与播放控制"
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_ID = 123
        private const val CHANNEL_ID = "freelist_player_channel_v2"
    }
}
