package app.tunebox.core.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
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
 * A song's menu, pulled up from the bottom: the song, then Play next, Save to playlist and
 * Share as large buttons, then the rest as a list. [showAlbum]: off on the album's own page.
 * [onRemoveFromPlaylist]: on your own playlists.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(
    song: Song,
    expanded: Boolean,
    onDismiss: () -> Unit,
    showAlbum: Boolean = true,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val actions = LocalSongActions.current ?: return
    if (!expanded) return
    val context = LocalContext.current
    val download = LocalDownloadStates.current[song.id]?.state
    // Every choice closes the sheet first, then acts.
    fun choose(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnailUrl, 52.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val byline = listOfNotNull(song.artists.joinToString(", ") { it.name }.ifEmpty { null }, song.album?.title).joinToString(" • ")
                    if (byline.isNotEmpty()) {
                        Text(
                            byline,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 16.dp, bottom = 16.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SheetTile(R.drawable.ic_play_next, "Play next", choose {
                    actions.playNext(song)
                    Toast.makeText(context, "Plays next", Toast.LENGTH_SHORT).show()
                })
                val save = actions.saveToPlaylist
                if (save != null) {
                    SheetTile(R.drawable.ic_playlist_add, "Save to playlist", choose { save(song) })
                } else {
                    SheetTile(R.drawable.ic_queue, "Add to queue", choose {
                        actions.addToQueue(song)
                        Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                    })
                }
                SheetTile(R.drawable.ic_share, "Share", choose { share(context, song) })
            }
            Spacer(Modifier.height(8.dp))
            SheetItem(R.drawable.ic_radio, "Start radio", choose { actions.startRadio(song) })
            if (actions.saveToPlaylist != null) {
                SheetItem(R.drawable.ic_queue, "Add to queue", choose {
                    actions.addToQueue(song)
                    Toast.makeText(context, "Added to queue", Toast.LENGTH_SHORT).show()
                })
            }
            when (download) {
                null, DownloadStatus.State.FAILED -> SheetItem(R.drawable.ic_download, "Download", choose {
                    actions.download(song)
                    Toast.makeText(context, "Downloading", Toast.LENGTH_SHORT).show()
                })
                DownloadStatus.State.DONE -> SheetItem(R.drawable.ic_download_done, "Remove download", choose { actions.removeDownload(song) })
                else -> SheetItem(R.drawable.ic_download, "Cancel download", choose { actions.removeDownload(song) })
            }
            val artists = song.artists.filter { it.id != null && BrowseParser.isArtist(it.id!!) }
            artists.forEach { artist ->
                SheetItem(R.drawable.ic_person, if (artists.size == 1) "Go to artist" else "Go to ${artist.name}", choose { actions.openArtist(artist.id!!) })
            }
            if (showAlbum) song.album?.let { album -> SheetItem(R.drawable.ic_album, "Go to album", choose { actions.openAlbum(album.id) }) }
            onRemoveFromPlaylist?.let { remove -> SheetItem(R.drawable.ic_playlist_remove, "Remove from playlist", choose(remove)) }
        }
    }
}

/** One of the sheet's three large buttons. */
@Composable
private fun RowScope.SheetTile(icon: Int, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(icon), contentDescription = null)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A row of the sheet's list. */
@Composable
private fun SheetItem(icon: Int, label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(24.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Share the song's YouTube Music link through any app. */
private fun share(context: Context, song: Song) {
    val link = "https://music.youtube.com/watch?v=${song.id}"
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, song.title)
        putExtra(Intent.EXTRA_TEXT, link)
    }
    context.startActivity(Intent.createChooser(send, null))
}
