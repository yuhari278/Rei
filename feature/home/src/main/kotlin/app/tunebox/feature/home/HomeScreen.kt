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
import app.tunebox.core.model.Artist
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.Song
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import app.tunebox.core.ui.ShelfItems
import app.tunebox.core.ui.shelfContentType
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import app.tunebox.core.ui.LocalBottomBarPadding

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenCollection: (CollectionCard) -> Unit,
    onOpenArtist: (Artist) -> Unit,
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
                    Shelves(state, onPlay, onOpenCollection, onOpenArtist, onHide = hide, onNearEnd = viewModel::loadMore)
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
    onOpenArtist: (Artist) -> Unit,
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
    // A fresh load (signing in, changing region, pull to refresh) is a new Home: start at its
    // top, rather than wherever the shelf you were on ended up in it.
    LaunchedEffect(state.loadCount) {
        if (state.loadCount > 1) listState.scrollToItem(0)
    }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current + 16.dp)) {
        itemsIndexed(
            state.shelves,
            key = { index, shelf -> "$index:${shelf.title}" },
            contentType = { _, shelf -> shelfContentType(shelf) },
        ) { _, shelf ->
            ShelfView(shelf, onPlay, onOpenCollection, onOpenArtist, onHide)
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
    onOpenArtist: (Artist) -> Unit,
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
        ShelfItems(
            shelf.items,
            onPlay = onPlay,
            onOpenCollection = onOpenCollection,
            onOpenArtist = onOpenArtist,
            onHideCollection = { card -> onHide(HiddenOnHome.card(card.browseId, card.title)) },
            style = shelf.style,
        )
    }
}
