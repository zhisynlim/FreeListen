package com.freelist.domain.model

/** 内容来源类型 */
enum class SourceType { RSS, LOCAL, EXTERNAL_PLATFORM }

/** 外部平台标识（发现页可切换的内容源；OTHER = RSS / OPML / 插件等「其他来源」） */
enum class SourcePlatform { XIMALAYA, BILIBILI, OTHER }

/** 可播放条目类型 */
enum class ItemType { EPISODE, CHAPTER }

/** 外部平台标识 */
data class PlatformRef(
    val platform: String,
    val platformId: String
)

/** 书架自定义分组 */
data class ShelfGroup(
    val id: String,
    val name: String,
    val sortOrder: Int
)

/**
 * 专辑 / 书籍的统一抽象，与来源解耦。
 * 业务层只认该模型，RSS / 本地 / 外部平台差异由 data 层适配器抹平。
 */
data class ContentCollection(
    val id: String,
    val sourceType: SourceType,
    val title: String,
    val author: String?,
    val coverUrl: String?,
    val description: String?,
    val category: String?,
    val updatedAt: Long?,
    val itemCount: Int,
    val platformRef: PlatformRef?,
    /** 书架分组标签（未分组为 null） */
    val groupTag: String? = null,
    /** 是否完结：true 已完结 / false 连载中 / null 未知 */
    val isFinished: Boolean? = null,
    /** 是否付费内容：true 付费 / false 免费 / null 未知 */
    val isPaid: Boolean? = null
)

/** 单集 / 章节的统一抽象 */
data class PlayableItem(
    val id: String,
    val collectionId: String,
    val sourceType: SourceType,
    val title: String,
    val audioUrl: String?,
    val platformItemId: String?,
    val publishedAt: Long?,
    val durationMs: Long?,
    val description: String?,
    val positionMs: Long,
    val listened: Boolean,
    val downloaded: Boolean,
    val favorited: Boolean,
    /** 所属专辑 / 书籍标题（播放页与通知栏展示用，可由上层补全） */
    val collectionTitle: String? = null,
    /** 作者 / 主播（播放页与通知栏展示用） */
    val author: String? = null,
    /** 封面地址（播放页与通知栏展示用） */
    val coverUrl: String? = null,
    /** 解析音频时需要的附加请求头（插件源防盗链 / 登录 Cookie 等，不持久化） */
    val audioHeaders: Map<String, String>? = null
)

/** 播放书签：记录某条目下的一个时间点 */
data class Bookmark(
    val id: Long,
    val itemId: String,
    val collectionId: String,
    val itemTitle: String,
    val positionMs: Long,
    val createdAt: Long,
    val coverUrl: String? = null,
    val collectionTitle: String? = null,
    /** 用户备注（长按书签可添加 / 修改，留空为 null） */
    val note: String? = null
)

/** 最近播放的一本书：合集信息 + 最近播放的条目快照 */
data class RecentBook(
    val collection: ContentCollection,
    val item: PlayableItem,
    val playedAt: Long
)

/** 下载状态 */
enum class DownloadStatus {
    NONE,
    PENDING,
    DOWNLOADING,
    PAUSED,
    FAILED,
    COMPLETED
}

/** 某条目的下载信息 */
data class DownloadInfo(
    val itemId: String,
    val status: DownloadStatus,
    /** 0..100 */
    val progress: Int,
    /** 本地文件路径（已完成时非空） */
    val filePath: String?,
    /** 可直接交给播放器的本地 Uri 字符串（file://...） */
    val localUri: String?,
    val title: String? = null,
    val coverUrl: String? = null,
    /** 已下载文件大小（字节） */
    val sizeBytes: Long = 0L,
    /** 所属合集 / 书籍 id 与标题（用于按书籍聚合与导出） */
    val collectionId: String? = null,
    val collectionTitle: String? = null,
    /** 是否为播放时自动预缓存（false = 用户手动下载，不受缓存上限自动清理影响） */
    val isPrecache: Boolean = false
)

/** 续播进度 */
data class PlaybackProgress(
    val itemType: ItemType,
    val itemId: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

/**
 * 播放相关偏好设置（DataStore 持久化）：
 * - 快退 / 快进步长（秒）
 * - 自动跳过片头 / 片尾（开关 + 秒数）
 * - 节目列表分段范围 N（快捷选择 1-N、N+1-2N…）
 */
data class PlaybackPreferences(
    val rewindSeconds: Int = 15,
    val forwardSeconds: Int = 15,
    val skipIntroEnabled: Boolean = false,
    val skipIntroSeconds: Int = 30,
    val skipOutroEnabled: Boolean = false,
    val skipOutroSeconds: Int = 30,
    val playlistRangeSize: Int = 50,
    /** 播放时保持屏幕常亮（不息屏） */
    val keepScreenOn: Boolean = false,
    /** 预缓存后面几集：0 = 关闭，可选 1 / 2 / 3 / 5 / 10 */
    val precacheNextCount: Int = 1,
    /** 首次预缓存延迟（分钟）：0 = 立即，可选 1 / 2 / 3 / 5 */
    val precacheDelayMinutes: Int = 2,
    /** 只在 Wi-Fi 下预缓存 */
    val precacheWifiOnly: Boolean = true,
    /** 仅预缓存书架作品 */
    val precacheShelfOnly: Boolean = false,
    /** 保留预缓存（听过去的不自动删除，可设缓存上限） */
    val precacheKeep: Boolean = false
)

/** 单本书籍的跳过片头 / 片尾配置（按 collectionId 独立保存，互不影响） */
data class SkipPreference(
    val introEnabled: Boolean = false,
    val introSeconds: Int = 30,
    val outroEnabled: Boolean = false,
    val outroSeconds: Int = 30
)

/** 播放队列条目 */
data class QueueEntry(
    val itemType: ItemType,
    val itemId: String,
    val order: Int
)
/** 已安装的 JS 插件包（如 ShunSources：manifest.json + 多个听书源脚本） */
data class InstalledPlugin(
    val id: String,
    val name: String,
    val version: String,
    val author: String?,
    val description: String?,
    val sourceCount: Int,
    val enabledSourceCount: Int
)

