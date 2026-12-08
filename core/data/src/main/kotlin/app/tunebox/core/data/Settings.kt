package app.tunebox.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The song cache. Played songs stay on disk, and the next [prebufferCount] songs in the
 * queue are downloaded ahead, until the cache reaches [maxMegabytes]; then the songs
 * played longest ago are dropped.
 */
data class CacheSettings(
    val enabled: Boolean = true,
    val prebufferCount: Int = 2,
    val maxMegabytes: Int = 512,
    val wifiOnly: Boolean = true,
) {
    companion object {
        val PREBUFFER_RANGE = 1..5
        val SIZE_CHOICES_MB = listOf(256, 512, 1024, 2048, 4096)
    }
}

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** App settings, kept on the device. */
class Settings(context: Context) {
    private val store = context.applicationContext.settingsStore

    val themeMode: Flow<ThemeMode> = store.data.map { prefs ->
        prefs[THEME]?.let { name -> ThemeMode.entries.firstOrNull { it.name == name } } ?: ThemeMode.SYSTEM
    }

    val cache: Flow<CacheSettings> = store.data.map { prefs ->
        val default = CacheSettings()
        CacheSettings(
            enabled = prefs[CACHE_ENABLED] ?: default.enabled,
            prebufferCount = (prefs[PREBUFFER_COUNT] ?: default.prebufferCount)
                .coerceIn(CacheSettings.PREBUFFER_RANGE),
            maxMegabytes = prefs[CACHE_MAX_MB] ?: default.maxMegabytes,
            wifiOnly = prefs[PREBUFFER_WIFI_ONLY] ?: default.wifiOnly,
        )
    }

    /**
     * The country YouTube Music content is for (ISO code like "MY"), or null to follow the
     * phone's region.
     */
    val region: Flow<String?> = store.data.map { it[REGION] }

    /** When the queue ends, keep playing songs like the last one. */
    val autoplay: Flow<Boolean> = store.data.map { it[AUTOPLAY] ?: true }

    suspend fun setAutoplay(enabled: Boolean) {
        store.edit { it[AUTOPLAY] = enabled }
    }

    suspend fun setRegion(country: String?) {
        store.edit { if (country == null) it.remove(REGION) else it[REGION] = country }
    }

    suspend fun setCacheEnabled(enabled: Boolean) {
        store.edit { it[CACHE_ENABLED] = enabled }
    }

    suspend fun setPrebufferCount(count: Int) {
        store.edit { it[PREBUFFER_COUNT] = count }
    }

    suspend fun setCacheMaxMegabytes(megabytes: Int) {
        store.edit { it[CACHE_MAX_MB] = megabytes }
    }

    suspend fun setPrebufferWifiOnly(wifiOnly: Boolean) {
        store.edit { it[PREBUFFER_WIFI_ONLY] = wifiOnly }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[THEME] = mode.name }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val REGION = stringPreferencesKey("region")
        val AUTOPLAY = booleanPreferencesKey("autoplay")
        val CACHE_ENABLED = booleanPreferencesKey("cache_enabled")
        val PREBUFFER_COUNT = intPreferencesKey("prebuffer_count")
        val CACHE_MAX_MB = intPreferencesKey("cache_max_mb")
        val PREBUFFER_WIFI_ONLY = booleanPreferencesKey("prebuffer_wifi_only")
    }
}
