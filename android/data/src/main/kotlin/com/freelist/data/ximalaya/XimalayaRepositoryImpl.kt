package com.freelist.data.ximalaya

import com.freelist.common.AppError
import com.freelist.common.Result
import com.freelist.core.network.ximalaya.XmAlbum
import com.freelist.core.network.ximalaya.XmTrack
import com.freelist.core.network.ximalaya.XimalayaApi
import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.ListenQuota
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.PlatformCredentialState
import com.freelist.domain.model.PlatformRef
import com.freelist.domain.model.RewardTaskResult
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.XimalayaRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 喜马拉雅内容源仓库实现：把网络层模型映射为领域模型（ContentCollection / PlayableItem），
 * 并实现听时（rewards）相关能力。
 */
@Singleton
class XimalayaRepositoryImpl @Inject constructor(
    private val api: XimalayaApi,
    private val credentialStore: XimalayaCredentialStore
) : XimalayaRepository {

    override suspend fun hotAlbums(categoryId: Int): List<ContentCollection> =
        api.hotAlbums(categoryId).map { it.toCollection() }

    override suspend fun searchAlbums(keyword: String): List<ContentCollection> =
        api.searchAlbums(keyword).map { it.toCollection() }

    override suspend fun albumDetail(albumId: String): ContentCollection? =
        api.albumInfo(XimalayaIds.rawId(albumId))?.toCollection()

    override suspend fun albumTracks(albumId: String, pageId: Int): List<PlayableItem> =
        api.albumTracks(XimalayaIds.rawId(albumId), pageId)?.tracks.orEmpty()
            .sortedWith(trackListeningOrder)
            .map { it.toPlayableItem(XimalayaIds.rawId(albumId)) }

    override suspend fun albumTracksAll(albumId: String): List<PlayableItem> {
        val rawId = XimalayaIds.rawId(albumId)
        val first = runCatching { api.albumTracks(rawId, 1, pageSize = ALL_TRACKS_PAGE_SIZE) }.getOrNull()
            ?: return emptyList()
        val lastPage = first.maxPageId.coerceAtMost(MAX_ALL_PAGES)
        val rest: List<XmTrack> = if (lastPage <= 1) {
            emptyList()
        } else {
            coroutineScope {
                (2..lastPage).map { page ->
                    async {
                        runCatching { api.albumTracks(rawId, page, pageSize = ALL_TRACKS_PAGE_SIZE)?.tracks }
                            .getOrNull()
                            .orEmpty()
                    }
                }.awaitAll().flatten()
            }
        }
        return (first.tracks + rest)
            .distinctBy { it.id }
            .sortedWith(trackListeningOrder)
            .map { it.toPlayableItem(rawId) }
    }

    /**
     * 取可播放地址：
     * 1. 先查公开声音信息；免费/已授权声音使用新鲜直链（避免详情页缓存地址过期）
     * 2. 付费/会员专享：已登录且有听时（或新设备赠听时）时走 baseInfo + 听时参数换完整音频
     * 3. 仍未拿到完整地址时尝试 /mobile/track/pay 还原会员音频；最后回退公开地址
     */
    override suspend fun playUrl(trackId: String): String? {
        val rawId = XimalayaIds.rawId(trackId)
        val public = runCatching { api.trackInfo(rawId) }.getOrNull()
        val publicUrl = public?.playUrls?.firstOrNull()
        val previewOnly = public?.isPreview == true || public?.isTrial == true
        val restricted = public != null && public.isPaid && public.isAuthorized != true
        if (!restricted && !previewOnly && !publicUrl.isNullOrBlank()) return publicUrl

        val credential = credentialStore.credential.first()
        if (credential != null) {
            val quota = runCatching {
                api.queryListenQuota(credential.cookie, credential.uid, credential.deviceId)
            }.getOrNull()
            val canUseQuota = quota != null && (quota.newDevice || quota.remainingSeconds > 0)
            val authorized = if (canUseQuota && (restricted || public == null)) {
                runCatching {
                    api.authorizedTrackInfo(rawId, credential.cookie, credential.uid, credential.deviceId, quota!!)
                }.getOrNull()
            } else {
                null
            }
            val authorizedUrl = authorized
                ?.takeIf { !it.isPreview && !it.isTrial }
                ?.playUrls
                ?.firstOrNull()
            if (!authorizedUrl.isNullOrBlank()) return authorizedUrl

            if (restricted || previewOnly || public == null) {
                val paidUrl = runCatching {
                    api.paidTrackUrl(rawId, credential.cookie, credential.uid)
                }.getOrNull()
                if (!paidUrl.isNullOrBlank()) return paidUrl
            }
        }
        return publicUrl
    }

    // ---------------------------------------------------------------------
    // 平台登录态（仅本地保存用户自行导入的 Cookie）
    // ---------------------------------------------------------------------

    override fun observeCredential(): Flow<PlatformCredentialState> =
        credentialStore.credential.map { credential ->
            PlatformCredentialState(loggedIn = credential != null, uid = credential?.uid)
        }

    override suspend fun importCredential(raw: String): Result<PlatformCredentialState> = try {
        val saved = credentialStore.save(raw)
        Result.Success(PlatformCredentialState(loggedIn = true, uid = saved.uid))
    } catch (e: IllegalArgumentException) {
        Result.Failure(AppError.Remote(e.message ?: "登录信息格式不正确"))
    } catch (t: Throwable) {
        Result.Failure(t.toAppError())
    }

    override suspend fun clearCredential() {
        credentialStore.clear()
    }

    // ---------------------------------------------------------------------
    // 听时 rewards
    // ---------------------------------------------------------------------

    override suspend fun queryQuota(): Result<ListenQuota> {
        val credential = credentialStore.credential.first()
            ?: return Result.Failure(AppError.Unauthorized(XimalayaIds.LABEL))
        return try {
            val quota = api.queryListenQuota(credential.cookie, credential.uid, credential.deviceId)
            if (quota == null) {
                Result.Failure(AppError.Remote("听时余额获取失败，登录信息可能已失效，请重新导入"))
            } else {
                Result.Success(
                    ListenQuota(
                        remainingSeconds = quota.remainingSeconds,
                        newDevice = quota.newDevice,
                        checkedAt = System.currentTimeMillis()
                    )
                )
            }
        } catch (t: Throwable) {
            Result.Failure(t.toAppError())
        }
    }

    override suspend fun queryRewardTasks(): Result<RewardTaskResult> {
        val credential = credentialStore.credential.first()
            ?: return Result.Failure(AppError.Unauthorized(XimalayaIds.LABEL))
        return try {
            val welfare = api.queryRewardTasks(credential.cookie)
            if (welfare.successful) {
                Result.Success(RewardTaskResult(true, welfare.message, welfare.remainingSeconds))
            } else {
                Result.Failure(AppError.Remote(welfare.message))
            }
        } catch (t: Throwable) {
            Result.Failure(t.toAppError())
        }
    }

    override suspend fun claimReward(): Result<RewardTaskResult> {
        val credential = credentialStore.credential.first()
            ?: return Result.Failure(AppError.Unauthorized(XimalayaIds.LABEL))
        return try {
            val welfare = api.claimReward(credential.cookie, credential.uid, credential.deviceId)
            if (welfare.successful) {
                // 领取成功后立即刷新余额，界面可直接显示最新可用听时
                val latest = runCatching {
                    api.queryListenQuota(credential.cookie, credential.uid, credential.deviceId)?.remainingSeconds
                }.getOrNull()
                Result.Success(
                    RewardTaskResult(
                        true,
                        welfare.message,
                        latest ?: welfare.remainingSeconds
                    )
                )
            } else {
                Result.Failure(AppError.Remote(welfare.message))
            }
        } catch (t: Throwable) {
            Result.Failure(t.toAppError())
        }
    }

    // ---------------------------------------------------------------------
    // 映射
    // ---------------------------------------------------------------------

    private fun XmAlbum.toCollection(): ContentCollection = ContentCollection(
        id = XimalayaIds.collectionId(id),
        sourceType = SourceType.EXTERNAL_PLATFORM,
        title = title.ifBlank { "未命名专辑" },
        author = author.ifBlank { null },
        coverUrl = coverUrl,
        description = description.ifBlank { null },
        category = category,
        updatedAt = null,
        itemCount = trackCount,
        platformRef = PlatformRef(XimalayaIds.PLATFORM, id),
        isFinished = isFinished,
        isPaid = isPaid
    )

    private fun XmTrack.toPlayableItem(fallbackAlbumId: String): PlayableItem {
        val album = albumId.ifBlank { fallbackAlbumId }
        return PlayableItem(
            id = XimalayaIds.itemId(id),
            collectionId = XimalayaIds.collectionId(album),
            sourceType = SourceType.EXTERNAL_PLATFORM,
            title = title.ifBlank { "未命名声音" },
            audioUrl = playUrl64 ?: playUrl32,
            platformItemId = id,
            publishedAt = createdAt,
            durationMs = durationSeconds.takeIf { it > 0 }?.times(1000L),
            description = null,
            positionMs = 0L,
            listened = false,
            downloaded = false,
            favorited = false,
            coverUrl = coverUrl
        )
    }

    private fun Throwable.toAppError(): AppError = when (this) {
        is IOException -> AppError.NetworkUnavailable
        else -> {
            Timber.w(this, "Ximalaya request failed")
            AppError.Unknown(this)
        }
    }

    private companion object {
        /** 听书顺序：优先官方集数序号 orderNo 升序，其次按发布时间升序 */
        val trackListeningOrder: Comparator<XmTrack> = compareBy<XmTrack> { it.orderNo ?: Int.MAX_VALUE }
            .thenBy { it.createdAt ?: Long.MAX_VALUE }

        /** 整专辑拉取时的单页条数（接口上限约 200 条） */
        const val ALL_TRACKS_PAGE_SIZE = 200

        /** 整专辑最多翻页数（防止异常 maxPageId 导致请求爆炸） */
        const val MAX_ALL_PAGES = 40
    }
}