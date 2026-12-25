package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 续播进度表，复合主键 (itemType, itemId) */
@Entity(
    tableName = "playback_progress",
    primaryKeys = ["itemType", "itemId"]
)
data class PlaybackProgressEntity(
    val itemType: String,
    val itemId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

/** 播放历史表 */
@Entity(tableName = "playback_history")
data class PlaybackHistoryEntity(
    @PrimaryKey val id: String,
    val itemType: String,
    val itemId: String,
    val title: String,
    val sourceType: String,
    val playedAt: Long,
    val positionMs: Long
)

/** 收藏表，复合主键 (itemType, itemId) */
@Entity(
    tableName = "favorite",
    primaryKeys = ["itemType", "itemId"]
)
data class FavoriteEntity(
    val itemType: String,
    val itemId: String,
    val title: String,
    val favoritedAt: Long
)

/** 下载记录表；status：PENDING / RUNNING / PAUSED / FAILED / COMPLETED */
@Entity(tableName = "download_record")
data class DownloadRecordEntity(
    @PrimaryKey val id: String,
    val itemType: String,
    val itemId: String,
    val filePath: String?,
    val status: String,
    val progress: Int = 0,
    val size: Long = 0,
    val createdAt: Long,
    val title: String? = null,
    val coverUrl: String? = null,
    /** true = 播放自动预缓存；false = 用户手动下载 */
    val isPrecache: Boolean = false
)

/** 播放队列表，复合主键 (itemType, itemId) */
@Entity(
    tableName = "queue_item",
    primaryKeys = ["itemType", "itemId"]
)
data class QueueItemEntity(
    val itemType: String,
    val itemId: String,
    val queueOrder: Int,
    val addedAt: Long
)

/** 订阅分组 / 标签表 */
@Entity(tableName = "subscription_group")
data class SubscriptionGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0
)

/** 最近播放的书籍表：独立于书架，记录所有播放过的书籍与最新条目快照 */
@Entity(tableName = "recent_book")
data class RecentBookEntity(
    @PrimaryKey val collectionId: String,
    val sourceType: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val description: String?,
    val category: String?,
    val itemCount: Int,
    val isFinished: Boolean?,
    val isPaid: Boolean?,
    val lastItemId: String,
    val lastItemTitle: String,
    val lastAudioUrl: String?,
    val lastPlatformItemId: String?,
    val lastItemDescription: String?,
    val lastDurationMs: Long?,
    val lastPositionMs: Long,
    val lastPlayedAt: Long
)
