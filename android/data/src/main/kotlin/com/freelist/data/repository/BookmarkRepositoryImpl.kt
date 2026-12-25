package com.freelist.data.repository

import com.freelist.database.dao.BookDao
import com.freelist.database.dao.BookmarkDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.entity.BookmarkEntity
import com.freelist.domain.model.Bookmark
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.BookmarkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookmarkRepositoryImpl @Inject constructor(
    private val bookmarkDao: BookmarkDao,
    private val podcastDao: PodcastDao,
    private val bookDao: BookDao
) : BookmarkRepository {

    override fun observeAll(): Flow<List<Bookmark>> =
        combine(
            bookmarkDao.observeAll(),
            podcastDao.observePodcasts(),
            bookDao.observeBooks()
        ) { bookmarks, podcasts, books ->
            val podcastMap = podcasts.associateBy { it.id }
            val bookMap = books.associateBy { it.id }
            bookmarks.map { entity ->
                val podcast = podcastMap[entity.collectionId]
                val book = bookMap[entity.collectionId]
                entity.toModel(
                    coverUrl = podcast?.coverUrl ?: book?.coverUrl,
                    collectionTitle = podcast?.title ?: book?.title
                )
            }
        }

    override fun observeBookmarks(itemId: String): Flow<List<Bookmark>> =
        bookmarkDao.observeByItem(itemId).map { list -> list.map { it.toModel() } }

    override fun observeBookmarksByCollection(collectionId: String): Flow<List<Bookmark>> =
        bookmarkDao.observeByCollection(collectionId).map { list -> list.map { it.toModel() } }

    override suspend fun addBookmark(item: PlayableItem, positionMs: Long): Bookmark {
        val entity = BookmarkEntity(
            itemType = if (item.sourceType == SourceType.LOCAL) "CHAPTER" else "EPISODE",
            itemId = item.id,
            collectionId = item.collectionId,
            itemTitle = item.title,
            positionMs = positionMs.coerceAtLeast(0L),
            createdAt = System.currentTimeMillis()
        )
        val id = bookmarkDao.insert(entity)
        return entity.copy(id = id).toModel(
            coverUrl = item.coverUrl,
            collectionTitle = item.collectionTitle
        )
    }

    override suspend fun deleteBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    override suspend fun updateBookmarkNote(id: Long, note: String?) {
        bookmarkDao.updateNote(id, note?.trim()?.takeIf { it.isNotEmpty() })
    }

    private fun BookmarkEntity.toModel(
        coverUrl: String? = null,
        collectionTitle: String? = null
    ): Bookmark = Bookmark(
        id = id,
        itemId = itemId,
        collectionId = collectionId,
        itemTitle = itemTitle,
        positionMs = positionMs,
        createdAt = createdAt,
        coverUrl = coverUrl,
        collectionTitle = collectionTitle,
        note = note
    )
}
