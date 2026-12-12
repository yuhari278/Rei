package app.tunebox.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.Song
import coil3.compose.AsyncImage

/**
 * Quick picks: square covers with the title on them, three by three (two rows when the
 * screen is wide, so a tile isn't as tall as the screen), swiped a page at a time with dots
 * under them. A song plays the shelf's songs from it; a playlist opens.
 */
@Composable
internal fun QuickPicksGrid(
    items: List<HomeItem>,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
) {
    val songs = remember(items) { items.filterIsInstance<HomeItem.SongItem>().map { it.song } }
    // Sideways the screen is short: two rows. Six across with the whole width to itself,
    // three beside another shelf.
    val rows = if (isWide()) WIDE_ROWS else ROWS
    BoxWithConstraints {
        val columns = if (maxWidth > WIDE_FROM) WIDE_COLUMNS else COLUMNS
        QuickPicksPages(items, songs, columns, rows, onPlay, onOpenCollection)
    }
}

@Composable
private fun QuickPicksPages(
    items: List<HomeItem>,
    songs: List<Song>,
    columns: Int,
    rows: Int,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
) {
    val pages = remember(items, columns, rows) { items.chunked(columns * rows) }
    val pager = rememberPagerState { pages.size }
    Column {
        HorizontalPager(
            state = pager,
            contentPadding = PaddingValues(horizontal = 16.dp),
            // More than the side padding, so the next page starts past the edge rather than
            // showing a cut sliver of it; the dots say there's more.
            pageSpacing = 24.dp,
            verticalAlignment = Alignment.Top,
        ) { page ->
            Column(verticalArrangement = Arrangement.spacedBy(GAP)) {
                pages[page].chunked(columns).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        row.forEach { item ->
                            Tile(item, Modifier.weight(1f)) {
                                when (item) {
                                    is HomeItem.SongItem -> onPlay(songs, songs.indexOf(item.song))
                                    is HomeItem.CollectionItem -> onOpenCollection(item.card)
                                    is HomeItem.ArtistItem -> Unit
                                }
                            }
                        }
                        // Keep a short last row's tiles the same size as the others.
                        repeat(columns - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
        if (pages.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            ) {
                repeat(pages.size) { i ->
                    val color = MaterialTheme.colorScheme.onSurface.let { if (i == pager.currentPage) it else it.copy(alpha = 0.3f) }
                    Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                }
            }
        }
    }
}

@Composable
private fun Tile(item: HomeItem, modifier: Modifier, onClick: () -> Unit) {
    // A song's menu opens on a long press.
    val song = (item as? HomeItem.SongItem)?.song
    var menuOpen by remember { mutableStateOf(false) }
    val (title, url) = when (item) {
        is HomeItem.SongItem -> item.song.title to item.song.thumbnailUrl
        is HomeItem.CollectionItem -> item.card.title to item.card.thumbnailUrl
        is HomeItem.ArtistItem -> item.artist.name to item.artist.thumbnailUrl
    }
    val touch = remember { MutableInteractionSource() }
    Box(
        modifier
            .aspectRatio(1f)
            .pressScale(touch, 0.95f)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(
                interactionSource = touch,
                indication = ripple(),
                onClick = onClick,
                onLongClick = if (song != null) ({ menuOpen = true }) else null,
            ),
    ) {
        if (song != null) SongMenu(song, menuOpen, onDismiss = { menuOpen = false })
        // Asked for at the size it's shown, not the full size the cover comes in.
        AsyncImage(
            model = url?.let { resizedThumbnail(it, TILE_PX) },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // A dark fade at the bottom so the title reads on any cover.
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))),
        )
        Text(
            title,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

/** Music videos as wide 16:9 thumbnails with the title and artist under them, swiped sideways. */
@Composable
internal fun VideoCards(songs: List<Song>, onPlay: (songs: List<Song>, index: Int) -> Unit) {
    // Most of the width, but no wider than this: sideways, a card that wide is taller than the screen.
    val width = minOf(LocalConfiguration.current.screenWidthDp * 0.8f, MAX_VIDEO_CARD).dp
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        itemsIndexed(songs, key = { index, song -> "$index:${song.id}" }) { index, song ->
            var menuOpen by remember { mutableStateOf(false) }
            SongMenu(song, menuOpen, onDismiss = { menuOpen = false })
            val touch = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .width(width)
                    .pressScale(touch, 0.97f)
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                        interactionSource = touch,
                        indication = ripple(),
                        onClick = { onPlay(songs, index) },
                        onLongClick = { menuOpen = true },
                    ),
            ) {
                AsyncImage(
                    model = song.thumbnailUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                Text(
                    song.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    song.artists.joinToString(", ") { it.name },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A tile is about 105 dp wide; three pixels per dp covers the sharpest screens. */
private const val TILE_PX = 320
private const val COLUMNS = 3
private const val ROWS = 3
private const val WIDE_COLUMNS = 6
private const val WIDE_ROWS = 2
/** Wider than this, Quick picks has room for six across. */
private val WIDE_FROM = 600.dp
private const val MAX_VIDEO_CARD = 360f
private val GAP = 6.dp
