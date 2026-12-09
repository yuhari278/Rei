package app.tunebox.core.innertube

import app.tunebox.core.model.PlaylistOption
import kotlinx.serialization.json.JsonObject

/** Responses of the signed-in edits: likes and playlist changes. */
object PlaylistEditParser {
    /** Liked Music in the "Save to playlist" list: saving there means liking. */
    const val LIKED_MUSIC = "LM"

    /** `playlist/get_add_to_playlist`: your playlists, with cover and size. */
    fun playlistOptions(response: JsonObject): List<PlaylistOption> =
        response.path("contents").array()
            .flatMap { it.path("addToPlaylistRenderer", "playlists").array() }
            .mapNotNull { item ->
                val option = item.path("playlistAddToOptionRenderer") ?: return@mapNotNull null
                PlaylistOption(
                    playlistId = option.path("playlistId").string() ?: return@mapNotNull null,
                    title = option.path("title").runsText().ifBlank { return@mapNotNull null },
                    // "14 tracks", or "709 songs" (simpleText) for Liked Music.
                    subtitle = option.path("shortBylineText").let { it.runsText().ifBlank { it.path("simpleText").string().orEmpty() } },
                    thumbnailUrl = option.path("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail").largestThumbnail(),
                )
            }

    /** What happened to a `browse/edit_playlist`. */
    sealed interface EditResult {
        data object Done : EditResult

        /** Refused, with YouTube's reason ("This track is already in the playlist"), if it gave one. */
        data class Refused(val reason: String?) : EditResult
    }

    fun editResult(response: JsonObject): EditResult {
        if (response.path("status").string() == "STATUS_SUCCEEDED") return EditResult.Done
        val reason = response.path("actions").array().firstNotNullOfOrNull {
            it.path("addToToastAction", "item", "notificationActionRenderer", "responseText").runsText().ifBlank { null }
        }
        return EditResult.Refused(reason)
    }

    /** Whether the song of a `next` response is liked; null when YouTube doesn't say (signed out). */
    fun likeStatus(nextResponse: JsonObject): Boolean? =
        nextResponse.path("playerOverlays", "playerOverlayRenderer", "actions").array()
            .firstNotNullOfOrNull { it.path("likeButtonRenderer", "likeStatus").string() }
            ?.let { it == "LIKE" }
}
