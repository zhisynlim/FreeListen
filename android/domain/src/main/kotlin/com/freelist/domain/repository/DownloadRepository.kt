package com.freelist.domain.repository

import com.freelist.domain.model.DownloadInfo
import com.freelist.domain.model.PlayableItem
import kotlinx.coroutines.flow.Flow

/** 离线下载仓库：把音频文件下载到应用私有目录，并记录进度 */
interface DownloadRepository {

    /** 观察某条目的下载状态；未下载时发射 null */
    fun observeDownload(itemId: String): Flow<DownloadInfo?>

    /** 观察全部下载记录（节目列表逐行展示下载状态、批量下载用） */
    fun observeAllDownloads(): Flow<List<DownloadInfo>>

    /** 开始下载（已在下载或已完成时忽略）；若命中已有预缓存记录，会转为手动下载 */
    suspend fun startDownload(item: PlayableItem)

    /** 开始预缓存（手动下载 / 已预缓存时忽略；不覆盖手动下载记录） */
    suspend fun startPrecache(item: PlayableItem)

    /** 删除某条目的预缓存（若为手动下载则忽略） */
    suspend fun removePrecache(itemId: String)

    /** 暂停下载：保留进度记录与文件占位，状态置为 PAUSED */
    suspend fun pauseDownload(itemId: String)

    /** 取消下载并清理临时文件 */
    suspend fun cancelDownload(itemId: String)

    /** 删除已下载文件与下载记录 */
    suspend fun removeDownload(itemId: String)

    /** 清理全部已下载内容（清理缓存） */
    suspend fun clearAllDownloads()

    /** 按当前最大缓存设置删除最早下载的内容 */
    suspend fun enforceCacheLimit()

    /** 若已下载完成，返回可交给播放器的本地 file:// Uri，否则返回 null */
    suspend fun localUri(itemId: String): String?
}