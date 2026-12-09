package app.tunebox.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.model.LibraryPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** [browseId]: the account library page; null for what's on the phone. */
enum class LibraryTab(val label: String, val browseId: String?) {
    Downloads("Downloads", null),
    Albums("Albums", BrowseParser.LIBRARY_ALBUMS),
    Playlists("Playlists", BrowseParser.LIBRARY_PLAYLISTS),
}

data class TabContent(
    val page: LibraryPage? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
)

data class LibraryUiState(
    /** Null until the account is known; then whether signed in (and not expired). */
    val signedIn: Boolean? = null,
    val tab: LibraryTab = LibraryTab.Downloads,
    val tabs: Map<LibraryTab, TabContent> = emptyMap(),
)

/** Downloads, and the signed-in account's YouTube Music library (read-only). */
class LibraryViewModel(
    private val repository: MusicRepository,
    accounts: AccountRepository,
    library: LocalLibrary,
) : ViewModel() {
    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    /** Albums and playlists downloaded with their Download button, to tick. */
    val downloadedCollections: StateFlow<Set<String>> =
        library.downloadedCollectionIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())
    private val jobs = mutableMapOf<LibraryTab, Job>()

    init {
        viewModelScope.launch {
            accounts.account.map { it != null && !it.expired }.distinctUntilChanged().collect { signedIn ->
                jobs.values.forEach { it.cancel() }
                jobs.clear()
                _state.update { LibraryUiState(signedIn = signedIn, tab = it.tab) }
                if (signedIn) load(_state.value.tab)
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _state.update { it.copy(tab = tab) }
        if (_state.value.tabs[tab]?.page == null && jobs[tab]?.isActive != true) load(tab)
    }

    fun retry() = load(_state.value.tab)

    private fun load(tab: LibraryTab) {
        val browseId = tab.browseId ?: return
        setTab(tab) { it.copy(loading = true, error = null) }
        jobs[tab] = viewModelScope.launch {
            try {
                val page = repository.library(browseId)
                setTab(tab) { TabContent(page = page) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setTab(tab) { it.copy(loading = false, error = e.message ?: "Couldn't load your library") }
            }
        }
    }

    /** Called when the list nears its end. */
    fun loadMore() {
        val tab = _state.value.tab
        val page = _state.value.tabs[tab]?.page ?: return
        if (page.continuation == null || jobs[tab]?.isActive == true) return
        setTab(tab) { it.copy(loadingMore = true) }
        jobs[tab] = viewModelScope.launch {
            try {
                val more = repository.libraryMore(page)
                setTab(tab) { content ->
                    val current = content.page ?: return@setTab content
                    content.copy(
                        page = more.copy(cards = current.cards + more.cards),
                        loadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                setTab(tab) { it.copy(loadingMore = false) }
            }
        }
    }

    private fun setTab(tab: LibraryTab, change: (TabContent) -> TabContent) {
        _state.update { it.copy(tabs = it.tabs + (tab to change(it.tabs[tab] ?: TabContent()))) }
    }
}
