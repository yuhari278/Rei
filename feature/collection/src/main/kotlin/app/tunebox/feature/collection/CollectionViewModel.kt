package app.tunebox.feature.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.SongsPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CollectionUiState(
    val page: CollectionPage? = null,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    /** Loading the rest of a long playlist before Play or Shuffle. */
    val loadingAll: Boolean = false,
    val error: String? = null,
    /** The result of removing a song, shown once. */
    val message: String? = null,
)

/** An album or playlist page, by its browse ID. */
class CollectionViewModel(
    private val browseId: String,
    private val repository: MusicRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CollectionUiState())
    val state: StateFlow<CollectionUiState> = _state.asStateFlow()
    private var moreJob: Job? = null
    private var allJob: Job? = null

    init {
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val page = repository.collection(browseId)
                _state.update { CollectionUiState(page = page, loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "Couldn't load this page") }
            }
        }
    }

    /** Remove [song] from this playlist (your own); it leaves the list right away. */
    fun remove(song: Song) {
        val page = _state.value.page ?: return
        _state.update { it.copy(page = page.copy(songs = page.songs.filterNot { s -> s === song })) }
        viewModelScope.launch {
            val message = try {
                repository.removeFromPlaylist(browseId, song)
                "Removed from ${page.title}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Put it back where it was.
                _state.update { state ->
                    val current = state.page ?: return@update state
                    val index = page.songs.indexOf(song).coerceAtMost(current.songs.size)
                    state.copy(page = current.copy(songs = current.songs.toMutableList().apply { add(index, song) }))
                }
                "Couldn't remove ${song.title}"
            }
            _state.update { it.copy(message = message) }
        }
    }

    fun messageShown() = _state.update { it.copy(message = null) }

    /** Long playlists come 100 songs at a time; called when the list nears its end. */
    fun loadMore() {
        val page = _state.value.page ?: return
        val token = page.continuation ?: return
        if (moreJob?.isActive == true || allJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true) }
        moreJob = viewModelScope.launch {
            try {
                append(repository.collectionMore(token))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Scrolling to the end again retries.
            } finally {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }

    /**
     * Play or shuffle every song, like YouTube Music: a long playlist's songs not loaded yet
     * are loaded first (Shuffle would otherwise only mix the first 100). If loading fails
     * part way, plays the songs it has.
     */
    fun playAll(shuffle: Boolean, play: (songs: List<Song>, index: Int, shuffle: Boolean?) -> Unit) {
        if (allJob?.isActive == true) return
        allJob = viewModelScope.launch {
            moreJob?.join()
            _state.update { it.copy(loadingAll = true) }
            try {
                var pages = 0
                while (pages++ < MAX_PAGES) {
                    val token = _state.value.page?.continuation ?: break
                    append(repository.collectionMore(token))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Play what's loaded.
            } finally {
                _state.update { it.copy(loadingAll = false) }
            }
            val songs = _state.value.page?.songs.orEmpty()
            if (songs.isNotEmpty()) play(songs, if (shuffle) songs.indices.random() else 0, shuffle)
        }
    }

    /** Add a page of songs, skipping ones already in the list. */
    private fun append(more: SongsPage) {
        _state.update { state ->
            val current = state.page ?: return@update state
            val known = current.songs.mapTo(HashSet()) { it.id }
            state.copy(
                page = current.copy(
                    songs = current.songs + more.songs.filter { it.id !in known },
                    continuation = more.continuation,
                ),
            )
        }
    }

    private companion object {
        /** Pages of 100 songs: like downloads, stop at 5,000. */
        const val MAX_PAGES = 50
    }
}
