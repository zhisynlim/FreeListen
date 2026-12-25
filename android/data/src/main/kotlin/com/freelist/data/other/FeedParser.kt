package com.freelist.data.other

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

/**
 * 轻量 RSS 2.0 / Atom 解析器（基于 XmlPullParser，不引入第三方库）。
 * 仅提取听书所需字段：标题、作者、封面、简介、条目音频地址、时长、发布时间。
 */
object FeedParser {

    data class ParsedFeed(
        val title: String,
        val author: String?,
        val coverUrl: String?,
        val description: String?,
        val items: List<ParsedItem>
    )

    data class ParsedItem(
        val guid: String?,
        val title: String,
        val audioUrl: String?,
        val link: String?,
        val durationMs: Long?,
        val publishedAt: Long?,
        val description: String?,
        val imageUrl: String?
    )

    private val LEAF_TAGS = setOf(
        "title", "description", "guid", "pubdate", "duration", "name", "url", "logo", "icon",
        "subtitle", "summary", "encoded", "published", "updated", "author", "managingeditor", "id"
    )

    private class ItemBuilder {
        var title: String? = null
        var guid: String? = null
        var audioUrl: String? = null
        var link: String? = null
        var durationMs: Long? = null
        var publishedAt: Long? = null
        var description: String? = null
        var imageUrl: String? = null

        fun build(): ParsedItem = ParsedItem(
            guid = guid,
            title = title.orEmpty(),
            audioUrl = audioUrl,
            link = link,
            durationMs = durationMs,
            publishedAt = publishedAt,
            description = description,
            imageUrl = imageUrl
        )
    }

    fun parse(xml: String): ParsedFeed? {
        val text = xml.trim().removePrefix("\uFEFF")
        if (text.isEmpty()) return null

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(StringReader(text))

        var feedTitle: String? = null
        var feedAuthor: String? = null
        var feedCover: String? = null
        var feedDescription: String? = null
        val items = mutableListOf<ParsedItem>()

        var item: ItemBuilder? = null
        var inImageBlock = false
        var inAuthorBlock = false
        var currentLeaf: String? = null
        val textBuffer = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val raw = parser.name ?: ""
                    val tag = localName(raw)
                    when {
                        raw.equals("item", true) || raw.equals("entry", true) -> {
                            item = ItemBuilder()
                            currentLeaf = null
                        }

                        raw.equals("image", true) -> {
                            inImageBlock = true
                            currentLeaf = null
                        }

                        raw.equals("author", true) && item == null -> {
                            inAuthorBlock = true
                            currentLeaf = raw
                            textBuffer.setLength(0)
                        }

                        raw.startsWith("itunes:", true) && tag == "image" -> {
                            val href = parser.getAttributeValue(null, "href")
                            if (!href.isNullOrBlank()) {
                                val target = item
                                if (target != null) {
                                    if (target.imageUrl == null) target.imageUrl = href
                                } else if (feedCover == null) {
                                    feedCover = href
                                }
                            }
                            currentLeaf = null
                        }

                        tag == "enclosure" -> {
                            val url = parser.getAttributeValue(null, "url")
                            val type = parser.getAttributeValue(null, "type")
                            val target = item
                            if (!url.isNullOrBlank() && target != null && (type.isNullOrBlank() || type.contains("audio", true) || target.audioUrl == null)) {
                                if (target.audioUrl == null) target.audioUrl = url
                            }
                            currentLeaf = null
                        }

                        raw.startsWith("media:", true) && tag == "content" -> {
                            val url = parser.getAttributeValue(null, "url")
                            item?.let { if (it.audioUrl == null && !url.isNullOrBlank()) it.audioUrl = url }
                            currentLeaf = null
                        }

                        tag == "link" -> {
                            val href = parser.getAttributeValue(null, "href")
                            val target = item
                            if (!href.isNullOrBlank() && target != null) {
                                val rel = parser.getAttributeValue(null, "rel")
                                if (target.audioUrl == null && (rel == null || rel.equals("enclosure", true))) {
                                    target.audioUrl = href
                                }
                                if (target.link == null) target.link = href
                            }
                            currentLeaf = null
                        }

                        tag in LEAF_TAGS -> {
                            currentLeaf = raw
                            textBuffer.setLength(0)
                        }

                        else -> currentLeaf = null
                    }
                }

                XmlPullParser.TEXT, XmlPullParser.CDSECT -> {
                    if (currentLeaf != null) textBuffer.append(parser.text ?: "")
                }

