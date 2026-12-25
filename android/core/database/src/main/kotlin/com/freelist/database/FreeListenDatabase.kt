package com.freelist.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.freelist.database.dao.BookDao
import com.freelist.database.dao.BookmarkDao
import com.freelist.database.dao.DownloadDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.dao.ProgressDao
import com.freelist.database.dao.RssDao
import com.freelist.database.dao.SourceDao
import com.freelist.database.entity.BookEntity
import com.freelist.database.entity.BookmarkEntity
import com.freelist.database.entity.ChapterEntity
import com.freelist.database.entity.DownloadRecordEntity
import com.freelist.database.entity.EpisodeEntity
import com.freelist.database.entity.ExternalSourceEntity
import com.freelist.database.entity.FavoriteEntity
import com.freelist.database.entity.PlaybackHistoryEntity
import com.freelist.database.entity.PlaybackProgressEntity
import com.freelist.database.entity.PodcastEntity
import com.freelist.database.entity.QueueItemEntity
import com.freelist.database.entity.RecentBookEntity
import com.freelist.database.entity.RssFeedEntity
import com.freelist.database.entity.RssItemEntity
import com.freelist.database.entity.SourceMappingEntity
import com.freelist.database.entity.SubscriptionGroupEntity

/**
 * FreeListen 本地数据库。
 * 版本变更必须提供 Migration；正式版本开启 exportSchema 并保留 schema 目录。
 *
 * 版本历史：
 * - v1：初始 12 张表
 * - v2：新增播放书签表 bookmark
 * - v3：书架分组排序、book/下载记录分组与标题封面元信息
 * - v4：新增「其他来源」订阅表 rss_feed / rss_item（RSS / OPML / 插件导入）
 * - v5：podcast 补充完结 / 付费状态
 * - v6：新增最近播放书籍表 recent_book
 * - v7：下载记录区分手动下载与播放预缓存（isPrecache）
 * - v8：书签增加备注字段（note）
 */
@Database(
    entities = [
        PodcastEntity::class,
        EpisodeEntity::class,
        BookEntity::class,
        ChapterEntity::class,
        ExternalSourceEntity::class,
        SourceMappingEntity::class,
        PlaybackProgressEntity::class,
        PlaybackHistoryEntity::class,
        FavoriteEntity::class,
        DownloadRecordEntity::class,
        QueueItemEntity::class,
        SubscriptionGroupEntity::class,
        BookmarkEntity::class,
        RssFeedEntity::class,
        RssItemEntity::class,
        RecentBookEntity::class
    ],
    version = FreeListenDatabase.DATABASE_VERSION,
    exportSchema = false
)
abstract class FreeListenDatabase : RoomDatabase() {

    abstract fun podcastDao(): PodcastDao
    abstract fun bookDao(): BookDao
    abstract fun progressDao(): ProgressDao
    abstract fun downloadDao(): DownloadDao
    abstract fun sourceDao(): SourceDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun rssDao(): RssDao

    companion object {
        const val DATABASE_VERSION = 8
        const val DATABASE_NAME = "freelist.db"
    }
}