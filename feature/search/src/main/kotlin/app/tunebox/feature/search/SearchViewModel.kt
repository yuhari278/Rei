package app.tunebox.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.SearchHistory
import app.tunebox.core.model.Artist
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.model.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    /** Recent searches, newest first. */
    val history: List<String> = emptyList(),
    /** Songs suggested from recent searches, for the page before typing. */
    val recommended: List<Song> = emptyList(),
    /** Shown while typing, until a search is run for the current text. */
    val suggestions: SearchSuggestions? = null,
    val results: Results = Results.Idle,
) {
    sealed interface Results {
        data object Idle : Results
        data object Loading : Results
        /** The top few artists matching the search, then songs. */
        data class Found(val artists: List<Artist>, val songs: List<Song>) : Results
        data class Error(val message: String) : Results
    }
}

class SearchViewModel(
    private val repository: MusicRepository,
    private val history: SearchHistory,
) : ViewModel() {
    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var suggestJob: Job? = null
    private var recommendJob: Job? = null
    private var recommendedFor: List<String>? = null

    init {
        viewModelScope.launch {
            history.queries.collect { queries ->
                _state.update { it.copy(history = queries) }
                refreshRecommendations(queries.take(RECOMMEND_FROM))
            }
        }
    }

    /**
     * YouTube Music's quick results for the latest few searches, mixed together. Only
     * refetched when those searches change, not on every visit.
     */
    private fun refreshRecommendations(queries: List<String>) {
        if (queries == recommendedFor) return
        recommendedFor = queries
        recommendJob?.cancel()
        if (queries.isEmpty()) {
            _state.update { it.copy(recommended = emptyList()) }
            return
        }
        recommendJob = viewModelScope.launch {
            // Per search: YouTube Music's quick results, then its top song results, which
            // fill the list out when a search is so specific that it has few quick results.
            val perQuery = queries.map { query ->
                async { quietly { repository.searchSuggestions(query).songs } + quietly { repository.searchSongs(query).take(TOP_SONGS) } }
            }.awaitAll()
            // Round-robin, so every recent search contributes near the top.
            val mixed = LinkedHashMap<String, Song>()
            for (i in 0 until (perQuery.maxOfOrNull { it.size } ?: 0)) {
                perQuery.forEach { songs -> songs.getOrNull(i)?.let { mixed.putIfAbsent(it.id, it) } }
            }
            _state.update { it.copy(recommended = mixed.values.take(MAX_RECOMMENDED)) }
        }
    }

    /** A failed lookup just contributes nothing. */
    private suspend fun <T> quietly(load: suspend () -> List<T>): List<T> = try {
        load()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        emptyList()
    }

    fun removeFromHistory(query: String) {
        viewModelScope.launch { history.remove(query) }
    }

    fun clearHistory() {
        viewModelScope.launch { history.clear() }
    }

    fun onQueryChange(query: String) {
        if (query == _state.value.query) return
        _state.update { it.copy(query = query) }
        suggestJob?.cancel()
        val input = query.trim()
        if (input.isEmpty()) {
            _state.update { it.copy(suggestions = null) }
            return
        }
        suggestJob = viewModelScope.launch {
            // Wait for a pause in typing, so every keystroke doesn't call YouTube.
            delay(SUGGEST_DEBOUNCE_MS)
            val suggestions = try {
                repository.searchSuggestions(input)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch // Keep the last suggestions; pressing search still works.
            }
            _state.update { it.copy(suggestions = suggestions) }
        }
    }

    /** Run a search for a tapped suggestion. */
    fun searchFor(query: String) {
        _state.update { it.copy(query = query) }
        search()
    }

    fun search() {
        val query = _state.value.query.trim()
        if (query.isEmpty()) return
        viewModelScope.launch { history.add(query) }
        suggestJob?.cancel()
        searchJob?.cancel()
        _state.update { it.copy(suggestions = null, results = SearchUiState.Results.Loading) }
        searchJob = viewModelScope.launch {
            val results = try {
                // Artists are extra: a failed artist search still shows the songs.
                val artists = async { quietly { repository.searchArtists(query) }.take(MAX_ARTISTS) }
                val songs = repository.searchSongs(query)
                SearchUiState.Results.Found(artists.await(), songs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SearchUiState.Results.Error(e.message ?: "Search failed")
            }
            _state.update { it.copy(results = results) }
        }
    }

    private companion object {
        const val SUGGEST_DEBOUNCE_MS = 250L
        const val RECOMMEND_FROM = 3
        const val MAX_RECOMMENDED = 10
        const val TOP_SONGS = 5
        const val MAX_ARTISTS = 3
    }
}
