package com.freelist.domain.repository

import com.freelist.common.Result
import com.freelist.domain.model.SyncConfig
import com.freelist.domain.model.SyncSummary
import kotlinx.coroutines.flow.Flow

/**
 * 坚果云（WebDAV）同步仓库：
 * 把已登录账号、书架、分组、收听记录与进度、书签、订阅源备份到云端，换机后可恢复。
 */
interface SyncRepository {

    val config: Flow<SyncConfig>

    /** 最近一次成功同步的时间戳（毫秒），null 表示从未同步 */
    val lastSyncAt: Flow<Long?>

    suspend fun saveConfig(config: SyncConfig)

    /** 用传入的（未保存的）配置测试 WebDAV 连通性 */
    suspend fun testConnection(config: SyncConfig): Result<Unit>

    /** 上传本机数据到云端 */
    suspend fun upload(): Result<SyncSummary>

    /** 从云端下载并合并恢复到本机 */
    suspend fun download(): Result<SyncSummary>
}