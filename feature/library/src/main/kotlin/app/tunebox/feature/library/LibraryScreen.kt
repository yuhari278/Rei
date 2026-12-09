package app.tunebox.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.tunebox.core.ui.LocalBottomBarPadding
import app.tunebox.core.model.Song
import androidx.compose.foundation.layout.PaddingValues
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.ui.Artwork
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import org.koin.compose.viewmodel.koinViewModel

/**
 * [onOpenCollection]: open an album or playlist page by browse ID. [onPlay]: play
 * downloaded songs from an index, with shuffle on/off.
 */
@Composable
fun LibraryScreen(
    onSignIn: () -> Unit,
    onOpenCollection: (browseId: String) -> Unit,
    onOpenHistory: () -> Unit,
    onPlay: (songs: List<Song>, index: Int, shuffle: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloaded by viewModel.downloadedCollections.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, top = 8.dp, end = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Library", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenHistory) {
                Icon(painterResource(R.drawable.ic_history_list), contentDescription = "History")
            }
        }
        PrimaryTabRow(selectedTabIndex = state.tab.ordinal) {
            LibraryTab.entries.forEach { tab ->
                Tab(selected = tab == state.tab, onClick = { viewModel.selectTab(tab) }, text = { Text(tab.label) })
            }
        }
        // Downloads are on the phone, signed in or not; the rest is the account's.
        when {
            state.tab == LibraryTab.Downloads -> DownloadedSongs(onPlay)
            state.signedIn == false -> SignedOut(onSignIn)
            state.signedIn == true -> AccountTab(state, viewModel, downloaded, onOpenCollection)
        }
    }
}

@Composable
private fun SignedOut(onSignIn: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text("Your library", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Sign in to see your liked songs, playlists and albums from YouTube Music",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onSignIn, modifier = Modifier.padding(top = 8.dp)) { Text("Sign in") }
    }
}

@Composable
private fun AccountTab(
    state: LibraryUiState,
    viewModel: LibraryViewModel,
    downloaded: Set<String>,
    onOpenCollection: (String) -> Unit,
) {
    val content = state.tabs[state.tab] ?: TabContent(loading = true)
    val page = content.page
    when {
        page != null -> Cards(
            tab = state.tab,
            cards = page.cards,
            downloaded = downloaded,
            loadingMore = content.loadingMore,
            onOpen = onOpenCollection,
            onNearEnd = viewModel::loadMore,
        )
        content.error != null -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            PlaceholderScreen(
                title = "Couldn't load your library",
                note = content.error,
                modifier = Modifier.weight(1f, fill = false),
            )
            Button(onClick = viewModel::retry) { Text("Try again") }
        }
        else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    }
}

@Composable
private fun Cards(
    tab: LibraryTab,
    cards: List<CollectionCard>,
    downloaded: Set<String>,
    loadingMore: Boolean,
    onOpen: (String) -> Unit,
    onNearEnd: () -> Unit,
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 5
        }
    }
    LaunchedEffect(nearEnd, cards.size) {
        if (nearEnd) onNearEnd()
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current),
    ) {
        if (tab == LibraryTab.Playlists) {
            item(key = "liked") { LikedSongsRow(onClick = { onOpen(BrowseParser.LIKED_SONGS) }) }
        }
        // YouTube lists "Liked music" among the playlists too; the row above covers it.
        items(cards.filterNot { it.browseId == BrowseParser.LIKED_SONGS }, key = { it.browseId }) { card ->
            CardRow(card, downloaded = card.browseId in downloaded, onClick = { onOpen(card.browseId) })
        }
        if (cards.isEmpty() && tab == LibraryTab.Albums) {
            item(key = "empty") {
                Text(
                    "No saved albums yet",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        if (loadingMore) {
            item(key = "more") {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}

@Composable
private fun LikedSongsRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_thumb_up),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text("Liked songs", style = MaterialTheme.typography.bodyLarge)
            Text("Auto playlist", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun CardRow(card: CollectionCard, downloaded: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(url = card.thumbnailUrl, size = 56.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(card.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (downloaded) {
                    Icon(
                        painterResource(R.drawable.ic_download_done),
                        contentDescription = "Downloaded",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp).size(16.dp),
                    )
                }
                Text(
                    card.subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
