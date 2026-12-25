package com.freelist.domain.repository

import com.freelist.common.Result
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.ListenQuota
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlatformCredentialState
import com.freelist.domain.model.RewardTaskResult
import kotlinx.coroutines.flow.Flow

/**
 * 喜马拉雅内容源仓库。
 *
 * - 公开内容：热播榜、分类、搜索、专辑详情、声音列表、播放地址（无需登录）
 * - 听时（rewards）：查询剩余听时、查询听时奖励任务、领取奖励（需用户自行导入极速版登录信息）
 */
interface XimalayaRepository {

    /** 热播榜专辑（categoryId = 0 为全站热门） */
    suspend fun hotAlbums(categoryId: Int = 0): List<ContentCollection>

    /** 关键词搜索专辑 */
    suspend fun searchAlbums(keyword: String): List<ContentCollection>

    /** 专辑详情 */
    suspend fun albumDetail(albumId: String): ContentCollection?

    /** 专辑下的声音（分页，默认按最新排序） */
    suspend fun albumTracks(albumId: String, pageId: Int = 1): List<PlayableItem>

    /** 拉取整张专辑的全部声音（自动翻页合并去重），用于构建完整播放列表 */
    suspend fun albumTracksAll(albumId: String): List<PlayableItem>

    /** 解析声音的播放地址（公开免费声音直接返回 CDN 地址） */
    suspend fun playUrl(trackId: String): String?

    // ---- 平台登录态（用户自行导入的 Cookie，仅保存在本机） ----

    fun observeCredential(): Flow<PlatformCredentialState>

    /** 导入极速版 Cookie / 登录信息；格式非法时返回失败 */
    suspend fun importCredential(raw: String): Result<PlatformCredentialState>

    suspend fun clearCredential()

    // ---- 听时 rewards ----

    /** 查询剩余听时（/lite-mobile/audi/func/v1/config） */
    suspend fun queryQuota(): Result<ListenQuota>

    /** 查询听时奖励任务（queryVipDurationTask） */
    suspend fun queryRewardTasks(): Result<RewardTaskResult>

    /** 领取听时奖励（rewardDuration） */
    suspend fun claimReward(): Result<RewardTaskResult>
}