package com.freelist.data.bilibili

/** 哔哩哔哩来源的统一标识与前缀（collectionId / itemId 形如 `bili:<原始ID>`） */
object BiliIds {
    const val PREFIX = "bili:"
    const val PLATFORM = "bilibili"
    const val LABEL = "哔哩哔哩"

    fun collectionId(bvid: String): String = PREFIX + bvid

    fun itemId(cid: String): String = PREFIX + cid

    fun rawBvid(collectionId: String): String = collectionId.removePrefix(PREFIX)
}
