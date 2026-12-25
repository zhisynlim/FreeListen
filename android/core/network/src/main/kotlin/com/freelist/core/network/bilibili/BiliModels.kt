package com.freelist.core.network.bilibili

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** 一条 B 站视频（在听书语境下对应一个有声合集 / 专辑） */
data class BiliVideo(
    val bvid: String,
    val aid: Long,
    val title: String,
    val pic: String?,
    val pages: Int,
    val durationSeconds: Int,
    val author: String,
    val mid: Long,
    val play: Long,
    val pubdate: Long,
    val desc: String,
    val typeid: Int,
    val tag: String
)

/** 一个分P（章节） */
data class BiliChapter(
    val cid: Long,
    val bvid: String,
    val title: String,
    val durationSeconds: Int,
    val picUrl: String? = null
)

/** 一条 DASH 音频轨 */
data class BiliAudioTrack(
    val id: Int,
    val baseUrl: String,
    val backupUrls: List<String>,
    val bandwidth: Int,
    val codecs: String
)

/** 取流结果 */
data class BiliAudio(
    val tracks: List<BiliAudioTrack>,
    val flac: BiliAudioTrack?,
    val dolby: BiliAudioTrack?
) {
    /** 优先无损 / 杜比，其次按带宽降序取最高码率 */
    fun pickPreferred(): BiliAudioTrack? {
        flac?.takeIf { it.baseUrl.isNotBlank() }?.let { return it }
        dolby?.takeIf { it.baseUrl.isNotBlank() }?.let { return it }
        return tracks.sortedByDescending { it.bandwidth }.firstOrNull { it.baseUrl.isNotBlank() }
    }

    /**
     * 匿名播放候选地址：AAC 轨最稳定，按带宽降序优先；无损/杜比兜底。
     * 参考 abts：把 http 地址升级为 https，并带上一轨的全部备用 CDN 地址。
     */
    fun pickPreferredCandidates(): List<String> {
        val result = LinkedHashSet<String>()
        fun add(track: BiliAudioTrack?) {
            track ?: return
            normalizeMediaUrl(track.baseUrl)?.let(result::add)
            track.backupUrls.forEach { url -> normalizeMediaUrl(url)?.let(result::add) }
        }
        tracks.sortedByDescending { it.bandwidth }.forEach(::add)
        add(flac)
        add(dolby)
        return result.filter { it.isNotBlank() }
    }

    private fun normalizeMediaUrl(raw: String): String? {
        val value = raw.trim()
        if (value.isEmpty()) return null
        return when {
            value.startsWith("//") -> "https:$value"
            value.startsWith("http://") -> "https://${value.substring(7)}"
            else -> value
        }
    }
}

object BiliVideoFactory {

    fun fromSearch(o: JsonObject): BiliVideo? {
        val bvid = o.str("bvid") ?: return null
        return BiliVideo(
            bvid = bvid,
            aid = o.long("aid") ?: 0L,
            title = cleanTitle(o.str("title") ?: ""),
            pic = normalizePic(o.str("pic")),
            pages = o.int("videos") ?: 1,
            durationSeconds = parseDurationSeconds(o["duration"]),
            author = o.str("author") ?: "",
            mid = o.long("mid") ?: 0L,
            play = o.long("play") ?: 0L,
            pubdate = o.long("pubdate") ?: 0L,
            desc = o.str("description") ?: "",
            typeid = o.int("typeid") ?: 0,
            tag = o.str("tag") ?: ""
        )
    }

    fun fromView(o: JsonObject): BiliVideo? {
        // 兼容直接传入完整响应（{code, data}）或已解包的 data 节点
        val data = o.obj("data") ?: o
        val bvid = data.str("bvid") ?: return null
        val owner = data.obj("owner")
        val stat = data.obj("stat")
        val pages = data.arr("pages")
        return BiliVideo(
            bvid = bvid,
            aid = data.long("aid") ?: 0L,
            title = cleanTitle(data.str("title") ?: ""),
            pic = normalizePic(data.str("pic")),
            pages = if (pages.isEmpty()) 1 else pages.size,
            durationSeconds = data.int("duration") ?: 0,
            author = owner?.str("name") ?: "",
            mid = owner?.long("mid") ?: 0L,
            play = stat?.long("view") ?: 0L,
            pubdate = data.long("pubdate") ?: 0L,
            desc = data.str("desc") ?: "",
            typeid = data.int("tid") ?: 0,
            tag = ""
        )
    }
}

