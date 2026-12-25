package com.freelist.data.source

import com.freelist.domain.model.PlayableItem
import com.freelist.domain.repository.BilibiliRepository
import com.freelist.domain.repository.PlayUrlResolver
import com.freelist.domain.repository.XimalayaRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PlayUrlResolver] 默认实现：按条目所属内容源（collectionId 前缀）分发。
 * - `bili:` → 按 bvid + cid 现取 DASH 音频流地址
 * - `ximalaya:` → 按声音 id 查询 trackInfo 取 playUrl64 / playUrl32
 */
@Singleton
class PlayUrlResolverImpl @Inject constructor(
    private val ximalayaRepository: XimalayaRepository,
    private val bilibiliRepository: BilibiliRepository
) : PlayUrlResolver {

    override suspend fun resolve(item: PlayableItem): String? {
        val direct = item.audioUrl?.takeIf { it.isNotBlank() }
        // 本地已下载文件直接使用
        if (direct != null && (direct.startsWith("file://") || direct.startsWith("content://"))) return direct
        return when {
            item.collectionId.startsWith(BILI_PREFIX) -> {
                val bvid = item.collectionId.removePrefix(BILI_PREFIX)
                val cid = item.platformItemId ?: item.id.removePrefix(BILI_PREFIX)
                if (bvid.isBlank() || cid.isBlank()) {
                    null
                } else {
                    runCatching { bilibiliRepository.playUrl(bvid, cid) }.getOrNull()?.takeIf { it.isNotBlank() }
                }
            }
            item.collectionId.startsWith(XIMALAYA_PREFIX) || item.id.startsWith(XIMALAYA_PREFIX) -> {
                val trackId = item.platformItemId?.takeIf { it.isNotBlank() }
                    ?: item.id.removePrefix(XIMALAYA_PREFIX)
                if (trackId.isBlank()) {
                    null
                } else {
                    // 喜马拉雅直链带时效签名，且会员/听时取流需走登录态协议：始终现取新鲜地址
                    runCatching { ximalayaRepository.playUrl(trackId) }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: direct
                }
            }
            else -> direct
        }
    }

    private companion object {
        const val BILI_PREFIX = "bili:"
        const val XIMALAYA_PREFIX = "ximalaya:"
    }
}