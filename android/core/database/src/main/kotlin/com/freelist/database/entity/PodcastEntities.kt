package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 播客专辑表 */
@Entity(
    tableName = "podcast",
    indices = [Index(value = ["sourceType"]), Index(value = ["groupTag"])]
)
data class PodcastEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val feedUrl: String?,
    val platformId: String?,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val description: String?,
    val category: String?,
    val lastUpdated: Long?,
    val subscribedAt: Long,
    val groupTag: String?,
    /** 是否完结（null 未知） */
    val isFinished: Boolean? = null,
    /** 是否付费（null 未知） */
    val isPaid: Boolean? = null
)

/** 播客单集表 */
@Entity(
    tableName = "episode",
    foreignKeys = [ForeignKey(
        entity = PodcastEntity::class,
        parentColumns = ["id"],
        childColumns = ["podcastId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["podcastId"]), Index(value = ["publishedAt"])]
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val podcastId: String,
    val platformItemId: String?,
    val title: String,
    val audioUrl: String?,
    val guid: String?,
    val publishedAt: Long?,
    val durationMs: Long?,
    val description: String?,
    val positionMs: Long = 0,
    val listened: Boolean = false,
    val downloaded: Boolean = false,
    val favorited: Boolean = false
)
