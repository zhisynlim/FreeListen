package com.freelist.domain.repository

import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.PlayableItem
import kotlinx.coroutines.flow.Flow

/** 播放书签仓库：按条目记录 / 删除时间点书签 */
interface BookmarkRepository {

    /** 全部书签（按时间倒序） */
    fun observeAll(): Flow<List<Bookmark>>

    /** 观察某条目的书签（按时间升序） */
    fun observeBookmarks(itemId: String): Flow<List<Bookmark>>

    /** 观察某本书 / 合集下的全部书签（按添加时间倒序） */
    fun observeBookmarksByCollection(collectionId: String): Flow<List<Bookmark>>

    /** 在当前播放位置添加书签 */
    suspend fun addBookmark(item: PlayableItem, positionMs: Long): Bookmark

    suspend fun deleteBookmark(id: Long)

    /** 更新书签备注；note 为 null 或空白表示清除备注 */
    suspend fun updateBookmarkNote(id: Long, note: String?)
}