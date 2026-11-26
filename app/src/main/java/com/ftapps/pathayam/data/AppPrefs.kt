package com.ftapps.pathayam.data

import com.ftapps.pathayam.domain.backup.BackupSchedule
import androidx.datastore.preferences.core.intPreferencesKey
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "app_prefs")

class AppPrefs(context: Context) {
    private val store = context.applicationContext.appPrefsStore

    private val data: Flow<Preferences> = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val lastHouseholdId: Flow<String?> = data.map { it[LAST_HOUSEHOLD] }.distinctUntilChanged()
    val biometricEnabled: Flow<Boolean> = data.map { it[BIOMETRIC] ?: false }.distinctUntilChanged()
    val tourSeen: Flow<Boolean> = data.map { it[TOUR_SEEN] ?: false }.distinctUntilChanged()
    val widgetHouseholdId: Flow<String?> = data.map { it[WIDGET_HOUSEHOLD] }.distinctUntilChanged()
    val backupEveryDays: Flow<Int> = data.map { prefs ->
        prefs[BACKUP_EVERY_DAYS]?.let(BackupSchedule::normalizeEveryDays)
            ?: if (prefs[DAILY_BACKUP] == false) BackupSchedule.OFF else BackupSchedule.DEFAULT_EVERY_DAYS
    }.distinctUntilChanged()
    val backupHour: Flow<Int> = data.map { BackupSchedule.normalizeHour(it[BACKUP_HOUR]) }.distinctUntilChanged()
    val backupKeepDays: Flow<Int> = data.map { BackupSchedule.normalizeKeepDays(it[BACKUP_KEEP_DAYS]) }.distinctUntilChanged()
    val safetyKeep: Flow<Int> = data.map { BackupSchedule.normalizeSafetyKeep(it[SAFETY_KEEP]) }.distinctUntilChanged()
    val oneDriveNeedsReconnect: Flow<Boolean> = data.map { it[ONEDRIVE_RECONNECT] ?: false }.distinctUntilChanged()
    val oneDriveAccount: Flow<String?> = data.map { it[ONEDRIVE_ACCOUNT] }.distinctUntilChanged()

    suspend fun setLastHousehold(hid: String?) = store.edit { if (hid == null) it.remove(LAST_HOUSEHOLD) else it[LAST_HOUSEHOLD] = hid }
    suspend fun setBiometric(enabled: Boolean) = store.edit { it[BIOMETRIC] = enabled }
    suspend fun setTourSeen() = store.edit { it[TOUR_SEEN] = true }
    suspend fun setWidgetHousehold(hid: String?) = store.edit { if (hid == null) it.remove(WIDGET_HOUSEHOLD) else it[WIDGET_HOUSEHOLD] = hid }
    suspend fun setBackupEveryDays(days: Int) = store.edit { it[BACKUP_EVERY_DAYS] = BackupSchedule.normalizeEveryDays(days) }
    suspend fun setBackupHour(hour: Int) = store.edit { it[BACKUP_HOUR] = BackupSchedule.normalizeHour(hour) }
    suspend fun setBackupKeepDays(days: Int) = store.edit { it[BACKUP_KEEP_DAYS] = BackupSchedule.normalizeKeepDays(days) }
    suspend fun setSafetyKeep(count: Int) = store.edit { it[SAFETY_KEEP] = BackupSchedule.normalizeSafetyKeep(count) }
    suspend fun setOneDriveNeedsReconnect(value: Boolean) = store.edit { it[ONEDRIVE_RECONNECT] = value }
    suspend fun setOneDriveAccount(name: String?) = store.edit { if (name == null) it.remove(ONEDRIVE_ACCOUNT) else it[ONEDRIVE_ACCOUNT] = name }

    suspend fun lastHouseholdNow(): String? = lastHouseholdId.first()
    suspend fun widgetHouseholdNow(): String? = widgetHouseholdId.first()

    suspend fun lastCleanup(hid: String): Long? = data.first()[longPreferencesKey("cleanup_$hid")]
    suspend fun setLastCleanup(hid: String, epochMillis: Long) = store.edit { it[longPreferencesKey("cleanup_$hid")] = epochMillis }

    suspend fun lastBackup(hid: String): Long? = data.first()[longPreferencesKey("backup_$hid")]
    suspend fun setLastBackup(hid: String, epochMillis: Long) = store.edit { it[longPreferencesKey("backup_$hid")] = epochMillis }

    suspend fun notifiedKeys(): Set<String> = data.first()[NOTIFIED] ?: emptySet()
    suspend fun addNotifiedKeys(keys: Collection<String>) = store.edit { prefs ->
        val merged = (prefs[NOTIFIED] ?: emptySet()) + keys
        prefs[NOTIFIED] = merged.toList().takeLast(MAX_NOTIFIED).toSet()
    }

    suspend fun clearForSignOut() = store.edit {
        it.remove(LAST_HOUSEHOLD)
        it.remove(WIDGET_HOUSEHOLD)
        it.remove(ONEDRIVE_ACCOUNT)
        it.remove(ONEDRIVE_RECONNECT)
    }

    private companion object {
        const val MAX_NOTIFIED = 400
        val LAST_HOUSEHOLD = stringPreferencesKey("last_household")
        val BIOMETRIC = booleanPreferencesKey("biometric")
        val TOUR_SEEN = booleanPreferencesKey("tour_seen")
        val WIDGET_HOUSEHOLD = stringPreferencesKey("widget_household")
        val DAILY_BACKUP = booleanPreferencesKey("daily_backup")
        val BACKUP_EVERY_DAYS = intPreferencesKey("backup_every_days")
        val BACKUP_HOUR = intPreferencesKey("backup_hour")
        val BACKUP_KEEP_DAYS = intPreferencesKey("backup_keep_days")
        val SAFETY_KEEP = intPreferencesKey("safety_keep")
        val ONEDRIVE_RECONNECT = booleanPreferencesKey("onedrive_reconnect")
        val ONEDRIVE_ACCOUNT = stringPreferencesKey("onedrive_account")
        val NOTIFIED = stringSetPreferencesKey("notified_keys")
    }
}
