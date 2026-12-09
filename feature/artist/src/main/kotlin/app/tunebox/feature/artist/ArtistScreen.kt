package app.tunebox.feature.artist

import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.model.Artist
import app.tunebox.core.model.ArtistPage
import app.tunebox.core.model.BrowseTarget
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.Song
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import app.tunebox.core.ui.ShelfItems
import app.tunebox.core.ui.SongRow
import coil3.compose.AsyncImage
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import app.tunebox.core.ui.LocalBottomBarPadding

/**
 * An artist: photo, Shuffle and Mix, top songs, then albums, videos and similar artists.
 * [onPlay] plays songs from an index; [onPlayRadio] plays one song followed by its radio.
 */
@Composable
fun ArtistScreen(
    browseId: String,
    onBack: () -> Unit,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onPlayRadio: (Song) -> Unit,
    onOpenCollection: (browseId: String) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    onOpenMore: (target: BrowseTarget, title: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ArtistViewModel = koinViewModel(key = browseId) { parametersOf(browseId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(state.listError) {
        state.listError?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.listErrorShown()
        }
    }
    Box(modifier.fillMaxSize()) {
        val page = state.page
        when {
            page != null -> Content(
                page = page,
                startingList = state.startingList,
                onShuffle = { page.shuffle?.let { viewModel.startList(it) { songs -> onPlay(songs, 0) } } },
                onMix = { page.mix?.let { viewModel.startList(it) { songs -> onPlay(songs, 0) } } },
                onPlay = onPlay,
                onPlayRadio = onPlayRadio,
                onOpenCollection = onOpenCollection,
                onOpenArtist = onOpenArtist,
                onOpenMore = onOpenMore,
            )
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PlaceholderScreen(
                    title = "Couldn't load this artist",
                    note = state.error.orEmpty(),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Button(onClick = viewModel::load) { Text("Try again") }
            }
        }
        // Over the photo, so it needs its own backdrop to stay visible on light photos.
        IconButton(
            onClick = onBack,
            modifier = Modifier.padding(8.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.35f), contentColor = Color.White),
        ) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
        }
    }
}

@Composable
private fun Content(
    page: ArtistPage,
    startingList: Boolean,
    onShuffle: () -> Unit,
    onMix: () -> Unit,
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onPlayRadio: (Song) -> Unit,
    onOpenCollection: (browseId: String) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    onOpenMore: (target: BrowseTarget, title: String) -> Unit,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current + 16.dp)) {
        item(key = "header") {
            Header(page, startingList, onShuffle, onMix)
        }
        if (page.topSongs.isNotEmpty()) {
            item(key = "top") {
                SectionTitle("Top songs", action = page.topSongsBrowseId?.let { id -> "See all" to { onOpenCollection(id) } })
            }
            itemsIndexed(page.topSongs, key = { index, song -> "top:$index:${song.id}" }) { index, song ->
                SongRow(song = song, onClick = { onPlay(page.topSongs, index) })
            }
        }
        page.shelves.forEachIndexed { index, shelf ->
            item(key = "shelf:$index:${shelf.title}") {
                Column {
                    SectionTitle(shelf.title, action = shelf.more?.let { more -> "More" to { onOpenMore(more, shelf.title) } })
                    ShelfItems(
                        shelf.items,
                        // A video or single song from a shelf: play it, then songs like it.
                        onPlay = { songs, i -> onPlayRadio(songs[i]) },
                        onOpenCollection = { card: CollectionCard -> onOpenCollection(card.browseId) },
                        onOpenArtist = { artist: Artist -> onOpenArtist(artist.id) },
                    )
                }
            }
        }
        page.description?.let { description ->
            item(key = "about") {
                About(description)
            }
        }
    }
}

@Composable
private fun Header(page: ArtistPage, startingList: Boolean, onShuffle: () -> Unit, onMix: () -> Unit) {
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            AsyncImage(
                // The banner comes wide (2.4:1); the same photo can be asked for square.
                model = page.bannerUrl?.replace(Regex("=w\\d+-h\\d+"), "=w1080-h1080"),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
            )
            // Fade the photo into the page so the name stays readable.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.5f to Color.Transparent,
                            1f to MaterialTheme.colorScheme.background,
                        ),
                    ),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp)) {
                Text(
                    page.name,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                page.audience?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Row(
            Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (page.shuffle != null) {
                Button(onClick = onShuffle, enabled = !startingList) {
                    Icon(painterResource(R.drawable.ic_shuffle), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Shuffle")
                }
            }
            if (page.mix != null) {
                OutlinedButton(onClick = onMix, enabled = !startingList) {
                    Icon(painterResource(R.drawable.ic_radio), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Mix")
                }
            }
            if (startingList) CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SectionTitle(title: String, action: Pair<String, () -> Unit>? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (action != null) {
            TextButton(onClick = action.second) { Text(action.first) }
        }
    }
}

/** The artist's bio, four lines until tapped. */
@Composable
private fun About(description: String) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded }
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .animateContentSize(),
    ) {
        Text("About", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp, bottom = 8.dp))
        Text(
            description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
