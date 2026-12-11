package app.tunebox.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tunebox.core.model.DownloadStatus
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.Artist
import app.tunebox.core.model.Song
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest

/** A song with its art, artists, album and length. Long-press or ⋮ opens [SongMenu]. */
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRemoveFromPlaylist: (() -> Unit)? = null,
) {
    val hasMenu = LocalSongActions.current != null
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = if (hasMenu) ({ menuOpen = true }) else null)
            // The ⋮ button brings its own padding.
            .padding(start = 16.dp, end = if (hasMenu) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = song.thumbnailUrl, size = 52.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DownloadIndicator(LocalDownloadStates.current[song.id], Modifier.padding(end = 4.dp))
                Text(
                    song.subtitle(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SongMenuButton(song, open = menuOpen, onOpenChange = { menuOpen = it }, onRemoveFromPlaylist = onRemoveFromPlaylist)
    }
}

/** A small tick for a downloaded song, a spinner while it downloads; nothing otherwise. */
@Composable
fun DownloadIndicator(status: DownloadStatus?, modifier: Modifier = Modifier) {
    when (status?.state) {
        DownloadStatus.State.DONE -> Icon(
            painterResource(R.drawable.ic_download_done),
            contentDescription = "Downloaded",
            tint = MaterialTheme.colorScheme.primary,
            modifier = modifier.size(16.dp),
        )
        DownloadStatus.State.QUEUED, DownloadStatus.State.DOWNLOADING -> {
            val percent = status.percent
            if (percent == null) {
                CircularProgressIndicator(modifier = modifier.size(14.dp), strokeWidth = 2.dp)
            } else {
                CircularProgressIndicator(progress = { percent / 100f }, modifier = modifier.size(14.dp), strokeWidth = 2.dp)
            }
        }
        DownloadStatus.State.FAILED, null -> Unit
    }
}

/** An artist in a list (search): round photo, name, audience. */
@Composable
fun ArtistRow(artist: Artist, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = artist.thumbnailUrl, size = 52.dp, modifier = Modifier.clip(CircleShape))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(artist.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull("Artist", artist.subtitle).joinToString(" • "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Square album art with rounded corners; a plain tile while it loads or if there's none. */
@Composable
fun Artwork(url: String?, size: Dp, modifier: Modifier = Modifier) {
    val px = (size.value * 3).toInt().coerceAtMost(544)
    AsyncImage(
        model = url?.let { resizedThumbnail(it, px) },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

/** The pixel size the mini player's 44 dp cover loads at (Artwork asks for 3 px per dp). */
const val MINI_COVER_PX = 132

/** The pixel size of Now Playing's big cover. */
const val BIG_COVER_PX = 720

/**
 * Now Playing's big cover, showing the mini player's small one (already in memory) until the
 * sharp one arrives, rather than a blank tile.
 */
@Composable
fun rememberBigCover(url: String?): ImageRequest? {
    val context = LocalPlatformContext.current
    return remember(url, context) {
        url?.let {
            ImageRequest.Builder(context)
                .data(resizedThumbnail(it, BIG_COVER_PX))
                .placeholderMemoryCacheKey(resizedThumbnail(it, MINI_COVER_PX))
                .build()
        }
    }
}

private fun Song.subtitle(): String = buildList {
    add(artists.joinToString(", ") { it.name })
    album?.let { add(it.title) }
    durationMs?.let { add(formatDuration(it)) }
}.filter { it.isNotBlank() }.joinToString(" • ")

fun formatDuration(millis: Long): String {
    val seconds = millis / 1000
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
