package com.freelist.data.source

import com.freelist.domain.model.PlayableItem
import com.freelist.domain.repository.BilibiliRepository
import com.freelist.domain.repository.OtherSourcesRepository
import com.freelist.domain.repository.PlayUrlResolver
import com.freelist.domain.repository.ResolvedAudio
import com.freelist.domain.repository.XimalayaRepository
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [PlayUrlResolver] 默认实现：按条目所属内容源（collectionId 前缀）分发。
 * - `bili:` → 按 bvid + cid 现取 DASH 音频流地址
 * - `ximalaya:` → 按声音 id 查询 trackInfo 取 playUrl64 / playUrl32
 * - `plugin:` → 交给 JS 插件源的 audio() 现取地址与请求头
 */
@Singleton
class PlayUrlResolverImpl @Inject constructor(
    private val ximalayaRepository: XimalayaRepository,
    private val bilibiliRepository: BilibiliRepository,
    private val otherSourcesRepository: OtherSourcesRepository
) : PlayUrlResolver {

    override suspend fun resolve(item: PlayableItem): String? = resolveAudio(item)?.url

    override suspend fun resolveAudio(item: PlayableItem): ResolvedAudio? {
        val direct = item.audioUrl?.takeIf { it.isNotBlank() }
        // 本地已下载文件直接使用
        if (direct != null && (direct.startsWith("file://") || direct.startsWith("content://"))) {
            return ResolvedAudio(direct)
        }
        // 插件源音频地址带时效签名 / 防盗链，始终走插件 audio() 现取
        if (item.id.startsWith(PLUGIN_PREFIX)) {
            return otherSourcesRepository.resolveAudio(item)
        }
        return when {
            item.collectionId.startsWith(BILI_PREFIX) -> {
                val bvid = item.collectionId.removePrefix(BILI_PREFIX)
                val cid = item.platformItemId ?: item.id.removePrefix(BILI_PREFIX)
                if (bvid.isBlank() || cid.isBlank()) {
                    null
                } else {
                    runCatching { bilibiliRepository.playUrl(bvid, cid) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }?.let { ResolvedAudio(it) }
                }
            }
            item.collectionId.startsWith(XIMALAYA_PREFIX) || item.id.startsWith(XIMALAYA_PREFIX) -> {
                val trackId = item.platformItemId?.takeIf { it.isNotBlank() }
                    ?: item.id.removePrefix(XIMALAYA_PREFIX)
                if (trackId.isBlank()) {
                    null
                } else {
                    // 喜马拉雅直链带时效签名，且会员/听时取流需走登录态协议：始终现取新鲜地址
                    runCatching { ximalayaRepository.playUrl(trackId) }.getOrNull()
                        ?.takeIf { it.isNotBlank() }?.let { ResolvedAudio(it) }
                        ?: direct?.let { ResolvedAudio(it, item.audioHeaders.orEmpty()) }
                }
            }
            else -> direct?.let { ResolvedAudio(it, item.audioHeaders.orEmpty()) }
        }
    }

    private companion object {
        const val BILI_PREFIX = "bili:"
        const val XIMALAYA_PREFIX = "ximalaya:"
        const val PLUGIN_PREFIX = "plugin:"
    }
}
