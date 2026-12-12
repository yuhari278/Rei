package app.tunebox.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import app.tunebox.core.ui.Motion
import app.tunebox.core.ui.PlayingBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import app.tunebox.core.ui.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.player.PlayerConnection
import app.tunebox.core.player.QueueItem
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.R
import kotlinx.coroutines.flow.filter
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The queue in play order (list order; with shuffle on, the player picks from it at
 * random). Tap a song to jump to it, drag the handle to move it, swipe it away to remove.
 * It sits in [sheet]: drag the header, or pull the list down at its top, to put it away.
 */
@Composable
internal fun QueueScreen(player: PlayerConnection, sheet: QueueSheet, modifier: Modifier = Modifier) {
    val state by player.state.collectAsStateWithLifecycle()

    // A local copy follows the finger while dragging; the player is told on release.
    var items by remember { mutableStateOf(state.queue) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    LaunchedEffect(state.queue) { if (dragFrom < 0) items = state.queue }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }
    // Built ahead, while hidden: each time it comes up, start at the song that's playing.
    LaunchedEffect(sheet) {
        snapshotFlow { sheet.isShown }.filter { it }.collect {
            listState.scrollToItem(player.state.value.currentIndex.coerceAtLeast(0))
        }
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            // A grip says the sheet can be dragged; the status bar's strip above it drags too.
            Box(Modifier.fillMaxWidth().dragQueue(sheet).statusBarsPadding()) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 6.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = sheet::close) {
                    Icon(painterResource(R.drawable.ic_expand_more), contentDescription = "Close queue")
                }
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text("Queue", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${items.size} songs" + if (state.shuffle) " • shuffle on" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().nestedScroll(sheet.listScroll),
            ) {
                itemsIndexed(items, key = { _, item -> item.key }) { index, item ->
                    ReorderableItem(reorderState, key = item.key) { isDragging ->
                        val current = item.key == state.queue.getOrNull(state.currentIndex)?.key
                        RemovableRow(
                            enabled = !current,
                            onRemove = {
                                val at = state.queue.indexOfFirst { it.key == item.key }
                                if (at >= 0) player.removeQueueItem(at)
                            },
                        ) {
                            QueueRow(
                                item = item,
                                current = current,
                                // Still while hidden, so the bars don't keep the screen redrawing.
                                playing = state.isPlaying && sheet.isShown,
                                dragging = isDragging,
                                onClick = { player.playAt(state.queue.indexOfFirst { it.key == item.key }) },
                                handle = Modifier.draggableHandle(
                                    onDragStarted = { dragFrom = index },
                                    onDragStopped = {
                                        val to = items.indexOfFirst { it.key == item.key }
                                        if (dragFrom >= 0 && to >= 0) player.moveQueueItem(dragFrom, to)
                                        dragFrom = -1
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Swipe sideways to remove. The current song can't be swiped away. */
@Composable
private fun RemovableRow(enabled: Boolean, onRemove: () -> Unit, content: @Composable () -> Unit) {
    val dismiss = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismiss.currentValue) {
        if (dismiss.currentValue != SwipeToDismissBoxValue.Settled) {
            onRemove()
            dismiss.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }
    SwipeToDismissBox(
        state = dismiss,
        gesturesEnabled = enabled,
        backgroundContent = {
            // Only built while a row is being swiped, and fading in with it (read while
            // drawing, so the swipe doesn't rebuild it), so a small nudge doesn't flash red.
            val direction = dismiss.dismissDirection
            if (direction == SwipeToDismissBoxValue.Settled) return@SwipeToDismissBox
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val reveal = if (dismiss.targetValue != SwipeToDismissBoxValue.Settled) dismiss.progress else 0f
                        alpha = (reveal * 2f).coerceAtMost(1f)
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (direction == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_playlist_remove), contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                    Text("Remove", color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { content() }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    current: Boolean,
    playing: Boolean,
    dragging: Boolean,
    onClick: () -> Unit,
    handle: Modifier,
) {
    // The row being dragged lifts off the list: a little bigger, with a shadow.
    // Read while drawing only, so the lift doesn't rebuild the row each frame.
    val lift = animateFloatAsState(if (dragging) 1f else 0f, Motion.spatial(), label = "lift")
    val color by animateColorAsState(
        if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
        Motion.effects(),
        label = "rowColor",
    )
    Surface(
        modifier = Modifier.graphicsLayer {
            // The spring overshoots a little below 0 on the way down; a corner can't be negative.
            val amount = lift.value.coerceIn(0f, 1f)
            val scale = 1f + 0.03f * amount
            scaleX = scale
            scaleY = scale
            shadowElevation = 8.dp.toPx() * amount
            shape = RoundedCornerShape(12.dp * amount)
            clip = amount > 0f
        },
        color = color,
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Artwork(url = item.artworkUrl, size = 48.dp)
                if (current) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.4f)))
                    PlayingBars(playing, Modifier.size(width = 18.dp, height = 16.dp), color = Color.White)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (current) FontWeight.SemiBold else null,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val artist = item.artist
                if (artist != null) {
                    Text(
                        if (current) "Now playing • $artist" else artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // Only dragged, but it still takes taps, so one meant for it doesn't play the song.
            // Material's own button: the dip would only make it look tappable.
            androidx.compose.material3.IconButton(onClick = {}, modifier = handle) {
                Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = "Drag to reorder")
            }
        }
    }
}
