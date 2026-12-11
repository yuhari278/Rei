package app.tunebox.core.data

import androidx.datastore.preferences.core.floatPreferencesKey
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.tunebox.core.model.AudioQuality
import app.tunebox.core.model.MiniPlayerStyle
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/**
 * The equalizer: a level per band in millibels (100 mB = 1 dB), as many bands as the phone's
 * equalizer has; empty means flat. [preset] names the phone preset the levels came from,
 * null when you set them yourself. [bassBoost] is 0 (off) to 1000.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: String? = null,
    val bandLevels: List<Int> = emptyList(),
    val bassBoost: Int = 0,
)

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

    /** Shelves and albums/playlists you chose not to see on Home, by title. */
    val hiddenOnHome: Flow<List<HiddenOnHome>> = store.data.map { prefs ->
        prefs[HIDDEN_ON_HOME].orEmpty().mapNotNull(HiddenOnHome::decode).sortedBy { it.title.lowercase() }
    }

    suspend fun hideOnHome(item: HiddenOnHome) {
        store.edit { it[HIDDEN_ON_HOME] = it[HIDDEN_ON_HOME].orEmpty() + item.encode() }
    }

    suspend fun showOnHome(item: HiddenOnHome) {
        store.edit { it[HIDDEN_ON_HOME] = it[HIDDEN_ON_HOME].orEmpty() - item.encode() }
    }

    /** Audio quality on Wi-Fi (or any unmetered network). */
    val wifiQuality: Flow<AudioQuality> = store.data.map { it[WIFI_QUALITY].toQuality() }

    /** Audio quality on mobile data (or any metered network). */
    val mobileQuality: Flow<AudioQuality> = store.data.map { it[MOBILE_QUALITY].toQuality() }

    suspend fun setWifiQuality(quality: AudioQuality) {
        store.edit { it[WIFI_QUALITY] = quality.name }
    }

    suspend fun setMobileQuality(quality: AudioQuality) {
        store.edit { it[MOBILE_QUALITY] = quality.name }
    }

    private fun String?.toQuality() = AudioQuality.entries.firstOrNull { it.name == this } ?: AudioQuality.HIGH

    /** When the queue ends, keep playing songs like the last one. */
    val autoplay: Flow<Boolean> = store.data.map { it[AUTOPLAY] ?: true }

    suspend fun setAutoplay(enabled: Boolean) {
        store.edit { it[AUTOPLAY] = enabled }
    }

    /** Turn down songs mastered louder than YouTube's target, so songs play at a similar volume. */
    val volumeLevelling: Flow<Boolean> = store.data.map { it[VOLUME_LEVELLING] ?: true }

    suspend fun setVolumeLevelling(enabled: Boolean) {
        store.edit { it[VOLUME_LEVELLING] = enabled }
    }

    val equalizer: Flow<EqualizerSettings> = store.data.map { prefs ->
        EqualizerSettings(
            enabled = prefs[EQ_ENABLED] ?: false,
            preset = prefs[EQ_PRESET],
            bandLevels = prefs[EQ_BANDS]?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty(),
            bassBoost = prefs[EQ_BASS] ?: 0,
        )
    }

    suspend fun setEqualizer(eq: EqualizerSettings) {
        store.edit {
            it[EQ_ENABLED] = eq.enabled
            if (eq.preset == null) it.remove(EQ_PRESET) else it[EQ_PRESET] = eq.preset
            it[EQ_BANDS] = eq.bandLevels.joinToString(",")
            it[EQ_BASS] = eq.bassBoost
        }
    }

    /** Playback speed, 1 = normal; kept from one session to the next. */
    val playbackSpeed: Flow<Float> = store.data.map { it[PLAYBACK_SPEED] ?: 1f }

    suspend fun setPlaybackSpeed(speed: Float) {
        store.edit { it[PLAYBACK_SPEED] = speed }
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

    val miniPlayerStyle: Flow<MiniPlayerStyle> = store.data.map { prefs ->
        MiniPlayerStyle.entries.firstOrNull { it.name == prefs[MINI_PLAYER_STYLE] } ?: MiniPlayerStyle.PILLS
    }

    /** Home's quick picks as a grid of big covers (on) or a list of songs (off). */
    val quickPicksGrid: Flow<Boolean> = store.data.map { it[QUICK_PICKS_GRID] ?: true }

    suspend fun setQuickPicksGrid(grid: Boolean) {
        store.edit { it[QUICK_PICKS_GRID] = grid }
    }

    suspend fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        store.edit { it[MINI_PLAYER_STYLE] = style.name }
    }

    private companion object {
        val THEME = stringPreferencesKey("theme_mode")
        val MINI_PLAYER_STYLE = stringPreferencesKey("mini_player_style")
        val QUICK_PICKS_GRID = booleanPreferencesKey("quick_picks_grid")
        val REGION = stringPreferencesKey("region")
        val AUTOPLAY = booleanPreferencesKey("autoplay")
        val VOLUME_LEVELLING = booleanPreferencesKey("volume_levelling")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS = stringPreferencesKey("eq_bands")
        val EQ_BASS = intPreferencesKey("eq_bass_boost")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val WIFI_QUALITY = stringPreferencesKey("audio_quality_wifi")
        val MOBILE_QUALITY = stringPreferencesKey("audio_quality_mobile")
        val HIDDEN_ON_HOME = stringSetPreferencesKey("hidden_on_home")
        val CACHE_ENABLED = booleanPreferencesKey("cache_enabled")
        val PREBUFFER_COUNT = intPreferencesKey("prebuffer_count")
        val CACHE_MAX_MB = intPreferencesKey("cache_max_mb")
        val PREBUFFER_WIFI_ONLY = booleanPreferencesKey("prebuffer_wifi_only")
    }
}

/**
 * Something hidden from Home: a whole [Kind.SHELF] (matched by its title, e.g. "Today's
 * hits") or one [Kind.CARD] (an album or playlist, matched by browse ID).
 */
data class HiddenOnHome(val kind: Kind, val id: String, val title: String) {
    enum class Kind { SHELF, CARD }

    internal fun encode() = listOf(kind.name, id, title).joinToString(SEPARATOR)

    companion object {
        private const val SEPARATOR = "\u001F"

        fun shelf(title: String) = HiddenOnHome(Kind.SHELF, title, title)

        fun card(browseId: String, title: String) = HiddenOnHome(Kind.CARD, browseId, title)

        internal fun decode(value: String): HiddenOnHome? {
            val parts = value.split(SEPARATOR)
            if (parts.size != 3) return null
            val kind = Kind.entries.firstOrNull { it.name == parts[0] } ?: return null
            return HiddenOnHome(kind, parts[1], parts[2])
        }
    }
}