object BiliChapterFactory {
    fun fromMap(o: JsonObject, bvid: String): BiliChapter? {
        val cid = o.long("cid") ?: return null
        return BiliChapter(
            cid = cid,
            bvid = bvid,
            title = cleanTitle(o.str("title") ?: o.str("part") ?: "第 ${cid} 集"),
            durationSeconds = o.int("duration") ?: 0
        )
    }

    /** 合集（ugc_season）小节条目：cid/bvid/title 在顶层，封面与时长挂在 arc 节点 */
    fun fromSeasonEpisode(o: JsonObject): BiliChapter? {
        val cid = o.long("cid") ?: return null
        val bvid = o.str("bvid") ?: return null
        val arc = o.obj("arc")
        return BiliChapter(
            cid = cid,
            bvid = bvid,
            title = cleanTitle(o.str("title") ?: arc?.str("title") ?: "第 ${cid} 集"),
            durationSeconds = arc?.int("duration") ?: 0,
            picUrl = normalizePic(arc?.str("pic"))
        )
    }
}

object BiliAudioFactory {
    fun fromMap(o: JsonObject): BiliAudio {
        val dash = o.obj("dash")
        val audio = dash?.arr("audio").orEmpty().mapNotNull { it.asObject?.let(::parseTrack) }
        val flac = dash?.obj("flac")?.obj("audio")?.let(::parseTrack)
        val dolbyArr = dash?.obj("dolby")?.arr("audio").orEmpty()
        val dolby = dolbyArr.firstOrNull()?.asObject?.let(::parseTrack)
        return BiliAudio(tracks = audio, flac = flac, dolby = dolby)
    }

    private fun parseTrack(o: JsonObject): BiliAudioTrack? {
        val baseUrl = o.str("baseUrl") ?: o.str("base_url") ?: return null
        return BiliAudioTrack(
            id = o.int("id") ?: 0,
            baseUrl = baseUrl,
            backupUrls = o.arr("backup_url").mapNotNull { (it as? JsonPrimitive)?.content },
            bandwidth = o.int("bandwidth") ?: 0,
            codecs = o.str("codecs") ?: ""
        )
    }
}

fun cleanTitle(raw: String): String =
    raw.replace("<em class=\"keyword\">", "")
        .replace("</em>", "")
        .trim()

fun normalizePic(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val value = raw.trim()
    return when {
        value.startsWith("//") -> "https:$value"
        value.startsWith("http://") -> "https://${value.substring(7)}"
        else -> value
    }
}

fun parseDurationSeconds(node: kotlinx.serialization.json.JsonElement?): Int {
    if (node == null) return 0
    val primitive = node as? JsonPrimitive ?: return 0
    val s = primitive.content.trim()
    if (s.isEmpty()) return 0
    val parts = s.split(':')
    if (parts.size >= 2) {
        var total = 0
        for (p in parts) total = total * 60 + (p.trim().toIntOrNull() ?: 0)
        return total
    }
    return s.toIntOrNull() ?: 0
}

// ---- JsonObject 取值辅助 ----

fun JsonObject.str(key: String): String? {
    val primitive = this[key] as? JsonPrimitive ?: return null
    val content = primitive.content
    return content.takeIf { it.isNotBlank() && it != "null" }
}

fun JsonObject.long(key: String): Long? = str(key)?.toLongOrNull()

fun JsonObject.int(key: String): Int? = str(key)?.toIntOrNull()

fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arr(key: String): List<kotlinx.serialization.json.JsonElement> =
    (this[key] as? JsonArray)?.orEmpty().orEmpty()

private val kotlinx.serialization.json.JsonElement.asObject: JsonObject?
    get() = this as? JsonObject
