package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** 播放书签表：记录某条目下的一个时间点 */
@Entity(
    tableName = "bookmark",
    indices = [Index(value = ["itemId"])]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemType: String,
    val itemId: String,
    val collectionId: String,
    val itemTitle: String,
    val positionMs: Long,
    val createdAt: Long,
    /** 用户备注：用于快速确认 / 回顾书签 */
    val note: String? = null
)