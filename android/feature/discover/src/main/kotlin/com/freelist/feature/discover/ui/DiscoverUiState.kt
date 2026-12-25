package com.freelist.feature.discover.ui

import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackPreferences
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.SourcePlatform

/** 发现页 UI 状态：外部平台推荐 / 搜索 / 专辑详情 + 已订阅 RSS / OPML 集合 */
data class DiscoverUiState(
    /** 当前选中的外部内容源 */
    val sourcePlatform: SourcePlatform = SourcePlatform.XIMALAYA,
    /** 已订阅的 RSS / OPML / 本地集合 */
    val subscribedCollections: List<ContentCollection> = emptyList(),
    /** 喜马拉雅热播榜专辑 */
    val platformAlbums: List<ContentCollection> = emptyList(),
    val isLoadingPlatform: Boolean = false,
    val platformError: String? = null,
    /** 搜索关键词输入 */
    val keyword: String = "",
    val isSearching: Boolean = false,
    val searchError: String? = null,
    /** null 表示尚未搜索（展示热播榜） */
    val searchResults: List<ContentCollection>? = null,
    val searchKeyword: String = "",
    /** 当前打开的喜马拉雅专辑；null 表示列表视图 */
    val selectedAlbum: ContentCollection? = null,
    val albumTracks: List<PlayableItem> = emptyList(),
    val isLoadingTracks: Boolean = false,
    val trackError: String? = null,
    val trackPage: Int = 0,
    val hasMoreTracks: Boolean = true,
    /** 是否已把整张专辑的声音全部拉取下来（开播前补全播放列表用） */
    val allTracksLoaded: Boolean = false,
    /** 全部下载记录与各集续播进度，供详情页列表实时显示 */
    val downloads: Map<String, DownloadInfo> = emptyMap(),
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    /** 当前打开书籍 / 合集下的全部书签（详情页「书签」面板） */
    val bookmarks: List<Bookmark> = emptyList(),
    /** 列表分段大小来自「设置 → 播放设置」 */
    val playbackPreferences: PlaybackPreferences = PlaybackPreferences(),
    /** 当前后台播放状态，用于详情页主按钮、当前集高亮与快速定位 */
    val currentCollectionId: String? = null,
    val currentItemId: String? = null,
    val isPlaying: Boolean = false,
    /** 一次性提示（Toast） */
    val message: String? = null
)