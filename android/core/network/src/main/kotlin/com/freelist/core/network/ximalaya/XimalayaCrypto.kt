package com.freelist.core.network.ximalaya

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 喜马拉雅移动端协议的加解密常量（仅做协议互通）：
 * - AES/ECB/PKCS5Padding 解密播放地址列表与听时字段
 * - MD5 生成听时接口（/lite-mobile/audi/func/v1 系列）签名
 */
internal object XimalayaCrypto {

    private val playKey: ByteArray = hex("bf56792c145e706d1dd26c04feba6a8c")
    private val durationKey: ByteArray = "jkq1hsksjxg4mf2y".toByteArray(Charsets.US_ASCII)
    private const val ACTIVITY_MATERIAL = "q35435432sadks2i3546p2ndkcaqiwurhqfebt4kn"
    private const val REWARD_SALT = "0ab3443b71834b33be675af744d76ef0aaa74cd2b60c4b67"
    private val ticketMaterial: ByteArray =
        hex("b0b1a8ac34e66efa95c7f4157cf8b6ba33dfc2075e41fb964f2e12dcaa")
    private val paidFileKey: ByteArray = hex("6130516e6a54614139596963526a3748")
    private val paidEpKey: ByteArray = "MZe3GV3txvMOKb1p".toByteArray(Charsets.US_ASCII)

    /** 听时接口签名：参数按 key 排序拼接后追加材料串，转小写再做 MD5 */
    fun activitySignature(params: Map<String, String>): String {
        val canonical = buildString {
            params.keys.sorted().forEach { key ->
                append(key).append('=').append(params[key]).append('&')
            }
            append(ACTIVITY_MATERIAL)
        }
        val raw = canonical.toByteArray(Charsets.UTF_8)
        for (i in raw.indices) {
            val b = raw[i].toInt()
            if (b in 65..90) raw[i] = (b + 32).toByte()
        }
        return md5Hex(raw)
    }

    /** 听时领取签名：md5("requestId&uid&ts&salt") */
    fun rewardSignature(requestId: String, uid: String, timestamp: Long): String =
        md5Hex("$requestId&$uid&$timestamp&$REWARD_SALT".toByteArray(Charsets.UTF_8))

    /**
     * 福利/取流接口使用的 TAC ticket（参考开源协议实现）：
     * payload(4 秒时间戳 + 16 位 md5(uid|deviceId) + 16 位 uuid^identity) + SHA256(payload + "TAC" + ticketMaterial + suffix)
     */
    fun freshTicket(
        uid: String,
        deviceId: String,
        attributes: String = "b=lite&s=lite_track_play_url&&u=$uid"
    ): String {
        val identity = md5Bytes("$uid|$deviceId")
        val uuid = ByteArray(16)
        SecureRandom().nextBytes(uuid)
        uuid[6] = ((uuid[6].toInt() and 0x0F) or 0x40).toByte()
        uuid[8] = ((uuid[8].toInt() and 0x3F) or 0x80).toByte()
        val seconds = (System.currentTimeMillis() / 1000L).toInt()
        val payload = ByteArray(4 + 16 + 16)
        payload[0] = ((seconds ushr 24) and 0xFF).toByte()
        payload[1] = ((seconds ushr 16) and 0xFF).toByte()
        payload[2] = ((seconds ushr 8) and 0xFF).toByte()
        payload[3] = (seconds and 0xFF).toByte()
        System.arraycopy(identity, 0, payload, 4, 16)
        for (i in 0 until 16) {
            payload[20 + i] = (uuid[i].toInt() xor identity[i].toInt()).toByte()
        }
        val suffix = "com.ximalaya.ting.lite!1.3.24!3.4.10.3!$attributes".toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(payload)
            update("TAC".toByteArray(Charsets.US_ASCII))
            update(ticketMaterial)
            update(suffix)
        }.digest()
        val all = ByteArray(payload.size + digest.size + suffix.size)
        System.arraycopy(payload, 0, all, 0, payload.size)
        System.arraycopy(digest, 0, all, payload.size, digest.size)
        System.arraycopy(suffix, 0, all, payload.size + digest.size, suffix.size)
        val encoded = Base64.encodeToString(all, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "TAC$encoded"
    }

