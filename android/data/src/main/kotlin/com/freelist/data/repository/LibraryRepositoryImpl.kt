package com.freelist.data.repository

import com.freelist.data.mapper.toCollection
import com.freelist.data.mapper.toPlayableItem
import com.freelist.database.dao.BookDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.dao.ProgressDao
import com.freelist.database.dao.SourceDao
import com.freelist.database.entity.EpisodeEntity
import com.freelist.database.entity.FavoriteEntity
import com.freelist.database.entity.PlaybackProgressEntity
import com.freelist.database.entity.PodcastEntity
import com.freelist.database.entity.RecentBookEntity
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlaybackProgress
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.RecentBook
import com.freelist.domain.model.ShelfGroup
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.LibraryRepository
import com.freelist.domain.model.inListeningOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LibraryRepositoryImpl @Inject constructor(
    private val podcastDao: PodcastDao,
    private val bookDao: BookDao,
    private val progressDao: ProgressDao,
    private val sourceDao: SourceDao
) : LibraryRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 全库播放进度：书架 / 发现 / 播放页多处订阅，共享同一份查询与映射，
     * 避免多次落盘进度时重复全表查询与构建大列表。
     */
    private val allProgressFlow: Flow<List<PlaybackProgress>> = progressDao.observeProgress()
        .map { rows ->
            rows.map {
                PlaybackProgress(
                    itemType = com.freelist.domain.model.ItemType.valueOf(it.itemType),
                    itemId = it.itemId,
                    positionMs = it.positionMs,
                    durationMs = it.durationMs,
                    updatedAt = it.updatedAt
                )
            }
        }
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    override fun observeCollections() = combine(
        podcastDao.observePodcasts(),
        bookDao.observeBooks(),
        podcastDao.observeAllEpisodes()
    ) { podcasts, books, episodes ->
        val counts = episodes.groupingBy { it.podcastId }.eachCount()
        podcasts.map { it.toCollection().copy(itemCount = counts[it.id] ?: 0) } +
            books.map { it.toCollection() }
    }

    override fun observeCollection(collectionId: String): Flow<ContentCollection?> =
        podcastDao.observePodcastById(collectionId).map { it?.toCollection() }

    override fun observeIsInBookshelf(collectionId: String): Flow<Boolean> =
        podcastDao.observePodcastById(collectionId).map { it != null }

    override suspend fun addToBookshelf(collection: ContentCollection, items: List<PlayableItem>) {
        podcastDao.upsertPodcast(
            PodcastEntity(
                id = collection.id,
                sourceType = collection.sourceType.name,
                feedUrl = null,
                platformId = collection.platformRef?.platformId,
                title = collection.title,
                author = collection.author,
                coverUrl = collection.coverUrl,
                description = collection.description,
                category = collection.category,
                lastUpdated = collection.updatedAt,
                isFinished = collection.isFinished,
                isPaid = collection.isPaid,
                subscribedAt = System.currentTimeMillis(),
                groupTag = null
            )
        )
        if (items.isNotEmpty()) {
            podcastDao.upsertEpisodes(items.map { it.toEpisodeEntity(collection.id) })
        }
    }

    override suspend fun removeFromBookshelf(collectionId: String) {
        // episode 表对 podcast 有外键级联删除
        podcastDao.deletePodcastById(collectionId)
    }

    override suspend fun renameCollection(collectionId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        if (podcastDao.getPodcastById(collectionId) != null) {
            podcastDao.updatePodcastTitle(collectionId, trimmed)
        } else if (bookDao.getBookById(collectionId) != null) {
            bookDao.updateBookTitle(collectionId, trimmed)
        }
        // 最近播放的标题快照同步更新，避免设置名称后最近播放仍显示旧名
        progressDao.updateRecentBookTitle(collectionId, trimmed)
    }

    // ---- 书架分组 ----

    override fun observeGroups(): Flow<List<ShelfGroup>> =
        sourceDao.observeGroups().map { groups ->
            groups.map { ShelfGroup(it.id, it.name, it.sortOrder) }
        }

    override suspend fun assignGroup(collectionId: String, groupTag: String?) {
        if (podcastDao.getPodcastById(collectionId) != null) {
            podcastDao.updatePodcastGroupTag(collectionId, groupTag)
        } else {
            bookDao.updateBookGroupTag(collectionId, groupTag)
        }
    }

    override suspend fun createGroup(name: String): ShelfGroup {
        val trimmed = name.trim()
        val existing = sourceDao.observeGroups().first()
        val order = existing.maxOfOrNull { it.sortOrder } ?: 0
        val entity = com.freelist.database.entity.SubscriptionGroupEntity(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            sortOrder = order + 1
        )
        sourceDao.upsertGroup(entity)
        return ShelfGroup(entity.id, entity.name, entity.sortOrder)
    }

    override suspend fun deleteGroup(groupId: String) {
        podcastDao.clearPodcastGroupTag(groupId)
        bookDao.clearBookGroupTag(groupId)
        sourceDao.deleteGroup(groupId)
    }

    override suspend fun moveGroup(groupId: String, direction: Int) {
        val groups = sourceDao.observeGroups().first()
        val index = groups.indexOfFirst { it.id == groupId }
        val neighborIndex = index + direction
        if (index < 0 || neighborIndex !in groups.indices) return
        val current = groups[index]
        val neighbor = groups[neighborIndex]
        sourceDao.updateGroupSortOrder(current.id, neighbor.sortOrder)
        sourceDao.updateGroupSortOrder(neighbor.id, current.sortOrder)
    }

    override suspend fun renameGroup(groupId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        sourceDao.updateGroupName(groupId, trimmed)
    }

    override fun observeItems(collectionId: String): Flow<List<PlayableItem>> =
        combine(
            podcastDao.observeEpisodes(collectionId),
            bookDao.observeChapters(collectionId)
        ) { episodes, chapters ->
            // 书架曲目统一按听书正序返回（避免旧数据 / 查询排序导致倒序）
            episodes.map { it.toPlayableItem() }.inListeningOrder() + chapters.map { it.toPlayableItem() }
        }

    override fun observeItemCollectionMap(): Flow<Map<String, String>> =
        combine(
            podcastDao.observeAllEpisodes(),
            bookDao.observeAllChapters()
        ) { episodes, chapters ->
            episodes.associate { it.id to it.podcastId } +
                chapters.associate { it.id to it.bookId }
        }

    override fun observeContinueListening(): Flow<List<PlayableItem>> =
        combine(
            progressDao.observeProgress(),
            podcastDao.observeAllEpisodes(),
            bookDao.observeAllChapters(),
            podcastDao.observePodcasts(),
            bookDao.observeBooks()
        ) { progressList, episodes, chapters, podcasts, books ->
            val episodeMap = episodes.associateBy { it.id }
            val chapterMap = chapters.associateBy { it.id }
            val podcastMap = podcasts.associateBy { it.id }
            val bookMap = books.associateBy { it.id }
            progressList.map { progress ->
                val episode = episodeMap[progress.itemId]
                val chapter = chapterMap[progress.itemId]
                val podcast = episode?.let { podcastMap[it.podcastId] }
                val book = chapter?.let { bookMap[it.bookId] }
                val title = episode?.title ?: chapter?.title ?: "未知条目"
                PlayableItem(
                    id = progress.itemId,
                    collectionId = episode?.podcastId ?: chapter?.bookId ?: "",
                    sourceType = if (chapter != null) SourceType.LOCAL else SourceType.EXTERNAL_PLATFORM,
                    title = title,
                    audioUrl = episode?.audioUrl ?: chapter?.audioUrl ?: chapter?.filePath,
                    platformItemId = episode?.platformItemId ?: chapter?.platformItemId,
                    publishedAt = episode?.publishedAt ?: progress.updatedAt,
                    durationMs = episode?.durationMs ?: chapter?.durationMs ?: progress.durationMs,
                    description = episode?.description,
                    positionMs = progress.positionMs,
                    listened = progress.positionMs > 0,
                    downloaded = episode?.downloaded ?: (chapter?.filePath != null),
                    favorited = episode?.favorited ?: false,
                    collectionTitle = podcast?.title ?: book?.title,
                    author = podcast?.author,
                    coverUrl = podcast?.coverUrl ?: book?.coverUrl
                )
            }
        }

    override fun observeRecentBooks(): Flow<List<RecentBook>> =
        progressDao.observeRecentBooks().map { rows ->
            rows.map { entity ->
                RecentBook(
                    collection = ContentCollection(
                        id = entity.collectionId,
                        sourceType = runCatching { SourceType.valueOf(entity.sourceType) }.getOrDefault(SourceType.EXTERNAL_PLATFORM),
                        title = entity.title,
                        author = entity.author,
                        coverUrl = entity.coverUrl,
                        description = entity.description,
                        category = entity.category,
                        updatedAt = null,
                        itemCount = entity.itemCount,
                        platformRef = when {
                            entity.collectionId.startsWith("bili:") -> PlatformRef("bilibili", entity.collectionId.removePrefix("bili:"))
                            entity.collectionId.startsWith("rss:") -> null
                            entity.sourceType == SourceType.EXTERNAL_PLATFORM.name ->
                                PlatformRef("ximalaya", entity.collectionId)
                            else -> null
                        },
                        isFinished = entity.isFinished,
                        isPaid = entity.isPaid
                    ),
                    item = PlayableItem(
                        id = entity.lastItemId,
                        collectionId = entity.collectionId,
                        sourceType = runCatching { SourceType.valueOf(entity.sourceType) }.getOrDefault(SourceType.EXTERNAL_PLATFORM),
                        title = entity.lastItemTitle,
                        audioUrl = entity.lastAudioUrl,
                        platformItemId = entity.lastPlatformItemId,
                        publishedAt = entity.lastPlayedAt,
                        durationMs = entity.lastDurationMs,
                        description = entity.lastItemDescription,
                        positionMs = entity.lastPositionMs,
                        listened = true,
                        downloaded = false,
                        favorited = false,
                        collectionTitle = entity.title,
                        author = entity.author,
                        coverUrl = entity.coverUrl
                    ),
                    playedAt = entity.lastPlayedAt
                )
            }
        }

    override suspend fun recordRecentPlay(item: PlayableItem, collection: ContentCollection?) {
        if (item.collectionId.isBlank()) return
        val existing = progressDao.getRecentBook(item.collectionId)
        val title = collection?.title?.takeIf { it.isNotBlank() }
            ?: item.collectionTitle?.takeIf { it.isNotBlank() }
            ?: existing?.title
            ?: item.title.ifBlank { "未命名节目" }
        val sourceType = collection?.sourceType?.name
            ?: existing?.sourceType
            ?: item.sourceType.name
        val sameItem = existing?.lastItemId == item.id
        progressDao.upsertRecentBook(
            RecentBookEntity(
                collectionId = item.collectionId,
                sourceType = sourceType,
                title = title,
                author = collection?.author ?: item.author ?: existing?.author,
                coverUrl = collection?.coverUrl ?: item.coverUrl ?: existing?.coverUrl,
                description = collection?.description ?: existing?.description,
                category = collection?.category ?: existing?.category,
                itemCount = collection?.itemCount?.takeIf { it > 0 } ?: existing?.itemCount ?: 0,
                isFinished = collection?.isFinished ?: existing?.isFinished,
                isPaid = collection?.isPaid ?: existing?.isPaid,
                lastItemId = item.id,
                lastItemTitle = item.title.ifBlank { existing?.lastItemTitle ?: "未命名条目" },
                lastAudioUrl = item.audioUrl ?: existing?.lastAudioUrl.takeIf { sameItem },
                lastPlatformItemId = item.platformItemId ?: existing?.lastPlatformItemId.takeIf { sameItem },
                lastItemDescription = item.description ?: existing?.lastItemDescription.takeIf { sameItem },
                lastDurationMs = item.durationMs ?: existing?.lastDurationMs.takeIf { sameItem },
                lastPositionMs = item.positionMs,
                lastPlayedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun removeRecentBook(collectionId: String) {
        progressDao.deleteRecentBook(collectionId)
    }

    override suspend fun removeRecentBooks(collectionIds: List<String>) {
        collectionIds.forEach { progressDao.deleteRecentBook(it) }
    }

    override suspend fun clearRecentBooks() {
        progressDao.clearRecentBooks()
    }

    override fun observeFavorites(): Flow<List<PlayableItem>> =
        progressDao.observeFavorites().map { favorites ->
            favorites.map { it.toPlaceholderItem() }
        }

    override fun observeHistory(): Flow<List<PlayableItem>> =
        progressDao.observeHistory().map { history ->
            history.map { entity ->
                PlayableItem(
                    id = entity.itemId,
                    collectionId = "",
                    sourceType = SourceType.RSS,
                    title = entity.title,
                    audioUrl = null,
                    platformItemId = null,
                    publishedAt = entity.playedAt,
                    durationMs = null,
                    description = null,
                    positionMs = entity.positionMs,
                    listened = true,
                    downloaded = false,
                    favorited = false
                )
            }
        }

    override suspend fun toggleFavorite(item: PlayableItem) {
        val exists = progressDao.isFavorite(item.itemType(), item.id) > 0
        if (exists) {
            progressDao.deleteFavorite(item.itemType(), item.id)
        } else {
            progressDao.upsertFavorite(
                FavoriteEntity(
                    itemType = item.itemType(),
                    itemId = item.id,
                    title = item.title,
                    favoritedAt = System.currentTimeMillis()
                )
            )
        }
    }

    override suspend fun saveProgress(progress: PlaybackProgress) {
        progressDao.upsertProgress(
            PlaybackProgressEntity(
                itemType = progress.itemType.name,
                itemId = progress.itemId,
                positionMs = progress.positionMs,
                durationMs = progress.durationMs,
                updatedAt = progress.updatedAt
            )
        )
    }

    override suspend fun getProgress(itemType: String, itemId: String): PlaybackProgress? =
        progressDao.getProgress(itemType, itemId)?.let {
            PlaybackProgress(
                itemType = com.freelist.domain.model.ItemType.valueOf(it.itemType),
                itemId = it.itemId,
                positionMs = it.positionMs,
                durationMs = it.durationMs,
                updatedAt = it.updatedAt
            )
        }

    override fun observeAllProgress(): Flow<List<PlaybackProgress>> = allProgressFlow

    private fun PlayableItem.toEpisodeEntity(podcastId: String): EpisodeEntity = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        platformItemId = platformItemId,
        title = title,
        audioUrl = audioUrl,
        guid = null,
        publishedAt = publishedAt,
        durationMs = durationMs,
        description = description,
        positionMs = positionMs,
        listened = listened,
        downloaded = downloaded,
        favorited = favorited
    )

    private fun PlaybackProgressEntity.toPlaceholderItem(): PlayableItem = PlayableItem(
        id = itemId,
        collectionId = "",
        sourceType = SourceType.RSS,
        title = "",
        audioUrl = null,
        platformItemId = null,
        publishedAt = updatedAt,
        durationMs = durationMs,
        description = null,
        positionMs = positionMs,
        listened = positionMs > 0,
        downloaded = false,
        favorited = false
    )

    private fun FavoriteEntity.toPlaceholderItem(): PlayableItem = PlayableItem(
        id = itemId,
        collectionId = "",
        sourceType = SourceType.RSS,
        title = title,
        audioUrl = null,
        platformItemId = null,
        publishedAt = favoritedAt,
        durationMs = null,
        description = null,
        positionMs = 0,
        listened = false,
        downloaded = false,
        favorited = true
    )

    private fun PlayableItem.itemType(): String =
        if (sourceType == SourceType.LOCAL) "CHAPTER" else "EPISODE"
}