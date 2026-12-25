package com.freelist.data.ximalaya

import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.SourceProvider
import com.freelist.domain.repository.XimalayaRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 喜马拉雅 [SourceProvider] 适配：把喜马拉雅作为外部平台内容源接入 SourceProvider 体系。
 * collectionId / itemId 统一使用 `ximalaya:<原始ID>` 前缀。
 */
@Singleton
class XimalayaSourceProvider @Inject constructor(
    private val repository: XimalayaRepository
) : SourceProvider {

    override val sourceType: SourceType = SourceType.EXTERNAL_PLATFORM

    override suspend fun search(query: String): List<ContentCollection> =
        repository.searchAlbums(query)

    override suspend fun loadCollection(collectionId: String): ContentCollection {
        val rawId = XimalayaIds.rawId(collectionId)
        return repository.albumDetail(rawId)
            ?: throw IllegalStateException("喜马拉雅专辑不存在或已下架：$rawId")
    }

    override suspend fun loadItem(itemId: String): PlayableItem {
        val rawId = XimalayaIds.rawId(itemId)
        return PlayableItem(
            id = XimalayaIds.itemId(rawId),
            collectionId = "",
            sourceType = SourceType.EXTERNAL_PLATFORM,
            title = "",
            audioUrl = repository.playUrl(rawId),
            platformItemId = rawId,
            publishedAt = null,
            durationMs = null,
            description = null,
            positionMs = 0L,
            listened = false,
            downloaded = false,
            favorited = false
        )
    }

    override suspend fun resolvePlaybackUrl(item: PlayableItem): String {
        val direct = item.audioUrl
        if (!direct.isNullOrBlank()) return direct
        val rawId = item.platformItemId ?: XimalayaIds.rawId(item.id)
        return repository.playUrl(rawId)
            ?: throw IllegalStateException("未能获取播放地址，可能是付费内容或已下架")
    }
}