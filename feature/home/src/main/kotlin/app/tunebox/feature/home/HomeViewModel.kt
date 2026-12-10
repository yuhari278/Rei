package app.tunebox.feature.home

import kotlinx.coroutines.async
import app.tunebox.core.model.Song
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.HiddenOnHome
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.Settings
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomeShelf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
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
    /** Goes up each time Home is loaded afresh (not paged), so the list can go back to its top. */
    val loadCount: Int = 0,
)

class HomeViewModel(
    private val repository: MusicRepository,
    private val settings: Settings,
    accounts: AccountRepository,
    private val library: LocalLibrary,
) : ViewModel() {
    private val _state = MutableStateFlow(HomeUiState())

    /**
     * Home as loaded, minus what you've hidden (shelves left empty go too), with quick picks
     * as a list of its songs when you turned the grid off.
     */
    val state: StateFlow<HomeUiState> = combine(_state, settings.hiddenOnHome, settings.quickPicksGrid) { loaded, hidden, grid ->
        val state = if (grid) loaded else loaded.copy(
            shelves = loaded.shelves.map { shelf ->
                if (shelf.style != HomeShelf.Style.QUICK_PICKS) shelf
                else shelf.copy(items = shelf.items.filterIsInstance<HomeItem.SongItem>(), style = HomeShelf.Style.NORMAL)
            },
        )
        if (hidden.isEmpty()) return@combine state
        val shelves = hidden.filter { it.kind == HiddenOnHome.Kind.SHELF }.mapTo(HashSet()) { it.id }
        val cards = hidden.filter { it.kind == HiddenOnHome.Kind.CARD }.mapTo(HashSet()) { it.id }
        state.copy(
            shelves = state.shelves
                .filter { it.title !in shelves }
                .map { shelf ->
                    shelf.copy(items = shelf.items.filterNot { it is HomeItem.CollectionItem && it.card.browseId in cards })
                }
                .filter { it.items.isNotEmpty() },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    fun hide(item: HiddenOnHome) {
        viewModelScope.launch { settings.hideOnHome(item) }
    }

    fun unhide(item: HiddenOnHome) {
        viewModelScope.launch { settings.showOnHome(item) }
    }
    private var continuation: String? = null

    /** What this Home is saved as: one per region, signed in or not. */
    private var savedAs = "home"
    private var isSignedIn = false
    private var loadJob: Job? = null
    private var moreJob: Job? = null

    init {
        // Loads Home now, and again when the region changes or you sign in or out (a
        // signed-in Home is your own; an expired sign-in falls back to the anonymous one).
        val signedIn = accounts.account.map { it != null && !it.expired }
        viewModelScope.launch {
            combine(settings.region, signedIn) { region, isSignedIn -> region to isSignedIn }
                .distinctUntilChanged()
                .collect { (region, isSignedIn) ->
                    savedAs = "home-${region ?: "auto"}-${if (isSignedIn) SIGNED_IN else "guest"}"
                    this@HomeViewModel.isSignedIn = isSignedIn
                    // Signed out: your own Home isn't kept on the phone.
                    if (!isSignedIn) orNull { repository.forgetSaved(SIGNED_IN) }
                    load(refresh = false)
                }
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
                // Opening (not pulling to refresh): the last Home at once, while it loads.
                if (!refresh) {
                    orNull { repository.savedHome(savedAs) }?.let { saved ->
                        val shelves = saved.shelves.map { if (it.style == HomeShelf.Style.QUICK_PICKS) fullPages(it, lastFillers) else it }
                        _state.update { it.copy(shelves = topFirst(shelves), loading = false) }
                    }
                }
                // The first page is short (2–3 shelves), and Song mixes is often on the next:
                // both come before showing, so Home opens in order and nothing moves after.
                // Fetched alongside Home, for filling Quick picks' last page.
                val history = async { fillers() }
                val page = repository.homeStart(savedAs)
                continuation = page.continuation
                val shelves = page.shelves.map { if (it.style == HomeShelf.Style.QUICK_PICKS) fullPages(it, history.await()) else it }
                _state.update { HomeUiState(shelves = topFirst(shelves), loading = false, loadCount = it.loadCount + 1) }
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
        // Not while Home is (re)loading: this page would belong to the old Home.
        if (moreJob?.isActive == true || loadJob?.isActive == true) return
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

    /**
     * Quick picks first and Song mixes second, the rest in YouTube's order. Only the first
     * two pages: later ones go below what's showing, so nothing moves.
     */
    private fun topFirst(shelves: List<HomeShelf>) = shelves.sortedBy { shelf ->
        when {
            shelf.style == HomeShelf.Style.QUICK_PICKS -> 0
            shelf.title.trim().equals(SONG_MIXES, ignoreCase = true) -> 1
            else -> 2
        }
    }

    /** The songs last used to fill Quick picks, for the saved Home shown while Home loads. */
    private var lastFillers: List<Song> = emptyList()

    /**
     * Songs to fill Quick picks' last page with: your YouTube Music history when signed in
     * (so plays on this phone as a guest, or someone else's, never show up in it), this
     * phone's own history when not.
     */
    private suspend fun fillers(): List<Song> {
        val songs = if (isSignedIn) orNull { repository.accountHistory() } else orNull { library.history.first() }
        return songs.orEmpty().also { lastFillers = it }
    }

    /**
     * Quick picks topped up to full pages of 9 (YouTube sends Tunebox 22 or so) with songs
     * you played lately that aren't in it yet.
     */
    private fun fullPages(shelf: HomeShelf, history: List<Song>): HomeShelf {
        val missing = (QUICK_PICKS_PAGE - shelf.items.size % QUICK_PICKS_PAGE) % QUICK_PICKS_PAGE
        if (missing == 0) return shelf
        val have = shelf.items.mapNotNullTo(HashSet()) { (it as? HomeItem.SongItem)?.song?.id }
        val extra = history
            .filter { it.id !in have }
            .take(missing)
            .map { HomeItem.SongItem(it) }
        return shelf.copy(items = shelf.items + extra)
    }

    /**
     * [block]'s result, or null if it failed. Unlike runCatching, a cancel goes through:
     * a load replaced by a newer one must stop, not carry on and show its old page.
     */
    private suspend fun <T> orNull(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        const val SONG_MIXES = "Song mixes"
        const val QUICK_PICKS_PAGE = 9

        /** In the saved Home's name when signed in. */
        const val SIGNED_IN = "account"
    }
}
