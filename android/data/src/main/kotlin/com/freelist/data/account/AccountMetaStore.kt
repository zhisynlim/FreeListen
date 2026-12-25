package com.freelist.data.account

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.accountMetaDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "account_meta")

/** 账号附加信息（昵称 / 头像 / 登录方式 / 登录时间），按平台分别存储 */
data class AccountMeta(
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val loginMethod: String? = null,
    val loggedInAt: Long? = null
)

@Singleton
class AccountMetaStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private fun nicknameKey(platform: String) = stringPreferencesKey("${platform}_nickname")
    private fun avatarKey(platform: String) = stringPreferencesKey("${platform}_avatar")
    private fun methodKey(platform: String) = stringPreferencesKey("${platform}_method")
    private fun timeKey(platform: String) = longPreferencesKey("${platform}_at")

    fun observe(platform: String): Flow<AccountMeta> =
        context.accountMetaDataStore.data.map { prefs ->
            AccountMeta(
                nickname = prefs[nicknameKey(platform)]?.takeIf { it.isNotBlank() },
                avatarUrl = prefs[avatarKey(platform)]?.takeIf { it.isNotBlank() },
                loginMethod = prefs[methodKey(platform)]?.takeIf { it.isNotBlank() },
                loggedInAt = prefs[timeKey(platform)]?.takeIf { it > 0 }
            )
        }

    suspend fun save(platform: String, meta: AccountMeta) {
        context.accountMetaDataStore.edit { prefs ->
            meta.nickname?.let { prefs[nicknameKey(platform)] = it }
            meta.avatarUrl?.let { prefs[avatarKey(platform)] = it }
            meta.loginMethod?.let { prefs[methodKey(platform)] = it }
            meta.loggedInAt?.let { prefs[timeKey(platform)] = it }
        }
    }

    suspend fun get(platform: String): AccountMeta = observe(platform).first()

    suspend fun clear(platform: String) {
        context.accountMetaDataStore.edit { prefs ->
            prefs.remove(nicknameKey(platform))
            prefs.remove(avatarKey(platform))
            prefs.remove(methodKey(platform))
            prefs.remove(timeKey(platform))
        }
    }
}