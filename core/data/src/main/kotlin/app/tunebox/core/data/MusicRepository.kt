package app.tunebox.core.data

import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.SearchParser
import app.tunebox.core.model.Song

/**
 * The single place screens get music data from: combines the network (InnerTube) with
 * the local database (Room, later in Phase 1).
 */
class MusicRepository(private val innerTube: InnerTubeClient) {
    suspend fun searchSongs(query: String): List<Song> =
        SearchParser.songs(innerTube.search(query, params = SearchParser.SONGS_FILTER))
}
