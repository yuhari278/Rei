package app.tunebox.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: Results = Results.Idle,
) {
    sealed interface Results {
        data object Idle : Results
        data object Loading : Results
        data class Songs(val songs: List<Song>) : Results
        data class Error(val message: String) : Results
    }
}

class SearchViewModel(private val repository: MusicRepository) : ViewModel() {
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var job: Job? = null

    fun onQueryChange(query: String) = _state.update { it.copy(query = query) }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) return
        job?.cancel()
        _state.update { it.copy(results = SearchUiState.Results.Loading) }
        job = viewModelScope.launch {
            val results = try {
                SearchUiState.Results.Songs(repository.searchSongs(query))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchUiState.Results.Error(e.message ?: "Search failed")
            }
            _state.update { it.copy(results = results) }
        }
    }
}