    fun decryptPlay(value: String): String? = aesDecrypt(value, playKey)

    /** 加密 baseInfo 请求参数（playKey AES/ECB/PKCS5，Base64Url 并按 76 字符换行） */
    fun encryptPlay(json: String): String? = try {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(playKey, "AES"))
        val encrypted = cipher.doFinal(json.toByteArray(Charsets.UTF_8))
        val b64 = Base64.encodeToString(encrypted, Base64.URL_SAFE or Base64.NO_WRAP)
        b64.chunked(76).joinToString("\n") + "\n"
    } catch (t: Throwable) {
        null
    }

    /**
     * 还原付费声音的完整播放地址（/mobile/track/pay 返回的 fileId + ep + domain + apiVersion）。
     * 参考 XMPlus / xmly 协议：fileId 用 paidFileKey 解密；ep 经 RC4 解密为
     * buy_key-token-sign-timestamp。
     */
    fun paidMediaUrl(
        fileId: String,
        ep: String,
        domain: String,
        apiVersion: String,
        duration: Long,
        uid: String
    ): String? {
        return try {
        val filename = aesDecrypt(fileId, paidFileKey)?.trim().orEmpty()
        if (!Regex("^[A-Za-z0-9][A-Za-z0-9/_.-]*\\.(?:m4a|mp3)$").matches(filename)) return null
        if (filename.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        val encryptedEp = decodeBase64(ep)
        if (encryptedEp.isEmpty()) return null
        val plainEp = String(rc4(encryptedEp, paidEpKey), Charsets.UTF_8).trim()
        val parts = plainEp.split('-')
        if (parts.size != 4 || parts.any { it.isEmpty() }) return null
        if (!Regex("^[a-fA-F0-9]{32}$").matches(parts[1])) return null
        if (!Regex("^[0-9]{10,20}$").matches(parts[3])) return null
        if (!Regex("^[0-9]+\\.[0-9]+\\.[0-9]+$").matches(apiVersion)) return null
        val origin = domain.trim().trimEnd('/')
        if (!origin.startsWith("http://") && !origin.startsWith("https://")) return null
        val safeUid = uid.filter(Char::isDigit)
        if (safeUid.isEmpty()) return null
        "$origin/download/$apiVersion/$filename" +
            "?buy_key=${parts[0]}&duration=$duration&sign=${parts[1]}" +
            "&timestamp=${parts[3]}&token=${parts[2]}&uid=$safeUid&is_charge=true"
        } catch (t: Throwable) {
            null
        }
    }

    private fun rc4(data: ByteArray, key: ByteArray): ByteArray {
        val state = IntArray(256) { it }
        var j = 0
        for (i in 0 until 256) {
            j = (j + state[i] + key[i % key.size].toInt().and(0xFF)) and 0xFF
            val tmp = state[i]; state[i] = state[j]; state[j] = tmp
        }
        val out = data.copyOf()
        var i = 0
        j = 0
        for (n in out.indices) {
            i = (i + 1) and 0xFF
            j = (j + state[i]) and 0xFF
            val tmp = state[i]; state[i] = state[j]; state[j] = tmp
            out[n] = (out[n].toInt() xor state[(state[i] + state[j]) and 0xFF]).toByte()
        }
        return out
    }

    fun decryptDuration(value: String): String? = aesDecrypt(value, durationKey)

    private fun aesDecrypt(value: String, key: ByteArray): String? = try {
        val text = value.replace("\r", "").replace("\n", "")
        val bytes = decodeBase64(text)
        if (bytes.isEmpty() || bytes.size % 16 != 0) {
            null
        } else {
            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
            String(cipher.doFinal(bytes), Charsets.UTF_8)
        }
    } catch (t: Throwable) {
        null
    }

    private fun decodeBase64(text: String): ByteArray {
        val standard = text.replace('-', '+').replace('_', '/')
        return try {
            Base64.decode(standard, Base64.DEFAULT)
        } catch (_: IllegalArgumentException) {
            Base64.decode(text, Base64.URL_SAFE)
        }
    }

    private fun md5Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun md5Bytes(text: String): ByteArray =
        MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))

    private fun hex(value: String): ByteArray =
        ByteArray(value.length / 2) { i ->
            value.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
}