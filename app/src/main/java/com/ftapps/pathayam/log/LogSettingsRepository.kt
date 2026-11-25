package com.ftapps.pathayam.log

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.logSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "log_settings")

class LogSettingsRepository(context: Context) {
    private val store = context.applicationContext.logSettingsStore

    val settings: Flow<LogSettings> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs ->
            LogSettings(
                level = prefs[LEVEL]?.let { name -> LogLevel.entries.firstOrNull { it.name == name } }
                    ?: LogSettings.DEFAULT_LEVEL,
                retentionDays = LogSettings.normalizeRetention(
                    prefs[RETENTION_DAYS] ?: LogSettings.DEFAULT_RETENTION_DAYS
                ),
            )
        }
        .distinctUntilChanged()

    suspend fun setLevel(level: LogLevel) {
        store.edit { it[LEVEL] = level.name }
    }

    suspend fun setRetentionDays(days: Int) {
        store.edit { it[RETENTION_DAYS] = LogSettings.normalizeRetention(days) }
    }

    private companion object {
        val LEVEL = stringPreferencesKey("level")
        val RETENTION_DAYS = intPreferencesKey("retention_days")
    }
}
