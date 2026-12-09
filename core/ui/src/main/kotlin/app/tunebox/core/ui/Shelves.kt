package app.tunebox.core.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tunebox.core.model.Artist
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.Song

/**
 * The items of a shelf (Home, artist pages): a swipeable grid when they're all songs,
 * otherwise a row of cards. [onHideCollection] adds "Don't show this…" on long-press.
 */
@Composable
fun ShelfItems(
    items: List<HomeItem>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onHideCollection: ((CollectionCard) -> Unit)? = null,
) {
    val songs = items.filterIsInstance<HomeItem.SongItem>().map { it.song }
    if (songs.size == items.size) {
        SongGrid(songs, onPlay)
    } else {
        CardRow(items, songs, onPlay, onOpenCollection, onOpenArtist, onHideCollection)
    }
}

/** Song shelves as columns of four rows, swiped sideways, like YouTube Music's quick picks. */
@Composable
private fun SongGrid(songs: List<Song>, onPlay: (songs: List<Song>, index: Int) -> Unit) {
    val rows = minOf(4, songs.size)
    val columnWidth = (LocalConfiguration.current.screenWidthDp * 0.85f).dp
    LazyHorizontalGrid(
        rows = GridCells.Fixed(rows),
        modifier = Modifier.fillMaxWidth().height(68.dp * rows),
    ) {
        itemsIndexed(songs, key = { index, song -> "$index:${song.id}" }) { index, song ->
            SongRow(song = song, onClick = { onPlay(songs, index) }, modifier = Modifier.width(columnWidth))
        }
    }
}

@Composable
private fun CardRow(
    items: List<HomeItem>,
    songs: List<Song>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onHideCollection: ((CollectionCard) -> Unit)?,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { item ->
            when (item) {
                is HomeItem.SongItem -> "s:${item.song.id}"
                is HomeItem.CollectionItem -> "c:${item.card.browseId}"
                is HomeItem.ArtistItem -> "a:${item.artist.id}"
            }
        }) { item ->
            when (item) {
                is HomeItem.CollectionItem -> Card(
                    title = item.card.title,
                    subtitle = item.card.subtitle,
                    thumbnailUrl = item.card.thumbnailUrl,
                    onClick = { onOpenCollection(item.card) },
                    menu = onHideCollection?.let { onHide ->
                        { expanded, onDismiss ->
                            val label = if (item.card.kind == CollectionKind.ALBUM) "Don't show this album" else "Don't show this playlist"
                            DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        onDismiss()
                                        onHide(item.card)
                                    },
                                )
                            }
                        }
                    },
                )
                is HomeItem.SongItem -> Card(
                    title = item.song.title,
                    subtitle = item.song.artists.joinToString(", ") { it.name },
                    thumbnailUrl = item.song.thumbnailUrl,
                    onClick = { onPlay(songs, songs.indexOf(item.song)) },
                    menu = if (LocalSongActions.current != null) {
                        { expanded, onDismiss -> SongMenu(item.song, expanded, onDismiss) }
                    } else {
                        null
                    },
                )
                is HomeItem.ArtistItem -> ArtistCard(item.artist, onClick = { onOpenArtist(item.artist) })
            }
        }
    }
}

@Composable
private fun Card(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    /** Opened on long-press, anchored to the art. */
    menu: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(150.dp)
            .combinedClickable(onClick = onClick, onLongClick = if (menu != null) ({ menuOpen = true }) else null),
    ) {
        Box {
            Artwork(url = thumbnailUrl, size = 150.dp)
            menu?.invoke(menuOpen) { menuOpen = false }
        }
        CardText(title, subtitle, TextAlign.Start)
    }
}

/** A round photo with the name under it. */
@Composable
private fun ArtistCard(artist: Artist, onClick: () -> Unit) {
    Column(
        Modifier.width(150.dp).combinedClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(url = artist.thumbnailUrl, size = 150.dp, modifier = Modifier.clip(CircleShape))
        CardText(artist.name, artist.subtitle.orEmpty(), TextAlign.Center)
    }
}

@Composable
private fun CardText(title: String, subtitle: String, align: TextAlign) {
    Text(
        title,
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = align,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
    if (subtitle.isNotBlank()) {
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = align,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
