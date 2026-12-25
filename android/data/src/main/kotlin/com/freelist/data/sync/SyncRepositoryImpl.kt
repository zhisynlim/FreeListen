package com.freelist.data.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.freelist.common.AppError
import com.freelist.common.Result
import com.freelist.core.network.bilibili.BiliApi
import com.freelist.database.dao.BookDao
import com.freelist.database.dao.BookmarkDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.dao.ProgressDao
import com.freelist.database.dao.RssDao
import com.freelist.database.dao.SourceDao
import com.freelist.database.entity.BookEntity
import com.freelist.database.entity.BookmarkEntity
import com.freelist.database.entity.ChapterEntity
import com.freelist.database.entity.EpisodeEntity
import com.freelist.database.entity.FavoriteEntity
import com.freelist.database.entity.PlaybackHistoryEntity
import com.freelist.database.entity.PlaybackProgressEntity
import com.freelist.database.entity.PodcastEntity
import com.freelist.database.entity.RssFeedEntity
import com.freelist.database.entity.RssItemEntity
import com.freelist.database.entity.SubscriptionGroupEntity
import com.freelist.data.account.AccountMetaStore
import com.freelist.data.account.BiliCredential
import com.freelist.data.account.BiliCredentialStore
import com.freelist.data.ximalaya.XimalayaCredentialStore
import com.freelist.domain.model.SyncConfig
import com.freelist.domain.model.SyncSummary
import com.freelist.domain.repository.SyncRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

private val Context.syncSettingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "sync_settings")

/**
 * 坚果云 WebDAV 同步实现。
 * 备份文件：{server}/{remoteDir}/freelist-backup.json
 */
