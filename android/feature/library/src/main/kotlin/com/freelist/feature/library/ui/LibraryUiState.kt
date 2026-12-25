package com.freelist.feature.library.ui

import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.RecentBook
import com.freelist.domain.model.ShelfGroup

/** 书架页标签 */
enum class LibraryTab { SHELF, RECENT, BOOKMARKS, DOWNLOADS }

/** 书架 UI 状态：分组书架 / 最近播放 / 书签 / 已下载 */
data class LibraryUiState(
    val tab: LibraryTab = LibraryTab.SHELF,
    val collections: List<ContentCollection> = emptyList(),
    val groups: List<ShelfGroup> = emptyList(),
    val recent: List<RecentBook> = emptyList(),
    val bookmarks: List<Bookmark> = emptyList(),
    val downloads: List<DownloadInfo> = emptyList(),
    /** 当前播放所属合集 id（用于书架「播放中」标识） */
    val currentCollectionId: String? = null,
    /** 当前播放条目在播放列表中的下标 */
    val currentIndex: Int = -1,
    /** 当前是否正在播放 */
    val isPlaying: Boolean = false,
    /** 各条目续播进度（按 itemId 索引） */
    val progressMap: Map<String, PlaybackProgress> = emptyMap(),
    /** 条目 id → 所属合集 / 书籍 id（已下载按书籍归组用） */
    val itemCollectionMap: Map<String, String> = emptyMap(),
    /** 正在查看详情介绍的合集；null 表示未展开 */
    val detailFor: ContentCollection? = null,
    /** 长按弹出操作面板的条目；null 表示未展开 */
    val actionFor: ContentCollection? = null,
    /** 分组选择面板的条目；null 表示未展开 */
    val groupPickerFor: ContentCollection? = null,
    /** 是否展示「新建分类」面板 */
    val newGroupVisible: Boolean = false,
    /** 一次性提示（Toast） */
    val message: String? = null
)
