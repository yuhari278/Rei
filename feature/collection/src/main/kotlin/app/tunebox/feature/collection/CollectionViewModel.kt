package app.tunebox.feature.collection

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.model.CollectionPage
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
    val error: String? = null,
)

/** An album or playlist page, by its browse ID. */
class CollectionViewModel(
    private val browseId: String,
    private val repository: MusicRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CollectionUiState())
    val state: StateFlow<CollectionUiState> = _state.asStateFlow()
    private var moreJob: Job? = null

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

    /** Long playlists come 100 songs at a time; called when the list nears its end. */
    fun loadMore() {
        val page = _state.value.page ?: return
        val token = page.continuation ?: return
        if (moreJob?.isActive == true) return
        _state.update { it.copy(loadingMore = true) }
        moreJob = viewModelScope.launch {
            try {
                val more = repository.collectionMore(token)
                _state.update { state ->
                    val current = state.page ?: return@update state
                    val known = current.songs.mapTo(HashSet()) { it.id }
                    state.copy(
                        page = current.copy(
                            songs = current.songs + more.songs.filter { it.id !in known },
                            continuation = more.continuation,
                        ),
                        loadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }
}
