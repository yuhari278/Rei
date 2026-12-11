package app.tunebox.core.innertube

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.Artist
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.model.Song
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns InnerTube search responses into [Song]s. Mirrors ytm-rs's `search_page_rows` and
 * `list_item` (`ytm.rs`), simplified to song rows for now.
 */
object SearchParser {
    /** Search `params` that limit results to songs (ytm-rs: `Filter::Songs`). */
    const val SONGS_FILTER = "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"

    /** Search `params` that limit results to artists (ytm-rs: `Filter::Artists`). */
    const val ARTISTS_FILTER = "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ%3D%3D"

    /** An artists-only search: "Tulus", "Artist • 51.5M monthly audience". */
    fun artists(response: JsonObject): List<Artist> =
        response.path("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents")
            .array()
            .flatMap { it.path("musicShelfRenderer", "contents").array() }
            .mapNotNull { row -> (row.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(::artistRow) }

    /** A row linking to an artist's page; null for anything else. */
    internal fun artistRow(row: JsonObject): Artist? {
        val endpoint = row.path("navigationEndpoint")
        if (endpoint.pageType() != "MUSIC_PAGE_TYPE_ARTIST") return null
        val id = endpoint.path("browseEndpoint", "browseId").string() ?: return null
        val columns = row.path("flexColumns").array()
            .map { it.path("musicResponsiveListItemFlexColumnRenderer", "text", "runs").array() }
        val name = columns.getOrNull(0).orEmpty().joinToString("") { it.text() }.ifBlank { return null }
        var subtitle = columns.getOrNull(1).orEmpty()
        if (subtitle.firstOrNull()?.text() == "Artist" && subtitle.getOrNull(1)?.text()?.trim() == "•") subtitle = subtitle.drop(2)
        return Artist(
            id = id,
            name = name,
            thumbnailUrl = row.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")
                .array().lastOrNull()?.path("url")?.string(),
            subtitle = subtitle.joinToString("") { it.text() }.ifBlank { null },
        )
    }

    fun songs(response: JsonObject): List<Song> =
        response.path("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents")
            .array()
            .flatMap { it.path("musicShelfRenderer", "contents").array() }
            .mapNotNull { row -> (row.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(::songRow) }

    /**
     * A `get_search_suggestions` response: text suggestions in the first section, then
     * quick results (songs, videos, artists, albums). Songs and artists are kept.
     */
    fun suggestions(response: JsonObject): SearchSuggestions {
        val items = response.path("contents").array()
            .flatMap { it.path("searchSuggestionsSectionRenderer", "contents").array() }
        val queries = items.mapNotNull { item ->
            val suggestion = item.path("searchSuggestionRenderer") ?: return@mapNotNull null
            suggestion.path("navigationEndpoint", "searchEndpoint", "query").string()
                ?: suggestion.path("suggestion", "runs").array().joinToString("") { it.text() }.ifBlank { null }
        }
        val songs = items.mapNotNull { item ->
            val row = item.path("musicResponsiveListItemRenderer") as? JsonObject ?: return@mapNotNull null
            if (row.path("navigationEndpoint", "watchEndpoint") == null && row.path("playlistItemData") == null) {
                return@mapNotNull null
            }
            songRow(row)
        }
        val artists = items.mapNotNull { item -> (item.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(::artistRow) }
        return SearchSuggestions(queries.distinct(), artists.distinctBy { it.id }, songs.distinctBy { it.id })
    }

    /** A `musicResponsiveListItemRenderer` row: title, then "Artist • Album • 3:22". */
    internal fun songRow(row: JsonObject): Song? {
        val columns = row.path("flexColumns").array()
            .map { it.path("musicResponsiveListItemFlexColumnRenderer", "text", "runs").array() }
        val titleRuns = columns.getOrNull(0) ?: return null
        val title = titleRuns.joinToString("") { it.text() }.ifBlank { return null }
        val id = row.path("playlistItemData", "videoId").string()
            ?: titleRuns.firstNotNullOfOrNull { it.path("navigationEndpoint", "watchEndpoint", "videoId").string() }
            ?: return null

        val artists = mutableListOf<ArtistRef>()
        var album: AlbumRef? = null
        var durationMs: Long? = null
        var inArtists = true
        var subtitle = columns.getOrNull(1).orEmpty()
        // Quick results start with their kind: "Song • minami • 340M plays".
        if (subtitle.firstOrNull()?.text() in KIND_LABELS && subtitle.getOrNull(1)?.text()?.trim() == "•") {
            subtitle = subtitle.drop(2)
        }
        subtitle.forEachIndexed { index, run ->
            val text = run.text()
            val pageType = run.path(
                "navigationEndpoint", "browseEndpoint", "browseEndpointContextSupportedConfigs",
                "browseEndpointContextMusicConfig", "pageType",
            ).string()
            val browseId = run.path("navigationEndpoint", "browseEndpoint", "browseId").string()
            when {
                text.trim() == "•" -> inArtists = false
                pageType == "MUSIC_PAGE_TYPE_ALBUM" -> album = browseId?.let { AlbumRef(it, text) }
                pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL" ->
                    artists += ArtistRef(browseId, text)
                parseDuration(text) != null -> durationMs = parseDuration(text)
                // Unlinked artist names, between separators like " & " and ", ".
                inArtists && text.isNotBlank() && text.trim() !in SEPARATORS &&
                    !(index == 0 && text in KIND_LABELS) -> artists += ArtistRef(null, text)
            }
        }
        // Album and playlist rows: album link in a later column (third, or fourth on artist
        // pages after "267M plays"), duration in a fixed column.
        if (album == null) {
            album = columns.drop(2).flatten().firstNotNullOfOrNull { run ->
                val endpoint = run.path("navigationEndpoint")
                val browseId = endpoint.path("browseEndpoint", "browseId").string()
                if (endpoint.pageType() == "MUSIC_PAGE_TYPE_ALBUM" && browseId != null) AlbumRef(browseId, run.text()) else null
            }
        }
        if (durationMs == null) {
            durationMs = row.path("fixedColumns").array().firstNotNullOfOrNull {
                parseDuration(it.path("musicResponsiveListItemFixedColumnRenderer", "text").runsText())
            }
        }
        return Song(
            id = id,
            title = title,
            artists = artists,
            album = album,
            durationMs = durationMs,
            thumbnailUrl = row.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")
                .array().lastOrNull()?.path("url")?.string(),
            setVideoId = row.path("playlistItemData", "playlistSetVideoId").string(),
        )
    }

    /** "3:22" or "1:02:03" → milliseconds. */
    internal fun parseDuration(text: String): Long? {
        val parts = text.trim().split(':')
        if (parts.size !in 2..3 || parts.any { it.isEmpty() || !it.all(Char::isDigit) }) return null
        return parts.fold(0L) { total, part -> total * 60 + part.toLong() } * 1000
    }

    private val SEPARATORS = setOf("&", ",", "")
    private val KIND_LABELS = setOf("Song", "Video", "Episode")
}

/** A googleusercontent thumbnail at [size] px square (they come as =w60-h60 or =w120-h120). */
fun resizedThumbnail(url: String, size: Int): String =
    url.replace(THUMBNAIL_SIZE, "=w$size-h$size")

/** Built once: covers are resized on every row drawn. */
private val THUMBNAIL_SIZE = Regex("=w\\d+-h\\d+")

