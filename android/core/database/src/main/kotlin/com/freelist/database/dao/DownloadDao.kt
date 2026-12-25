package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.DownloadRecordEntity
import com.freelist.database.entity.QueueItemEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    // ---- 下载记录 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownload(record: DownloadRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloads(records: List<DownloadRecordEntity>)

    @Query("SELECT * FROM download_record ORDER BY createdAt DESC")
    fun observeDownloads(): Flow<List<DownloadRecordEntity>>

    @Query("SELECT * FROM download_record WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun getDownload(itemType: String, itemId: String): DownloadRecordEntity?

    @Query("SELECT * FROM download_record WHERE id = :id")
    fun observeDownloadById(id: String): Flow<DownloadRecordEntity?>

    @Query("SELECT * FROM download_record WHERE id = :id")
    suspend fun getDownloadById(id: String): DownloadRecordEntity?

    @Query("UPDATE download_record SET status = :status, progress = :progress WHERE id = :id")
    suspend fun updateDownloadStatus(id: String, status: String, progress: Int)

    @Query("UPDATE download_record SET title = :title, coverUrl = :coverUrl WHERE id = :id")
    suspend fun updateDownloadMeta(id: String, title: String?, coverUrl: String?)

    @Query("DELETE FROM download_record WHERE id = :id")
    suspend fun deleteDownload(id: String)

    /** 用户手动下载命中已有预缓存记录时，转为手动下载，避免被缓存上限自动清理 */
    @Query("UPDATE download_record SET isPrecache = 0 WHERE id = :id")
    suspend fun markManualDownload(id: String)

    @Query("SELECT * FROM download_record WHERE status = 'COMPLETED' ORDER BY createdAt ASC")
    suspend fun getCompletedDownloads(): List<DownloadRecordEntity>

    @Query("SELECT * FROM download_record ORDER BY createdAt ASC")
    suspend fun getAllDownloads(): List<DownloadRecordEntity>

    // ---- 播放队列 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertQueueItem(item: QueueItemEntity)

    @Query("SELECT * FROM queue_item ORDER BY queueOrder ASC")
    fun observeQueue(): Flow<List<QueueItemEntity>>

    @Query("DELETE FROM queue_item WHERE itemType = :itemType AND itemId = :itemId")
    suspend fun deleteQueueItem(itemType: String, itemId: String)

    @Query("DELETE FROM queue_item")
    suspend fun clearQueue()
}
