package app.tunebox.feature.settings

import android.webkit.CookieManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import app.tunebox.core.data.Account
import app.tunebox.core.data.AccountRepository
import coil3.compose.AsyncImage
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import java.util.Locale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.tunebox.core.data.CacheSettings
import app.tunebox.core.data.HiddenOnHome
import app.tunebox.core.player.SongCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.Settings
import app.tunebox.core.model.AudioQuality
import app.tunebox.core.model.MiniPlayerStyle
import app.tunebox.core.data.ThemeMode
import app.tunebox.core.ui.R
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import app.tunebox.core.ui.LocalBottomBarPadding

class SettingsViewModel(
    private val settings: Settings,
    private val songCache: SongCache,
    private val accounts: AccountRepository,
    /** The phone's own country, what "Automatic" means. */
    val phoneCountry: String,
) : ViewModel() {
    val account = accounts.account.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun signOut() {
        viewModelScope.launch { accounts.signOut() }
    }

    /** The chosen country code, or null for automatic. */
    val region = settings.region.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setRegion(country: String?) {
        viewModelScope.launch { settings.setRegion(country) }
    }

    val hiddenOnHome = settings.hiddenOnHome.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun showOnHome(item: HiddenOnHome) {
        viewModelScope.launch { settings.showOnHome(item) }
    }

    val autoplay = settings.autoplay.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setAutoplay(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoplay(enabled) }
    }

    val equalizer = settings.equalizer.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val volumeLevelling = settings.volumeLevelling.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setVolumeLevelling(enabled: Boolean) {
        viewModelScope.launch { settings.setVolumeLevelling(enabled) }
    }

    val wifiQuality = settings.wifiQuality.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudioQuality.HIGH)
    val mobileQuality = settings.mobileQuality.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AudioQuality.HIGH)

    fun setWifiQuality(quality: AudioQuality) {
        viewModelScope.launch { settings.setWifiQuality(quality) }
    }

    fun setMobileQuality(quality: AudioQuality) {
        viewModelScope.launch { settings.setMobileQuality(quality) }
    }

    val themeMode = settings.themeMode.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemeMode.SYSTEM)
    val cache = settings.cache.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CacheSettings())

    private val _cacheUsedBytes = MutableStateFlow(0L)
    val cacheUsedBytes: StateFlow<Long> = _cacheUsedBytes

    init {
        refreshCacheUsage()
    }

    fun refreshCacheUsage() {
        viewModelScope.launch(Dispatchers.IO) { _cacheUsedBytes.value = songCache.usedBytes }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settings.setThemeMode(mode) }
    }

    val miniPlayerStyle = settings.miniPlayerStyle
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MiniPlayerStyle.PILLS)

    val quickPicksGrid = settings.quickPicksGrid
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setQuickPicksGrid(grid: Boolean) {
        viewModelScope.launch { settings.setQuickPicksGrid(grid) }
    }

    fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        viewModelScope.launch { settings.setMiniPlayerStyle(style) }
    }

    fun setCacheEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setCacheEnabled(enabled) }
    }

    fun setPrebufferCount(count: Int) {
        viewModelScope.launch { settings.setPrebufferCount(count) }
    }

    fun setCacheMaxMegabytes(megabytes: Int) {
        viewModelScope.launch {
            settings.setCacheMaxMegabytes(megabytes)
            // The player shrinks the cache when it sees the new limit; give it a moment.
            delay(500)
            refreshCacheUsage()
        }
    }

    fun setPrebufferWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { settings.setPrebufferWifiOnly(wifiOnly) }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            songCache.clear()
            _cacheUsedBytes.value = songCache.usedBytes
        }
    }
}

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onOpenEqualizer: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = koinViewModel(),
) {
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val cache by viewModel.cache.collectAsStateWithLifecycle()
    val cacheUsedBytes by viewModel.cacheUsedBytes.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refreshCacheUsage()
        onPauseOrDispose { }
    }
    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = LocalBottomBarPadding.current),
    ) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Text("Settings", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
        }
        SectionTitle("Theme")
        Column(Modifier.selectableGroup()) {
            ThemeMode.entries.forEach { mode ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .selectable(selected = mode == themeMode, onClick = { viewModel.setThemeMode(mode) }, role = Role.RadioButton)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = mode == themeMode, onClick = null)
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(mode.label, style = MaterialTheme.typography.bodyLarge)
                        if (mode == ThemeMode.SYSTEM) {
                            Text(
                                "Follow your phone's dark mode",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        SectionTitle("Mini player")
        val miniPlayerStyle by viewModel.miniPlayerStyle.collectAsStateWithLifecycle()
        MiniPlayerStylePicker(miniPlayerStyle, viewModel::setMiniPlayerStyle)
        SectionTitle("Account")
        val account by viewModel.account.collectAsStateWithLifecycle()
        AccountSection(
            account = account,
            onSignIn = onSignIn,
            onSignOut = {
                // The sign-in page's cookies are the same credentials; clear them too.
                CookieManager.getInstance().removeAllCookies(null)
                viewModel.signOut()
            },
        )
        SectionTitle("Playback")
        val autoplay by viewModel.autoplay.collectAsStateWithLifecycle()
        SwitchRow(
            title = "Autoplay",
            summary = "When the queue ends, keep playing songs like the last one",
            checked = autoplay,
            onCheckedChange = viewModel::setAutoplay,
        )
        val volumeLevelling by viewModel.volumeLevelling.collectAsStateWithLifecycle()
        SwitchRow(
            title = "Even out volume",
            summary = "Turn down songs that are mastered louder, so each plays at a similar volume",
            checked = volumeLevelling,
            onCheckedChange = viewModel::setVolumeLevelling,
        )
        val equalizer by viewModel.equalizer.collectAsStateWithLifecycle()
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenEqualizer)
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Equalizer", style = MaterialTheme.typography.bodyLarge)
            Text(
                when {
                    equalizer?.enabled != true -> "Off"
                    equalizer?.preset != null -> equalizer?.preset.orEmpty()
                    else -> "Custom"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val wifiQuality by viewModel.wifiQuality.collectAsStateWithLifecycle()
        val mobileQuality by viewModel.mobileQuality.collectAsStateWithLifecycle()
        QualityRow("Audio quality on Wi-Fi", wifiQuality, viewModel::setWifiQuality)
        QualityRow("Audio quality on mobile data", mobileQuality, viewModel::setMobileQuality)
        SectionTitle("Content")
        val quickPicksGrid by viewModel.quickPicksGrid.collectAsStateWithLifecycle()
        SwitchRow(
            title = "Quick picks as a grid",
            summary = "Big covers, three by three. Off: a list of songs",
            checked = quickPicksGrid,
            onCheckedChange = viewModel::setQuickPicksGrid,
        )
        val region by viewModel.region.collectAsStateWithLifecycle()
        var choosingRegion by rememberSaveable { mutableStateOf(false) }
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { choosingRegion = true }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Region", style = MaterialTheme.typography.bodyLarge)
            Text(
                regionLabel(region, viewModel.phoneCountry),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (choosingRegion) {
            RegionDialog(
                selected = region,
                phoneCountry = viewModel.phoneCountry,
                onSelect = {
                    viewModel.setRegion(it)
                    choosingRegion = false
                },
                onDismiss = { choosingRegion = false },
            )
        }
        val hidden by viewModel.hiddenOnHome.collectAsStateWithLifecycle()
        var showingHidden by rememberSaveable { mutableStateOf(false) }
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = hidden.isNotEmpty()) { showingHidden = true }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Hidden on Home", style = MaterialTheme.typography.bodyLarge)
            Text(
                when (hidden.size) {
                    0 -> "Nothing hidden. Use a shelf's ⋮ menu, or long-press an album or playlist"
                    1 -> "1 shelf or playlist"
                    else -> "${hidden.size} shelves and playlists"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        // Showing the last item closes the list for good, not just until something is hidden again.
        LaunchedEffect(hidden.isEmpty()) {
            if (hidden.isEmpty()) showingHidden = false
        }
        if (showingHidden && hidden.isNotEmpty()) {
            HiddenOnHomeDialog(hidden, onShow = viewModel::showOnHome, onDismiss = { showingHidden = false })
        }
        SectionTitle("Song cache")
        CacheSection(
            cache = cache,
            usedBytes = cacheUsedBytes,
            onEnabledChange = viewModel::setCacheEnabled,
            onPrebufferCountChange = viewModel::setPrebufferCount,
            onMaxMegabytesChange = viewModel::setCacheMaxMegabytes,
            onWifiOnlyChange = viewModel::setPrebufferWifiOnly,
            onClear = viewModel::clearCache,
        )
    }
}

@Composable
private fun AccountSection(account: Account?, onSignIn: () -> Unit, onSignOut: () -> Unit) {
    if (account == null) {
        Column(
            Modifier.fillMaxWidth().clickable(onClick = onSignIn).padding(horizontal = 24.dp, vertical = 12.dp),
        ) {
            Text("Sign in", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Your own Home, liked songs, playlists and albums from YouTube Music",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = account.info?.photoUrl,
            contentDescription = null,
            modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(account.info?.name ?: "Signed in", style = MaterialTheme.typography.bodyLarge)
            val detail = if (account.expired) "Sign-in expired. Sign in again." else account.info?.handle
            if (detail != null) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (account.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (account.expired) {
            TextButton(onClick = onSignIn) { Text("Sign in") }
        }
        TextButton(onClick = onSignOut) { Text("Sign out") }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun CacheSection(
    cache: CacheSettings,
    usedBytes: Long,
    onEnabledChange: (Boolean) -> Unit,
    onPrebufferCountChange: (Int) -> Unit,
    onMaxMegabytesChange: (Int) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onClear: () -> Unit,
) {
    SwitchRow(
        title = "Cache songs",
        summary = "Keep played songs and download upcoming ones ahead, so they start instantly",
        checked = cache.enabled,
        onCheckedChange = onEnabledChange,
    )
    if (cache.enabled) {
        // Local slider values, saved when the finger lifts, so dragging doesn't write
        // the setting on every step.
        var count by remember(cache.prebufferCount) { mutableFloatStateOf(cache.prebufferCount.toFloat()) }
        SliderRow(
            title = "Download ahead",
            valueLabel = count.roundToInt().let { if (it == 1) "Next song" else "Next $it songs" },
            value = count,
            range = CacheSettings.PREBUFFER_RANGE.first.toFloat()..CacheSettings.PREBUFFER_RANGE.last.toFloat(),
            steps = CacheSettings.PREBUFFER_RANGE.last - CacheSettings.PREBUFFER_RANGE.first - 1,
            onValueChange = { count = it },
            onValueChangeFinished = { onPrebufferCountChange(count.roundToInt()) },
        )
        val sizes = CacheSettings.SIZE_CHOICES_MB
        val savedIndex = sizes.indexOf(cache.maxMegabytes).takeIf { it >= 0 } ?: sizes.indexOf(CacheSettings().maxMegabytes)
        var sizeIndex by remember(savedIndex) { mutableFloatStateOf(savedIndex.toFloat()) }
        SliderRow(
            title = "Cache size limit",
            valueLabel = formatMegabytes(sizes[sizeIndex.roundToInt()]),
            value = sizeIndex,
            range = 0f..sizes.lastIndex.toFloat(),
            steps = sizes.size - 2,
            onValueChange = { sizeIndex = it },
            onValueChangeFinished = { onMaxMegabytesChange(sizes[sizeIndex.roundToInt()]) },
        )
        SwitchRow(
            title = "Download ahead only on Wi-Fi",
            summary = "On mobile data, only the song that's playing is downloaded",
            checked = cache.wifiOnly,
            onCheckedChange = onWifiOnlyChange,
        )
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "Using ${formatBytes(usedBytes)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onClear, enabled = usedBytes > 0) { Text("Clear cache") }
    }
}

@Composable
private fun SwitchRow(title: String, summary: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(valueLabel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
        )
    }
}

private fun formatMegabytes(megabytes: Int): String =
    if (megabytes >= 1024) "${megabytes / 1024} GB" else "$megabytes MB"

private fun formatBytes(bytes: Long): String {
    val megabytes = bytes / (1024.0 * 1024.0)
    return when {
        megabytes >= 1024 -> "%.1f GB".format(megabytes / 1024)
        megabytes >= 10 -> "%.0f MB".format(megabytes)
        else -> "%.1f MB".format(megabytes)
    }
}

private fun countryName(code: String): String =
    Locale("", code).displayCountry.ifBlank { code }

private fun regionLabel(region: String?, phoneCountry: String): String =
    if (region == null) "Automatic (${countryName(phoneCountry)})" else countryName(region)

/** Automatic first, then every country by name, with a filter box. */
@Composable
private fun RegionDialog(
    selected: String?,
    phoneCountry: String,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    val countries = remember {
        Locale.getISOCountries().map { it to countryName(it) }.sortedBy { it.second }
    }
    val shown = countries.filter { (code, name) ->
        filter.isBlank() || name.contains(filter.trim(), ignoreCase = true) || code.equals(filter.trim(), ignoreCase = true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Region") },
        text = {
            Column {
                Text(
                    "Home, charts and search results are for this country.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Search countries") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                )
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    if (filter.isBlank()) {
                        item(key = "auto") {
                            RegionOption(
                                label = "Automatic (${countryName(phoneCountry)})",
                                selected = selected == null,
                                onClick = { onSelect(null) },
                            )
                        }
                    }
                    items(shown, key = { it.first }) { (code, name) ->
                        RegionOption(label = name, selected = selected == code, onClick = { onSelect(code) })
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A setting row that opens a choice of [AudioQuality]. Songs already playing keep theirs. */
@Composable
private fun QualityRow(title: String, quality: AudioQuality, onSelect: (AudioQuality) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { choosing = true }
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(
            quality.label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text(title) },
            text = {
                Column(Modifier.selectableGroup()) {
                    AudioQuality.entries.forEach { option ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = option == quality,
                                    onClick = {
                                        onSelect(option)
                                        choosing = false
                                    },
                                    role = Role.RadioButton,
                                )
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = option == quality, onClick = null)
                            Column(Modifier.padding(start = 12.dp)) {
                                Text(option.label, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    option.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Text(
                        "Takes effect from the next song.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { choosing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun RegionOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 12.dp))
    }
}

private val ThemeMode.label: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "System default"
        ThemeMode.LIGHT -> "Light"
        ThemeMode.DARK -> "Dark"
    }

@Composable
private fun HiddenOnHomeDialog(hidden: List<HiddenOnHome>, onShow: (HiddenOnHome) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hidden on Home") },
        text = {
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(hidden, key = { "${it.kind}:${it.id}" }) { item ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (item.kind == HiddenOnHome.Kind.SHELF) "Shelf" else "Album or playlist",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { onShow(item) }) { Text("Show") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
