package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.FavoriteEntity
import com.freelist.database.entity.PlaybackHistoryEntity
import com.freelist.database.entity.PlaybackProgressEntity
import com.freelist.database.entity.RecentBookEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProgressDao {

    // ---- 续播进度 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: PlaybackProgressEntity)

    @Query("SELECT * FROM playback_progress WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun getProgress(itemType: String, itemId: String): PlaybackProgressEntity?

    @Query("SELECT * FROM playback_progress ORDER BY updatedAt DESC")
    fun observeProgress(): Flow<List<PlaybackProgressEntity>>

    // ---- 播放历史 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: PlaybackHistoryEntity)

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC")
    fun observeHistory(): Flow<List<PlaybackHistoryEntity>>

    @Query("DELETE FROM playback_history")
    suspend fun clearHistory()

    // ---- 最近播放的书籍 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecentBook(book: RecentBookEntity)

    @Query("SELECT * FROM recent_book WHERE collectionId = :collectionId")
    suspend fun getRecentBook(collectionId: String): RecentBookEntity?

    @Query("SELECT * FROM recent_book ORDER BY lastPlayedAt DESC")
    fun observeRecentBooks(): Flow<List<RecentBookEntity>>

    @Query("UPDATE recent_book SET title = :title WHERE collectionId = :collectionId")
    suspend fun updateRecentBookTitle(collectionId: String, title: String)

    @Query("DELETE FROM recent_book WHERE collectionId = :collectionId")
    suspend fun deleteRecentBook(collectionId: String)

    @Query("DELETE FROM recent_book")
    suspend fun clearRecentBooks()

    // ---- 收藏 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorite WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun deleteFavorite(itemType: String, itemId: String)

    @Query("SELECT * FROM favorite ORDER BY favoritedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT COUNT(*) FROM favorite WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun isFavorite(itemType: String, itemId: String): Int
}
