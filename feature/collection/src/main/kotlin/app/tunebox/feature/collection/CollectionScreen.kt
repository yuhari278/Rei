package app.tunebox.feature.collection

import app.tunebox.core.ui.CollectionSkeleton
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tunebox.core.ui.DownloadIndicator
import app.tunebox.core.ui.LocalDownloadStates
import app.tunebox.core.model.DownloadStatus
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.Song
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.LocalSongActions
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import app.tunebox.core.ui.SongMenuButton
import app.tunebox.core.ui.SongRow
import app.tunebox.core.ui.formatDuration
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import app.tunebox.core.ui.LocalBottomBarPadding

/** An album or playlist. [onPlay]: play these songs from an index, with shuffle on/off/unchanged. */
@Composable
fun CollectionScreen(
    browseId: String,
    onBack: () -> Unit,
    onPlay: (songs: List<Song>, index: Int, shuffle: Boolean?) -> Unit,
    onDownload: (CollectionPage) -> Unit,
    onRemoveDownloads: (CollectionPage) -> Unit,
    onAllDownloaded: (CollectionPage) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CollectionViewModel = koinViewModel(key = browseId) { parametersOf(browseId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.messageShown()
        }
    }
    Column(modifier.fillMaxSize()) {
        IconButton(onClick = onBack, modifier = Modifier.padding(8.dp)) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
        }
        val page = state.page
        when {
            page != null -> Songs(
                page,
                state.loadingMore,
                state.loadingAll,
                onPlay,
                onPlayAll = { shuffle -> viewModel.playAll(shuffle, onPlay) },
                onOpenArtist,
                onNearEnd = viewModel::loadMore,
                onRemove = viewModel::remove,
                onDownload = onDownload,
                onRemoveDownloads = onRemoveDownloads,
                onAllDownloaded = onAllDownloaded,
            )
            state.loading -> CollectionSkeleton()
            else -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PlaceholderScreen(
                    title = "Couldn't load this page",
                    note = state.error.orEmpty(),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Button(onClick = viewModel::load) { Text("Try again") }
            }
        }
    }
}

