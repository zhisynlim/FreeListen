package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** 有声书表 */
@Entity(
    tableName = "book",
    indices = [Index(value = ["sourceType"])]
)
data class BookEntity(
    @PrimaryKey val id: String,
    val sourceType: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val rootPath: String?,
    val platformId: String?,
    val totalDurationMs: Long?,
    val chapterCount: Int = 0,
    val positionMs: Long = 0,
    val groupTag: String? = null
)

/** 书籍章节表 */
@Entity(
    tableName = "chapter",
    foreignKeys = [ForeignKey(
        entity = BookEntity::class,
        parentColumns = ["id"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index(value = ["bookId", "sortOrder"])]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val platformItemId: String?,
    val title: String,
    val filePath: String?,
    val audioUrl: String?,
    val sortOrder: Int,
    val durationMs: Long?,
    val positionMs: Long = 0
)
