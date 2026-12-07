package app.tunebox.core.data

import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.model.Song

/**
 * The single place screens get music data from: combines the network (InnerTube) with
 * the local database (Room, Phase 1).
 */
class MusicRepository(private val innerTube: InnerTubeClient) {
    /** Phase 1: parse the response into songs, albums, artists and playlists. */
    suspend fun searchSongs(query: String): List<Song> {
        innerTube.search(query)
        return emptyList()
    }
}
