package app.tunebox.feature.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.SongRow
import org.koin.compose.viewmodel.koinViewModel

/** [onPlay]: play these songs, starting at the given index. */
@Composable
fun SearchScreen(
    onPlay: (songs: List<Song>, index: Int) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SearchViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChange,
            placeholder = { Text("Songs, artists, albums") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboard?.hide()
                focus.clearFocus()
                viewModel.search()
            }),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        when (val results = state.results) {
            SearchUiState.Results.Idle ->
                PlaceholderScreen(title = "Search", note = "Find songs and tap one to play")
            SearchUiState.Results.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            is SearchUiState.Results.Error ->
                PlaceholderScreen(title = "Search failed", note = results.message)
            is SearchUiState.Results.Songs ->
                if (results.songs.isEmpty()) {
                    PlaceholderScreen(title = "No songs found", note = "Try different words")
                } else {
                    LazyColumn(Modifier.fillMaxSize()) {
                        itemsIndexed(results.songs, key = { _, song -> song.id }) { index, song ->
                            SongRow(song = song, onClick = { onPlay(results.songs, index) })
                        }
                    }
                }
        }
    }
}
