package app.tunebox.feature.search

import app.tunebox.core.ui.SongListSkeleton
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.ui.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextField
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.tunebox.core.model.Song
import app.tunebox.core.ui.ArtistRow
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.SongRow
import org.koin.compose.viewmodel.koinViewModel
import app.tunebox.core.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.PaddingValues

/** [onPlay]: play these songs, starting at the given index. [onOpenArtist]: by channel ID. */
@Composable
fun SearchScreen(
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissKeyboard = {
        keyboard?.hide()
        focus.clearFocus()
    }
    Column(modifier.fillMaxSize()) {
        // A filled pill, the same color as the tab bar: no outline or underline.
        val pillColor = MaterialTheme.colorScheme.surfaceContainerHighest
        TextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text("Songs, artists, albums") },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.onQueryChange("") }) {
                        Icon(painterResource(R.drawable.ic_close), contentDescription = "Clear")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                dismissKeyboard()
                viewModel.search()
            }),
            shape = RoundedCornerShape(percent = 50),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = pillColor,
                unfocusedContainerColor = pillColor,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        if (state.query.isBlank()) {
            StartPage(
                history = state.history,
                recommended = state.recommended,
                onSearch = { query ->
                    dismissKeyboard()
                    viewModel.searchFor(query)
                },
                onRemove = viewModel::removeFromHistory,
                onClear = viewModel::clearHistory,
                onPlay = { index ->
                    dismissKeyboard()
                    onPlay(state.recommended, index)
                },
            )
            return@Column
        }
        val suggestions = state.suggestions
        if (suggestions != null) {
            val typed = state.query.trim()
            Suggestions(
                typed = typed,
                pastSearches = state.history
                    .filter { it.startsWith(typed, ignoreCase = true) && !it.equals(typed, ignoreCase = true) }
                    .take(MAX_PAST_MATCHES),
                suggestions = suggestions,
                onSearch = { query ->
                    dismissKeyboard()
                    viewModel.searchFor(query)
                },
                onFill = { query -> viewModel.onQueryChange("$query ") },
                onPlay = { index ->
                    dismissKeyboard()
                    onPlay(suggestions.songs, index)
                },
                onOpenArtist = { id ->
                    dismissKeyboard()
                    onOpenArtist(id)
                },
            )
            return@Column
        }
        when (val results = state.results) {
            SearchUiState.Results.Idle -> Unit
            SearchUiState.Results.Loading -> SongListSkeleton(Modifier.padding(top = 8.dp))
            is SearchUiState.Results.Error ->
                PlaceholderScreen(title = "Search failed", note = results.message)
            is SearchUiState.Results.Found ->
                if (results.songs.isEmpty() && results.artists.isEmpty()) {
                    PlaceholderScreen(title = "Nothing found", note = "Try different words")
                } else {
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)) {
                        if (results.artists.isNotEmpty()) {
                            item(key = "artists-title") { SectionTitle("Artists", Modifier.padding(start = 16.dp)) }
                            items(results.artists, key = { "a:${it.id}" }) { artist ->
                                ArtistRow(artist = artist, onClick = { onOpenArtist(artist.id) })
                            }
                            item(key = "songs-title") { SectionTitle("Songs", Modifier.padding(start = 16.dp, top = 8.dp)) }
                        }
                        itemsIndexed(results.songs, key = { _, song -> song.id }) { index, song ->
                            SongRow(song = song, onClick = { onPlay(results.songs, index) })
                        }
                    }
                }
        }
    }
}

private const val MAX_PAST_MATCHES = 3

/** Before typing: recent searches, then songs recommended from them. */
@Composable
private fun StartPage(
    history: List<String>,
    recommended: List<Song>,
    onSearch: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    onPlay: (index: Int) -> Unit,
) {
    if (history.isEmpty()) {
        PlaceholderScreen(title = "Search", note = "Find songs and artists")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)) {
        item(key = "history-title") {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Recent searches", Modifier.weight(1f))
                TextButton(onClick = onClear) { Text("Clear all") }
            }
        }
        items(history, key = { "h:$it" }) { query ->
            QueryRow(
                icon = R.drawable.ic_history,
                text = AnnotatedString(query),
                onClick = { onSearch(query) },
                actionIcon = R.drawable.ic_close,
                actionLabel = "Remove \"$query\" from history",
                onAction = { onRemove(query) },
                modifier = Modifier.animateItem(),
            )
        }
        if (recommended.isNotEmpty()) {
            item(key = "recommended-title") {
                SectionTitle("Recommended for you", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
            }
            itemsIndexed(recommended, key = { _, song -> "r:${song.id}" }) { index, song ->
                SongRow(song = song, onClick = { onPlay(index) })
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(vertical = 8.dp))
}

/** What YouTube Music suggests while typing: your matching past searches, its searches, then songs. */
@Composable
private fun Suggestions(
    typed: String,
    pastSearches: List<String>,
    suggestions: SearchSuggestions,
    onSearch: (String) -> Unit,
    onFill: (String) -> Unit,
    onPlay: (index: Int) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
) {
    val fresh = suggestions.queries.filterNot { query -> pastSearches.any { it.equals(query, ignoreCase = true) } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)) {
        items(pastSearches, key = { "h:$it" }) { query ->
            QueryRow(
                icon = R.drawable.ic_history,
                text = highlightCompletion(query, typed),
                onClick = { onSearch(query) },
                actionIcon = R.drawable.ic_north_west,
                actionLabel = "Edit \"$query\"",
                onAction = { onFill(query) },
            )
        }
        items(fresh, key = { "q:$it" }) { query ->
            QueryRow(
                icon = R.drawable.ic_search,
                text = highlightCompletion(query, typed),
                onClick = { onSearch(query) },
                actionIcon = R.drawable.ic_north_west,
                actionLabel = "Edit \"$query\"",
                onAction = { onFill(query) },
            )
        }
        if (suggestions.artists.isNotEmpty() || suggestions.songs.isNotEmpty()) {
            item(key = "divider") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        }
        items(suggestions.artists, key = { "a:${it.id}" }) { artist ->
            ArtistRow(artist = artist, onClick = { onOpenArtist(artist.id) })
        }
        if (suggestions.songs.isNotEmpty()) {
            itemsIndexed(suggestions.songs, key = { _, song -> "s:${song.id}" }) { index, song ->
                SongRow(song = song, onClick = { onPlay(index) })
            }
        }
    }
}

@Composable
private fun QueryRow(
    @DrawableRes icon: Int,
    text: AnnotatedString,
    onClick: () -> Unit,
    @DrawableRes actionIcon: Int,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 14.dp),
        )
        IconButton(onClick = onAction) {
            Icon(painterResource(actionIcon), contentDescription = actionLabel, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Like YouTube Music: what you typed in normal weight, the rest of the suggestion bold. */
private fun highlightCompletion(suggestion: String, typed: String): AnnotatedString = buildAnnotatedString {
    if (suggestion.startsWith(typed, ignoreCase = true)) {
        append(suggestion.substring(0, typed.length))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(suggestion.substring(typed.length)) }
    } else {
        append(suggestion)
    }
}
