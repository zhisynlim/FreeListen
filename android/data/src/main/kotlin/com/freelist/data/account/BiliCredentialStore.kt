package com.freelist.data.account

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

private val Context.biliCredentialDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "bili_credentials")

/** 哔哩哔哩登录凭据（仅保存在本机 DataStore） */
data class BiliCredential(
    val uid: String,
    val sessData: String,
    val biliJct: String,
    val dedeUserId: String
) {
    /** 供请求携带的 Cookie 键值对 */
    val cookieMap: Map<String, String>
        get() = buildMap {
            put("SESSDATA", sessData)
            put("bili_jct", biliJct)
            put("DedeUserID", dedeUserId)
        }
}

@Singleton
class BiliCredentialStore @Inject constructor(
    @ApplicationContext private val context: Context
) {

    private object Keys {
        val UID = stringPreferencesKey("uid")
        val SESSDATA = stringPreferencesKey("sessdata")
        val BILI_JCT = stringPreferencesKey("bili_jct")
        val DEDE_USER_ID = stringPreferencesKey("dede_user_id")
    }

    val credential: Flow<BiliCredential?> = context.biliCredentialDataStore.data.map { prefs ->
        val sess = prefs[Keys.SESSDATA]?.takeIf { it.isNotBlank() } ?: return@map null
        val jct = prefs[Keys.BILI_JCT].orEmpty()
        val dede = prefs[Keys.DEDE_USER_ID]?.takeIf { it.isNotBlank() } ?: prefs[Keys.UID].orEmpty()
        if (dede.isBlank()) return@map null
        BiliCredential(
            uid = prefs[Keys.UID]?.takeIf { it.isNotBlank() } ?: dede,
            sessData = sess,
            biliJct = jct,
            dedeUserId = dede
        )
    }

    suspend fun save(credential: BiliCredential) {
        context.biliCredentialDataStore.edit { prefs ->
            prefs[Keys.UID] = credential.uid
            prefs[Keys.SESSDATA] = credential.sessData
            prefs[Keys.BILI_JCT] = credential.biliJct
            prefs[Keys.DEDE_USER_ID] = credential.dedeUserId
        }
    }

    suspend fun get(): BiliCredential? = credential.first()

    suspend fun clear() {
        context.biliCredentialDataStore.edit { it.clear() }
    }
}