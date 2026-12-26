package com.freelist.domain.repository

import com.freelist.common.Result
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.InstalledPlugin
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.RssFeed
import kotlinx.coroutines.flow.Flow

/**
 * 「其他来源」仓库：RSS / OPML / 插件导入的内容源。
 * 在发现页作为与喜马拉雅、哔哩哔哩并列的「其他来源」内容源展示。
 */
interface OtherSourcesRepository {

    fun observeFeeds(): Flow<List<RssFeed>>

    /** 添加单个 RSS / Atom 链接（立即抓取并入库） */
    suspend fun addFeed(url: String): Result<RssFeed>

    /** 导入 OPML 文件内容，返回成功导入的订阅数 */
    suspend fun importOpml(content: String): Result<Int>

    /** 导入插件描述文件（JSON：{"name": "...", "feeds": ["url", ...]}），返回成功导入的订阅数 */
    suspend fun importPlugin(content: String): Result<Int>

    suspend fun removeFeed(id: String)

    /** 重新抓取某个订阅源 */
    suspend fun refreshFeed(id: String): Result<RssFeed>

    /** 在当前导入的订阅源中搜索 */
    suspend fun search(keyword: String): List<ContentCollection>

    suspend fun feedDetail(feedId: String): ContentCollection?

    suspend fun feedItems(feedId: String): List<PlayableItem>

    // ---------------------------------------------------------------- JS 插件包（ShunSources）

    /** 已安装的插件包列表 */
    fun observePlugins(): Flow<List<InstalledPlugin>>

    /** 导入 ZIP 插件包（manifest.json + JS 脚本）；非 ZIP 文本按旧 JSON feeds 插件处理 */
    suspend fun importPluginZip(bytes: ByteArray, fallbackName: String? = null): Result<String>

    /** 从网址下载并导入插件（ZIP 或旧 JSON feeds） */
    suspend fun importPluginUrl(url: String): Result<String>

    suspend fun removePlugin(pluginId: String)

    /** 发现页「其他来源」首屏合集（RSS 订阅 + 插件源分类首屏书籍） */
    suspend fun hotCollections(): List<ContentCollection>

    /** 解析插件章节的音频地址与请求头 */
    suspend fun resolveAudio(item: PlayableItem): ResolvedAudio?
}