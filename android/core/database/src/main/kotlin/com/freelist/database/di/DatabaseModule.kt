package com.freelist.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.freelist.database.FreeListenDatabase
import com.freelist.database.dao.BookDao
import com.freelist.database.dao.BookmarkDao
import com.freelist.database.dao.DownloadDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.dao.ProgressDao
import com.freelist.database.dao.RssDao
import com.freelist.database.dao.SourceDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    /** v1 → v2：新增播放书签表 bookmark */
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `bookmark` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`itemType` TEXT NOT NULL, " +
                    "`itemId` TEXT NOT NULL, " +
                    "`collectionId` TEXT NOT NULL, " +
                    "`itemTitle` TEXT NOT NULL, " +
                    "`positionMs` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmark_itemId` ON `bookmark` (`itemId`)")
        }
    }

    /** v2 → v3：书架分组排序、book 与下载记录的分组/标题封面元信息 */
    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `book` ADD COLUMN `groupTag` TEXT")
            db.execSQL("ALTER TABLE `subscription_group` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `download_record` ADD COLUMN `title` TEXT")
            db.execSQL("ALTER TABLE `download_record` ADD COLUMN `coverUrl` TEXT")
        }
    }

    /** v3 → v4：新增「其他来源」订阅表 rss_feed / rss_item */
    private val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `rss_feed` (" +
                    "`id` TEXT NOT NULL, " +
                    "`url` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`author` TEXT, " +
                    "`coverUrl` TEXT, " +
                    "`description` TEXT, " +
                    "`pluginName` TEXT, " +
                    "`addedAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `rss_item` (" +
                    "`id` TEXT NOT NULL, " +
                    "`feedId` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`audioUrl` TEXT, " +
                    "`link` TEXT, " +
                    "`durationMs` INTEGER, " +
                    "`publishedAt` INTEGER, " +
                    "`description` TEXT, " +
                    "PRIMARY KEY(`id`), " +
                    "FOREIGN KEY(`feedId`) REFERENCES `rss_feed`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_item_feedId` ON `rss_item` (`feedId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_rss_item_publishedAt` ON `rss_item` (`publishedAt`)")
        }
    }

    /** v4 → v5：书架播客补充完结 / 付费状态，用于卡片展示书籍信息 */
    private val MIGRATION_4_5 = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `podcast` ADD COLUMN `isFinished` INTEGER")
            db.execSQL("ALTER TABLE `podcast` ADD COLUMN `isPaid` INTEGER")
        }
    }

    /** v5 → v6：新增最近播放书籍表 recent_book（独立于书架，记录所有播放过的书籍） */
    private val MIGRATION_5_6 = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `recent_book` (" +
                    "`collectionId` TEXT NOT NULL, " +
                    "`sourceType` TEXT NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`author` TEXT, " +
                    "`coverUrl` TEXT, " +
                    "`description` TEXT, " +
                    "`category` TEXT, " +
                    "`itemCount` INTEGER NOT NULL, " +
                    "`isFinished` INTEGER, " +
                    "`isPaid` INTEGER, " +
                    "`lastItemId` TEXT NOT NULL, " +
                    "`lastItemTitle` TEXT NOT NULL, " +
                    "`lastAudioUrl` TEXT, " +
                    "`lastPlatformItemId` TEXT, " +
                    "`lastItemDescription` TEXT, " +
                    "`lastDurationMs` INTEGER, " +
                    "`lastPositionMs` INTEGER NOT NULL, " +
                    "`lastPlayedAt` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`collectionId`))"
            )
            // 将旧版续播进度里已有的书架播客回填为最近播放记录，避免升级后最近播放空白
            db.execSQL(
                "INSERT OR IGNORE INTO `recent_book` (" +
                    "`collectionId`, `sourceType`, `title`, `author`, `coverUrl`, `description`, `category`, " +
                    "`itemCount`, `isFinished`, `isPaid`, `lastItemId`, `lastItemTitle`, `lastAudioUrl`, " +
                    "`lastPlatformItemId`, `lastItemDescription`, `lastDurationMs`, `lastPositionMs`, `lastPlayedAt`" +
                    ") SELECT p.`id`, p.`sourceType`, p.`title`, p.`author`, p.`coverUrl`, p.`description`, p.`category`, " +
                    "(SELECT COUNT(*) FROM `episode` e3 WHERE e3.`podcastId` = p.`id`), p.`isFinished`, p.`isPaid`, " +
                    "e.`id`, e.`title`, e.`audioUrl`, e.`platformItemId`, e.`description`, " +
                    "COALESCE(e.`durationMs`, pr.`durationMs`), pr.`positionMs`, pr.`updatedAt` " +
                    "FROM `playback_progress` pr " +
                    "JOIN `episode` e ON e.`id` = pr.`itemId` " +
                    "JOIN `podcast` p ON p.`id` = e.`podcastId` " +
                    "WHERE pr.`itemType` = 'EPISODE' " +
                    "AND pr.`updatedAt` = (" +
                    "SELECT MAX(pr2.`updatedAt`) FROM `playback_progress` pr2 " +
                    "JOIN `episode` e2 ON e2.`id` = pr2.`itemId` " +
                    "WHERE e2.`podcastId` = p.`id` AND pr2.`itemType` = 'EPISODE') " +
                    "ORDER BY pr.`updatedAt` DESC"
            )
        }
    }

    /** v6 → v7：下载记录区分手动下载与播放预缓存 */
    private val MIGRATION_6_7 = object : Migration(6, 7) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `download_record` ADD COLUMN `isPrecache` INTEGER NOT NULL DEFAULT 0")
        }
    }

    /** v7 → v8：书签增加用户备注 */
    private val MIGRATION_7_8 = object : Migration(7, 8) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `bookmark` ADD COLUMN `note` TEXT")
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): FreeListenDatabase =
        Room.databaseBuilder(
            context,
            FreeListenDatabase::class.java,
            FreeListenDatabase.DATABASE_NAME
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8)
            // 正式版本：按版本提供 Migration，禁止 destructive fallback
            .build()

    @Provides fun podcastDao(db: FreeListenDatabase): PodcastDao = db.podcastDao()
    @Provides fun bookDao(db: FreeListenDatabase): BookDao = db.bookDao()
    @Provides fun progressDao(db: FreeListenDatabase): ProgressDao = db.progressDao()
    @Provides fun downloadDao(db: FreeListenDatabase): DownloadDao = db.downloadDao()
    @Provides fun sourceDao(db: FreeListenDatabase): SourceDao = db.sourceDao()
    @Provides fun bookmarkDao(db: FreeListenDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun rssDao(db: FreeListenDatabase): RssDao = db.rssDao()
}