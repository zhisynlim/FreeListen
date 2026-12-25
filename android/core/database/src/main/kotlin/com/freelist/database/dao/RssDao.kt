package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.RssFeedEntity
import com.freelist.database.entity.RssItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface RssDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFeed(feed: RssFeedEntity)

    @Query("SELECT * FROM rss_feed ORDER BY addedAt DESC")
    fun observeFeeds(): Flow<List<RssFeedEntity>>

    @Query("SELECT * FROM rss_feed ORDER BY addedAt DESC")
    suspend fun getFeeds(): List<RssFeedEntity>

    @Query("SELECT * FROM rss_feed WHERE id = :id")
    suspend fun getFeedById(id: String): RssFeedEntity?

    @Query("SELECT * FROM rss_feed WHERE url = :url")
    suspend fun getFeedByUrl(url: String): RssFeedEntity?

    @Query("DELETE FROM rss_feed WHERE id = :id")
    suspend fun deleteFeed(id: String)

    @Query("SELECT * FROM rss_item WHERE feedId = :feedId ORDER BY publishedAt DESC")
    fun observeItems(feedId: String): Flow<List<RssItemEntity>>

    @Query("SELECT * FROM rss_item WHERE feedId = :feedId ORDER BY publishedAt DESC")
    suspend fun getItems(feedId: String): List<RssItemEntity>

    @Query("SELECT * FROM rss_item ORDER BY publishedAt DESC")
    suspend fun getAllItems(): List<RssItemEntity>

    @Query("SELECT * FROM rss_item")
    fun observeAllItems(): Flow<List<RssItemEntity>>

    @Query("SELECT * FROM rss_item WHERE title LIKE '%' || :keyword || '%' ORDER BY publishedAt DESC LIMIT 60")
    suspend fun searchItems(keyword: String): List<RssItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<RssItemEntity>)

    @Query("DELETE FROM rss_item WHERE feedId = :feedId")
    suspend fun deleteItemsByFeed(feedId: String)
}