@Composable
private fun Songs(
    page: CollectionPage,
    loadingMore: Boolean,
    loadingAll: Boolean,
    onPlay: (songs: List<Song>, index: Int, shuffle: Boolean?) -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    onNearEnd: () -> Unit,
    onRemove: (Song) -> Unit,
    onDownload: (CollectionPage) -> Unit,
    onRemoveDownloads: (CollectionPage) -> Unit,
    onAllDownloaded: (CollectionPage) -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 10
        }
    }
    LaunchedEffect(nearEnd, page.songs.size) {
        if (nearEnd) onNearEnd()
    }
    val songs = page.songs
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current + 16.dp)) {
        item(key = "header") {
            Header(
                page = page,
                loadingAll = loadingAll,
                onPlay = { onPlayAll(false) },
                onShuffle = { onPlayAll(true) },
                onOpenArtist = onOpenArtist,
                onDownload = { onDownload(page) },
                onRemoveDownloads = { onRemoveDownloads(page) },
                onAllDownloaded = { onAllDownloaded(page) },
            )
        }
        // A playlist entry's own ID, so a removed song's neighbours slide up rather than the
        // rows after it all being swapped for new ones. Albums don't change; position will do.
        itemsIndexed(songs, key = { index, song -> song.setVideoId ?: "$index:${song.id}" }) { index, song ->
            if (page.kind == CollectionKind.ALBUM) {
                TrackRow(number = index + 1, song = song, onClick = { onPlay(songs, index, null) })
            } else {
                SongRow(
                    song = song,
                    onClick = { onPlay(songs, index, null) },
                    onRemoveFromPlaylist = if (page.editable && song.setVideoId != null) ({ onRemove(song) }) else null,
                    modifier = Modifier.animateItem(),
                )
            }
        }
        if (loadingMore) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun Header(
    page: CollectionPage,
    loadingAll: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    onDownload: () -> Unit,
    onRemoveDownloads: () -> Unit,
    onAllDownloaded: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(url = page.thumbnailUrl, size = 220.dp)
        Text(
            page.title,
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 16.dp),
        )
        if (page.artists.isNotEmpty()) {
            // Opens the first linked artist (an album by "A & B" opens A).
            val artistId = page.artists.firstNotNullOfOrNull { it.id }?.takeIf { BrowseParser.isArtist(it) }
            Text(
                page.artists.joinToString(", ") { it.name },
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .then(if (artistId != null) Modifier.clickable { onOpenArtist(artistId) } else Modifier),
            )
        }
        listOf(page.subtitle, page.info).filter { it.isNotBlank() }.forEach { line ->
            Text(
                line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (page.songs.isNotEmpty()) {
            Row(
                Modifier.padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(onClick = onPlay, enabled = !loadingAll) {
                    // A long playlist loads the rest of its songs first.
                    if (loadingAll) {
                        CircularProgressIndicator(Modifier.size(ButtonDefaults.IconSize), strokeWidth = 2.dp)
                    } else {
                        Icon(painterResource(R.drawable.ic_play), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    }
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Play")
                }
                OutlinedButton(onClick = onShuffle, enabled = !loadingAll) {
                    Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Shuffle")
                }
                DownloadAllButton(page, onDownload, onRemoveDownloads, onAllDownloaded)
            }
        } else {
            Text(
                "No songs",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(vertical = 24.dp),
            )
        }
    }
}

/**
 * Download every song (the ones loaded so far, for long playlists); once they're all
 * downloaded, offers to remove them.
 */
@Composable
private fun DownloadAllButton(
    page: CollectionPage,
    onDownload: () -> Unit,
    onRemoveDownloads: () -> Unit,
    onAllDownloaded: () -> Unit,
) {
    val states = LocalDownloadStates.current
    val statuses = page.songs.map { states[it.id]?.state }
    val context = LocalContext.current
    var confirmingRemove by rememberSaveable { mutableStateOf(false) }
    // Every song is on the phone (all of a long playlist loaded): count it as downloaded.
    val allDownloaded = page.continuation == null && statuses.all { it == DownloadStatus.State.DONE }
    LaunchedEffect(page.browseId, allDownloaded) {
        if (allDownloaded) onAllDownloaded()
    }
    when {
        statuses.all { it == DownloadStatus.State.DONE } -> IconButton(onClick = { confirmingRemove = true }) {
            Icon(
                painterResource(R.drawable.ic_download_done),
                contentDescription = "Remove downloads",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        statuses.any { it == DownloadStatus.State.QUEUED || it == DownloadStatus.State.DOWNLOADING } -> {
            val done = statuses.count { it == DownloadStatus.State.DONE }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = { done.toFloat() / statuses.size }, modifier = Modifier.size(24.dp))
            }
        }
        else -> IconButton(onClick = {
            onDownload()
            val what = if (page.continuation != null) "all songs" else "${page.songs.size} songs"
            Toast.makeText(context, "Downloading $what", Toast.LENGTH_SHORT).show()
        }) {
            Icon(painterResource(R.drawable.ic_download), contentDescription = "Download")
        }
    }
    if (confirmingRemove) {
        AlertDialog(
            onDismissRequest = { confirmingRemove = false },
            title = { Text("Remove downloads?") },
            text = { Text("The ${page.songs.size} songs of ${page.title} will need the internet to play again.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmingRemove = false
                    onRemoveDownloads()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmingRemove = false }) { Text("Cancel") } },
        )
    }
}

/** An album track: its number instead of artwork, since every track has the same cover. */
@Composable
private fun TrackRow(number: Int, song: Song, onClick: () -> Unit) {
    val hasMenu = LocalSongActions.current != null
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = if (hasMenu) ({ menuOpen = true }) else null)
            .padding(start = 16.dp, end = if (hasMenu) 4.dp else 16.dp, top = if (hasMenu) 4.dp else 12.dp, bottom = if (hasMenu) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$number",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(36.dp),
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadIndicator(LocalDownloadStates.current[song.id], Modifier.padding(end = 4.dp))
                Text(
                    song.artists.joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        song.durationMs?.let {
            Text(
                formatDuration(it),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
        // Every track is from this album, so no "Go to album".
        SongMenuButton(song, open = menuOpen, onOpenChange = { menuOpen = it }, showAlbum = false)
    }
}
