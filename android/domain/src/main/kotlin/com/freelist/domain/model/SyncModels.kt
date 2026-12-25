package com.freelist.domain.model

/** 坚果云（WebDAV）同步配置 */
data class SyncConfig(
    val server: String = "https://dav.jianguoyun.com/dav",
    val username: String = "",
    val appPassword: String = "",
    val remoteDir: String = "FreeListening"
) {
    val configured: Boolean get() = username.isNotBlank() && appPassword.isNotBlank()
}

/** 一次云同步的摘要 */
data class SyncSummary(
    val collections: Int = 0,
    val items: Int = 0,
    val progress: Int = 0,
    val bookmarks: Int = 0,
    val feeds: Int = 0,
    val accounts: Int = 0,
    val syncedAt: Long = System.currentTimeMillis(),
    val remotePath: String = ""
)

/** 导入的 RSS / OPML / 插件 内容源 */
data class RssFeed(
    val id: String,
    val url: String,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val description: String?,
    val itemCount: Int,
    val updatedAt: Long,
    val pluginName: String? = null
)