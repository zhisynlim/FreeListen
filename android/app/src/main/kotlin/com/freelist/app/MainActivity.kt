package com.freelist.app

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.freelist.app.ui.FreeListenNavHost
import com.freelist.app.ui.FreeListenTheme
import com.freelist.app.ui.SplashOverlay
import com.freelist.domain.model.AppIconBackground
import com.freelist.domain.model.ItemType
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.player.controller.PlayerController
import com.freelist.player.model.PlayerState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appSettingsRepository: AppSettingsRepository

    @Inject
    lateinit var libraryRepository: LibraryRepository

    @Inject
    lateinit var playerController: PlayerController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()
        enableEdgeToEdge()
        setContent {
            // 外观设置（动态取色 / 主题色 / 字体大小 / 界面缩放 / 启动页 …）实时驱动主题
            val appearance by appSettingsRepository.appearance.collectAsState(initial = null)
            val settings = appearance
            if (settings == null) {
                // DataStore 首次读取前仅绘制一层底色，避免闪烁
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.fillMaxSize()) {}
                }
            } else {
                // 图标背景色选择后立即切换桌面 alias（DONT_KILL_APP 不重建进程）
                LaunchedEffect(settings.iconBackground) {
                    syncAppIconAlias(settings.iconBackground)
                }
                FreeListenTheme(
                    dynamicColor = settings.dynamicColor,
                    themeColor = settings.themeColor,
                    fontSizeScale = settings.fontSizeScale,
                    // 已取消界面缩放功能，始终按系统标准密度渲染，避免页面比例失调
                    uiScale = 1.0f
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        FreeListenNavHost(appearance = settings)
                        if (settings.splashEnabled) {
                            SplashOverlay(
                                durationMs = settings.splashDurationMs,
                                iconBackgroundArgb = settings.iconBackground.argb,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // 退到后台 / 切走应用时立即落盘当前播放进度与位置，重新打开后可继续播放。
        // 播完的条目按 0 保存，避免下次进入从结尾开始；NonCancellable 保证 Activity 销毁时写库仍能完成。
        val playback = playerController.state.value
        val item = playback.currentItem ?: return
        val completed = playback.state == PlayerState.COMPLETED
        val position = if (completed) 0L else playback.positionMs
        if (playback.positionMs <= 0L && !completed) return
        lifecycleScope.launch(Dispatchers.IO + NonCancellable) {
            runCatching {
                libraryRepository.saveProgress(
                    PlaybackProgress(
                        itemType = ItemType.EPISODE,
                        itemId = item.id,
                        positionMs = position,
                        durationMs = playback.durationMs,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    /** 切换桌面图标 alias：只启用当前选中的背景色，白色前景图案保持不变 */
    private fun syncAppIconAlias(option: AppIconBackground) {
        val pm = packageManager
        AppIconBackground.entries.forEach { bg ->
            val name = ComponentName(this, bg.aliasName)
            val desired = if (bg == option) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            }
            val current = pm.getComponentEnabledSetting(name)
            if (current == desired) return@forEach
            // 已从默认配置显式禁用的项无需重复调用；仅处理需要切换的 alias
            if (current == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && desired == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                return@forEach
            }
            runCatching {
                pm.setComponentEnabledSetting(name, desired, PackageManager.DONT_KILL_APP)
            }
        }
    }

    /** Android 13+ 需要通知权限才能显示媒体播放通知（后台播放仍可用） */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATION)
        }
    }

    private companion object {
        const val REQUEST_NOTIFICATION = 1001
    }
}