@Singleton
class SyncRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
    private val json: Json,
    private val podcastDao: PodcastDao,
    private val bookDao: BookDao,
    private val sourceDao: SourceDao,
    private val progressDao: ProgressDao,
    private val bookmarkDao: BookmarkDao,
    private val rssDao: RssDao,
    private val ximalayaCredentialStore: XimalayaCredentialStore,
    private val biliCredentialStore: BiliCredentialStore,
    private val accountMetaStore: AccountMetaStore,
    private val biliApi: BiliApi
) : SyncRepository {

    private object Keys {
        val SERVER = stringPreferencesKey("server")
        val USERNAME = stringPreferencesKey("username")
        val APP_PASSWORD = stringPreferencesKey("app_password")
        val REMOTE_DIR = stringPreferencesKey("remote_dir")
        val LAST_SYNC_AT = longPreferencesKey("last_sync_at")
    }

    override val config: Flow<SyncConfig> = context.syncSettingsDataStore.data.map { prefs ->
        SyncConfig(
            server = prefs[Keys.SERVER]?.takeIf { it.isNotBlank() } ?: DEFAULT_SERVER,
            username = prefs[Keys.USERNAME].orEmpty(),
            appPassword = prefs[Keys.APP_PASSWORD].orEmpty(),
            remoteDir = prefs[Keys.REMOTE_DIR]?.takeIf { it.isNotBlank() } ?: DEFAULT_DIR
        )
    }

    override val lastSyncAt: Flow<Long?> = context.syncSettingsDataStore.data.map { prefs ->
        prefs[Keys.LAST_SYNC_AT]?.takeIf { it > 0 }
    }

    override suspend fun saveConfig(config: SyncConfig) {
        context.syncSettingsDataStore.edit { prefs ->
            prefs[Keys.SERVER] = config.server.trim().ifBlank { DEFAULT_SERVER }
            prefs[Keys.USERNAME] = config.username.trim()
            prefs[Keys.APP_PASSWORD] = config.appPassword.trim()
            prefs[Keys.REMOTE_DIR] = config.remoteDir.trim().trim('/').ifBlank { DEFAULT_DIR }
        }
    }

    override suspend fun testConnection(config: SyncConfig): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dirUrl = resolveDirUrl(config)
            val body = """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
                .toRequestBody(XML_MEDIA_TYPE)
            val request = Request.Builder()
                .url(dirUrl)
                .header("Authorization", basicAuth(config))
                .header("Depth", "0")
                .method("PROPFIND", body)
                .build()
            client.newCall(request).execute().use { response ->
                when (response.code) {
                    207, 200 -> Result.Success(Unit)
                    404 -> Result.Success(Unit) // 认证通过，目录尚未创建（上传时会自动创建）
                    401, 403 -> Result.Failure(AppError.Remote("坚果云账号或应用密码不正确（请在坚果云「安全选项」中添加应用密码）"))
                    else -> Result.Failure(AppError.Remote("服务器返回 HTTP ${response.code}"))
                }
            }
        } catch (t: Throwable) {
            Result.Failure(AppError.Remote("连接失败：${t.message ?: "网络异常"}"))
        }
    }

    override suspend fun upload(): Result<SyncSummary> = withContext(Dispatchers.IO) {
        val cfg = config.first()
        if (!cfg.configured) return@withContext Result.Failure(AppError.Remote("请先填写坚果云账号与应用密码"))

        try {
            val snapshot = buildSnapshot()
            val payload = snapshot.toString()
            val dirUrl = resolveDirUrl(cfg)

            // 1. 确保远程目录存在
            ensureDirectory(cfg, dirUrl)
            // 2. 上传备份文件
            val fileUrl = dirUrl.newBuilder().addPathSegment(BACKUP_FILE).build()
            val request = Request.Builder()
                .url(fileUrl)
                .header("Authorization", basicAuth(cfg))
                .put(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val code = response.code
                    val msg = if (code == 401 || code == 403) "坚果云账号或应用密码不正确" else "上传失败（HTTP $code）"
                    return@withContext Result.Failure(AppError.Remote(msg))
                }
            }
            val now = System.currentTimeMillis()
            markSynced(now)
            Result.Success(
                SyncSummary(
                    collections = snapshot.count("podcasts") + snapshot.count("books"),
                    items = snapshot.count("episodes") + snapshot.count("chapters"),
                    progress = snapshot.count("progress"),
                    bookmarks = snapshot.count("bookmarks"),
                    feeds = snapshot.count("feeds"),
                    accounts = snapshot.count("accounts"),
                    syncedAt = now,
                    remotePath = fileUrl.toString()
                )
            )
        } catch (t: Throwable) {
            Result.Failure(AppError.Remote("上传失败：${t.message ?: "网络异常"}"))
        }
    }

    override suspend fun download(): Result<SyncSummary> = withContext(Dispatchers.IO) {
        val cfg = config.first()
        if (!cfg.configured) return@withContext Result.Failure(AppError.Remote("请先填写坚果云账号与应用密码"))

        try {
            val fileUrl = resolveDirUrl(cfg).newBuilder().addPathSegment(BACKUP_FILE).build()
            val request = Request.Builder()
                .url(fileUrl)
                .header("Authorization", basicAuth(cfg))
                .get()
                .build()
            val body = client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> response.body?.string().orEmpty()
                    response.code == 404 -> return@withContext Result.Failure(AppError.Remote("云端还没有备份（请先执行一次上传）"))
                    response.code == 401 || response.code == 403 -> return@withContext Result.Failure(AppError.Remote("坚果云账号或应用密码不正确"))
                    else -> return@withContext Result.Failure(AppError.Remote("下载失败（HTTP ${response.code}）"))
                }
            }
            if (body.isBlank()) return@withContext Result.Failure(AppError.Remote("云端备份文件为空"))
            val root = json.parseToJsonElement(body).jsonObject
            val restored = applySnapshot(root)
            val now = System.currentTimeMillis()
            markSynced(now)
            Result.Success(restored.copy(syncedAt = now, remotePath = fileUrl.toString()))
        } catch (t: Throwable) {
            Result.Failure(AppError.Remote("恢复失败：${t.message ?: "网络异常"}"))
        }
    }

    // ---------------------------------------------------------------------
    // WebDAV 辅助
    // ---------------------------------------------------------------------

    private fun resolveDirUrl(config: SyncConfig): HttpUrl {
        val server = config.server.trim().trimEnd('/').ifBlank { DEFAULT_SERVER }
        val base = server.toHttpUrlOrNull() ?: throw IllegalArgumentException("服务器地址无效：$server")
        val dir = config.remoteDir.trim().trim('/').ifBlank { DEFAULT_DIR }
        val builder = base.newBuilder()
        dir.split('/').filter { it.isNotBlank() }.forEach { builder.addPathSegment(it) }
        builder.addPathSegment("") // 结尾斜杠，目录语义
        return builder.build()
    }

    private fun basicAuth(config: SyncConfig): String =
        Credentials.basic(config.username.trim(), config.appPassword.trim(), Charsets.UTF_8)

    private fun ensureDirectory(config: SyncConfig, dirUrl: HttpUrl) {
        val server = config.server.trim().trimEnd('/').ifBlank { DEFAULT_SERVER }
        val base = server.toHttpUrlOrNull() ?: return
        val dirSegments = config.remoteDir.trim().trim('/').ifBlank { DEFAULT_DIR }
            .split('/').filter { it.isNotBlank() }
        for (i in dirSegments.indices) {
            val level = base.newBuilder()
            dirSegments.take(i + 1).forEach { level.addPathSegment(it) }
            level.addPathSegment("")
            val request = Request.Builder()
                .url(level.build())
                .header("Authorization", basicAuth(config))
                .method("MKCOL", null)
                .build()
            client.newCall(request).execute().use { response ->
                // 201 创建成功；405 Method Not Allowed 表示已存在；其余（301/409 等）也继续尝试上传
                when (response.code) {
                    401, 403 -> throw IllegalStateException("坚果云账号或应用密码不正确")
                    507 -> throw IllegalStateException("坚果云空间不足")
                    else -> Unit
                }
            }
        }
        @Suppress("UNUSED_EXPRESSION") dirUrl
    }

    private suspend fun markSynced(at: Long) {
        context.syncSettingsDataStore.edit { it[Keys.LAST_SYNC_AT] = at }
    }

    // ---------------------------------------------------------------------
    // 快照构建
    // ---------------------------------------------------------------------

    private suspend fun buildSnapshot(): JsonObject {
        val podcasts = podcastDao.observePodcasts().first()
        val episodes = podcastDao.observeAllEpisodes().first()
        val books = bookDao.observeBooks().first()
        val chapters = bookDao.observeAllChapters().first()
        val groups = sourceDao.observeGroups().first()
        val progress = progressDao.observeProgress().first()
        val history = progressDao.observeHistory().first()
        val favorites = progressDao.observeFavorites().first()
        val bookmarks = bookmarkDao.observeAll().first()
        val feeds = rssDao.getFeeds()
        val feedItems = rssDao.getAllItems()

        val xmCred = ximalayaCredentialStore.get()
        val biliCred = biliCredentialStore.get()
        val xmMeta = accountMetaStore.get("ximalaya")
        val biliMeta = accountMetaStore.get("bilibili")

        return buildJsonObject {
            put("version", JsonPrimitive(SNAPSHOT_VERSION))
            put("exportedAt", JsonPrimitive(System.currentTimeMillis()))

            put("accounts", buildJsonArray {
                if (xmCred != null) add(buildJsonObject {
                    put("platform", JsonPrimitive("ximalaya"))
                    put("token", JsonPrimitive(xmCred.token))
                    put("deviceId", JsonPrimitive(xmCred.deviceId))
                    put("loginMethod", xmMeta.loginMethod.toJson())
                    put("loggedInAt", xmMeta.loggedInAt.toJson())
                })
                if (biliCred != null) add(buildJsonObject {
                    put("platform", JsonPrimitive("bilibili"))
                    put("uid", JsonPrimitive(biliCred.uid))
                    put("sessData", JsonPrimitive(biliCred.sessData))
                    put("biliJct", JsonPrimitive(biliCred.biliJct))
                    put("dedeUserId", JsonPrimitive(biliCred.dedeUserId))
                    put("nickname", biliMeta.nickname.toJson())
                    put("avatarUrl", biliMeta.avatarUrl.toJson())
                    put("loginMethod", biliMeta.loginMethod.toJson())
                    put("loggedInAt", biliMeta.loggedInAt.toJson())
                })
            })

            put("groups", buildJsonArray {
                groups.forEach { g ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(g.id))
                        put("name", JsonPrimitive(g.name))
                        put("sortOrder", JsonPrimitive(g.sortOrder))
                    })
                }
            })

            put("podcasts", buildJsonArray {
                podcasts.forEach { p ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(p.id))
                        put("sourceType", JsonPrimitive(p.sourceType))
                        put("feedUrl", p.feedUrl.toJson())
                        put("platformId", p.platformId.toJson())
                        put("title", JsonPrimitive(p.title))
                        put("author", p.author.toJson())
                        put("coverUrl", p.coverUrl.toJson())
                        put("description", p.description.toJson())
                        put("category", p.category.toJson())
                        put("lastUpdated", p.lastUpdated.toJson())
                        put("subscribedAt", JsonPrimitive(p.subscribedAt))
                        put("groupTag", p.groupTag.toJson())
                    })
                }
            })

            put("episodes", buildJsonArray {
                episodes.forEach { e ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(e.id))
                        put("podcastId", JsonPrimitive(e.podcastId))
                        put("platformItemId", e.platformItemId.toJson())
                        put("title", JsonPrimitive(e.title))
                        put("audioUrl", e.audioUrl.toJson())
                        put("guid", e.guid.toJson())
                        put("publishedAt", e.publishedAt.toJson())
                        put("durationMs", e.durationMs.toJson())
                        put("description", e.description.toJson())
                        put("positionMs", JsonPrimitive(e.positionMs))
                        put("listened", JsonPrimitive(e.listened))
                        put("downloaded", JsonPrimitive(e.downloaded))
                        put("favorited", JsonPrimitive(e.favorited))
                    })
                }
            })

            put("books", buildJsonArray {
                books.forEach { b ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(b.id))
                        put("sourceType", JsonPrimitive(b.sourceType))
                        put("title", JsonPrimitive(b.title))
                        put("author", b.author.toJson())
                        put("coverUrl", b.coverUrl.toJson())
                        put("rootPath", b.rootPath.toJson())
                        put("platformId", b.platformId.toJson())
                        put("totalDurationMs", b.totalDurationMs.toJson())
                        put("chapterCount", JsonPrimitive(b.chapterCount))
                        put("positionMs", JsonPrimitive(b.positionMs))
                        put("groupTag", b.groupTag.toJson())
                    })
                }
            })

            put("chapters", buildJsonArray {
                chapters.forEach { c ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(c.id))
                        put("bookId", JsonPrimitive(c.bookId))
                        put("platformItemId", c.platformItemId.toJson())
                        put("title", JsonPrimitive(c.title))
                        put("filePath", c.filePath.toJson())
                        put("audioUrl", c.audioUrl.toJson())
                        put("sortOrder", JsonPrimitive(c.sortOrder))
                        put("durationMs", c.durationMs.toJson())
                        put("positionMs", JsonPrimitive(c.positionMs))
                    })
                }
            })

            put("progress", buildJsonArray {
                progress.forEach { p ->
                    add(buildJsonObject {
                        put("itemType", JsonPrimitive(p.itemType))
                        put("itemId", JsonPrimitive(p.itemId))
                        put("positionMs", JsonPrimitive(p.positionMs))
                        put("durationMs", JsonPrimitive(p.durationMs))
                        put("updatedAt", JsonPrimitive(p.updatedAt))
                    })
                }
            })

            put("history", buildJsonArray {
                history.forEach { h ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(h.id))
                        put("itemType", JsonPrimitive(h.itemType))
                        put("itemId", JsonPrimitive(h.itemId))
                        put("title", JsonPrimitive(h.title))
                        put("sourceType", JsonPrimitive(h.sourceType))
                        put("playedAt", JsonPrimitive(h.playedAt))
                        put("positionMs", JsonPrimitive(h.positionMs))
                    })
                }
            })

            put("favorites", buildJsonArray {
                favorites.forEach { f ->
                    add(buildJsonObject {
                        put("itemType", JsonPrimitive(f.itemType))
                        put("itemId", JsonPrimitive(f.itemId))
                        put("title", JsonPrimitive(f.title))
                        put("favoritedAt", JsonPrimitive(f.favoritedAt))
                    })
                }
            })

            put("bookmarks", buildJsonArray {
                bookmarks.forEach { b ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(b.id))
                        put("itemType", JsonPrimitive(b.itemType))
                        put("itemId", JsonPrimitive(b.itemId))
                        put("collectionId", JsonPrimitive(b.collectionId))
                        put("itemTitle", JsonPrimitive(b.itemTitle))
                        put("positionMs", JsonPrimitive(b.positionMs))
                        put("createdAt", JsonPrimitive(b.createdAt))
                        b.note?.let { put("note", JsonPrimitive(it)) }
                    })
                }
            })

            put("feeds", buildJsonArray {
                feeds.forEach { f ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(f.id))
                        put("url", JsonPrimitive(f.url))
                        put("title", JsonPrimitive(f.title))
                        put("author", f.author.toJson())
                        put("coverUrl", f.coverUrl.toJson())
                        put("description", f.description.toJson())
                        put("pluginName", f.pluginName.toJson())
                        put("addedAt", JsonPrimitive(f.addedAt))
                        put("updatedAt", JsonPrimitive(f.updatedAt))
                    })
                }
            })

            put("feedItems", buildJsonArray {
                feedItems.forEach { i ->
                    add(buildJsonObject {
                        put("id", JsonPrimitive(i.id))
                        put("feedId", JsonPrimitive(i.feedId))
                        put("title", JsonPrimitive(i.title))
                        put("audioUrl", i.audioUrl.toJson())
                        put("link", i.link.toJson())
                        put("durationMs", i.durationMs.toJson())
                        put("publishedAt", i.publishedAt.toJson())
                        put("description", i.description.toJson())
                    })
                }
            })
        }
    }

    // ---------------------------------------------------------------------
    // 快照恢复
    // ---------------------------------------------------------------------

    private suspend fun applySnapshot(root: JsonObject): SyncSummary {
        // ---- 账号 ----
        var accounts = 0
        root.arr("accounts").forEach { el ->
            val obj = el as? JsonObject ?: return@forEach
            when (obj.str("platform")) {
                "ximalaya" -> {
                    val token = obj.str("token")
                    if (!token.isNullOrBlank()) {
                        ximalayaCredentialStore.saveDirect(token, obj.str("deviceId").orEmpty())
                        accountMetaStore.save(
                            "ximalaya",
                            com.freelist.data.account.AccountMeta(
                                loginMethod = obj.str("loginMethod"),
                                loggedInAt = obj.long("loggedInAt")
                            )
                        )
                        accounts++
                    }
                }

                "bilibili" -> {
                    val sess = obj.str("sessData")
                    val dede = obj.str("dedeUserId")
                    if (!sess.isNullOrBlank() && !dede.isNullOrBlank()) {
                        val cred = BiliCredential(
                            uid = obj.str("uid") ?: dede,
                            sessData = sess,
                            biliJct = obj.str("biliJct").orEmpty(),
                            dedeUserId = dede
                        )
                        biliCredentialStore.save(cred)
                        biliApi.applyLoginCookies(cred.cookieMap)
                        accountMetaStore.save(
                            "bilibili",
                            com.freelist.data.account.AccountMeta(
                                nickname = obj.str("nickname"),
                                avatarUrl = obj.str("avatarUrl"),
                                loginMethod = obj.str("loginMethod"),
                                loggedInAt = obj.long("loggedInAt")
                            )
                        )
                        accounts++
                    }
                }
            }
        }

        // ---- 分组 ----
        val groups = root.arr("groups").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            SubscriptionGroupEntity(
                id = o.str("id") ?: return@mapNotNull null,
                name = o.str("name").orEmpty().ifBlank { "未命名" },
                sortOrder = o.int("sortOrder") ?: 0
            )
        }

        // ---- 播客与分集 ----
        val podcasts = root.arr("podcasts").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            PodcastEntity(
                id = o.str("id") ?: return@mapNotNull null,
                sourceType = o.str("sourceType") ?: "RSS",
                feedUrl = o.str("feedUrl"),
                platformId = o.str("platformId"),
                title = o.str("title").orEmpty().ifBlank { "未命名" },
                author = o.str("author"),
                coverUrl = o.str("coverUrl"),
                description = o.str("description"),
                category = o.str("category"),
                lastUpdated = o.long("lastUpdated"),
                subscribedAt = o.long("subscribedAt") ?: System.currentTimeMillis(),
                groupTag = o.str("groupTag"),
                isFinished = o.str("isFinished")?.toBooleanStrictOrNull(),
                isPaid = o.str("isPaid")?.toBooleanStrictOrNull()
            )
        }
        val episodes = root.arr("episodes").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            EpisodeEntity(
                id = o.str("id") ?: return@mapNotNull null,
                podcastId = o.str("podcastId") ?: return@mapNotNull null,
                platformItemId = o.str("platformItemId"),
                title = o.str("title").orEmpty().ifBlank { "未命名" },
                audioUrl = o.str("audioUrl"),
                guid = o.str("guid"),
                publishedAt = o.long("publishedAt"),
                durationMs = o.long("durationMs"),
                description = o.str("description"),
                positionMs = o.long("positionMs") ?: 0L,
                listened = o.bool("listened") ?: false,
                downloaded = o.bool("downloaded") ?: false,
                favorited = o.bool("favorited") ?: false
            )
        }

        // ---- 书籍与章节 ----
        val books = root.arr("books").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            BookEntity(
                id = o.str("id") ?: return@mapNotNull null,
                sourceType = o.str("sourceType") ?: "LOCAL",
                title = o.str("title").orEmpty().ifBlank { "未命名" },
                author = o.str("author"),
                coverUrl = o.str("coverUrl"),
                rootPath = o.str("rootPath"),
                platformId = o.str("platformId"),
                totalDurationMs = o.long("totalDurationMs"),
                chapterCount = o.int("chapterCount") ?: 0,
                positionMs = o.long("positionMs") ?: 0L,
                groupTag = o.str("groupTag")
            )
        }
        val chapters = root.arr("chapters").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            ChapterEntity(
                id = o.str("id") ?: return@mapNotNull null,
                bookId = o.str("bookId") ?: return@mapNotNull null,
                platformItemId = o.str("platformItemId"),
                title = o.str("title").orEmpty().ifBlank { "未命名" },
                filePath = o.str("filePath"),
                audioUrl = o.str("audioUrl"),
                sortOrder = o.int("sortOrder") ?: 0,
                durationMs = o.long("durationMs"),
                positionMs = o.long("positionMs") ?: 0L
            )
        }

        // ---- 进度 / 历史 / 收藏 / 书签 ----
        val progress = root.arr("progress").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            PlaybackProgressEntity(
                itemType = o.str("itemType") ?: return@mapNotNull null,
                itemId = o.str("itemId") ?: return@mapNotNull null,
                positionMs = o.long("positionMs") ?: 0L,
                durationMs = o.long("durationMs") ?: 0L,
                updatedAt = o.long("updatedAt") ?: System.currentTimeMillis()
            )
        }
        val history = root.arr("history").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            PlaybackHistoryEntity(
                id = o.str("id") ?: return@mapNotNull null,
                itemType = o.str("itemType") ?: return@mapNotNull null,
                itemId = o.str("itemId") ?: return@mapNotNull null,
                title = o.str("title").orEmpty(),
                sourceType = o.str("sourceType") ?: "EXTERNAL_PLATFORM",
                playedAt = o.long("playedAt") ?: 0L,
                positionMs = o.long("positionMs") ?: 0L
            )
        }
        val favorites = root.arr("favorites").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            FavoriteEntity(
                itemType = o.str("itemType") ?: return@mapNotNull null,
                itemId = o.str("itemId") ?: return@mapNotNull null,
                title = o.str("title").orEmpty(),
                favoritedAt = o.long("favoritedAt") ?: 0L
            )
        }
        val bookmarks = root.arr("bookmarks").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            BookmarkEntity(
                id = o.long("id") ?: 0L,
                itemType = o.str("itemType") ?: return@mapNotNull null,
                itemId = o.str("itemId") ?: return@mapNotNull null,
                collectionId = o.str("collectionId").orEmpty(),
                itemTitle = o.str("itemTitle").orEmpty(),
                positionMs = o.long("positionMs") ?: 0L,
                createdAt = o.long("createdAt") ?: 0L,
                note = o.str("note")
            )
        }

        // ---- RSS 订阅源与条目 ----
        val feeds = root.arr("feeds").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            RssFeedEntity(
                id = o.str("id") ?: return@mapNotNull null,
                url = o.str("url") ?: return@mapNotNull null,
                title = o.str("title").orEmpty().ifBlank { "未命名订阅源" },
                author = o.str("author"),
                coverUrl = o.str("coverUrl"),
                description = o.str("description"),
                pluginName = o.str("pluginName"),
                addedAt = o.long("addedAt") ?: System.currentTimeMillis(),
                updatedAt = o.long("updatedAt") ?: System.currentTimeMillis()
            )
        }
        val feedItems = root.arr("feedItems").mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            RssItemEntity(
                id = o.str("id") ?: return@mapNotNull null,
                feedId = o.str("feedId") ?: return@mapNotNull null,
                title = o.str("title").orEmpty().ifBlank { "未命名" },
                audioUrl = o.str("audioUrl"),
                link = o.str("link"),
                durationMs = o.long("durationMs"),
                publishedAt = o.long("publishedAt"),
                description = o.str("description")
            )
        }

        // ---- 逐表写入（注意外键顺序：父表在前） ----
        if (groups.isNotEmpty()) groups.forEach { sourceDao.upsertGroup(it) }
        if (podcasts.isNotEmpty()) podcastDao.upsertPodcasts(podcasts)
        if (episodes.isNotEmpty()) {
            val podcastIds = podcasts.map { it.id }.toSet()
            val safeEpisodes = if (podcastIds.isEmpty()) emptyList() else episodes.filter { it.podcastId in podcastIds }
            if (safeEpisodes.isNotEmpty()) podcastDao.upsertEpisodes(safeEpisodes)
        }
        if (books.isNotEmpty()) bookDao.upsertBooks(books)
        if (chapters.isNotEmpty()) {
            val bookIds = books.map { it.id }.toSet()
            val safeChapters = if (bookIds.isEmpty()) emptyList() else chapters.filter { it.bookId in bookIds }
            if (safeChapters.isNotEmpty()) bookDao.upsertChapters(safeChapters)
        }
        if (feeds.isNotEmpty()) feeds.forEach { rssDao.upsertFeed(it) }
        if (feedItems.isNotEmpty()) {
            val feedIds = feeds.map { it.id }.toSet()
            val safeItems = if (feedIds.isEmpty()) emptyList() else feedItems.filter { it.feedId in feedIds }
            if (safeItems.isNotEmpty()) rssDao.upsertItems(safeItems)
        }
        progress.forEach { progressDao.upsertProgress(it) }
        history.forEach { progressDao.insertHistory(it) }
        favorites.forEach { progressDao.upsertFavorite(it) }
        if (bookmarks.isNotEmpty()) {
            val existing = bookmarkDao.observeAll().first().map { it.id }.toSet()
            // id=0 的云端书签交给自增，其余按原 id 覆盖写入
            val maxLocalId = existing.maxOrNull() ?: 100_000L
            var nextId = maxLocalId + 1
            val merged = bookmarks.map { b ->
                if (b.id > 0L && b.id !in existing) b else b.copy(id = nextId++)
            }
            bookmarkDao.upsertAll(merged)
        }

        return SyncSummary(
            collections = podcasts.size + books.size,
            items = episodes.size + chapters.size,
            progress = progress.size,
            bookmarks = bookmarks.size,
            feeds = feeds.size,
            accounts = accounts
        )
    }

    // ---------------------------------------------------------------------
    // JSON 小工具
    // ---------------------------------------------------------------------

    private fun String?.toJson(): JsonElement = if (this == null) JsonNull else JsonPrimitive(this)
    private fun Long?.toJson(): JsonElement = if (this == null) JsonNull else JsonPrimitive(this)
    private fun Int?.toJson(): JsonElement = if (this == null) JsonNull else JsonPrimitive(this)

    private fun JsonObject.str(key: String): String? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
    }

    private fun JsonObject.long(key: String): Long? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return runCatching { el.jsonPrimitive.longOrNull }.getOrNull()
    }

    private fun JsonObject.int(key: String): Int? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return runCatching { el.jsonPrimitive.intOrNull }.getOrNull()
    }

    private fun JsonObject.bool(key: String): Boolean? {
        val el = this[key] ?: return null
        if (el is JsonNull) return null
        return runCatching { el.jsonPrimitive.booleanOrNull }.getOrNull()
    }

    private fun JsonObject.arr(key: String): JsonArray {
        val el = this[key] ?: return JsonArray(emptyList())
        if (el is JsonNull) return JsonArray(emptyList())
        return runCatching { el.jsonArray }.getOrDefault(JsonArray(emptyList()))
    }

    private fun JsonObject.count(key: String): Int = arr(key).size

    companion object {
        private const val DEFAULT_SERVER = "https://dav.jianguoyun.com/dav"
        private const val DEFAULT_DIR = "FreeListening"
        private const val BACKUP_FILE = "freelist-backup.json"
        private const val SNAPSHOT_VERSION = 1
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val XML_MEDIA_TYPE = "application/xml; charset=utf-8".toMediaType()
    }
}