package app.tunebox.feature.artist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.ArtistPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.WatchTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ArtistUiState(
    val page: ArtistPage? = null,
    val loading: Boolean = true,
    val error: String? = null,
    /** Shuffle or Mix is fetching its songs. */
    val startingList: Boolean = false,
    /** Shuffle or Mix failed; shown once. */
    val listError: String? = null,
)

/** An artist's page, by channel ID (`UC…`). */
class ArtistViewModel(
    private val browseId: String,
    private val repository: MusicRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(ArtistUiState())
    val state: StateFlow<ArtistUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val page = repository.artist(browseId)
                _state.update { ArtistUiState(page = page, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load this artist") }
            }
        }
    }

    /** Fetch the songs of the artist's Shuffle or Mix, then hand them to [play]. */
    fun startList(target: WatchTarget, play: (List<Song>) -> Unit) {
        if (_state.value.startingList) return
        _state.update { it.copy(startingList = true, listError = null) }
        viewModelScope.launch {
            try {
                val songs = repository.watchList(target).songs
                _state.update { it.copy(startingList = false) }
                if (songs.isNotEmpty()) play(songs) else _state.update { it.copy(listError = "Nothing to play") }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(startingList = false, listError = e.message ?: "Couldn't start playing") }
            }
        }
    }

    fun listErrorShown() = _state.update { it.copy(listError = null) }
}
