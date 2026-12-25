package com.freelist.core.network.bilibili

import java.net.URLEncoder
import java.security.MessageDigest

/**
 * B 站 Web 端 WBI 签名算法（mixinKey 置换 + md5）。
 * 实现思路参考 bili-music / bbplayer / biu / PiliPlus 等同源第三方实现。
 */
internal object BiliWbiSigner {

    private val MIXIN_KEY_ENC_TAB = intArrayOf(
        46, 47, 18, 2, 53, 8, 23, 32, 15, 50, 10, 31, 58, 3, 45, 35,
        27, 43, 5, 49, 33, 9, 42, 19, 29, 28, 14, 39, 12, 38, 41, 13,
        37, 48, 7, 16, 24, 55, 40, 61, 26, 17, 0, 1, 60, 51, 30, 4,
        22, 25, 54, 21, 56, 59, 6, 63, 57, 62, 11, 36, 20, 34, 44, 52
    )

    private val CHR_FILTER = Regex("[!'()*]")

    private fun lastSegment(url: String): String {
        val name = url.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    /** 对参数集合做 WBI 签名，返回带 wts / w_rid 的新参数集合 */
    fun sign(
        params: Map<String, String>,
        imgUrl: String,
        subUrl: String
    ): Map<String, String> {
        val mixinKey = buildString {
            val orig = lastSegment(imgUrl) + lastSegment(subUrl)
            for (i in 0 until 32) append(orig[MIXIN_KEY_ENC_TAB[i]])
        }
        val merged = params + ("wts" to (System.currentTimeMillis() / 1000).toString())
        val query = merged.keys.sorted().joinToString("&") { key ->
            val value = merged[key].orEmpty().replace(CHR_FILTER, "")
            "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
        }
        val wRid = md5Hex("$query$mixinKey")
        return merged + ("w_rid" to wRid)
    }

    private fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
