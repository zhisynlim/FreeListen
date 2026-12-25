package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.ExternalSourceEntity
import com.freelist.database.entity.SourceMappingEntity
import com.freelist.database.entity.SubscriptionGroupEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceDao {

    // ---- 外部平台源配置 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalSource(source: ExternalSourceEntity)

    @Query("SELECT * FROM external_source WHERE platformType = :platformType")
    suspend fun getExternalSource(platformType: String): ExternalSourceEntity?

    @Query("SELECT * FROM external_source WHERE enabled = 1")
    fun observeEnabledSources(): Flow<List<ExternalSourceEntity>>

    // ---- 条目映射 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMapping(mapping: SourceMappingEntity)

    @Query("SELECT * FROM source_mapping WHERE localItemId = :localItemId")
    suspend fun getMapping(localItemId: String): SourceMappingEntity?

    // ---- 分组 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroup(group: SubscriptionGroupEntity)

    @Query("SELECT * FROM subscription_group ORDER BY sortOrder ASC, name ASC")
    fun observeGroups(): Flow<List<SubscriptionGroupEntity>>

    @Query("DELETE FROM subscription_group WHERE id = :id")
    suspend fun deleteGroup(id: String)

    @Query("UPDATE subscription_group SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateGroupSortOrder(id: String, sortOrder: Int)

    @Query("UPDATE subscription_group SET name = :name WHERE id = :id")
    suspend fun updateGroupName(id: String, name: String)
}
