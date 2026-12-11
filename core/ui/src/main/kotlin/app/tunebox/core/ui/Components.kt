package app.tunebox.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Stand-in for screens that aren't built yet. */
@Composable
fun PlaceholderScreen(title: String, note: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The bar above the navigation bar while something is loaded in the player. */
@Composable
fun MiniPlayer(
    title: String,
    artist: String?,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    modifier: Modifier = Modifier,
    artworkUrl: String? = null,
    isLoading: Boolean = false,
    error: String? = null,
    onClick: () -> Unit = {},
    /** The bar's shape and color; by default a plain full-width bar. */
    shape: Shape = RectangleShape,
    color: Color = Color.Unspecified,
    /** For the cover, which Now Playing's opening animation flies from. */
    artworkModifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = shape,
        color = color.takeOrElse { MaterialTheme.colorScheme.surface },
        tonalElevation = if (color.isSpecified) 0.dp else 3.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(url = artworkUrl, size = 44.dp, modifier = artworkModifier)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val line = error?.let { "Can't play: $it" } ?: artist
                if (line != null) {
                    Text(
                        line,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isLoading) {
                CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
            } else {
                val touch = remember { MutableInteractionSource() }
                IconButton(onClick = onTogglePlay, modifier = Modifier.pressScale(touch, 0.8f), interactionSource = touch) {
                    PlayPauseIcon(isPlaying)
                }
            }
        }
    }
}

@Preview
@Composable
private fun MiniPlayerPreview() {
    TuneboxTheme(dynamicColor = false) {
        MiniPlayer(title = "Song title", artist = "Artist", isPlaying = true, onTogglePlay = {})
    }
}
