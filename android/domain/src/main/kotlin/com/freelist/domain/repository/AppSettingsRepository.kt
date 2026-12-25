package com.freelist.domain.repository

import com.freelist.domain.model.AppIconBackground
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.AppearanceSettings
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.SourcePlatform
import com.freelist.domain.model.SkipPreference
import com.freelist.domain.model.ThemeColorOption
import kotlinx.coroutines.flow.Flow

/** 应用级偏好设置（主题、外观、播放行为等） */
interface AppSettingsRepository {

    /** 是否启用 Material You 动态取色（Android 12+ 跟随系统壁纸取色，默认开启） */
    val dynamicColorEnabled: Flow<Boolean>

    suspend fun setDynamicColorEnabled(enabled: Boolean)

    // ---- 外观与主题 ----

    val appearance: Flow<AppearanceSettings>

    suspend fun setThemeColor(option: ThemeColorOption)

    /** 字体缩放倍数（0.85 – 1.30） */
    suspend fun setFontSizeScale(scale: Float)

    /** 界面缩放比例（0.85 – 1.15） */
    suspend fun setUiScale(scale: Float)

    suspend fun setNavOrder(order: List<BottomNavItem>)

    suspend fun setTabHidden(tab: BottomNavItem, hidden: Boolean)

    suspend fun setSplashEnabled(enabled: Boolean)

    suspend fun setSplashDurationMs(durationMs: Long)

    /** 设置启动后默认进入的底部 Tab */
    suspend fun setDefaultTab(tab: BottomNavItem)

    /** 设置书架默认打开的分组 id；null 表示「全部」 */
    suspend fun setDefaultGroupId(groupId: String?)

    /** 设置发现默认打开的内容源 */
    suspend fun setDefaultSourcePlatform(platform: SourcePlatform)

    /** 设置桌面应用图标背景色 */
    suspend fun setIconBackground(option: AppIconBackground)

    // ---- 播放设置（快退 / 快进秒数、跳过片头片尾、节目列表分段大小） ----

    val playbackPreferences: Flow<PlaybackPreferences>

    /** 快退秒数（1–600） */
    suspend fun setRewindSeconds(seconds: Int)

    /** 快进秒数（1–600） */
    suspend fun setForwardSeconds(seconds: Int)

    suspend fun setSkipIntroEnabled(enabled: Boolean)

    /** 跳过片头时长（秒，1–600） */
    suspend fun setSkipIntroSeconds(seconds: Int)

    suspend fun setSkipOutroEnabled(enabled: Boolean)

    /** 跳过片尾时长（秒，1–600） */
    suspend fun setSkipOutroSeconds(seconds: Int)

    /** 节目列表分段范围 N（5–500），用于快捷选择 1-N、N+1-2N… */
    suspend fun setPlaylistRangeSize(size: Int)

    // ---- 预缓存（播放设置内） ----

    /** 缓存后面几集：0 = 关闭，1 / 2 / 3 / 5 / 10 */
    suspend fun setPrecacheNextCount(count: Int)

    /** 首次预缓存延迟（分钟）：0 = 立即，1 / 2 / 3 / 5 */
    suspend fun setPrecacheDelayMinutes(minutes: Int)

    suspend fun setPrecacheWifiOnly(enabled: Boolean)

    suspend fun setPrecacheShelfOnly(enabled: Boolean)

    suspend fun setPrecacheKeep(enabled: Boolean)

    // ---- 按书籍独立保存的跳过片头 / 片尾（collectionId → SkipPreference） ----

    val skipByCollection: Flow<Map<String, SkipPreference>>

    suspend fun setCollectionSkip(collectionId: String, skip: SkipPreference)

    /** 播放时是否保持屏幕常亮 */
    suspend fun setKeepScreenOn(enabled: Boolean)

    // ---- 下载缓存大小上限（MB，0 表示不限制） ----

    val maxCacheSizeMb: Flow<Long>

    suspend fun setMaxCacheSizeMb(mb: Long)

    // ---- 按节目记忆音量（collectionId → 0f–1f） ----

    /** 各节目独立音量映射；未记录的节目回退默认 1f */
    val volumeByCollection: Flow<Map<String, Float>>

    /** 写入某节目的音量（0f–1f） */
    suspend fun setCollectionVolume(collectionId: String, volume: Float)
}