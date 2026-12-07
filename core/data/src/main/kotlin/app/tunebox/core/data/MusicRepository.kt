package app.tunebox.core.data

import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.SearchParser
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.model.SongsPage
import app.tunebox.core.model.Song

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

    suspend fun searchSuggestions(input: String): SearchSuggestions =
        SearchParser.suggestions(innerTube.searchSuggestions(input))
}
