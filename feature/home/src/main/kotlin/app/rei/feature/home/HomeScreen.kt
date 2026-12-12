package app.rei.feature.home

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.rei.core.data.HiddenOnHome
import app.rei.core.model.Artist
import app.rei.core.model.CollectionCard
import app.rei.core.model.HomeShelf
import app.rei.core.model.Song
import app.rei.core.ui.Button
import app.rei.core.ui.HomeSkeleton
import app.rei.core.ui.IconButton
import app.rei.core.ui.LocalBottomBarPadding
import app.rei.core.ui.PlaceholderScreen
import app.rei.core.ui.R
import app.rei.core.ui.ReiLogo
import app.rei.core.ui.ShelfItems
import app.rei.core.ui.isWide
import app.rei.core.ui.shelfContentType
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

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
    val header = remember { HideOnScroll() }
    val headerHeight = with(LocalDensity.current) { header.height.toDp() }
    // A fresh Home starts at its top, so the bar comes back with it.
    LaunchedEffect(state.loadCount) { header.show() }
    Box(
        modifier
            .fillMaxSize()
            // The bar slides up out of this box, not over the status bar.
            .clipToBounds()
            .nestedScroll(header),
    ) {
        Box(Modifier.fillMaxSize()) {
            when {
                state.loading -> HomeSkeleton(Modifier.padding(top = headerHeight))
                state.shelves.isEmpty() -> Column(
                    Modifier.fillMaxSize().padding(top = headerHeight),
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
                else -> {
                    val refresh = rememberPullToRefreshState()
                    PullToRefreshBox(
                        isRefreshing = state.refreshing,
                        onRefresh = viewModel::refresh,
                        modifier = Modifier.fillMaxSize(),
                        state = refresh,
                        // Under the bar, not behind it.
                        indicator = {
                            PullToRefreshDefaults.Indicator(
                                state = refresh,
                                isRefreshing = state.refreshing,
                                modifier = Modifier.align(Alignment.TopCenter).padding(top = headerHeight),
                            )
                        },
                    ) {
                        Shelves(
                            state, onPlay, onOpenCollection, onOpenArtist,
                            onHide = hide, onNearEnd = viewModel::loadMore, topPadding = headerHeight,
                        )
                    }
                }
            }
        }
        // The logo and Settings, over the top of the list: they slide up out of sight as
        // you scroll down and come back as soon as you scroll up.
        Row(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { header.height = it.height.toFloat() }
                .graphicsLayer { translationY = header.offset }
                .background(MaterialTheme.colorScheme.background)
                .padding(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReiLogo(Modifier.weight(1f).wrapContentWidth(Alignment.Start))
            IconButton(onClick = onOpenSettings) {
                Icon(painterResource(R.drawable.ic_settings), contentDescription = "Settings")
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
    topPadding: Dp,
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
    // Sideways, Quick picks and the song shelf after it share a row, half the width each.
    val wide = isWide()
    val rows = remember(state.shelves, wide) { if (wide) pairQuickPicks(state.shelves) else state.shelves.map { listOf(it) } }
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topPadding, bottom = LocalBottomBarPadding.current + 16.dp)) {
        itemsIndexed(
            rows,
            key = { index, row -> "$index:${row.first().title}" },
            contentType = { _, row -> if (row.size > 1) "pair" else shelfContentType(row.first()) },
        ) { _, row ->
            if (row.size == 1) {
                ShelfView(row.first(), onPlay, onOpenCollection, onOpenArtist, onHide)
            } else {
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { shelf ->
                        ShelfView(shelf, onPlay, onOpenCollection, onOpenArtist, onHide, Modifier.weight(1f))
                    }
                }
            }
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
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(top = 16.dp)) {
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

/**
 * Home's shelves a row at a time, each on its own, except that Quick picks takes the first
 * song shelf after it (Song mixes, usually, wherever it is) up alongside.
 */
private fun pairQuickPicks(shelves: List<HomeShelf>): List<List<HomeShelf>> {
    val picks = shelves.indexOfFirst { it.style == HomeShelf.Style.QUICK_PICKS }
    val songs = if (picks < 0) -1 else (picks + 1 until shelves.size).firstOrNull { shelfContentType(shelves[it]) == "songs" } ?: -1
    return shelves.mapIndexedNotNull { i, shelf ->
        when {
            i == songs -> null
            i == picks && songs >= 0 -> listOf(shelf, shelves[songs])
            else -> listOf(shelf)
        }
    }
}

/**
 * Where Home's bar is: [offset] runs from 0 (all there) to minus its [height] (gone). It
 * follows the list, up as it scrolls down and down as it scrolls up, without taking any of
 * the scroll; let go partway and it settles fully in or out.
 */
private class HideOnScroll : NestedScrollConnection {
    var height by mutableFloatStateOf(0f)
    var offset by mutableFloatStateOf(0f)
        private set

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        offset = (offset + available.y).coerceIn(-height, 0f)
        return Offset.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (offset != 0f && offset != -height) {
            val to = if (offset > -height / 2) 0f else -height
            animate(offset, to, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { value, _ -> offset = value }
        }
        return Velocity.Zero
    }

    fun show() {
        offset = 0f
    }
}
