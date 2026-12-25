package com.freelist.database.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** 外部平台源配置表 */
@Entity(tableName = "external_source")
data class ExternalSourceEntity(
    @PrimaryKey val id: String,
    val platformType: String,
    val authStatus: String,
    /** 加密凭据引用，不存明文 */
    val credentialRef: String?,
    val lastSyncedAt: Long?,
    val enabled: Boolean = true
)

/** 本地条目 ↔ 外部平台映射表，复合主键 */
@Entity(
    tableName = "source_mapping",
    primaryKeys = ["localItemId", "sourceType"]
)
data class SourceMappingEntity(
    val localItemId: String,
    val sourceType: String,
    val platformCollectionId: String?,
    val platformItemId: String?,
    val snapshotAt: Long?
)
