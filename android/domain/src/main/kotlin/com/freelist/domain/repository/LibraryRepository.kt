package com.freelist.domain.repository

import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.RecentBook
import com.freelist.domain.model.ShelfGroup
import kotlinx.coroutines.flow.Flow

/**
 * 资料库仓库：订阅 / 书架、收藏、历史、继续收听。
 * 实现位于 :data 层，通过 Hilt 注入。
 */
interface LibraryRepository {

    /** 已订阅专辑与已导入书籍（统一列表） */
    fun observeCollections(): Flow<List<ContentCollection>>

    /** 观察单个集合（书架中是否存在、标题 / 封面等元信息） */
    fun observeCollection(collectionId: String): Flow<ContentCollection?>

    /** 条目 id → 所属合集 id 映射（已下载等只有 itemId 的场景按书籍归组用） */
    fun observeItemCollectionMap(): Flow<Map<String, String>>

    /** 该集合是否已加入书架 */
    fun observeIsInBookshelf(collectionId: String): Flow<Boolean>

    /** 加入书架：写入专辑及其条目列表（幂等，重复加入会刷新元信息与条目） */
    suspend fun addToBookshelf(collection: ContentCollection, items: List<PlayableItem>)

    /** 从书架移除专辑（同时删除其下条目） */
    suspend fun removeFromBookshelf(collectionId: String)

    /** 编辑书籍 / 专辑显示名称（仅修改本地书架与最近播放记录，不改动来源平台数据） */
    suspend fun renameCollection(collectionId: String, newTitle: String)

    // ---- 书架分组 ----

    /** 全部自定义分组（按自定义排序） */
    fun observeGroups(): Flow<List<ShelfGroup>>

    /** 把专辑移入 / 移出分组（groupTag 为 null 表示未分组） */
    suspend fun assignGroup(collectionId: String, groupTag: String?)

    /** 新建分组，返回已落库的分组 */
    suspend fun createGroup(name: String): ShelfGroup

    /** 删除分组；分组内专辑回退为未分组 */
    suspend fun deleteGroup(groupId: String)

    /** 上移 / 下移分组；direction：-1 上移，1 下移 */
    suspend fun moveGroup(groupId: String, direction: Int)

    /** 重命名分组 */
    suspend fun renameGroup(groupId: String, newName: String)

    /** 某专辑 / 书籍下的条目列表 */
    fun observeItems(collectionId: String): Flow<List<PlayableItem>>

    /** 继续收听：最近播放且未播完的条目 */
    fun observeContinueListening(): Flow<List<PlayableItem>>

    /** 最近播放的书籍（所有播放过的书籍，独立于书架） */
    fun observeRecentBooks(): Flow<List<RecentBook>>

    /** 记录 / 更新最近播放的书籍与最新条目快照 */
    suspend fun recordRecentPlay(item: PlayableItem, collection: ContentCollection? = null)

    /** 删除某本书的最近播放记录 */
    suspend fun removeRecentBook(collectionId: String)

    /** 批量删除最近播放记录 */
    suspend fun removeRecentBooks(collectionIds: List<String>)

    /** 清空最近播放 */
    suspend fun clearRecentBooks()

    /** 收藏列表 */
    fun observeFavorites(): Flow<List<PlayableItem>>

    /** 播放历史 */
    fun observeHistory(): Flow<List<PlayableItem>>

    /** 切换收藏状态 */
    suspend fun toggleFavorite(item: PlayableItem)

    /** 记录 / 更新播放进度 */
    suspend fun saveProgress(progress: PlaybackProgress)

    /** 读取某条目进度 */
    suspend fun getProgress(itemType: String, itemId: String): PlaybackProgress?

    /** 观察全部条目续播进度（节目列表逐行展示已听位置用） */
    fun observeAllProgress(): Flow<List<PlaybackProgress>>
}