                XmlPullParser.END_TAG -> {
                    val raw = parser.name ?: ""
                    val tag = localName(raw)
                    when {
                        raw.equals("item", true) || raw.equals("entry", true) -> {
                            item?.let { items += it.build() }
                            item = null
                            currentLeaf = null
                        }

                        raw.equals("image", true) -> {
                            inImageBlock = false
                            currentLeaf = null
                        }

                        raw.equals("author", true) && currentLeaf == raw -> {
                            val value = textBuffer.toString().trim()
                            if (item == null && feedAuthor == null && value.isNotEmpty()) feedAuthor = value
                            inAuthorBlock = false
                            currentLeaf = null
                        }

                        currentLeaf != null && raw == currentLeaf -> {
                            val value = textBuffer.toString().trim()
                            if (value.isNotEmpty()) {
                                applyLeaf(tag, value, item, inImageBlock, inAuthorBlock,
                                    onFeedTitle = { if (feedTitle == null) feedTitle = it },
                                    onFeedAuthor = { if (feedAuthor == null) feedAuthor = it },
                                    onFeedCover = { if (feedCover == null) feedCover = it },
                                    onFeedDesc = { if (feedDescription == null) feedDescription = it })
                            }
                            currentLeaf = null
                        }
                    }
                }
            }
            event = parser.next()
        }

        if (feedTitle.isNullOrBlank() && items.isEmpty()) return null
        return ParsedFeed(
            title = feedTitle?.takeIf { it.isNotBlank() } ?: "未命名订阅源",
            author = feedAuthor?.takeIf { it.isNotBlank() },
            coverUrl = feedCover?.takeIf { it.startsWith("http") },
            description = feedDescription?.takeIf { it.isNotBlank() },
            items = items.filter { it.title.isNotBlank() || !it.audioUrl.isNullOrBlank() }
        )
    }

    private fun applyLeaf(
        tag: String,
        value: String,
        item: ItemBuilder?,
        inImageBlock: Boolean,
        inAuthorBlock: Boolean,
        onFeedTitle: (String) -> Unit,
        onFeedAuthor: (String) -> Unit,
        onFeedCover: (String) -> Unit,
        onFeedDesc: (String) -> Unit
    ) {
        if (item != null) {
            when (tag) {
                "title" -> if (item.title == null) item.title = cleanText(value)
                "guid", "id" -> if (item.guid == null) item.guid = value
                "duration" -> if (item.durationMs == null) item.durationMs = parseDurationMs(value)
                "pubdate", "published", "updated" -> if (item.publishedAt == null) item.publishedAt = parseDateMs(value)
                "description", "summary", "encoded" -> if (item.description == null) item.description = cleanHtml(value)
                "url" -> if (inImageBlock && item.imageUrl == null) item.imageUrl = value
            }
        } else {
            when (tag) {
                "title" -> if (!inImageBlock) onFeedTitle(cleanText(value))
                "description", "subtitle" -> onFeedDesc(cleanHtml(value))
                "name" -> if (inAuthorBlock) onFeedAuthor(value)
                "author", "managingeditor" -> onFeedAuthor(value)
                "url" -> if (inImageBlock) onFeedCover(value)
                "logo", "icon" -> onFeedCover(value)
            }
        }
    }

    private fun localName(raw: String): String = raw.substringAfter(':').lowercase(Locale.ROOT)

    fun cleanText(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim()

    fun cleanHtml(raw: String): String {
        val noTags = raw
            .replace(Regex("(?s)<script.*?</script>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("(?s)<style.*?</style>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
        val decoded = noTags
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.let { code -> String(Character.toChars(code)) } ?: ""
            }
        return cleanText(decoded)
    }

    fun parseDurationMs(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        if (value.contains(':')) {
            val parts = value.split(':').mapNotNull { it.trim().toLongOrNull() }
            if (parts.isEmpty()) return null
            var seconds = 0L
            parts.forEach { seconds = seconds * 60 + it }
            return seconds * 1000L
        }
        return value.toLongOrNull()?.takeIf { it > 0 }?.times(1000L)
    }

    private val DATE_PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yy HH:mm:ss Z",
        "dd MMM yyyy HH:mm:ss Z",
        "yyyy-MM-dd HH:mm:ss",
        "yyyy-MM-dd"
    )

    fun parseDateMs(raw: String): Long? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        runCatching { return OffsetDateTime.parse(value).toInstant().toEpochMilli() }
        runCatching { return Instant.parse(value).toEpochMilli() }
        for (pattern in DATE_PATTERNS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).parse(value)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}