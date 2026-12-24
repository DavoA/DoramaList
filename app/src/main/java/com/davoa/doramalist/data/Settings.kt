package com.davoa.doramalist.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class AppSettings(
    val apiKey: String = "",
    val theme: String = "SEOUL",
    val notifications: Boolean = true,
)

class SettingsRepository(private val context: Context) {
    private val keyApi = stringPreferencesKey("tmdb_key")
    private val keyTheme = stringPreferencesKey("theme")
    private val keyNotify = booleanPreferencesKey("notifications")

    val settings: Flow<AppSettings> = context.store.data.map {
        AppSettings(
            apiKey = it[keyApi].orEmpty(),
            theme = it[keyTheme] ?: "SEOUL",
            notifications = it[keyNotify] ?: true,
        )
    }

    suspend fun setApiKey(value: String) { context.store.edit { it[keyApi] = value.trim() } }
    suspend fun setTheme(value: String) { context.store.edit { it[keyTheme] = value } }
    suspend fun setNotifications(value: Boolean) { context.store.edit { it[keyNotify] = value } }
}
