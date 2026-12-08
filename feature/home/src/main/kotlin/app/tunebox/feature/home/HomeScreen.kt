package app.tunebox.feature.home

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.data.HiddenOnHome
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.Song
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import app.tunebox.core.ui.SongRow
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val hide: (HiddenOnHome) -> Unit = { item ->
        viewModel.hide(item)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Hidden from Home: ${item.title}", actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.unhide(item)
        }
    }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Tunebox", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenSettings) {
                    Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
                }
            }
            when {
                state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.shelves.isEmpty() -> Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PlaceholderScreen(
                        title = "Couldn't load Home",
                        note = state.error ?: "Nothing here right now",
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Button(onClick = viewModel::refresh) { Text("Try again") }
                }
                else -> PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Shelves(state, onPlay, onOpenCollection, onHide = hide, onNearEnd = viewModel::loadMore)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun Shelves(
    state: HomeUiState,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onHide: (HiddenOnHome) -> Unit,
    onNearEnd: () -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(nearEnd, state.shelves.size) {
        if (nearEnd) onNearEnd()
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        itemsIndexed(state.shelves, key = { index, shelf -> "$index:${shelf.title}" }) { _, shelf ->
            ShelfView(shelf, onPlay, onOpenCollection, onHide)
        }
        if (state.loadingMore) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}

@Composable
private fun ShelfView(
    shelf: HomeShelf,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onHide: (HiddenOnHome) -> Unit,
) {
    Column(Modifier.padding(top = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                shelf.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
            )
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(painterResource(R.drawable.ic_more_vert), contentDescription = "Shelf options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Don't show this shelf") },
                        onClick = {
                            menuOpen = false
                            onHide(HiddenOnHome.shelf(shelf.title))
                        },
                    )
                }
            }
        }
        val songs = shelf.items.filterIsInstance<HomeItem.SongItem>().map { it.song }
        if (songs.size == shelf.items.size) {
            SongGrid(songs, onPlay)
        } else {
            CardRow(shelf.items, songs, onPlay, onOpenCollection, onHide)
        }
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
    onHide: (HiddenOnHome) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items, key = { item ->
            when (item) {
                is HomeItem.SongItem -> "s:${item.song.id}"
                is HomeItem.CollectionItem -> "c:${item.card.browseId}"
            }
        }) { item ->
            when (item) {
                is HomeItem.CollectionItem -> Card(
                    title = item.card.title,
                    subtitle = item.card.subtitle,
                    thumbnailUrl = item.card.thumbnailUrl,
                    onClick = { onOpenCollection(item.card) },
                    hideLabel = if (item.card.kind == CollectionKind.ALBUM) "Don't show this album" else "Don't show this playlist",
                    onHide = { onHide(HiddenOnHome.card(item.card.browseId, item.card.title)) },
                )
                is HomeItem.SongItem -> Card(
                    title = item.song.title,
                    subtitle = item.song.artists.joinToString(", ") { it.name },
                    thumbnailUrl = item.song.thumbnailUrl,
                    onClick = { onPlay(songs, songs.indexOf(item.song)) },
                )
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
    hideLabel: String? = null,
    onHide: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        Modifier
            .width(150.dp)
            .combinedClickable(onClick = onClick, onLongClick = if (hideLabel != null) ({ menuOpen = true }) else null),
    ) {
        Box {
            Artwork(url = thumbnailUrl, size = 150.dp)
            if (hideLabel != null) {
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(hideLabel) },
                        onClick = {
                            menuOpen = false
                            onHide()
                        },
                    )
                }
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
