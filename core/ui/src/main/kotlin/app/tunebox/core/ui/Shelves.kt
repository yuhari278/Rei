package app.tunebox.core.ui

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tunebox.core.model.Artist
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.Song

/**
 * How [ShelfItems] lays [shelf] out, as a lazy list's content type: the list then reuses a
 * shelf's layout only for another shelf laid out the same way.
 */
fun shelfContentType(shelf: HomeShelf): String {
    val allSongs = shelf.items.all { it is HomeItem.SongItem }
    return when {
        shelf.style == HomeShelf.Style.QUICK_PICKS -> "quickPicks"
        shelf.style == HomeShelf.Style.VIDEOS && allSongs -> "videos"
        allSongs -> "songs"
        else -> "cards"
    }
}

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
    style: HomeShelf.Style = HomeShelf.Style.NORMAL,
) {
    val songs = remember(items) { items.filterIsInstance<HomeItem.SongItem>().map { it.song } }
    if (style == HomeShelf.Style.QUICK_PICKS) {
        QuickPicksGrid(items, onPlay, onOpenCollection)
    } else if (style == HomeShelf.Style.VIDEOS && songs.size == items.size) {
        VideoCards(songs, onPlay)
    } else if (songs.size == items.size) {
        SongGrid(songs, onPlay)
    } else {
        CardRow(items, songs, onPlay, onOpenCollection, onOpenArtist, onHideCollection)
    }
}

/** Song shelves as columns of four rows, swiped sideways, like YouTube Music's quick picks. */
@Composable
private fun SongGrid(songs: List<Song>, onPlay: (songs: List<Song>, index: Int) -> Unit) {
    val rows = minOf(4, songs.size)
    BoxWithConstraints {
        // Most of the room it has (the next column peeks in), but no wider than a row needs:
        // across a sideways screen, two columns show.
        val columnWidth = minOf(maxWidth * 0.85f, MAX_SONG_COLUMN)
        SongColumns(songs, rows, columnWidth, onPlay)
    }
}

@Composable
private fun SongColumns(songs: List<Song>, rows: Int, columnWidth: Dp, onPlay: (songs: List<Song>, index: Int) -> Unit) {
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
            ItemCard(item, songs, onPlay, onOpenCollection, onOpenArtist, onHideCollection)
        }
    }
}

@Composable
private fun ItemCard(
    item: HomeItem,
    songs: List<Song>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    onHideCollection: ((CollectionCard) -> Unit)?,
    width: Dp = 150.dp,
) {
    when (item) {
        is HomeItem.CollectionItem -> Card(
            width = width,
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
            width = width,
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
        is HomeItem.ArtistItem -> ArtistCard(item.artist, onClick = { onOpenArtist(item.artist) }, width = width)
    }
}

/** Cards two to a row, for a page of them (all of an artist's singles); [header] spans the width. */
@Composable
fun CardGrid(
    items: List<HomeItem>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onOpenArtist: (Artist) -> Unit,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit = {},
) {
    val songs = items.filterIsInstance<HomeItem.SongItem>().map { it.song }
    val spacing = 12.dp
    // Two across, four when the screen is wide: square covers two across would be taller than it.
    val columns = if (isWide()) 4 else 2
    val width = (LocalConfiguration.current.screenWidthDp.dp - 16.dp * 2 - spacing * (columns - 1)) / columns
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = LocalBottomBarPadding.current + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        gridItems(items) { item ->
            ItemCard(item, songs, onPlay, onOpenCollection, onOpenArtist, onHideCollection = null, width = width)
        }
    }
}

@Composable
private fun Card(
    title: String,
    width: Dp = 150.dp,
    subtitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    /** Opened on long-press, anchored to the art. */
    menu: (@Composable (expanded: Boolean, onDismiss: () -> Unit) -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val touch = remember { MutableInteractionSource() }
    Column(
        Modifier
            .width(width)
            .pressScale(touch, 0.96f)
            .combinedClickable(
                interactionSource = touch,
                indication = ripple(),
                onClick = onClick,
                onLongClick = if (menu != null) ({ menuOpen = true }) else null,
            ),
    ) {
        Box {
            Artwork(url = thumbnailUrl, size = width)
            menu?.invoke(menuOpen) { menuOpen = false }
        }
        CardText(title, subtitle, TextAlign.Start)
    }
}

/** A round photo with the name under it. */
@Composable
private fun ArtistCard(artist: Artist, onClick: () -> Unit, width: Dp = 150.dp) {
    val touch = remember { MutableInteractionSource() }
    Column(
        Modifier
            .width(width)
            .pressScale(touch, 0.96f)
            .combinedClickable(interactionSource = touch, indication = ripple(), onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(url = artist.thumbnailUrl, size = width, modifier = Modifier.clip(CircleShape))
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

/** The widest a column of song rows gets. */
private val MAX_SONG_COLUMN = 400.dp
