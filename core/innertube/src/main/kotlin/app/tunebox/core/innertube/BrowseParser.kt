package app.tunebox.core.innertube

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.LibraryPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.SongsPage
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Browse responses: the Home feed (`FEmusic_home`), album pages (`MPREb_…`) and playlist
 * pages (`VL…`). Mirrors ytm-rs's `ytm.rs` home, album and playlist parsing.
 */
object BrowseParser {
    const val HOME = "FEmusic_home"

    fun kindOf(browseId: String): CollectionKind? = when {
        browseId.startsWith("MPRE") -> CollectionKind.ALBUM
        browseId.startsWith("VL") -> CollectionKind.PLAYLIST
        else -> null
    }

    // ---- Home ----

    /** The first page of Home. */
    fun home(response: JsonObject): HomePage = homeSections(
        response.path(
            "contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer",
        ),
    )

    /** A further page of Home, from [InnerTubeClient.browseContinuation]. */
    fun homeContinuation(response: JsonObject): HomePage =
        homeSections(response.path("continuationContents", "sectionListContinuation"))

    private fun homeSections(sectionList: JsonElement?): HomePage = HomePage(
        shelves = sectionList.path("contents").array().mapNotNull { shelf(it.path("musicCarouselShelfRenderer")) },
        continuation = sectionList.path("continuations", 0, "nextContinuationData", "continuation").string(),
    )

    /** A carousel shelf; null if it has nothing this app can show yet (artists, moods). */
    private fun shelf(shelf: JsonElement?): HomeShelf? {
        shelf ?: return null
        val title = shelf.path("header", "musicCarouselShelfBasicHeaderRenderer", "title").runsText()
        val items = shelf.path("contents").array().mapNotNull { item ->
            (item.path("musicResponsiveListItemRenderer") as? JsonObject)
                ?.let { SearchParser.songRow(it) }
                ?.let { HomeItem.SongItem(it) }
                ?: twoRowItem(item.path("musicTwoRowItemRenderer"))
        }
        return if (title.isBlank() || items.isEmpty()) null else HomeShelf(title, items)
    }

