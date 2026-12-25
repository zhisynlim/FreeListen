package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.BookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    @Insert
    suspend fun insert(bookmark: BookmarkEntity): Long

    /** 云同步恢复：按主键覆盖写入 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bookmarks: List<BookmarkEntity>)

    @Query("SELECT * FROM bookmark WHERE itemId = :itemId ORDER BY positionMs ASC")
    fun observeByItem(itemId: String): Flow<List<BookmarkEntity>>

    /** 某本书 / 合集下的全部书签（按添加时间倒序） */
    @Query("SELECT * FROM bookmark WHERE collectionId = :collectionId ORDER BY createdAt DESC")
    fun observeByCollection(collectionId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmark WHERE itemId = :itemId ORDER BY positionMs ASC")
    suspend fun getByItem(itemId: String): List<BookmarkEntity>

    @Query("SELECT * FROM bookmark ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("DELETE FROM bookmark WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE bookmark SET note = :note WHERE id = :id")
    suspend fun updateNote(id: Long, note: String?)

    @Query("SELECT COUNT(*) FROM bookmark WHERE itemId = :itemId")
    suspend fun countByItem(itemId: String): Int
}