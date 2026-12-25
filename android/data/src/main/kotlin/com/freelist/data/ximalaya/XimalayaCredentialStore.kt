package com.freelist.data.ximalaya

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.ximalayaCredentialsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "ximalaya_credentials")

/**
 * 喜马拉雅极速版登录信息（Cookie）本地存储。
 * 由用户自行在「我的 → 听时奖励」中粘贴导入，仅保存在本机 DataStore，不上传任何服务器。
 */
@Singleton
class XimalayaCredentialStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    data class Credential(val token: String, val deviceId: String) {
        /** 账号 UID（token 第一段） */
        val uid: String get() = token.substringBefore("&")

        /** 还原为极速版 App 使用的 Cookie 头 */
        val cookie: String
            get() = "1&_token=$token; 1&_device=android&$deviceId&3.4.10; " +
                "channel=and-f5; impl=com.ximalaya.ting.lite; appid=1463"
    }

    private object Keys {
        val TOKEN = stringPreferencesKey("token")
        val DEVICE_ID = stringPreferencesKey("device_id")
    }

    val credential: Flow<Credential?> = context.ximalayaCredentialsDataStore.data.map { prefs ->
        val token = prefs[Keys.TOKEN]?.takeIf { it.isNotBlank() }
        val device = prefs[Keys.DEVICE_ID]?.takeIf { it.isNotBlank() }
        if (token == null || device == null) null else Credential(token, device)
    }

    suspend fun save(raw: String): Credential {
        val parsed = parse(raw)
        context.ximalayaCredentialsDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = parsed.token
            prefs[Keys.DEVICE_ID] = parsed.deviceId
        }
        return parsed
    }

    /** 扫码登录等已经拿到 token / deviceId 的场景直接落库 */
    suspend fun saveDirect(token: String, deviceId: String): Credential {
        val trimmedToken = token.trim()
        val trimmedDevice = deviceId.trim().ifBlank { "qr" + System.currentTimeMillis().toString(16) }
        require(trimmedToken.isNotBlank()) { "登录令牌为空" }
        context.ximalayaCredentialsDataStore.edit { prefs ->
            prefs[Keys.TOKEN] = trimmedToken
            prefs[Keys.DEVICE_ID] = trimmedDevice
        }
        return Credential(trimmedToken, trimmedDevice)
    }

    suspend fun get(): Credential? = credential.first()

    suspend fun clear() {
        context.ximalayaCredentialsDataStore.edit { it.clear() }
    }

    companion object {
        private val COOKIE_PART =
            Regex("""(?:^|[;:\s"'`])1&_(token|device)\s*=\s*([^;\s"'`\\,]+)""")
        private val TOKEN_PATTERN = Regex("""^[1-9][0-9]{0,19}&[A-Za-z0-9._~+/=\-]{1,8192}$""")
        private val DEVICE_PATTERN = Regex("""^[A-Za-z0-9_.:\-]{1,128}$""")

        /**
         * 从用户粘贴的 Cookie 中解析 token 与 deviceId。
         * 期望形如：`1&_token=<uid>&<令牌>; 1&_device=android&<设备ID>&3.4.10; ...`
         */
        fun parse(raw: String): Credential {
            val text = raw.trim()
            if (text.isEmpty()) throw IllegalArgumentException("请粘贴喜马拉雅极速版登录信息")

            var token: String? = null
            var device: String? = null
            for (match in COOKIE_PART.findAll(text)) {
                when (match.groupValues[1]) {
                    "token" -> token = match.groupValues[2]
                    "device" -> {
                        val parts = match.groupValues[2].split("&")
                        if (parts.size > 1) device = parts[1]
                    }
                }
            }

            val rawToken: String = token?.trim()?.removePrefix("1&_token=")
                ?: throw IllegalArgumentException("未识别到登录令牌，请粘贴包含 1&_token=... 的完整 Cookie")
            val finalToken: String = rawToken.ifBlank {
                throw IllegalArgumentException("未识别到登录令牌，请粘贴包含 1&_token=... 的完整 Cookie")
            }
            if (!TOKEN_PATTERN.matches(finalToken)) {
                throw IllegalArgumentException("登录令牌格式不正确")
            }

            val finalDevice: String = device?.trim().orEmpty()
            if (finalDevice.isBlank() || !DEVICE_PATTERN.matches(finalDevice)) {
                throw IllegalArgumentException("缺少设备 ID（需包含 1&_device=android&<设备ID>&...），请粘贴完整 Cookie")
            }
            return Credential(finalToken, finalDevice)
        }
    }
}