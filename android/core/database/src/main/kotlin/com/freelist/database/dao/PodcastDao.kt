package com.freelist.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.freelist.database.entity.EpisodeEntity
import com.freelist.database.entity.PodcastEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {

    // ---- 专辑 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcast(podcast: PodcastEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPodcasts(podcasts: List<PodcastEntity>)

    @Query("SELECT * FROM podcast ORDER BY subscribedAt DESC")
    fun observePodcasts(): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM podcast WHERE id = :id")
    suspend fun getPodcastById(id: String): PodcastEntity?

    @Query("SELECT * FROM podcast WHERE id = :id")
    fun observePodcastById(id: String): Flow<PodcastEntity?>

    @Delete
    suspend fun deletePodcast(podcast: PodcastEntity)

    @Query("DELETE FROM podcast WHERE id = :id")
    suspend fun deletePodcastById(id: String)

    @Query("UPDATE podcast SET groupTag = :groupTag WHERE id = :id")
    suspend fun updatePodcastGroupTag(id: String, groupTag: String?)

    @Query("UPDATE podcast SET title = :title WHERE id = :id")
    suspend fun updatePodcastTitle(id: String, title: String)

    @Query("UPDATE podcast SET groupTag = NULL WHERE groupTag = :groupTag")
    suspend fun clearPodcastGroupTag(groupTag: String?)

    // ---- 单集 ----

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisode(episode: EpisodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<EpisodeEntity>)

    @Query("SELECT * FROM episode WHERE podcastId = :podcastId ORDER BY publishedAt ASC, id ASC")
    fun observeEpisodes(podcastId: String): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episode")
    fun observeAllEpisodes(): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episode WHERE id = :id")
    suspend fun getEpisodeById(id: String): EpisodeEntity?

    @Query("UPDATE episode SET positionMs = :positionMs WHERE id = :id")
    suspend fun updateEpisodePosition(id: String, positionMs: Long)

    @Query("UPDATE episode SET downloaded = :downloaded WHERE id = :id")
    suspend fun updateEpisodeDownloaded(id: String, downloaded: Boolean)

    @Delete
    suspend fun deleteEpisode(episode: EpisodeEntity)
}
