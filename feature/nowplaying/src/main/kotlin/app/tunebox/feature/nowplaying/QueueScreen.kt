package app.tunebox.feature.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * The queue in play order (list order; with shuffle on, the player picks from it at
 * random). Tap a song to jump to it, drag the handle to move it, swipe it away to remove.
 */
@Composable
fun QueueScreen(player: PlayerConnection, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val state by player.state.collectAsStateWithLifecycle()

    // A local copy follows the finger while dragging; the player is told on release.
    var items by remember { mutableStateOf(state.queue) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    LaunchedEffect(state.queue) { if (dragFrom < 0) items = state.queue }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.currentIndex.coerceAtLeast(0))
    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        items = items.toMutableList().apply { add(to.index, removeAt(from.index)) }
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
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
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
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
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.errorContainer).padding(horizontal = 24.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text("Remove", color = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
    ) { content() }
}

@Composable
private fun QueueRow(
    item: QueueItem,
    current: Boolean,
    dragging: Boolean,
    onClick: () -> Unit,
    handle: Modifier,
) {
    Surface(
        tonalElevation = if (dragging) 6.dp else 0.dp,
        color = if (current) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(url = item.artworkUrl, size = 48.dp)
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
            IconButton(onClick = {}, modifier = handle) {
                Icon(painterResource(R.drawable.ic_drag_handle), contentDescription = "Drag to reorder")
            }
        }
    }
}
