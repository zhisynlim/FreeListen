package com.freelist.data.ximalaya

/** 喜马拉雅来源的统一标识与前缀（collectionId / itemId 形如 `ximalaya:<原始ID>`） */
object XimalayaIds {
    const val PREFIX = "ximalaya:"
    const val PLATFORM = "ximalaya"
    const val LABEL = "喜马拉雅"

    fun collectionId(rawId: String): String = PREFIX + rawId

    fun itemId(rawId: String): String = PREFIX + rawId

    fun rawId(id: String): String = id.removePrefix(PREFIX)
}