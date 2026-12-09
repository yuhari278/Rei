package app.tunebox.feature.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.BrowseTarget
import app.tunebox.core.model.GridPage
import app.tunebox.core.model.Song
import app.tunebox.core.ui.CardGrid
import app.tunebox.core.ui.PlaceholderScreen
import app.tunebox.core.ui.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class GridUiState(val page: GridPage? = null, val loading: Boolean = true, val error: String? = null)

/** A page of cards behind a shelf's "More", like all of an artist's singles. */
class GridViewModel(
    private val target: BrowseTarget,
    private val repository: MusicRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(GridUiState())
    val state: StateFlow<GridUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = GridUiState(loading = true)
        viewModelScope.launch {
            _state.value = try {
                GridUiState(page = repository.grid(target), loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GridUiState(loading = false, error = e.message ?: "Couldn't load this page")
            }
        }
    }
}

/**
 * All the cards of a shelf. [title] is the shelf's ("Singles & EPs"); the page's own title
 * (the artist) goes under it. Songs and videos play followed by their radio.
 */
@Composable
fun GridScreen(
    target: BrowseTarget,
    title: String,
    onBack: () -> Unit,
    onPlayRadio: (Song) -> Unit,
    onOpenCollection: (browseId: String) -> Unit,
    onOpenArtist: (browseId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: GridViewModel = koinViewModel(key = "${target.browseId}/${target.params}") { parametersOf(target) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
            }
            Column(Modifier.padding(start = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                state.page?.title?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val page = state.page
        when {
            page != null -> CardGrid(
                items = page.items,
                onPlay = { songs, index -> onPlayRadio(songs[index]) },
                onOpenCollection = { onOpenCollection(it.browseId) },
                onOpenArtist = { onOpenArtist(it.id) },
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
                    title = "Couldn't load this page",
                    note = state.error.orEmpty(),
                    modifier = Modifier.weight(1f, fill = false),
                )
                Button(onClick = viewModel::load) { Text("Try again") }
            }
        }
    }
}
