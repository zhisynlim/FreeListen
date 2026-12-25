package com.freelist.feature.profile.ui

import com.freelist.domain.model.AppearanceSettings
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.ShelfGroup

/** 喜马拉雅「听时奖励」界面状态 */
data class WelfareUiState(
    val loggedIn: Boolean = false,
    val uid: String? = null,
    val isBusy: Boolean = false,
    val quotaSeconds: Long? = null,
    /** 一次性提示文案 */
    val message: String? = null,
    val isError: Boolean = false
)

/** 设置主页 UI 状态 */
data class SettingsUiState(
    /** 外观与主题（动态取色、主题色、字体/界面缩放、底栏、启动页、应用图标） */
    val appearance: AppearanceSettings = AppearanceSettings(),
    /** 书架自定义分组（供「默认打开分组」选择器使用） */
    val shelfGroups: List<ShelfGroup> = emptyList(),
    /** 播放设置：快退 / 快进秒数、跳过片头片尾、节目列表分段 N */
    val playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
    /** 喜马拉雅听时 */
    val welfare: WelfareUiState = WelfareUiState()
)