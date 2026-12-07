package app.tunebox.core.innertube

import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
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

    fun songs(response: JsonObject): List<Song> =
        response.path("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents")
            .array()
            .flatMap { it.path("musicShelfRenderer", "contents").array() }
            .mapNotNull { row -> (row.path("musicResponsiveListItemRenderer") as? JsonObject)?.let(::songRow) }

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
        columns.getOrNull(1).orEmpty().forEachIndexed { index, run ->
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
        return Song(
            id = id,
            title = title,
            artists = artists,
            album = album,
            durationMs = durationMs,
            thumbnailUrl = row.path("thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails")
                .array().lastOrNull()?.path("url")?.string(),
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
    url.replace(Regex("=w\\d+-h\\d+"), "=w$size-h$size")

private fun JsonElement?.path(vararg keys: Any): JsonElement? =
    keys.fold(this) { element, key ->
        when (key) {
            is String -> (element as? JsonObject)?.get(key)
            is Int -> (element as? JsonArray)?.getOrNull(key)
            else -> null
        }
    }

private fun JsonElement?.array(): List<JsonElement> = (this as? JsonArray).orEmpty()

private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.contentOrNull

private fun JsonElement.text(): String = path("text")?.jsonPrimitive?.contentOrNull.orEmpty()
