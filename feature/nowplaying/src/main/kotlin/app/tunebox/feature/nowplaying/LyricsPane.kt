package app.tunebox.feature.nowplaying

import app.tunebox.core.ui.Motion
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tunebox.core.innertube.LyricsParser
import app.tunebox.core.model.Lyrics

/** Where a song's lyrics are at. */
sealed interface LyricsState {
    data object Loading : LyricsState
    data class Loaded(val lyrics: Lyrics) : LyricsState
    data object None : LyricsState
    data object Failed : LyricsState
}

/**
 * The lyrics in place of the artwork. Synced lyrics follow the song: the line being sung
 * is at full strength and a little larger, sung lines fade back further than the ones to
 * come, and the list keeps it in the upper third. Tap a line to play from it. Scrolling by
 * hand pauses the following for a few seconds.
 */
@Composable
internal fun LyricsPane(
    state: LyricsState,
    /** Read as it ticks; only the line being sung depends on it. */
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        when (state) {
            LyricsState.Loading -> CircularProgressIndicator()
            LyricsState.None -> Message("No lyrics for this song")
            LyricsState.Failed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Message("Couldn't load the lyrics. Check your connection.")
                TextButton(onClick = onRetry) { Text("Try again") }
            }
            is LyricsState.Loaded -> Lines(state.lyrics, positionMs, onSeek)
        }
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
private fun Lines(lyrics: Lyrics, positionMs: () -> Long, onSeek: (Long) -> Unit) {
    val synced = lyrics.synced
    val lines = lyrics.lines
    // The line being sung: the last one that has started. -1 before the first.
    // Derived, so the lines redraw when it moves to the next line, not on every tick.
    val current by remember(lines, synced) {
        derivedStateOf { if (!synced) -1 else lines.indexOfLast { (it.startMs ?: Long.MAX_VALUE) <= positionMs() + LEAD_MS } }
    }
    val listState = rememberLazyListState()

    // A hand scroll pauses the following; our own scrolls don't count.
    var autoScrolling by remember { mutableStateOf(false) }
    var handScrolledAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !autoScrolling) handScrolledAt = System.currentTimeMillis()
        }
    }
    LaunchedEffect(current, synced) {
        if (!synced || current < 0) return@LaunchedEffect
        if (System.currentTimeMillis() - handScrolledAt < FOLLOW_AGAIN_AFTER_MS) return@LaunchedEffect
        val third = listState.layoutInfo.viewportSize.height / 3
        autoScrolling = true
        try {
            listState.animateScrollToItem(current, -third)
        } finally {
            autoScrolling = false
        }
    }

    val onSurface = MaterialTheme.colorScheme.onSurface
    val effects = remember { Motion.effects<Color>() }
    val spatial = remember { Motion.spatial<Float>() }
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            // The lines fade in and out at the edges rather than being cut off.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.08f to Color.Black,
                        0.88f to Color.Black,
                        1f to Color.Transparent,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
        contentPadding = PaddingValues(vertical = 48.dp),
        verticalArrangement = Arrangement.spacedBy(if (synced) 14.dp else 6.dp),
    ) {
        itemsIndexed(lines, key = { index, _ -> index }) { index, line ->
            val alpha = when {
                !synced -> 0.9f
                index == current -> 1f
                index < current -> 0.3f
                else -> 0.5f
            }
            val color by animateColorAsState(onSurface.copy(alpha = alpha), effects, label = "lyricColor")
            val scale by animateFloatAsState(if (index == current) 1f else 0.94f, spatial, label = "lyricScale")
            val start = line.startMs
            Text(
                // A blank line is a pause between verses.
                line.text.ifBlank { if (synced) "♪" else "" },
                style = if (synced) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                fontWeight = if (synced) FontWeight.SemiBold else FontWeight.Normal,
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    }
                    .then(if (start != null) Modifier.clickable { onSeek(start) } else Modifier)
                    .padding(vertical = 2.dp),
            )
        }
        item(key = "source") {
            Text(
                if (lyrics.source == LyricsParser.LRCLIB) "Lyrics from LRCLIB" else lyrics.source,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

/** Light a line up this much before its time: it reads better a touch early than late. */
private const val LEAD_MS = 200L

/** After scrolling by hand, follow the song again after this long. */
private const val FOLLOW_AGAIN_AFTER_MS = 4_000L
