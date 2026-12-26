package com.freelist.domain.repository

import com.freelist.domain.model.PlayableItem

/** 解析后的播放地址与可选请求头 */
data class ResolvedAudio(
    val url: String,
    val headers: Map<String, String> = emptyMap()
)

/**
 * 统一播放地址解析。
 *
 * 外部平台（哔哩哔哩分 P、喜马拉雅会员 / 付费声音等）列表接口并不携带可直接播放的 URL，
 * 由本接口在真正需要开播时按条目所属内容源现取（结果通常带时效，需要短期缓存）。
 */
interface PlayUrlResolver {

    /** 解析条目的可播放地址；无公开地址（付费 / 已下架）或解析失败时返回 null */
    suspend fun resolve(item: PlayableItem): String?

    /** 解析播放地址与请求头（插件源可能需要 Referer / Cookie） */
    suspend fun resolveAudio(item: PlayableItem): ResolvedAudio? =
        resolve(item)?.let { ResolvedAudio(it) }
}