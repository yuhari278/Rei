package app.tunebox.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.Settings
import app.tunebox.core.model.HomeShelf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val shelves: List<HomeShelf> = emptyList(),
    /** First load (nothing to show yet). */
    val loading: Boolean = true,
    /** Pull-to-refresh with shelves already showing. */
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(
    private val repository: MusicRepository,
    settings: Settings,
    accounts: AccountRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()
    private var continuation: String? = null
    private var loadJob: Job? = null
    private var moreJob: Job? = null

    init {
        // Loads Home now, and again when the region changes or you sign in or out (a
        // signed-in Home is your own; an expired sign-in falls back to the anonymous one).
        val signedIn = accounts.account.map { it != null && !it.expired }
        viewModelScope.launch {
            combine(settings.region, signedIn) { region, isSignedIn -> region to isSignedIn }
                .distinctUntilChanged()
                .collect { load(refresh = false) }
        }
    }

    fun refresh() = load(refresh = true)

    private fun load(refresh: Boolean) {
        loadJob?.cancel()
        moreJob?.cancel()
        _state.update {
            it.copy(loading = !refresh || it.shelves.isEmpty(), refreshing = refresh, loadingMore = false, error = null)
        }
        loadJob = viewModelScope.launch {
            try {
                val page = repository.home()
                continuation = page.continuation
                _state.update { HomeUiState(shelves = page.shelves, loading = false) }
                // The first page is short (2–3 shelves): fetch the next one straight away.
                loadMore()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, refreshing = false, error = e.message ?: "Couldn't load Home") }
            }
        }
    }

    /** Called when the list scrolls near its end. */
    fun loadMore() {
        val token = continuation ?: return
        if (moreJob?.isActive == true || loadJob?.isActive == true && _state.value.shelves.isEmpty()) return
        _state.update { it.copy(loadingMore = true) }
        moreJob = viewModelScope.launch {
            try {
                val page = repository.homeMore(token)
                continuation = page.continuation
                _state.update { it.copy(shelves = it.shelves + page.shelves, loadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Keep what's shown; scrolling to the end again retries.
                _state.update { it.copy(loadingMore = false) }
            }
        }
    }
}
