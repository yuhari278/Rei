package app.tunebox.feature.library

import android.text.format.Formatter
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.model.Song
import app.tunebox.core.player.Downloads
import app.tunebox.core.ui.LocalDownloadStates
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import app.tunebox.core.ui.SongRow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import app.tunebox.core.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.PaddingValues

/** Downloaded songs (and ones still downloading), with the space they take. */
class DownloadsViewModel(library: LocalLibrary, private val downloads: Downloads) : ViewModel() {
    data class State(val songs: List<Song> = emptyList(), val usedBytes: Long = 0, val loaded: Boolean = false)

    // Download progress changes the space used, so recount it on every change.
    val state: StateFlow<State> = combine(library.downloads, downloads.states) { songs, _ ->
        State(songs = songs, usedBytes = downloads.usedBytes, loaded = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), State())

    fun removeAll() = downloads.removeAll()
}

/** Home while offline: your downloads, which still play. */
@Composable
fun OfflineHome(onPlay: (songs: List<Song>, index: Int, shuffle: Boolean) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 24.dp, top = 20.dp, bottom = 12.dp)) {
            Text("You're offline", style = MaterialTheme.typography.titleLarge)
            Text(
                "Your downloads still play",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DownloadedSongs(onPlay)
    }
}

/**
 * Downloaded songs, newest first, with the space they take, Play, Shuffle and Remove all.
 * Only finished downloads play. [onPlay]: play these songs from an index, with shuffle on/off.
 */
@Composable
fun DownloadedSongs(
    onPlay: (songs: List<Song>, index: Int, shuffle: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DownloadsViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val downloadStates = LocalDownloadStates.current
    var confirmingRemoveAll by rememberSaveable { mutableStateOf(false) }
    if (!state.loaded) return
    if (state.songs.isEmpty()) {
        PlaceholderScreen(
            title = "No downloads",
            note = "Download songs, albums and playlists from their ⋮ menu or Download button to play them offline",
            modifier = modifier,
        )
        return
    }
    val ready = state.songs.filter { downloadStates[it.id]?.state == DownloadStatus.State.DONE }
    val pending = state.songs.size - ready.size
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)) {
        item(key = "summary") {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildString {
                        append("${ready.size} songs • ${Formatter.formatShortFileSize(context, state.usedBytes)}")
                        if (pending > 0) append(" • $pending downloading")
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { confirmingRemoveAll = true }) { Text("Remove all") }
            }
        }
        item(key = "buttons") {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onPlay(ready, 0, false) }, enabled = ready.isNotEmpty()) {
                    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Play")
                }
                OutlinedButton(onClick = { onPlay(ready, ready.indices.random(), true) }, enabled = ready.isNotEmpty()) {
                    Icon(painterResource(R.drawable.ic_shuffle), null, Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Shuffle")
                }
            }
        }
        itemsIndexed(state.songs, key = { _, song -> song.id }) { _, song ->
            SongRow(
                song = song,
                onClick = {
                    val index = ready.indexOfFirst { it.id == song.id }
                    if (index >= 0) onPlay(ready, index, false)
                },
                modifier = Modifier.animateItem(),
            )
        }
    }
    if (confirmingRemoveAll) {
        AlertDialog(
            onDismissRequest = { confirmingRemoveAll = false },
            title = { Text("Remove all downloads?") },
            text = { Text("Songs will need the internet to play again. This frees ${Formatter.formatShortFileSize(context, state.usedBytes)}.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRemoveAll = false
                    viewModel.removeAll()
                }) { Text("Remove all") }
            },
            dismissButton = { TextButton(onClick = { confirmingRemoveAll = false }) { Text("Cancel") } },
        )
    }
}

/** Songs you've played, most recent first. */
class HistoryViewModel(private val library: LocalLibrary) : ViewModel() {
    val songs: StateFlow<List<Song>?> = library.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clear() {
        viewModelScope.launch { library.clearHistory() }
    }
}

/** [onPlay]: play this song followed by its radio. */
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    onPlay: (Song) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HistoryViewModel = koinViewModel(),
) {
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxSize()) {
        TitleBar("History", onBack) {
            if (!songs.isNullOrEmpty()) TextButton(onClick = { confirmingClear = true }) { Text("Clear") }
        }
        val list = songs ?: return@Column
        if (list.isEmpty()) {
            PlaceholderScreen(title = "No history yet", note = "Songs you play show up here")
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)) {
            itemsIndexed(list, key = { _, song -> song.id }) { _, song ->
                SongRow(song = song, onClick = { onPlay(song) })
            }
        }
    }
    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text("Clear history?") },
            text = { Text("This only clears Tunebox's history on this phone, not your YouTube history.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingClear = false
                    viewModel.clear()
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmingClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TitleBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 8.dp),
        )
        actions()
    }
}