    /** A square card: an album, a playlist, or a video/song to play directly. */
    private fun twoRowItem(item: JsonElement?): HomeItem? {
        item ?: return null
        val title = item.path("title").runsText().ifBlank { return null }
        val subtitleRuns = item.path("subtitle", "runs").array()
        val thumbnail = item.path("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail").largestThumbnail()
        val endpoint = item.path("navigationEndpoint")
        endpoint.path("watchEndpoint", "videoId").string()?.let { videoId ->
            val artists = subtitleRuns
                .filter { it.path("navigationEndpoint").pageType() == "MUSIC_PAGE_TYPE_ARTIST" }
                .map { ArtistRef(it.path("navigationEndpoint", "browseEndpoint", "browseId").string(), it.text()) }
                .ifEmpty { listOfNotNull(subtitleRuns.firstOrNull()?.text()?.takeIf { it.isNotBlank() }?.let { ArtistRef(null, it) }) }
            return HomeItem.SongItem(Song(id = videoId, title = title, artists = artists, thumbnailUrl = thumbnail))
        }
        val browseId = endpoint.path("browseEndpoint", "browseId").string() ?: return null
        val kind = when (endpoint.pageType()) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> CollectionKind.ALBUM
            "MUSIC_PAGE_TYPE_PLAYLIST" -> CollectionKind.PLAYLIST
            else -> return null
        }
        return HomeItem.CollectionItem(
            CollectionCard(
                browseId = browseId,
                kind = kind,
                title = title,
                subtitle = subtitleRuns.joinToString("") { it.text() },
                thumbnailUrl = thumbnail,
            ),
        )
    }

    // ---- Library (signed in) ----

    /** Library pages: your playlists, your saved albums. */
    const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"
    const val LIBRARY_ALBUMS = "FEmusic_liked_albums"

    /** The liked songs playlist ("Your likes"). */
    const val LIKED_SONGS = "VLLM"

    /** The first page of a library grid. */
    fun libraryGrid(response: JsonObject): LibraryPage {
        val sections = response.path(
            "contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents",
        ).array()
        val grid = sections.firstNotNullOfOrNull { section ->
            section.path("gridRenderer") ?: section.path("itemSectionRenderer", "contents", 0, "gridRenderer")
        }
        return gridPage(grid.path("items").array(), grid)
    }

    /** A further page of a library grid (legacy `gridContinuation` or appended items). */
    fun libraryGridContinuation(response: JsonObject): LibraryPage {
        val appended = response.path("onResponseReceivedActions").array()
            .flatMap { it.path("appendContinuationItemsAction", "continuationItems").array() }
        if (appended.isNotEmpty()) return gridPage(appended, null)
        val legacy = response.path("continuationContents", "gridContinuation")
        return gridPage(legacy.path("items").array(), legacy)
    }

    private fun gridPage(items: List<JsonElement>, grid: JsonElement?): LibraryPage {
        val command = items.lastOrNull()
            ?.path("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token")?.string()
        return LibraryPage(
            // The "New playlist" tile has no browse endpoint, so twoRowItem skips it.
            cards = items.mapNotNull { (twoRowItem(it.path("musicTwoRowItemRenderer")) as? HomeItem.CollectionItem)?.card },
            continuation = command ?: grid.path("continuations", 0, "nextContinuationData", "continuation").string(),
            continuationIsCommand = command != null,
        )
    }

    // ---- Albums and playlists ----

    fun collection(browseId: String, response: JsonObject): CollectionPage {
        val columns = response.path("contents", "twoColumnBrowseResultsRenderer")
        val header = columns.path(
            "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0, "musicResponsiveHeaderRenderer",
        )
        val kind = kindOf(browseId) ?: CollectionKind.PLAYLIST
        val title = header.path("title").runsText()
        val artists = header.path("straplineTextOne", "runs").array()
            .filter { it.text().isNotBlank() && it.text().trim() !in setOf("&", ",", "•") }
            .map { ArtistRef(it.path("navigationEndpoint", "browseEndpoint", "browseId").string(), it.text()) }
        val thumbnail = header.path("thumbnail", "musicThumbnailRenderer", "thumbnail").largestThumbnail()
        val shelf = columns.path("secondaryContents", "sectionListRenderer", "contents", 0).let {
            it.path("musicPlaylistShelfRenderer") ?: it.path("musicShelfRenderer")
        }
        val songs = songsPage(shelf.path("contents").array(), shelf)
        val albumRef = if (kind == CollectionKind.ALBUM) AlbumRef(browseId, title) else null
        return CollectionPage(
            browseId = browseId,
            kind = kind,
            title = title,
            subtitle = header.path("subtitle").runsText(),
            info = header.path("secondSubtitle").runsText(),
            artists = artists,
            thumbnailUrl = thumbnail,
            // Album rows leave out what's the same for every track: artwork, artist, album.
            songs = songs.songs.map { song ->
                song.copy(
                    artists = song.artists.ifEmpty { artists },
                    album = song.album ?: albumRef,
                    thumbnailUrl = song.thumbnailUrl ?: thumbnail,
                )
            },
            continuation = songs.continuation,
        )
    }

    /** More songs of a long playlist, from [InnerTubeClient.browseContinuationCommand]. */
    fun songsContinuation(response: JsonObject): SongsPage {
        val appended = response.path("onResponseReceivedActions").array()
            .flatMap { it.path("appendContinuationItemsAction", "continuationItems").array() }
        if (appended.isNotEmpty()) return songsPage(appended, null)
        val legacy = response.path("continuationContents", "musicPlaylistShelfContinuation")
        return songsPage(legacy.path("contents").array(), legacy)
    }

    /** Song rows, plus the token for more: a trailing `continuationItemRenderer` or the shelf's own. */
    private fun songsPage(items: List<JsonElement>, shelf: JsonElement?): SongsPage = SongsPage(
        songs = items.mapNotNull { (it.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(SearchParser::songRow) },
        continuation = items.lastOrNull()
            ?.path("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token")?.string()
            ?: shelf.path("continuations", 0, "nextContinuationData", "continuation").string(),
    )
}
