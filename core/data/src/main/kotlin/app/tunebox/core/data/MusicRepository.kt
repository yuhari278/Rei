package app.tunebox.core.data

import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.SearchParser
import app.tunebox.core.innertube.WatchParser
import app.tunebox.core.model.ArtistPage
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.LibraryPage
import app.tunebox.core.model.RadioPage
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.model.SongsPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.WatchTarget

/**
 * The single place screens get music data from: combines the network (InnerTube) with
 * the local database (Room, later in Phase 1).
 */
class MusicRepository(private val innerTube: InnerTubeClient) {
    suspend fun searchSongs(query: String): List<Song> =
        SearchParser.songs(innerTube.search(query, params = SearchParser.SONGS_FILTER))

    suspend fun home(): HomePage = BrowseParser.home(innerTube.browse(BrowseParser.HOME))

    suspend fun homeMore(continuation: String): HomePage =
        BrowseParser.homeContinuation(innerTube.browseContinuation(continuation))

    /** An album (`MPREb_…`) or playlist (`VL…`) page. */
    suspend fun collection(browseId: String): CollectionPage =
        BrowseParser.collection(browseId, innerTube.browse(browseId))

    suspend fun collectionMore(continuation: String): SongsPage =
        BrowseParser.songsContinuation(innerTube.browseContinuationCommand(continuation))

    /** Signed in only: your saved playlists or albums ([BrowseParser.LIBRARY_PLAYLISTS] / [BrowseParser.LIBRARY_ALBUMS]). */
    suspend fun library(browseId: String): LibraryPage = BrowseParser.libraryGrid(innerTube.browse(browseId))

    /** The next page after [page]; YouTube uses two kinds of "more" tokens. */
    suspend fun libraryMore(page: LibraryPage): LibraryPage {
        val token = checkNotNull(page.continuation)
        val response = if (page.continuationIsCommand) {
            innerTube.browseContinuationCommand(token)
        } else {
            innerTube.browseContinuation(token)
        }
        return BrowseParser.libraryGridContinuation(response)
    }

    /**
     * Songs like [videoId] (YouTube Music's "Start radio"), personal when signed in. The
     * song itself comes first in the response; it's left out here.
     */
    suspend fun radio(videoId: String): RadioPage {
        val page = WatchParser.radio(
            innerTube.next(videoId, WatchParser.radioPlaylistId(videoId), WatchParser.RADIO_PARAMS),
        )
        return page.copy(songs = page.songs.filter { it.id != videoId })
    }

    suspend fun artist(browseId: String): ArtistPage = BrowseParser.artist(browseId, innerTube.browse(browseId))

    /** The songs of a watch-page list, like an artist's Shuffle or Mix. */
    suspend fun watchList(target: WatchTarget): RadioPage =
        WatchParser.radio(innerTube.next(target.videoId, target.playlistId, target.params))

    suspend fun radioMore(continuation: String): RadioPage =
        WatchParser.radio(innerTube.nextContinuation(continuation))

    suspend fun searchSuggestions(input: String): SearchSuggestions =
        SearchParser.suggestions(innerTube.searchSuggestions(input))
}
