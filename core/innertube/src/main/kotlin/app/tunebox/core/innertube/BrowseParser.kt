package app.tunebox.core.innertube

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.Artist
import app.tunebox.core.model.ArtistPage
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.BrowseTarget
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.CollectionKind
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.GridPage
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.LibraryPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.SongsPage
import app.tunebox.core.model.WatchTarget
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Browse responses: the Home feed (`FEmusic_home`), album pages (`MPREb_…`) and playlist
 * pages (`VL…`). Mirrors ytm-rs's `ytm.rs` home, album and playlist parsing.
 */
object BrowseParser {
    const val HOME = "FEmusic_home"

    /** The signed-in account's listening history, newest first. */
    const val HISTORY = "FEmusic_history"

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
        shelves = sectionList.path("contents").array().mapNotNull { section ->
            shelf(section.path("musicCarouselShelfRenderer")) ?: quickPicks(section.path("musicGridCarouselShelfViewModel"))
        },
        continuation = sectionList.path("continuations", 0, "nextContinuationData", "continuation").string(),
    )

    /** A carousel shelf; null if it has nothing this app can show yet (moods). */
    private fun shelf(shelf: JsonElement?): HomeShelf? {
        shelf ?: return null
        val header = shelf.path("header", "musicCarouselShelfBasicHeaderRenderer")
        val title = header.path("title").runsText()
        val moreEndpoint = header.path("moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint")
            ?: header.path("title", "runs", 0, "navigationEndpoint", "browseEndpoint")
        val more = moreEndpoint.path("browseId").string()?.let { BrowseTarget(it, moreEndpoint.path("params").string()) }
        val items = shelf.path("contents").array().mapNotNull { item ->
            (item.path("musicResponsiveListItemRenderer") as? JsonObject)
                ?.let { SearchParser.songRow(it) }
                ?.let { HomeItem.SongItem(it) }
                ?: twoRowItem(item.path("musicTwoRowItemRenderer"))
        }
        if (title.isBlank() || items.isEmpty()) return null
        // Video shelves say so on their cards: a 16:9 thumbnail.
        val wide = shelf.path("contents", 0, "musicTwoRowItemRenderer", "aspectRatio").string().orEmpty().contains("16_9")
        val videos = wide && items.all { it is HomeItem.SongItem }
        return HomeShelf(title, items, more, if (videos) HomeShelf.Style.VIDEOS else HomeShelf.Style.NORMAL)
    }

    /**
     * Home's top grid (`musicGridCarouselShelfViewModel` of `lockupViewModel`s): the songs
     * (and a playlist or two) you play often. It comes without a title.
     */
    private fun quickPicks(shelf: JsonElement?): HomeShelf? {
        shelf ?: return null
        val items = shelf.path("contents").array().mapNotNull { item ->
            val lockup = item.path("lockupViewModel") ?: return@mapNotNull null
            val title = lockup.path("metadata", "lockupMetadataViewModel", "title", "content").string()
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val thumbnail = lockup.path("contentImage", "thumbnailViewModel", "image", "sources").array()
                .maxByOrNull { it.path("width").string()?.toIntOrNull() ?: 0 }
                ?.path("url").string()
            val command = lockup.path("rendererContext", "commandContext", "onTap", "innertubeCommand")
            command.path("watchEndpoint", "videoId").string()?.let { videoId ->
                return@mapNotNull HomeItem.SongItem(Song(id = videoId, title = title, artists = emptyList(), thumbnailUrl = thumbnail))
            }
            val browseId = command.path("browseEndpoint", "browseId").string() ?: return@mapNotNull null
            val kind = if (browseId.startsWith("MPRE")) CollectionKind.ALBUM else CollectionKind.PLAYLIST
            HomeItem.CollectionItem(CollectionCard(browseId, kind, title, subtitle = "", thumbnailUrl = thumbnail))
        }
        return if (items.isEmpty()) null else HomeShelf(QUICK_PICKS_TITLE, items, style = HomeShelf.Style.QUICK_PICKS)
    }

    /** A page of cards (`gridRenderer`), like an artist's discography (`MPAD…`). */
    fun grid(response: JsonObject): GridPage {
        val sections = response.path(
            "contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents",
        ).array()
        return GridPage(
            title = response.path("header", "musicHeaderRenderer", "title").runsText(),
            items = sections.flatMap { it.path("gridRenderer", "items").array() }
                .mapNotNull { twoRowItem(it.path("musicTwoRowItemRenderer")) },
        )
    }

    /** A card: an album, a playlist, an artist, or a video/song to play directly. */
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
        if (endpoint.pageType() == "MUSIC_PAGE_TYPE_ARTIST") {
            return HomeItem.ArtistItem(
                Artist(browseId, title, thumbnail, subtitleRuns.joinToString("") { it.text() }.ifBlank { null }),
            )
        }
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

    // ---- Artists ----

    fun isArtist(browseId: String) = browseId.startsWith("UC")

    /** An artist's page (`UC…`): header, top songs, then shelves of albums, videos, similar artists. */
    fun artist(browseId: String, response: JsonObject): ArtistPage {
        val header = response.path("header").let { it.path("musicImmersiveHeaderRenderer") ?: it.path("musicVisualHeaderRenderer") }
        val sections = response.path(
            "contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents",
        ).array()
        val top = sections.firstNotNullOfOrNull { it.path("musicShelfRenderer") }
        return ArtistPage(
            id = browseId,
            name = header.path("title").runsText(),
            bannerUrl = header.path("thumbnail", "musicThumbnailRenderer", "thumbnail").largestThumbnail(),
            audience = header.path("monthlyListenerCount").runsText().ifBlank { null },
            description = (
                header.path("description").runsText().ifBlank { null }
                    ?: sections.firstNotNullOfOrNull { it.path("musicDescriptionShelfRenderer", "description").runsText().ifBlank { null } }
                )?.substringBefore("\n\nFrom Wikipedia")?.trim(),
            topSongs = top.path("contents").array().mapNotNull { row ->
                (row.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(SearchParser::songRow)
            },
            topSongsBrowseId = top.path("title", "runs", 0, "navigationEndpoint", "browseEndpoint", "browseId").string()
                ?: top.path("bottomEndpoint", "browseEndpoint", "browseId").string(),
            shuffle = watchTarget(header.path("playButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint")),
            mix = watchTarget(header.path("startRadioButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint")),
            shelves = sections.mapNotNull { shelf(it.path("musicCarouselShelfRenderer")) },
        )
    }

    private fun watchTarget(endpoint: JsonElement?): WatchTarget? {
        val videoId = endpoint.path("videoId").string() ?: return null
        val playlistId = endpoint.path("playlistId").string() ?: return null
        return WatchTarget(videoId, playlistId, endpoint.path("params").string())
    }

    // ---- Library (signed in) ----

    /** Library pages: your playlists, your saved albums. */
    const val LIBRARY_PLAYLISTS = "FEmusic_liked_playlists"
    const val LIBRARY_ALBUMS = "FEmusic_liked_albums"

    /** The liked songs playlist ("Your likes"). */
    const val LIKED_SONGS = "VLLM"

    /** Home's top grid has no title of its own; this is what Tunebox calls it. */
    const val QUICK_PICKS_TITLE = "Quick picks"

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

    /** The songs of [HISTORY]: shelves by day ("Today", "Yesterday", …), newest first. */
    fun history(response: JsonObject): List<Song> =
        response.path("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents")
            .array()
            .flatMap { it.path("musicShelfRenderer", "contents").array() }
            .mapNotNull { (it.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(SearchParser::songRow) }
            .distinctBy { it.id }

    // ---- Albums and playlists ----

    fun collection(browseId: String, response: JsonObject): CollectionPage {
        val columns = response.path("contents", "twoColumnBrowseResultsRenderer")
        val first = columns.path("tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents", 0)
        // Your own playlists wrap the usual header in an editable one.
        val editableHeader = first.path("musicEditablePlaylistDetailHeaderRenderer")
        val header = first.path("musicResponsiveHeaderRenderer")
            ?: editableHeader.path("header", "musicResponsiveHeaderRenderer")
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
            editable = editableHeader != null && kind == CollectionKind.PLAYLIST,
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
