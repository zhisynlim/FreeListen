package com.freelist.data.bilibili

import com.freelist.core.network.bilibili.BiliApi
import com.freelist.core.network.bilibili.BiliApiException
import com.freelist.core.network.bilibili.BiliChapterFactory
import com.freelist.core.network.bilibili.arr
import com.freelist.core.network.bilibili.obj
import com.freelist.core.network.bilibili.BiliVideo
import com.freelist.core.network.bilibili.BiliVideoFactory
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.BilibiliRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.JsonObject

/**
 * 哔哩哔哩内容源仓库实现：把网络层模型映射为领域模型。
 *
 * 仅筛选适合听书的内容（有声小说 / 评书 / 相声 / 广播剧 / 播客等），
 * 剔除剪辑、解说、漫画、动画等视频向噪音。
 */
@Singleton
class BilibiliRepositoryImpl @Inject constructor(
    private val api: BiliApi
) : BilibiliRepository {

    override suspend fun hotAudiobooks(): List<ContentCollection> {
        val raw = api.searchVideo(keyword = "有声小说", order = "click")
        return raw.mapNotNull { BiliVideoFactory.fromSearch(it) }
            .filter { isAudiobook(it, "有声小说") }
            .distinctBy { it.bvid }
            .map { it.toCollection() }
    }

    override suspend fun searchAudiobooks(keyword: String): List<ContentCollection> {
        val trimmed = keyword.trim()
        if (trimmed.isEmpty()) return emptyList()

        val primary = api.searchVideo(trimmed).mapNotNull { BiliVideoFactory.fromSearch(it) }
            .filter { isAudiobook(it, trimmed) }

        // 首搜不足 6 条且关键词本身不是有声词时，补搜「<关键词> 有声小说」合并去重
        val merged = if (primary.size < 6 && !AUDIO_WORDS.any { trimmed.contains(it) }) {
            val extra = api.searchVideo("$trimmed 有声小说")
                .mapNotNull { BiliVideoFactory.fromSearch(it) }
                .filter { isAudiobook(it, trimmed) }
            (primary + extra).distinctBy { it.bvid }
        } else {
            primary.distinctBy { it.bvid }
        }
        return merged.map { it.toCollection() }
    }

    override suspend fun collectionDetail(bvid: String): ContentCollection? {
        val body = api.view(bvid) ?: return null
        return BiliVideoFactory.fromView(body)?.toCollection()
    }

    override suspend fun chapters(bvid: String): List<PlayableItem> {
        // 详情接口响应里已带分P列表，优先复用；view 失败或无 pages 时再请求纯分P接口兜底
        val viewResult = runCatching { api.view(bvid) }
        val viewBody = viewResult.getOrNull()
        val meta = viewBody?.let { BiliVideoFactory.fromView(it) }

        // 单视频多 P：pages 数组
        val pagesChapters = viewBody?.arr("pages").orEmpty()
            .mapNotNull { (it as? JsonObject)?.let { o -> BiliChapterFactory.fromMap(o, bvid) } }

        // 合集（ugc_season）：跨多条稿件的分集，挂在 sections[].episodes[]
        val seasonChapters = viewBody?.obj("ugc_season")?.arr("sections").orEmpty()
            .flatMap { (it as? JsonObject)?.arr("episodes").orEmpty() }
            .mapNotNull { (it as? JsonObject)?.let { o -> BiliChapterFactory.fromSeasonEpisode(o) } }

        val raw = when {
            pagesChapters.isNotEmpty() && seasonChapters.isNotEmpty() ->
                (pagesChapters + seasonChapters).distinctBy { it.cid }
            pagesChapters.isNotEmpty() -> pagesChapters
            else -> seasonChapters
        }
        if (raw.isEmpty()) {
            // 两条接口都拿不到时，把 view 阶段的真实异常抛出来便于定位，否则给出统一提示
            val cause = viewResult.exceptionOrNull()
            if (cause is BiliApiException) throw cause
            throw BiliApiException("未获取到分集列表", -404)
        }
        return raw.map { chapter ->
            chapter.toPlayableItem(
                collectionTitle = meta?.title,
                author = meta?.author,
                coverUrl = chapter.picUrl ?: meta?.pic
            )
        }
    }

    override suspend fun playUrl(bvid: String, cid: String): String? =
        api.audioUrl(bvid, cid)

    // ---------------------------------------------------------------------
    // 筛选规则
    // ---------------------------------------------------------------------

    private fun isAudiobook(video: BiliVideo, query: String): Boolean {
        val title = video.title
        val desc = video.desc
        val tag = video.tag

        // 视频向噪音一律剔除
        if (NOISE_WORDS.any { title.contains(it) || desc.contains(it) }) return false

        // 标题含有声词，时长 ≥ 5 分钟
        if (AUDIO_WORDS.any { title.contains(it) } && video.durationSeconds >= 300) return true
        // 广播剧分区（typeid=195）且 ≥ 10 分钟
        if (video.typeid == 195 && video.durationSeconds >= 600) return true
        // 简介 / 标签含有声词，且为长内容（≥ 30 分钟）
        if (AUDIO_WORDS.any { desc.contains(it) || tag.contains(it) } && video.durationSeconds >= 1800) return true
        // 关键词本身是题材词且为长内容
        if (AUDIO_WORDS.any { query.contains(it) } && video.durationSeconds >= 1800) return true
        // 播客 / 电台类，≥ 10 分钟
        if (PODCAST_WORDS.any { title.contains(it) } && video.durationSeconds >= 600) return true
        return false
    }

    private fun BiliVideo.toCollection(): ContentCollection = ContentCollection(
        id = BiliIds.collectionId(bvid),
        sourceType = SourceType.EXTERNAL_PLATFORM,
        title = title.ifBlank { "未命名作品" },
        author = author.ifBlank { null },
        coverUrl = pic,
        description = desc.ifBlank { null },
        category = tag.ifBlank { null },
        updatedAt = pubdate.takeIf { it > 0 },
        itemCount = pages,
        platformRef = PlatformRef(BiliIds.PLATFORM, bvid),
        isFinished = null,
        isPaid = false
    )

    private fun com.freelist.core.network.bilibili.BiliChapter.toPlayableItem(
        collectionTitle: String?,
        author: String?,
        coverUrl: String?
    ): PlayableItem = PlayableItem(
        id = BiliIds.itemId(cid.toString()),
        collectionId = BiliIds.collectionId(bvid),
        sourceType = SourceType.EXTERNAL_PLATFORM,
        title = title.ifBlank { "第 $cid 集" },
        audioUrl = null,
        platformItemId = cid.toString(),
        publishedAt = null,
        durationMs = durationSeconds.takeIf { it > 0 }?.times(1000L),
        description = null,
        positionMs = 0L,
        listened = false,
        downloaded = false,
        favorited = false,
        collectionTitle = collectionTitle,
        author = author,
        coverUrl = coverUrl
    )

    private companion object {
        val AUDIO_WORDS = listOf(
            "有声小说", "有声书", "有声剧", "有声读物", "有声", "听书", "评书", "相声",
            "广播剧", "演播", "朗读", "诵读", "长书", "连播", "说书", "单口", "播讲",
            "多人剧", "小说剧"
        )

        val PODCAST_WORDS = listOf("播客", "电台", "对谈", "访谈", "脱口秀", "圆桌", "茶话会")

        val NOISE_WORDS = listOf(
            "一口气看完", "漫推", "漫画", "解说", "讲解", "解读", "动画", "鬼畜", "混剪",
            "沙雕", "速看", "reaction", "预告", "游戏实况", "配音秀"
        )
    }
}
