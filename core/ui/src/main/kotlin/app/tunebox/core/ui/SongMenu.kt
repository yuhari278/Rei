package app.tunebox.core.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.model.Song

/** What a song's menu can do. Provided once by the app, so every song row gets the menu. */
class SongActions(
    val startRadio: (Song) -> Unit,
    val playNext: (Song) -> Unit,
    val addToQueue: (Song) -> Unit,
    val openArtist: (browseId: String) -> Unit,
    val openAlbum: (browseId: String) -> Unit,
    /** Null when signed out. */
    val saveToPlaylist: ((Song) -> Unit)? = null,
    val download: (Song) -> Unit = {},
    val removeDownload: (Song) -> Unit = {},
)

/** Null (no menu) unless the app provides it. */
val LocalSongActions = staticCompositionLocalOf<SongActions?> { null }

/** Room the floating mini player and tab bar take at the bottom; pages end their lists with it. */
val LocalBottomBarPadding = compositionLocalOf { 0.dp }

/** Every download by video ID, for menus and rows to show. */
val LocalDownloadStates = compositionLocalOf<Map<String, DownloadStatus>> { emptyMap() }

/**
 * A ⋮ button that opens [SongMenu]; the row owns [open] so a long-press can open it too.
 * Nothing when there are no [SongActions].
 */
@Composable
fun SongMenuButton(
    song: Song,
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    showAlbum: Boolean = true,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    if (LocalSongActions.current == null) return
    Box {
        IconButton(onClick = { onOpenChange(true) }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "More options for ${song.title}")
        }
        SongMenu(song, expanded = open, onDismiss = { onOpenChange(false) }, showAlbum = showAlbum, onRemoveFromPlaylist = onRemoveFromPlaylist)
    }
}

/**
 * Start radio, Play next, Add to queue, Save to playlist, Go to artist, Go to album.
 * [showAlbum]: off on the album's own page. [onRemoveFromPlaylist]: on your own playlists.
 */
@Composable
fun SongMenu(
    song: Song,
    expanded: Boolean,
    onDismiss: () -> Unit,
    showAlbum: Boolean = true,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val actions = LocalSongActions.current ?: return
    val context = LocalContext.current
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        @Composable
        fun item(label: String, action: () -> Unit) = DropdownMenuItem(
            text = { Text(label) },
            onClick = {
                onDismiss()
                action()
            },
        )
        item("Start radio") { actions.startRadio(song) }
        item("Play next") {
            actions.playNext(song)
            Toast.makeText(context, "Plays next", Toast.LENGTH_SHORT).show()
        }
        item("Add to queue") {
            actions.addToQueue(song)
            Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
        }
        when (LocalDownloadStates.current[song.id]?.state) {
            null, DownloadStatus.State.FAILED -> item("Download") {
                actions.download(song)
                Toast.makeText(context, "Downloading", Toast.LENGTH_SHORT).show()
            }
            else -> item("Remove download") { actions.removeDownload(song) }
        }
        actions.saveToPlaylist?.let { save -> item("Save to playlist") { save(song) } }
        onRemoveFromPlaylist?.let { remove -> item("Remove from playlist") { remove() } }
        val artists = song.artists.filter { it.id != null && BrowseParser.isArtist(it.id!!) }
        artists.forEach { artist ->
            item(if (artists.size == 1) "Go to artist" else "Go to ${artist.name}") { actions.openArtist(artist.id!!) }
        }
        if (showAlbum) song.album?.let { album -> item("Go to album") { actions.openAlbum(album.id) } }
    }
}
