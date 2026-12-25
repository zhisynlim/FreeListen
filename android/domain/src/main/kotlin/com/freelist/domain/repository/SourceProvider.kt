package com.freelist.domain.repository

import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem
import com.freelist.domain.model.SourceType

/**
 * 内容来源抽象。RSS、本地导入、外部平台各自实现该接口，
 * 由 Registry 按来源类型路由，业务层不感知具体平台差异。
 */
interface SourceProvider {

    /** 该适配器对应的来源类型 */
    val sourceType: SourceType

    /** 检索内容（专辑 / 书籍） */
    suspend fun search(query: String): List<ContentCollection>

    /** 加载专辑 / 书籍详情与条目列表 */
    suspend fun loadCollection(collectionId: String): ContentCollection

    /** 加载单个可播放条目 */
    suspend fun loadItem(itemId: String): PlayableItem

    /**
     * 解析最终播放地址。
     * RSS / 本地直接返回原地址；外部平台按需解析时效地址。
     */
    suspend fun resolvePlaybackUrl(item: PlayableItem): String
}
