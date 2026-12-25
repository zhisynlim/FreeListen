package com.freelist.data.mapper

import com.freelist.database.entity.BookEntity
import com.freelist.database.entity.ChapterEntity
import com.freelist.database.entity.EpisodeEntity
import com.freelist.database.entity.PodcastEntity
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.SourceType

/** 字符串来源类型 → 枚举；无法识别时回退 RSS */
fun sourceTypeOf(raw: String?): SourceType = when (raw) {
    SourceType.LOCAL.name -> SourceType.LOCAL
    SourceType.EXTERNAL_PLATFORM.name -> SourceType.EXTERNAL_PLATFORM
    else -> SourceType.RSS
}

fun PodcastEntity.toCollection(): ContentCollection = ContentCollection(
    id = id,
    sourceType = sourceTypeOf(sourceType),
    title = title,
    author = author,
    coverUrl = coverUrl,
    description = description,
    category = category,
    updatedAt = lastUpdated,
    itemCount = 0, // 由条目列表统计后回填
    platformRef = platformId?.let { PlatformRef(platform = sourceType, platformId = it) },
    groupTag = groupTag,
    isFinished = isFinished,
    isPaid = isPaid
)

fun BookEntity.toCollection(): ContentCollection = ContentCollection(
    id = id,
    sourceType = sourceTypeOf(sourceType),
    title = title,
    author = author,
    coverUrl = coverUrl,
    description = null,
    category = null,
    updatedAt = null,
    itemCount = chapterCount,
    platformRef = platformId?.let { PlatformRef(platform = sourceType, platformId = it) },
    groupTag = groupTag
)

fun EpisodeEntity.toPlayableItem(): PlayableItem = PlayableItem(
    id = id,
    collectionId = podcastId,
    sourceType = sourceTypeOf(null),
    title = title,
    audioUrl = audioUrl,
    platformItemId = platformItemId,
    publishedAt = publishedAt,
    durationMs = durationMs,
    description = description,
    positionMs = positionMs,
    listened = listened,
    downloaded = downloaded,
    favorited = favorited
)

fun ChapterEntity.toPlayableItem(): PlayableItem = PlayableItem(
    id = id,
    collectionId = bookId,
    sourceType = SourceType.LOCAL,
    title = title,
    audioUrl = audioUrl ?: filePath,
    platformItemId = platformItemId,
    publishedAt = null,
    durationMs = durationMs,
    description = null,
    positionMs = positionMs,
    listened = positionMs > 0,
    downloaded = filePath != null,
    favorited = false
)
