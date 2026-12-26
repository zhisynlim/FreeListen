package com.freelist.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.freelist.domain.model.AppIconBackground
import com.freelist.domain.model.AppearanceSettings
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.SkipPreference
import com.freelist.domain.model.SourcePlatform
import com.freelist.domain.model.ThemeColorOption
import com.freelist.domain.repository.AppSettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.appSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "app_settings")

/** 应用偏好设置实现（DataStore Preferences） */
@Singleton
class AppSettingsRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context
) : AppSettingsRepository {

    /** 播放时不息屏仅本次运行有效：每次冷启动都恢复默认关闭，不写入持久化偏好 */
    private val keepScreenOnSession = MutableStateFlow(false)

    private object Keys {
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color_enabled")

        // 外观与主题
        val THEME_COLOR = stringPreferencesKey("theme_color")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val UI_SCALE = floatPreferencesKey("ui_scale")
        val NAV_ORDER = stringPreferencesKey("nav_order")
        val NAV_HIDDEN = stringPreferencesKey("nav_hidden")
        val SPLASH_ENABLED = booleanPreferencesKey("splash_enabled")
        val SPLASH_DURATION = longPreferencesKey("splash_duration_ms")
        val DEFAULT_TAB = stringPreferencesKey("default_tab")
        val DEFAULT_GROUP_ID = stringPreferencesKey("default_group_id")
        val DEFAULT_SOURCE_PLATFORM = stringPreferencesKey("default_source_platform")
        val ICON_BACKGROUND = stringPreferencesKey("icon_background")

        // 播放设置
        val REWIND_SECONDS = intPreferencesKey("rewind_seconds")
        val FORWARD_SECONDS = intPreferencesKey("forward_seconds")
        val SKIP_INTRO_ENABLED = booleanPreferencesKey("skip_intro_enabled")
        val SKIP_INTRO_SECONDS = intPreferencesKey("skip_intro_seconds")
        val SKIP_OUTRO_ENABLED = booleanPreferencesKey("skip_outro_enabled")
        val SKIP_OUTRO_SECONDS = intPreferencesKey("skip_outro_seconds")
        val SKIP_MAP = stringPreferencesKey("skip_by_collection")
        val PLAYLIST_RANGE_SIZE = intPreferencesKey("playlist_range_size")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
        val VOLUME_MAP = stringPreferencesKey("volume_by_collection")
        val MAX_CACHE_MB = longPreferencesKey("max_cache_mb")
        val PRECACHE_NEXT_COUNT = intPreferencesKey("precache_next_count")
        val PRECACHE_DELAY_MINUTES = intPreferencesKey("precache_delay_minutes")
        val PRECACHE_WIFI_ONLY = booleanPreferencesKey("precache_wifi_only")
        val PRECACHE_SHELF_ONLY = booleanPreferencesKey("precache_shelf_only")
        val PRECACHE_KEEP = booleanPreferencesKey("precache_keep")
    }

    override val dynamicColorEnabled: Flow<Boolean> =
        context.appSettingsDataStore.data.map { prefs ->
            prefs[Keys.DYNAMIC_COLOR] ?: true
        }

    override suspend fun setDynamicColorEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[Keys.DYNAMIC_COLOR] = enabled
        }
    }

    // ---- 外观与主题 ----

    override val appearance: Flow<AppearanceSettings> =
        context.appSettingsDataStore.data.map { prefs ->
            AppearanceSettings(
                dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
                themeColor = ThemeColorOption.fromKey(prefs[Keys.THEME_COLOR]),
                fontSizeScale = (prefs[Keys.FONT_SCALE] ?: 1.0f).coerceIn(0.85f, 1.30f),
                uiScale = 1.0f,
                navOrder = BottomNavItem.parseOrder(prefs[Keys.NAV_ORDER]),
                hiddenTabs = BottomNavItem.parseSet(prefs[Keys.NAV_HIDDEN]) - BottomNavItem.SETTINGS,
                splashEnabled = prefs[Keys.SPLASH_ENABLED] ?: true,
                splashDurationMs = normalizeSplashDuration(prefs[Keys.SPLASH_DURATION] ?: 1000L),
                defaultTab = BottomNavItem.fromKey(prefs[Keys.DEFAULT_TAB]) ?: BottomNavItem.LIBRARY,
                defaultGroupId = prefs[Keys.DEFAULT_GROUP_ID]?.takeIf { it.isNotBlank() },
                defaultSourcePlatform = prefs[Keys.DEFAULT_SOURCE_PLATFORM]
                    ?.let { name -> SourcePlatform.entries.firstOrNull { it.name == name } }
                    ?: SourcePlatform.XIMALAYA,
                iconBackground = AppIconBackground.fromKey(prefs[Keys.ICON_BACKGROUND])
            )
        }

    override suspend fun setThemeColor(option: ThemeColorOption) {
        context.appSettingsDataStore.edit { it[Keys.THEME_COLOR] = option.key }
    }

    override suspend fun setFontSizeScale(scale: Float) {
        context.appSettingsDataStore.edit { it[Keys.FONT_SCALE] = scale.coerceIn(0.85f, 1.30f) }
    }

    override suspend fun setUiScale(scale: Float) {
        context.appSettingsDataStore.edit { it[Keys.UI_SCALE] = scale.coerceIn(0.85f, 1.15f) }
    }

    override suspend fun setNavOrder(order: List<BottomNavItem>) {
        val normalized = order.distinct() + BottomNavItem.DEFAULT_ORDER.filter { it !in order }
        context.appSettingsDataStore.edit {
            it[Keys.NAV_ORDER] = normalized.joinToString(",") { item -> item.routeKey }
        }
    }

    override suspend fun setTabHidden(tab: BottomNavItem, hidden: Boolean) {
        if (tab == BottomNavItem.SETTINGS) return
        context.appSettingsDataStore.edit { prefs ->
            val current = BottomNavItem.parseSet(prefs[Keys.NAV_HIDDEN]).toMutableSet()
            if (hidden) current.add(tab) else current.remove(tab)
            current.remove(BottomNavItem.SETTINGS)
            prefs[Keys.NAV_HIDDEN] = current.joinToString(",") { it.routeKey }
        }
    }

    override suspend fun setSplashEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.SPLASH_ENABLED] = enabled }
    }

    override suspend fun setSplashDurationMs(durationMs: Long) {
        context.appSettingsDataStore.edit { it[Keys.SPLASH_DURATION] = normalizeSplashDuration(durationMs) }
    }

    override suspend fun setDefaultTab(tab: BottomNavItem) {
        context.appSettingsDataStore.edit { it[Keys.DEFAULT_TAB] = tab.routeKey }
    }

    override suspend fun setDefaultGroupId(groupId: String?) {
        context.appSettingsDataStore.edit { prefs ->
            if (groupId.isNullOrBlank()) prefs.remove(Keys.DEFAULT_GROUP_ID)
            else prefs[Keys.DEFAULT_GROUP_ID] = groupId
        }
    }

    override suspend fun setDefaultSourcePlatform(platform: SourcePlatform) {
        context.appSettingsDataStore.edit { it[Keys.DEFAULT_SOURCE_PLATFORM] = platform.name }
    }

    override suspend fun setIconBackground(option: AppIconBackground) {
        context.appSettingsDataStore.edit { it[Keys.ICON_BACKGROUND] = option.key }
    }

    // ---- 播放设置 ----

    override val playbackPreferences: Flow<PlaybackPreferences> =
        combine(context.appSettingsDataStore.data, keepScreenOnSession) { prefs, keepScreenOn ->
            val defaults = PlaybackPreferences()
            PlaybackPreferences(
                rewindSeconds = (prefs[Keys.REWIND_SECONDS] ?: defaults.rewindSeconds).coerceIn(1, 600),
                forwardSeconds = (prefs[Keys.FORWARD_SECONDS] ?: defaults.forwardSeconds).coerceIn(1, 600),
                skipIntroEnabled = prefs[Keys.SKIP_INTRO_ENABLED] ?: defaults.skipIntroEnabled,
                skipIntroSeconds = (prefs[Keys.SKIP_INTRO_SECONDS] ?: defaults.skipIntroSeconds).coerceIn(0, 600),
                skipOutroEnabled = prefs[Keys.SKIP_OUTRO_ENABLED] ?: defaults.skipOutroEnabled,
                skipOutroSeconds = (prefs[Keys.SKIP_OUTRO_SECONDS] ?: defaults.skipOutroSeconds).coerceIn(0, 600),
                playlistRangeSize = (prefs[Keys.PLAYLIST_RANGE_SIZE] ?: defaults.playlistRangeSize).coerceIn(5, 500),
                keepScreenOn = keepScreenOn,
                precacheNextCount = normalizePrecacheNextCount(prefs[Keys.PRECACHE_NEXT_COUNT] ?: defaults.precacheNextCount),
                precacheDelayMinutes = normalizePrecacheDelayMinutes(
                    prefs[Keys.PRECACHE_DELAY_MINUTES] ?: defaults.precacheDelayMinutes
                ),
                precacheWifiOnly = prefs[Keys.PRECACHE_WIFI_ONLY] ?: defaults.precacheWifiOnly,
                precacheShelfOnly = prefs[Keys.PRECACHE_SHELF_ONLY] ?: defaults.precacheShelfOnly,
                precacheKeep = prefs[Keys.PRECACHE_KEEP] ?: defaults.precacheKeep
            )
        }

    override suspend fun setRewindSeconds(seconds: Int) {
        context.appSettingsDataStore.edit { it[Keys.REWIND_SECONDS] = seconds.coerceIn(1, 600) }
    }

    override suspend fun setForwardSeconds(seconds: Int) {
        context.appSettingsDataStore.edit { it[Keys.FORWARD_SECONDS] = seconds.coerceIn(1, 600) }
    }

    override suspend fun setSkipIntroEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.SKIP_INTRO_ENABLED] = enabled }
    }

    override suspend fun setSkipIntroSeconds(seconds: Int) {
        context.appSettingsDataStore.edit { it[Keys.SKIP_INTRO_SECONDS] = seconds.coerceIn(0, 600) }
    }

    override suspend fun setSkipOutroEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.SKIP_OUTRO_ENABLED] = enabled }
    }

    override suspend fun setSkipOutroSeconds(seconds: Int) {
        context.appSettingsDataStore.edit { it[Keys.SKIP_OUTRO_SECONDS] = seconds.coerceIn(0, 600) }
    }

    override suspend fun setPlaylistRangeSize(size: Int) {
        context.appSettingsDataStore.edit { it[Keys.PLAYLIST_RANGE_SIZE] = size.coerceIn(5, 500) }
    }

    // ---- 预缓存（播放设置内） ----

    override suspend fun setPrecacheNextCount(count: Int) {
        context.appSettingsDataStore.edit {
            it[Keys.PRECACHE_NEXT_COUNT] = normalizePrecacheNextCount(count)
        }
    }

    override suspend fun setPrecacheDelayMinutes(minutes: Int) {
        context.appSettingsDataStore.edit {
            it[Keys.PRECACHE_DELAY_MINUTES] = normalizePrecacheDelayMinutes(minutes)
        }
    }

    override suspend fun setPrecacheWifiOnly(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.PRECACHE_WIFI_ONLY] = enabled }
    }

    override suspend fun setPrecacheShelfOnly(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.PRECACHE_SHELF_ONLY] = enabled }
    }

    override suspend fun setPrecacheKeep(enabled: Boolean) {
        context.appSettingsDataStore.edit { it[Keys.PRECACHE_KEEP] = enabled }
    }

    override suspend fun setKeepScreenOn(enabled: Boolean) {
        // 只更新本次运行的会话状态，同时清掉旧版本持久化的 true，确保关闭软件重开后默认关闭
        keepScreenOnSession.value = enabled
        runCatching { context.appSettingsDataStore.edit { it[Keys.KEEP_SCREEN_ON] = false } }
    }

    // ---- 按书籍独立保存的跳过片头 / 片尾 ----

    override val skipByCollection: Flow<Map<String, SkipPreference>> =
        context.appSettingsDataStore.data.map { prefs ->
            decodeSkipMap(prefs[Keys.SKIP_MAP])
        }

    override suspend fun setCollectionSkip(collectionId: String, skip: SkipPreference) {
        if (collectionId.isBlank()) return
        context.appSettingsDataStore.edit { prefs ->
            val current = decodeSkipMap(prefs[Keys.SKIP_MAP]).toMutableMap()
            current[collectionId] = SkipPreference(
                introEnabled = skip.introEnabled,
                introSeconds = skip.introSeconds.coerceIn(0, 600),
                outroEnabled = skip.outroEnabled,
                outroSeconds = skip.outroSeconds.coerceIn(0, 600)
            )
            prefs[Keys.SKIP_MAP] = encodeSkipMap(current)
        }
    }

    // ---- 按节目记忆音量 ----

    override val volumeByCollection: Flow<Map<String, Float>> =
        context.appSettingsDataStore.data.map { prefs ->
            decodeVolumeMap(prefs[Keys.VOLUME_MAP])
        }

    override suspend fun setCollectionVolume(collectionId: String, volume: Float) {
        if (collectionId.isBlank()) return
        val clamped = volume.coerceIn(0f, 1f)
        context.appSettingsDataStore.edit { prefs ->
            val current = decodeVolumeMap(prefs[Keys.VOLUME_MAP]).toMutableMap()
            if (clamped <= 0.001f) current.remove(collectionId) else current[collectionId] = clamped
            prefs[Keys.VOLUME_MAP] = encodeVolumeMap(current)
        }
    }

    // ---- 下载缓存上限 ----

    override val maxCacheSizeMb: Flow<Long> =
        context.appSettingsDataStore.data.map { prefs ->
            (prefs[Keys.MAX_CACHE_MB] ?: DEFAULT_MAX_CACHE_MB).coerceIn(0L, 102400L)
        }

    override suspend fun setMaxCacheSizeMb(mb: Long) {
        context.appSettingsDataStore.edit { it[Keys.MAX_CACHE_MB] = mb.coerceIn(0L, 102400L) }
    }

    private fun decodeVolumeMap(raw: String?): Map<String, Float> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val idx = entry.lastIndexOf(':')
            if (idx <= 0 || idx == entry.lastIndex) return@mapNotNull null
            val id = entry.substring(0, idx)
            val vol = entry.substring(idx + 1).toFloatOrNull() ?: return@mapNotNull null
            id to vol.coerceIn(0f, 1f)
        }.toMap()
    }

    private fun encodeVolumeMap(map: Map<String, Float>): String =
        map.entries.joinToString(";") { (id, vol) -> "$id:$vol" }

    private fun decodeSkipMap(raw: String?): Map<String, SkipPreference> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(RECORD_SEP).mapNotNull { record ->
            if (record.isBlank()) return@mapNotNull null
            val parts = record.split(FIELD_SEP)
            if (parts.size != 5 || parts[0].isBlank()) return@mapNotNull null
            val introSec = parts[2].toIntOrNull()?.coerceIn(0, 600) ?: return@mapNotNull null
            val outroSec = parts[4].toIntOrNull()?.coerceIn(0, 600) ?: return@mapNotNull null
            parts[0] to SkipPreference(
                introEnabled = parts[1].toBooleanStrictOrNull() ?: false,
                introSeconds = introSec,
                outroEnabled = parts[3].toBooleanStrictOrNull() ?: false,
                outroSeconds = outroSec
            )
        }.toMap()
    }

    private fun encodeSkipMap(map: Map<String, SkipPreference>): String =
        map.entries.joinToString(RECORD_SEP.toString()) { (id, skip) ->
            listOf(
                id,
                skip.introEnabled.toString(),
                skip.introSeconds.coerceIn(0, 600).toString(),
                skip.outroEnabled.toString(),
                skip.outroSeconds.coerceIn(0, 600).toString()
            ).joinToString(FIELD_SEP.toString())
        }

    private fun normalizePrecacheNextCount(value: Int): Int =
        PRECACHE_NEXT_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 1

    private fun normalizePrecacheDelayMinutes(value: Int): Int =
        PRECACHE_DELAY_OPTIONS.minByOrNull { kotlin.math.abs(it - value) } ?: 2

    private fun normalizeSplashDuration(value: Long): Long {
        val clamped = value.coerceIn(200L, 2000L)
        return SPLASH_DURATION_OPTIONS.minByOrNull { kotlin.math.abs(it - clamped) } ?: 1000L
    }

    private companion object {
        const val DEFAULT_MAX_CACHE_MB = 2048L
        val SPLASH_DURATION_OPTIONS = listOf(200L, 500L, 1000L, 1500L, 2000L)
        val PRECACHE_NEXT_OPTIONS = listOf(0, 1, 2, 3, 5, 10)
        val PRECACHE_DELAY_OPTIONS = listOf(0, 1, 2, 3, 5)
        const val RECORD_SEP = '\u001e'
        const val FIELD_SEP = '\u001f'
    }
}
