package com.freelist.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.freelist.database.dao.BookDao
import com.freelist.database.dao.DownloadDao
import com.freelist.database.dao.PodcastDao
import com.freelist.database.entity.DownloadRecordEntity
import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.DownloadStatus
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 离线下载实现：OkHttp 流式下载到应用私有目录（getExternalFilesDir/audio），
 * 进度写入 download_record 表并通过 Flow 通知 UI。
 */
@Singleton
class DownloadRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val downloadDao: DownloadDao,
    private val podcastDao: PodcastDao,
    private val bookDao: BookDao,
    private val appSettingsRepository: AppSettingsRepository
) : DownloadRepository {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()

    /** 最多同时下载 2 集，其余保持 PENDING（批量下载整段时避免过多并发连接） */
    private val downloadPermits = Semaphore(permits = 2)

    /**
     * 全局下载列表：多个页面（书架 / 发现 / 播放页 / 数据管理）共用同一份查询与拼装结果，
     * 避免一次下载进度更新触发 4 套 Room 联表查询与 Map 构建。
     */
    private val allDownloadsFlow: Flow<List<DownloadInfo>> = combine(
        downloadDao.observeDownloads(),
        podcastDao.observeAllEpisodes(),
        bookDao.observeAllChapters(),
        podcastDao.observePodcasts(),
        bookDao.observeBooks()
    ) { records, episodes, chapters, podcasts, books ->
        val episodeMap = episodes.associateBy { it.id }
        val chapterMap = chapters.associateBy { it.id }
        val podcastMap = podcasts.associateBy { it.id }
        val bookMap = books.associateBy { it.id }
        records.map { record ->
            val episode = episodeMap[record.itemId]
            val chapter = chapterMap[record.itemId]
            val podcast = episode?.let { podcastMap[it.podcastId] }
            val book = chapter?.let { bookMap[it.bookId] }
            val initialTitle = podcast?.title ?: book?.title
            val title = record.title?.takeIf { it.isNotBlank() }
                ?: episode?.title ?: chapter?.title ?: initialTitle ?: "未命名条目"
            val coverUrl = record.coverUrl ?: podcast?.coverUrl ?: book?.coverUrl
            val collectionId = episode?.podcastId ?: chapter?.bookId
            val collectionTitle = podcast?.title ?: book?.title
            record.toInfo(
                title = title,
                coverUrl = coverUrl,
                collectionId = collectionId,
                collectionTitle = collectionTitle
            )
        }
    }
        .distinctUntilChanged()
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000L), replay = 1)

    init {
        scope.launch {
            // 进程重建后清理上次异常退出残留的半成品文件，回收存储空间
            cleanupStaleParts()
            // 最大缓存大小设置变化时立即按新上限清理最早下载的内容
            appSettingsRepository.maxCacheSizeMb.collect { enforceCacheLimit() }
        }
    }

    private fun cleanupStaleParts() {
        val cutoff = System.currentTimeMillis() - STALE_PART_AGE_MS
        runCatching {
            downloadDir().listFiles()
                ?.filter { it.isFile && it.name.endsWith(".part") && it.lastModified() < cutoff }
                ?.forEach { it.delete() }
        }
    }

    override fun observeDownload(itemId: String): Flow<DownloadInfo?> =
        downloadDao.observeDownloadById(itemId).map { it?.toInfo() }

    override fun observeAllDownloads(): Flow<List<DownloadInfo>> = allDownloadsFlow

    override suspend fun startDownload(item: PlayableItem) {
        startDownloadInternal(item, isPrecache = false)
    }

    override suspend fun startPrecache(item: PlayableItem) {
        startDownloadInternal(item, isPrecache = true)
    }

    private suspend fun startDownloadInternal(item: PlayableItem, isPrecache: Boolean) {
        val url = item.audioUrl
        if (url.isNullOrBlank() || url.startsWith("file://")) return
        val existing = downloadDao.getDownloadById(item.id)
        if (existing != null && !isPrecache && existing.isPrecache) {
            // 用户手动下载命中已有预缓存（含下载中）：先转为手动下载，缓存上限清理不会删除它
            downloadDao.markManualDownload(item.id)
        }
        if (jobs[item.id]?.isActive == true) return
        if (existing != null) {
            if (!isPrecache) {
                if (existing.status == DownloadStatus.COMPLETED.name &&
                    existing.filePath != null &&
                    File(existing.filePath).exists()
                ) {
                    return
                }
            } else {
                // 手动下载 / 下载中 / 已完成的预缓存：预缓存不得覆盖
                if (!existing.isPrecache) return
                if (existing.status == DownloadStatus.PENDING.name ||
                    existing.status == DownloadStatus.DOWNLOADING.name ||
                    existing.status == DownloadStatus.PAUSED.name ||
                    existing.status == DownloadStatus.COMPLETED.name
                ) {
                    return
                }
            }
        }

        val dir = downloadDir()
        val target = File(dir, fileNameFor(item, url))
        val part = File(dir, target.name + ".part")
        downloadDao.upsertDownload(
            DownloadRecordEntity(
                id = item.id,
                itemType = ITEM_TYPE,
                itemId = item.id,
                filePath = null,
                status = DownloadStatus.PENDING.name,
                progress = 0,
                size = 0L,
                createdAt = System.currentTimeMillis(),
                title = item.title,
                coverUrl = item.coverUrl,
                isPrecache = isPrecache
            )
        )
        jobs[item.id] = scope.launch {
            downloadPermits.withPermit {
                runDownload(item.id, url, item.audioHeaders.orEmpty(), part, target, isPrecache)
            }
        }
    }

    override suspend fun removePrecache(itemId: String) {
        val record = downloadDao.getDownloadById(itemId) ?: return
        if (!record.isPrecache) return
        jobs.remove(itemId)?.cancelAndJoin()
        deleteLocalFiles(itemId)
        downloadDao.deleteDownload(itemId)
    }

    override suspend fun pauseDownload(itemId: String) {
        val record = downloadDao.getDownloadById(itemId) ?: return
        jobs.remove(itemId)?.cancelAndJoin()
        deleteLocalFiles(itemId)
        downloadDao.updateDownloadStatus(itemId, DownloadStatus.PAUSED.name, record.progress.coerceIn(0, 100))
    }

    override suspend fun cancelDownload(itemId: String) {
        jobs.remove(itemId)?.cancelAndJoin()
        deleteLocalFiles(itemId)
        downloadDao.deleteDownload(itemId)
    }

    override suspend fun removeDownload(itemId: String) {
        jobs.remove(itemId)?.cancelAndJoin()
        deleteLocalFiles(itemId)
        downloadDao.deleteDownload(itemId)
    }

    override suspend fun clearAllDownloads() {
        val activeJobs = jobs.values.toList()
        jobs.clear()
        activeJobs.forEach { it.cancel() }
        activeJobs.joinAll()
        val records = downloadDao.getAllDownloads()
        records.forEach { record ->
            record.filePath?.let { runCatching { File(it).delete() } }
            deleteLocalFiles(record.itemId)
            downloadDao.deleteDownload(record.id)
        }
    }

    override suspend fun enforceCacheLimit() {
        val limitMb = appSettingsRepository.maxCacheSizeMb.first()
        if (limitMb <= 0L) return
        val limitBytes = limitMb * 1024L * 1024L
        // 缓存上限只约束播放时自动预缓存；用户手动下载不受自动清理影响
        val completed = downloadDao.getCompletedDownloads().filter { it.isPrecache }
        var total = completed.sumOf { it.size.coerceAtLeast(0L) }
        if (total <= limitBytes) return
        // 按 createdAt 从旧到新删除，直到回到上限以内
        for (record in completed) {
            if (total <= limitBytes) break
            record.filePath?.let { runCatching { File(it).delete() } }
            deleteLocalFiles(record.itemId)
            downloadDao.deleteDownload(record.id)
            total -= record.size.coerceAtLeast(0L)
            Timber.i("缓存超出上限 %d MB，已自动删除最早下载: %s", limitMb, record.itemId)
        }
    }

    override suspend fun localUri(itemId: String): String? {
        val record = downloadDao.getDownloadById(itemId) ?: return null
        return record.toInfo().localUri
    }

    // ---------------------------------------------------------------------
    // 下载执行
    // ---------------------------------------------------------------------

    private suspend fun runDownload(
        itemId: String,
        url: String,
        headers: Map<String, String>,
        part: File,
        target: File,
        isPrecache: Boolean
    ) {
        val record = downloadDao.getDownloadById(itemId)
        val currentJob = currentCoroutineContext()[Job]
        try {
            part.parentFile?.mkdirs()
            if (part.exists()) part.delete()
            val host = Uri.parse(url).host.orEmpty()
            val isBiliCdn = host.contains("bilivideo", ignoreCase = true) ||
                host.contains("bilibili", ignoreCase = true) ||
                host.contains("hdslb", ignoreCase = true)
            val requestBuilder = Request.Builder().url(url)
            if (isBiliCdn) {
                requestBuilder
                    .header("User-Agent", BILI_WEB_USER_AGENT)
                    .header("Referer", BILI_REFERER)
            } else {
                requestBuilder.header("User-Agent", HTTP_USER_AGENT)
            }
            headers.forEach { (name, value) ->
                if (name.isNotBlank() && value.isNotBlank()) requestBuilder.header(name, value)
            }
            val request = requestBuilder.build()
            val call = okHttpClient.newCall(request)
            // 取消协程时立刻中断阻塞中的网络读取，避免“已取消但仍在后台下载并写回记录”
            val cancelHandle = currentJob?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val body = response.body ?: throw IOException("响应为空")
                    val total = body.contentLength()
                    downloadDao.updateDownloadStatus(itemId, DownloadStatus.DOWNLOADING.name, 0)
                    body.byteStream().use { input ->
                        part.outputStream().use { out ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastUpdate = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                out.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastUpdate >= PROGRESS_INTERVAL_MS) {
                                    lastUpdate = now
                                    val percent = if (total > 0L) {
                                        ((downloaded * 100) / total).toInt().coerceIn(0, 99)
                                    } else {
                                        0
                                    }
                                    downloadDao.updateDownloadStatus(itemId, DownloadStatus.DOWNLOADING.name, percent)
                                }
                            }
                            out.flush()
                        }
                    }
                }
            } finally {
                cancelHandle?.dispose()
            }
            currentCoroutineContext().ensureActive()
            if (part.exists()) {
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
            }
            currentCoroutineContext().ensureActive()
            val latest = downloadDao.getDownloadById(itemId)
            downloadDao.upsertDownload(
                DownloadRecordEntity(
                    id = itemId,
                    itemType = ITEM_TYPE,
                    itemId = itemId,
                    filePath = target.absolutePath,
                    status = DownloadStatus.COMPLETED.name,
                    progress = 100,
                    size = target.length(),
                    createdAt = System.currentTimeMillis(),
                    title = latest?.title ?: record?.title,
                    coverUrl = latest?.coverUrl ?: record?.coverUrl,
                    isPrecache = latest?.isPrecache ?: record?.isPrecache ?: isPrecache
                )
            )
            enforceCacheLimit()
        } catch (e: CancellationException) {
            runCatching { part.delete() }
            throw e
        } catch (t: Throwable) {
            if (!currentCoroutineContext().isActive) {
                runCatching { part.delete() }
                throw CancellationException("下载已取消", t)
            }
            Timber.w(t, "下载失败: %s", itemId)
            runCatching { part.delete() }
            runCatching { downloadDao.updateDownloadStatus(itemId, DownloadStatus.FAILED.name, 0) }
        } finally {
            jobs.computeIfPresent(itemId) { _, job -> if (job === currentJob) null else job }
        }
    }

    // ---------------------------------------------------------------------
    // 辅助
    // ---------------------------------------------------------------------

    private fun downloadDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        return File(base, "audio").apply { if (!exists()) mkdirs() }
    }

    private fun deleteLocalFiles(itemId: String) {
        runCatching {
            val dir = downloadDir()
            val prefix = sanitize(itemId) + "."
            dir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
        }
        runCatching {
            // 兼容运行期记录里的真实路径
            jobs[itemId]?.cancel()
        }
    }

    private fun sanitize(raw: String): String = raw.replace(Regex("[^A-Za-z0-9_]"), "_")

    private fun fileNameFor(item: PlayableItem, url: String): String {
        val ext = url.substringBefore('?').substringAfterLast('.', "mp3")
            .lowercase()
            .takeIf { it.length in 2..5 && it.all { ch -> ch.isLetterOrDigit() } }
            ?: "mp3"
        return sanitize(item.id) + "." + ext
    }

    private fun DownloadRecordEntity.toInfo(
        title: String? = this.title,
        coverUrl: String? = this.coverUrl,
        collectionId: String? = null,
        collectionTitle: String? = null
    ): DownloadInfo {
        val statusEnum = runCatching { DownloadStatus.valueOf(status) }.getOrDefault(DownloadStatus.NONE)
        val file = filePath?.let { File(it) }
        return DownloadInfo(
            itemId = itemId,
            status = statusEnum,
            progress = progress.coerceIn(0, 100),
            filePath = filePath,
            localUri = if (statusEnum == DownloadStatus.COMPLETED && file != null && file.exists()) {
                Uri.fromFile(file).toString()
            } else {
                null
            },
            title = title,
            coverUrl = coverUrl,
            sizeBytes = size.coerceAtLeast(0L),
            collectionId = collectionId,
            collectionTitle = collectionTitle,
            isPrecache = isPrecache
        )
    }

    private companion object {
        const val ITEM_TYPE = "EPISODE"
        const val PROGRESS_INTERVAL_MS = 300L
        const val STALE_PART_AGE_MS = 5 * 60_000L

        /** 喜马拉雅 CDN 对浏览器 UA 返回 403，ExoPlayer 风格 UA 可正常返回音频流 */
        const val HTTP_USER_AGENT = "ExoPlayerLib/1.4.1 (Linux; Android 13) ExoPlayerLib/1.4.1"

        /** B 站 CDN 需要网页 UA + 主站 Referer */
        const val BILI_WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
        const val BILI_REFERER = "https://www.bilibili.com/"
    }
}
