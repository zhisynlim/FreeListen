package com.freelist.data.other

import com.freelist.common.AppError
import com.freelist.common.Result
import com.freelist.common.displayMessage
import com.freelist.database.dao.RssDao
import com.freelist.database.entity.RssFeedEntity
import com.freelist.database.entity.RssItemEntity
import com.freelist.data.plugin.PluginBook
import com.freelist.data.plugin.PluginManager
import com.freelist.data.plugin.jsErrorMessage
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.InstalledPlugin
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.RssFeed
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.OtherSourcesRepository
import com.freelist.domain.repository.ResolvedAudio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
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
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OtherSourcesRepositoryImpl @Inject constructor(
    private val rssDao: RssDao,
    private val client: OkHttpClient,
    private val json: Json,
    private val pluginManager: PluginManager
) : OtherSourcesRepository {

    private val pluginBookCache = ConcurrentHashMap<String, PluginBook>()
    @Volatile
    private var hotPluginCache: Pair<Long, List<PluginBook>>? = null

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
        val rssResults = rssDao.getFeeds()
            .filter { it.title.contains(kw, true) || it.author?.contains(kw, true) == true || it.description?.contains(kw, true) == true }
            .map { it.toCollection(itemCount = rssDao.getItems(it.id).size) }
        val pluginResults = runCatching { pluginManager.searchAll(kw) }
            .onFailure { Timber.tag("Plugin").w(it, "插件搜索失败") }
            .getOrDefault(emptyList())
            .map { it.toPluginCollection() }
        return (rssResults + pluginResults).distinctBy { it.id }
    }

    override suspend fun feedDetail(feedId: String): ContentCollection? {
        val pluginKey = pluginBookKeyOf(feedId)
        if (pluginKey != null) {
            val parsed = decodePluginBookKey(pluginKey) ?: return null
            val (sourceId, bookUrl, keyTitle) = parsed
            val cached = pluginBookCache[pluginKey]
            return withContext(Dispatchers.IO) {
                val detail = runCatching {
                    pluginManager.bookDetail(sourceId, bookUrl, loadEpisodes = false, loadFullPages = false)
                }.onFailure { Timber.tag("Plugin").w(it, "插件详情加载失败：%s", jsErrorMessage(it)) }.getOrNull()
                val info = pluginManager.sources().firstOrNull { it.id == sourceId }
                val fallback = cached
                ContentCollection(
                    id = collectionId(feedId),
                    sourceType = SourceType.RSS,
                    title = detail?.title?.takeIf { it.isNotBlank() } ?: fallback?.title?.takeIf { it.isNotBlank() } ?: keyTitle?.takeIf { it.isNotBlank() } ?: "插件听书",
                    author = detail?.author ?: fallback?.author,
                    coverUrl = detail?.coverUrl ?: fallback?.coverUrl,
                    description = detail?.intro ?: fallback?.intro,
                    category = listOfNotNull(info?.pluginName, info?.name ?: fallback?.sourceName)
                        .distinct().joinToString(" · ").ifBlank { "插件源" },
                    updatedAt = null,
                    itemCount = 0,
                    platformRef = PlatformRef(PLATFORM_KEY, feedId),
                    isFinished = detail?.status?.let { it.contains("完结") || it.contains("完本") },
                    isPaid = detail?.status?.let { if (it.contains("付费") || it.contains("会员")) true else null }
                )
            }
        }
        val entity = rssDao.getFeedById(feedId) ?: return null
        return entity.toCollection(itemCount = rssDao.getItems(feedId).size)
    }

    override suspend fun feedItems(feedId: String): List<PlayableItem> {
        val pluginKey = pluginBookKeyOf(feedId)
        if (pluginKey != null) {
            val (sourceId, bookUrl, keyTitle) = decodePluginBookKey(pluginKey) ?: return emptyList()
            return withContext(Dispatchers.IO) {
                val info = pluginManager.sources().firstOrNull { it.id == sourceId }
                val cached = pluginBookCache[pluginKey]
                val detail = runCatching {
                    pluginManager.bookDetail(
                        sourceId = sourceId,
                        bookUrl = bookUrl,
                        loadEpisodes = true,
                        loadFullPages = info?.multipleEpisodePages == true
                    )
                }.onFailure { Timber.tag("Plugin").w(it, "插件章节加载失败：%s", jsErrorMessage(it)) }.getOrNull()
                    ?: return@withContext emptyList()
                val cid = collectionId(feedId)
                val collectionTitle = detail.title?.takeIf { it.isNotBlank() } ?: cached?.title ?: keyTitle?.takeIf { it.isNotBlank() } ?: info?.name ?: "插件内容"
                val author = detail.author ?: cached?.author
                val cover = detail.coverUrl ?: cached?.coverUrl
                detail.episodes.mapIndexed { index, ep ->
                    val hash = md5Hex("$sourceId|${ep.url}")
                    PlayableItem(
                        id = "plugin:$sourceId:$hash",
                        collectionId = cid,
                        sourceType = SourceType.RSS,
                        title = ep.title.ifBlank { "第 ${index + 1} 集" },
                        audioUrl = null,
                        platformItemId = ep.url,
                        publishedAt = null,
                        durationMs = null,
                        description = if (ep.isFree) null else "可能需要会员或购买",
                        positionMs = 0L,
                        listened = false,
                        downloaded = false,
                        favorited = false,
                        collectionTitle = collectionTitle,
                        author = author,
                        coverUrl = cover
                    )
                }
            }
        }
        val feed = rssDao.getFeedById(feedId) ?: return emptyList()
        return rssDao.getItems(feedId).map { it.toPlayable(feed) }
    }

    // ---------------------------------------------------------------- JS 插件包

    override fun observePlugins(): Flow<List<InstalledPlugin>> =
        pluginManager.plugins.onStart {
            withContext(Dispatchers.IO) { pluginManager.ensureLoaded() }
        }

    override suspend fun importPluginZip(bytes: ByteArray, fallbackName: String?): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (PluginManager.isZipBytes(bytes)) {
                    val installed = pluginManager.installZip(bytes, fallbackName)
                    hotPluginCache = null
                    pluginInstalledResult(installed)
                } else {
                    val text = String(bytes, Charsets.UTF_8)
                    when (val r = importPlugin(text)) {
                        is Result.Success -> Result.Success("已导入插件订阅 ${r.data} 个")
                        is Result.Failure -> r
                    }
                }
            } catch (t: Throwable) {
                Result.Failure(AppError.Remote("导入插件失败：${t.message ?: "插件格式不正确"}"))
            }
        }

    private fun pluginInstalledResult(installed: InstalledPlugin): Result<String> =
        Result.Success("已导入插件「${installed.name}」v${installed.version}，共 ${installed.sourceCount} 个听书源")

    override suspend fun importPluginUrl(url: String): Result<String> = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(url)
            ?: return@withContext Result.Failure(AppError.Remote("请输入有效的插件链接"))
        try {
            val request = Request.Builder()
                .url(normalized)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                )
                .get()
                .build()
            val downloadClient = client.newBuilder()
                .followRedirects(true)
                .followSslRedirects(true)
                .callTimeout(60, TimeUnit.SECONDS)
                .build()
            val bytes = downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IllegalStateException("下载失败（HTTP ${response.code}）")
                response.body?.bytes() ?: throw IllegalStateException("下载内容为空")
            }
            if (bytes.size > 12 * 1024 * 1024) {
                return@withContext Result.Failure(AppError.Remote("导入插件失败：插件包超过 12MB"))
            }
            val fallbackName = normalized.substringBefore('?').substringAfterLast('/').ifBlank { null }
            if (PluginManager.isZipBytes(bytes)) {
                val installed = pluginManager.installZip(bytes, fallbackName)
                hotPluginCache = null
                pluginInstalledResult(installed)
            } else {
                val text = String(bytes, Charsets.UTF_8)
                when (val r = importPlugin(text)) {
                    is Result.Success -> Result.Success("已导入插件订阅 ${r.data} 个")
                    is Result.Failure -> r
                }
            }
        } catch (t: Throwable) {
            Result.Failure(AppError.Remote("导入插件失败：${t.message ?: "网络异常或文件格式不正确"}"))
        }
    }

    override suspend fun removePlugin(pluginId: String) {
        withContext(Dispatchers.IO) { pluginManager.uninstall(pluginId) }
        hotPluginCache = null
        pluginBookCache.clear()
    }

    override suspend fun hotCollections(): List<ContentCollection> = withContext(Dispatchers.IO) {
        val rss = rssDao.getFeeds().map { it.toCollection(rssDao.getItems(it.id).size) }
        val now = System.currentTimeMillis()
        val cached = hotPluginCache
        val pluginBooks = if (cached != null && now - cached.first < HOT_CACHE_TTL_MS) {
            cached.second
        } else {
            val fresh = runCatching { pluginManager.browseHot(limitSources = 8, perSource = 8) }
                .onFailure { Timber.tag("Plugin").w(it, "插件分类浏览失败") }
                .getOrDefault(emptyList())
            hotPluginCache = now to fresh
            fresh
        }
        if (pluginBooks.isNotEmpty()) {
            rss + pluginBooks.map { it.toPluginCollection() }.distinctBy { it.id }
        } else {
            rss
        }
    }

    override suspend fun resolveAudio(item: PlayableItem): ResolvedAudio? {
        if (!item.id.startsWith("plugin:")) return null
        val key = item.collectionId.removePrefix(COLLECTION_PREFIX)
        val sourceId = pluginSourceId(pluginBookKeyOf(key)) ?: return null
        val episodeUrl = item.platformItemId?.takeIf { it.isNotBlank() } ?: return null
        return runCatching { pluginManager.resolveAudio(sourceId, episodeUrl) }
            .onFailure { Timber.tag("Plugin").w(it, "插件音频解析失败：%s", jsErrorMessage(it)) }
            .getOrNull()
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

    private fun PluginBook.toPluginCollection(): ContentCollection {
        val key = encodePluginBookKey(sourceId, bookUrl, title)
        pluginBookCache[key] = this
        return ContentCollection(
            id = collectionId(key),
            sourceType = SourceType.RSS,
            title = title,
            author = author,
            coverUrl = coverUrl,
            description = intro,
            category = "$pluginName · $sourceName",
            updatedAt = null,
            itemCount = 0,
            platformRef = PlatformRef(PLATFORM_KEY, key)
        )
    }

    private fun encodePluginBookKey(sourceId: String, bookUrl: String, title: String = ""): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val encodedUrl = enc.encodeToString(bookUrl.toByteArray(Charsets.UTF_8))
        val suffix = if (title.isBlank()) "" else ":" + enc.encodeToString(title.toByteArray(Charsets.UTF_8))
        return "$PLUGIN_BOOK_PREFIX$sourceId:$encodedUrl$suffix"
    }

    private fun decodePluginBookKey(pluginKey: String): Triple<String, String, String?>? {
        val rest = pluginKey.removePrefix(PLUGIN_BOOK_PREFIX)
        val sep = rest.indexOf(':')
        if (sep <= 0 || sep >= rest.lastIndex) return null
        val sourceId = rest.substring(0, sep)
        val tail = rest.substring(sep + 1)
        val titleSep = tail.indexOf(':')
        val encoded = if (titleSep >= 0) tail.substring(0, titleSep) else tail
        val encodedTitle = if (titleSep >= 0 && titleSep < tail.lastIndex) tail.substring(titleSep + 1) else null
        val decoder = Base64.getUrlDecoder()
        val bookUrl = runCatching { String(decoder.decode(encoded), Charsets.UTF_8) }.getOrNull() ?: return null
        val title = encodedTitle?.let { runCatching { String(decoder.decode(it), Charsets.UTF_8) }.getOrNull() }
        return Triple(sourceId, bookUrl, title)
    }

    /** 把发现页传入的 feedId（rss: 前缀已剥离）转换成插件书籍 key；普通 RSS 返回 null */
    private fun pluginBookKeyOf(feedId: String): String? =
        feedId.takeIf { it.startsWith(PLUGIN_BOOK_PREFIX) }

    private fun pluginSourceId(pluginKey: String?): String? {
        if (pluginKey == null) return null
        val rest = pluginKey.removePrefix(PLUGIN_BOOK_PREFIX)
        val sep = rest.indexOf(':')
        return if (sep > 0) rest.substring(0, sep) else null
    }

    private fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val PLATFORM_KEY = "rss"
        private const val COLLECTION_PREFIX = "rss:"
        private const val PLUGIN_BOOK_PREFIX = "pluginbook:"
        private const val HOT_CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_ITEMS = 300
        fun collectionId(feedId: String): String = "rss:$feedId"
    }
}