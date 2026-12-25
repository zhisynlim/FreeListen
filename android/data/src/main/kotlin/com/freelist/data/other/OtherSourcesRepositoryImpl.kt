package com.freelist.data.other

import com.freelist.common.AppError
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.database.dao.RssDao
import com.freelist.database.entity.RssFeedEntity
import com.freelist.database.entity.RssItemEntity
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.RssFeed
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.OtherSourcesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OtherSourcesRepositoryImpl @Inject constructor(
    private val rssDao: RssDao,
    private val client: OkHttpClient,
    private val json: Json
) : OtherSourcesRepository {

    override fun observeFeeds(): Flow<List<RssFeed>> =
        combine(rssDao.observeFeeds(), rssDao.observeAllItems()) { feeds, items ->
            val counts = items.groupingBy { it.feedId }.eachCount()
            feeds.map { it.toDomain(itemCount = counts[it.id] ?: 0) }
        }

    override suspend fun addFeed(url: String): Result<RssFeed> = addFeedInternal(url, pluginName = null)

    private suspend fun addFeedInternal(url: String, pluginName: String?): Result<RssFeed> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(url)
        if (normalized == null) return@withContext Result.Failure(AppError.Remote("请输入有效的 RSS / Atom 链接"))
        try {
            val parsed = fetchAndParse(normalized)
            val existing = rssDao.getFeedByUrl(normalized)
            val id = existing?.id ?: UUID.nameUUIDFromBytes(normalized.toByteArray()).toString()
            val now = System.currentTimeMillis()
            val entity = RssFeedEntity(
                id = id,
                url = normalized,
                title = parsed.title,
                author = parsed.author ?: existing?.author,
                coverUrl = parsed.coverUrl ?: existing?.coverUrl,
                description = parsed.description ?: existing?.description,
                pluginName = pluginName ?: existing?.pluginName,
                addedAt = existing?.addedAt ?: now,
                updatedAt = now
            )
            rssDao.upsertFeed(entity)
            rssDao.deleteItemsByFeed(id)
            val items = parsed.items.take(MAX_ITEMS).mapIndexed { index, item ->
                RssItemEntity(
                    id = stableItemId(id, item.guid, item.audioUrl, item.link, item.title, index),
                    feedId = id,
                    title = item.title.ifBlank { "第 ${index + 1} 集" },
                    audioUrl = item.audioUrl,
                    link = item.link,
                    durationMs = item.durationMs,
                    publishedAt = item.publishedAt,
                    description = item.description
                )
            }
            if (items.isNotEmpty()) rssDao.upsertItems(items)
            Result.Success(entity.toDomain(itemCount = items.size))
        } catch (t: Throwable) {
            Result.Failure(AppError.Remote("抓取订阅源失败：${t.message ?: "网络异常"}"))
        }
    }

    override suspend fun importOpml(content: String): Result<Int> = withContext(Dispatchers.IO) {
        val urls = try {
            parseOpmlUrls(content)
        } catch (t: Throwable) {
            return@withContext Result.Failure(AppError.Remote("OPML 解析失败：${t.message ?: "文件格式不正确"}"))
        }
        if (urls.isEmpty()) {
            return@withContext Result.Failure(AppError.Remote("未在 OPML 中找到 RSS 订阅地址（xmlUrl）"))
        }
        var success = 0
        var lastError: String? = null
        for (url in urls) {
            when (val r = addFeedInternal(url, pluginName = "OPML")) {
                is Result.Success -> success++
                is Result.Failure -> lastError = r.error.displayMessage()
            }
        }
        if (success == 0) {
            Result.Failure(AppError.Remote("共 ${urls.size} 个订阅，全部导入失败：${lastError ?: "网络异常"}"))
        } else {
            Result.Success(success)
        }
    }

    override suspend fun importPlugin(content: String): Result<Int> = withContext(Dispatchers.IO) {
        val name: String
        val entries: List<Pair<String, String>>
        try {
            val root = json.parseToJsonElement(content).jsonObject
            name = root["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: "导入插件"
            val feedsArray = root["feeds"]?.jsonArray ?: JsonArray(emptyList())
            val list = mutableListOf<Pair<String, String>>()
            for (element in feedsArray) {
                when (element) {
                    is JsonPrimitive -> element.content.takeIf { it.isNotBlank() }?.let { list += it to name }
                    is JsonObject -> {
                        val url = (element["url"] ?: element["xmlUrl"])?.jsonPrimitive?.content
                        val title = element["title"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
                        if (!url.isNullOrBlank()) list += url to (title ?: name)
                    }

                    else -> Unit
                }
            }
            entries = list
        } catch (t: Throwable) {
            return@withContext Result.Failure(
                AppError.Remote("插件文件格式不正确，应为 JSON：{\"name\": \"...\", \"feeds\": [\"RSS 链接\"]}")
            )
        }
        if (entries.isEmpty()) {
            return@withContext Result.Failure(AppError.Remote("插件文件中没有可用的订阅源（feeds）"))
        }
        var success = 0
        var lastError: String? = null
        for ((url, plugin) in entries) {
            when (val r = addFeedInternal(url, pluginName = plugin)) {
                is Result.Success -> success++
                is Result.Failure -> lastError = r.error.displayMessage()
            }
        }
        if (success == 0) {
            Result.Failure(AppError.Remote("插件内订阅全部导入失败：${lastError ?: "网络异常"}"))
        } else {
            Result.Success(success)
        }
    }

    override suspend fun removeFeed(id: String) {
        rssDao.deleteFeed(id)
    }

    override suspend fun refreshFeed(id: String): Result<RssFeed> = withContext(Dispatchers.IO) {
        val existing = rssDao.getFeedById(id)
            ?: return@withContext Result.Failure(AppError.Remote("订阅源不存在"))
        addFeedInternal(existing.url, pluginName = existing.pluginName)
    }

    override suspend fun search(keyword: String): List<ContentCollection> {
        val kw = keyword.trim()
        if (kw.isEmpty()) {
            val countMap = rssDao.getAllItems().groupingBy { it.feedId }.eachCount()
            return rssDao.getFeeds().map { it.toCollection(countMap[it.id] ?: 0) }
        }
        return rssDao.getFeeds()
            .filter { it.title.contains(kw, true) || it.author?.contains(kw, true) == true || it.description?.contains(kw, true) == true }
            .map { it.toCollection(itemCount = rssDao.getItems(it.id).size) }
    }

    override suspend fun feedDetail(feedId: String): ContentCollection? {
        val entity = rssDao.getFeedById(feedId) ?: return null
        return entity.toCollection(itemCount = rssDao.getItems(feedId).size)
    }

    override suspend fun feedItems(feedId: String): List<PlayableItem> {
        val feed = rssDao.getFeedById(feedId) ?: return emptyList()
        return rssDao.getItems(feedId).map { it.toPlayable(feed) }
    }

    // ---------------------------------------------------------------------

    private fun fetchAndParse(url: String): FeedParser.ParsedFeed {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) FreeListening RSS Reader")
            .header("Accept", "application/rss+xml, application/atom+xml, application/xml, text/xml, */*")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body?.string().orEmpty()
            return FeedParser.parse(body) ?: throw IllegalStateException("不是有效的 RSS / Atom 内容")
        }
    }

    private fun parseOpmlUrls(content: String): List<String> {
        val text = content.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return emptyList()
        val parser = android.util.Xml.newPullParser()
        parser.setFeature(org.xmlpull.v1.XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(java.io.StringReader(text))
        val urls = LinkedHashSet<String>()
        var event = parser.eventType
        while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
            if (event == org.xmlpull.v1.XmlPullParser.START_TAG && (parser.name ?: "").equals("outline", true)) {
                val url = parser.getAttributeValue(null, "xmlUrl")
                    ?: parser.getAttributeValue(null, "xmlurl")
                    ?: parser.getAttributeValue(null, "XMLURL")
                if (!url.isNullOrBlank()) urls += url.trim()
            }
            event = parser.next()
        }
        return urls.toList()
    }

    private fun normalizeUrl(raw: String): String? {
        var url = raw.trim()
        if (url.isEmpty()) return null
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            url = "https://$url"
        }
        return url
    }

    private fun stableItemId(feedId: String, guid: String?, audioUrl: String?, link: String?, title: String, index: Int): String {
        val key = guid?.takeIf { it.isNotBlank() }
            ?: audioUrl?.takeIf { it.isNotBlank() }
            ?: link?.takeIf { it.isNotBlank() }
            ?: "$title#$index"
        val hash = UUID.nameUUIDFromBytes("$feedId|$key".toByteArray()).toString()
        return "rss:$hash"
    }

    private fun RssFeedEntity.toDomain(itemCount: Int): RssFeed = RssFeed(
        id = id,
        url = url,
        title = title,
        author = author,
        coverUrl = coverUrl,
        description = description,
        itemCount = itemCount,
        updatedAt = updatedAt,
        pluginName = pluginName
    )

    private fun RssFeedEntity.toCollection(itemCount: Int): ContentCollection = ContentCollection(
        id = collectionId(this.id),
        sourceType = SourceType.RSS,
        title = title,
        author = author,
        coverUrl = coverUrl,
        description = description,
        category = pluginName ?: "RSS",
        updatedAt = updatedAt,
        itemCount = itemCount,
        platformRef = PlatformRef(PLATFORM_KEY, id)
    )

    private fun RssItemEntity.toPlayable(feed: RssFeedEntity): PlayableItem = PlayableItem(
        id = id,
        collectionId = collectionId(feed.id),
        sourceType = SourceType.RSS,
        title = title,
        audioUrl = audioUrl,
        platformItemId = id,
        publishedAt = publishedAt,
        durationMs = durationMs,
        description = description,
        positionMs = 0L,
        listened = false,
        downloaded = false,
        favorited = false,
        collectionTitle = feed.title,
        author = feed.author,
        coverUrl = feed.coverUrl
    )

    companion object {
        const val PLATFORM_KEY = "rss"
        private const val MAX_ITEMS = 300
        fun collectionId(feedId: String): String = "rss:$feedId"
    }
}