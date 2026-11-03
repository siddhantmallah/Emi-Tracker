package com.loanly.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Material You colours from the wallpaper (Android 12+). */
    val dynamicColor: Boolean = true,
    val appLock: Boolean = false,
    /** Last known Pro state, so ads don't flash before Play Billing answers. */
    val isPro: Boolean = false,
    /** The user agreed to the SMS / notification disclosure. */
    val trackingDisclosureAccepted: Boolean = false,
    val autoSync: Boolean = true,
    /** Epoch millis of the last successful cloud sync; 0 = never. */
    val lastSyncAt: Long = 0,
)

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/** App preferences, stored with DataStore. */
class SettingsStore(private val context: Context) {
    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val appLock = booleanPreferencesKey("app_lock")
        val isPro = booleanPreferencesKey("is_pro")
        val disclosure = booleanPreferencesKey("tracking_disclosure")
        val autoSync = booleanPreferencesKey("auto_sync")
        val lastSyncAt = longPreferencesKey("last_sync_at")
        val deviceId = stringPreferencesKey("device_id")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.themeMode]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            dynamicColor = p[Keys.dynamicColor] ?: true,
            appLock = p[Keys.appLock] ?: false,
            isPro = p[Keys.isPro] ?: false,
            trackingDisclosureAccepted = p[Keys.disclosure] ?: false,
            autoSync = p[Keys.autoSync] ?: true,
            lastSyncAt = p[Keys.lastSyncAt] ?: 0,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) = put(Keys.themeMode, mode.name)
    suspend fun setDynamicColor(on: Boolean) = put(Keys.dynamicColor, on)
    suspend fun setAppLock(on: Boolean) = put(Keys.appLock, on)
    suspend fun setPro(on: Boolean) = put(Keys.isPro, on)
    suspend fun acceptTrackingDisclosure() = put(Keys.disclosure, true)
    suspend fun setAutoSync(on: Boolean) = put(Keys.autoSync, on)
    suspend fun setLastSyncAt(millis: Long) = put(Keys.lastSyncAt, millis)

    /** A random id for this install, so sync can tell its own uploads from another phone's. */
    suspend fun deviceId(): String {
        context.settingsDataStore.data.first()[Keys.deviceId]?.let { return it }
        val id = UUID.randomUUID().toString()
        put(Keys.deviceId, id)
        return id
    }

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        context.settingsDataStore.edit { it[key] = value }
    }
}
