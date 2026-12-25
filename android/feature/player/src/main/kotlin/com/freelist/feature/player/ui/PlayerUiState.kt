package com.freelist.feature.player.ui

import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SkipPreference
import com.freelist.player.model.PlayerUiState

/** 播放页 UI 状态：播放内核状态 + 当前专辑信息 + 书架 / 书签 / 下载 / 偏好设置 */
data class PlayerScreenState(
    val playback: PlayerUiState = PlayerUiState(),
    val collection: ContentCollection? = null,
    val inBookshelf: Boolean = false,
    val bookmarks: List<Bookmark> = emptyList(),
    /** 当前合集 / 书籍下的全部书签（合集详情页「书签」面板） */
    val collectionBookmarks: List<Bookmark> = emptyList(),
    /** 当前条目的下载信息 */
    val download: DownloadInfo? = null,
    /** 当前播放列表中所有条目的下载信息（按 itemId 索引），节目列表逐行展示与批量下载用 */
    val downloads: Map<String, DownloadInfo> = emptyMap(),
    /** 各条目续播进度（按 itemId 索引），节目列表逐行展示已听位置 */
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    /** 播放设置：快退 / 快进秒数 */
    val preferences: PlaybackPreferences = PlaybackPreferences(),
    /** 当前书籍独立保存的跳过片头 / 片尾配置 */
    val skipPreference: SkipPreference = SkipPreference(),
    /** 一次性提示（统一走全局 M3 Snackbar） */
    val message: String? = null
)