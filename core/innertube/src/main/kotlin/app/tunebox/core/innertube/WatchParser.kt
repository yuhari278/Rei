package app.tunebox.core.innertube

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.RadioPage
import app.tunebox.core.model.Song
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Turns `next` responses (the "Up next" panel of the watch page) into radio songs. */
object WatchParser {
    /** `next` params that make the panel a radio of the song (what YouTube Music's "Start radio" sends). */
    const val RADIO_PARAMS = "wAEB"

    /** The radio playlist of [videoId]: its songs, then endless similar ones. */
    fun radioPlaylistId(videoId: String) = "RDAMVM$videoId"

    /** A first page (`contents…playlistPanelRenderer`) or a later one (`playlistPanelContinuation`). */
    fun radio(response: JsonObject): RadioPage {
        val panel = response.path("continuationContents", "playlistPanelContinuation")
            ?: response.path(
                "contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer", "watchNextTabbedResultsRenderer",
                "tabs", 0, "tabRenderer", "content", "musicQueueRenderer", "content", "playlistPanelRenderer",
            )
        val songs = panel.path("contents").array().mapNotNull { item ->
            val renderer = item.path("playlistPanelVideoRenderer")
                ?: item.path("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer")
            renderer?.let(::panelSong)
        }
        return RadioPage(
            songs = songs.distinctBy { it.id },
            continuation = panel.path("continuations", 0, "nextRadioContinuationData", "continuation").string(),
        )
    }

    /** Title, then "Artist & Artist • Album • 2024" (or "Artist • 1.7M views • 5.8K likes" for a video). */
    private fun panelSong(renderer: JsonElement): Song? {
        val id = renderer.path("videoId").string() ?: return null
        val title = renderer.path("title").runsText().ifBlank { return null }
        val byline = renderer.path("longBylineText", "runs").array()
        val artistRuns = byline.takeWhile { it.text().trim() != "•" }
        val artists = artistRuns.mapNotNull { run ->
            val text = run.text()
            if (text.trim() in SEPARATORS) null else ArtistRef(run.path("navigationEndpoint", "browseEndpoint", "browseId").string(), text)
        }
        val album = byline.firstNotNullOfOrNull { run ->
            val endpoint = run.path("navigationEndpoint")
            val browseId = endpoint.path("browseEndpoint", "browseId").string()
            if (endpoint.pageType() == "MUSIC_PAGE_TYPE_ALBUM" && browseId != null) AlbumRef(browseId, run.text()) else null
        }
        return Song(
            id = id,
            title = title,
            artists = artists,
            album = album,
            durationMs = SearchParser.parseDuration(renderer.path("lengthText").runsText()),
            thumbnailUrl = renderer.path("thumbnail").largestThumbnail(),
        )
    }

    private val SEPARATORS = setOf("&", ",", "")
}
