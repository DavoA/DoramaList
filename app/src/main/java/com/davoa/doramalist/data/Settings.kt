package com.davoa.doramalist.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class AppSettings(
    val apiKey: String = "",
    val theme: String = "SEOUL",
    val notifications: Boolean = true,
    val tgApiId: Int = 0,
    val tgApiHash: String = "",
    val tgChatId: Long = 0,
    val tgChatTitle: String = "",
    val deleteWatched: Boolean = true,
    val cacheLimitGb: Int = 4,
)

class SettingsRepository(private val context: Context) {
    private val keyApi = stringPreferencesKey("tmdb_key")
    private val keyTheme = stringPreferencesKey("theme")
    private val keyNotify = booleanPreferencesKey("notifications")

    private val keyTgId = intPreferencesKey("tg_api_id")
    private val keyTgHash = stringPreferencesKey("tg_api_hash")
    private val keyTgChat = longPreferencesKey("tg_chat")
    private val keyTgChatTitle = stringPreferencesKey("tg_chat_title")

    private val keyDeleteWatched = booleanPreferencesKey("delete_watched")
    private val keyCacheLimit = intPreferencesKey("cache_limit_gb")

    val settings: Flow<AppSettings> = context.store.data.map {
        AppSettings(
            apiKey = it[keyApi].orEmpty(),
            theme = it[keyTheme] ?: "SEOUL",
            notifications = it[keyNotify] ?: true,
            tgApiId = it[keyTgId] ?: 0,
            tgApiHash = it[keyTgHash].orEmpty(),
            tgChatId = it[keyTgChat] ?: 0,
            tgChatTitle = it[keyTgChatTitle].orEmpty(),
            deleteWatched = it[keyDeleteWatched] ?: true,
            cacheLimitGb = it[keyCacheLimit] ?: 4,
        )
    }

    suspend fun setApiKey(value: String) { context.store.edit { it[keyApi] = value.trim() } }
    suspend fun setTelegramKeys(id: Int, hash: String) {
        context.store.edit {
            it[keyTgId] = id
            it[keyTgHash] = hash.trim()
        }
    }

    suspend fun setTelegramChat(id: Long, title: String) {
        context.store.edit {
            it[keyTgChat] = id
            it[keyTgChatTitle] = title
        }
    }

    suspend fun setDeleteWatched(value: Boolean) { context.store.edit { it[keyDeleteWatched] = value } }
    suspend fun setCacheLimit(gb: Int) { context.store.edit { it[keyCacheLimit] = gb } }
    suspend fun setTheme(value: String) { context.store.edit { it[keyTheme] = value } }
    suspend fun setNotifications(value: Boolean) { context.store.edit { it[keyNotify] = value } }
}
