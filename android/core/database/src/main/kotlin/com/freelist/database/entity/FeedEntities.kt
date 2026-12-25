package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 导入的 RSS / Atom / OPML / 插件订阅源 */
@Entity(tableName = "rss_feed")
data class RssFeedEntity(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val description: String?,
    /** 来源插件名（手动添加 / OPML 导入为 null） */
    val pluginName: String?,
    val addedAt: Long,
    val updatedAt: Long
)

/** 订阅源下的条目（可播放） */
@Entity(
    tableName = "rss_item",
    foreignKeys = [ForeignKey(
        entity = RssFeedEntity::class,
        parentColumns = ["id"],
        childColumns = ["feedId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["feedId"]), Index(value = ["publishedAt"])]
)
data class RssItemEntity(
    @PrimaryKey val id: String,
    val feedId: String,
    val title: String,
    val audioUrl: String?,
    val link: String?,
    val durationMs: Long?,
    val publishedAt: Long?,
    val description: String?
)