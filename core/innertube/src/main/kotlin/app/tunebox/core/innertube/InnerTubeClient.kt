package app.tunebox.core.innertube

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder

/**
 * YouTube Music's InnerTube API, called the way music.youtube.com calls it (the `WEB_REMIX`
 * client), anonymously. Mirrors ytm-rs's `ytmapi.rs`. Parsing responses into
 * [app.tunebox.core.model] types happens in separate parsers (Phase 1).
 */
class InnerTubeClient(
    private val http: OkHttpClient,
    private val json: Json,
    /** Read on every request, so a region change in Settings applies right away. */
    private val locale: suspend () -> Locale = { Locale() },
    /**
     * The anonymous visitor ID. Without it YouTube Music returns a cut-down home feed
     * (two shelves and no "more").
     */
    private val visitorId: (suspend () -> String)? = null,
    /** The signed-in session, or null when signed out. Read on every request. */
    private val auth: (suspend () -> Auth?)? = null,
    /** Called when YouTube rejects a signed-in request (the session ended). */
    private val onAuthRejected: suspend () -> Unit = {},
) {
    /** A signed-in session. Never log [cookie]: it's as good as the password. */
    class Auth(val cookie: String, val visitorData: String?) {
        override fun toString() = "Auth(…)"
    }

    /**
     * [hl] stays English on purpose: the parsers recognise labels like "Song" and "Single".
     * [gl] (the country) decides what's on Home, the charts and search ranking.
     */
    data class Locale(val hl: String = "en", val gl: String = "US")

    suspend fun search(query: String, params: String? = null): JsonObject =
        post("search") {
            put("query", query)
            if (params != null) put("params", params)
        }

    /** What music.youtube.com shows under the search box while typing. */
    suspend fun searchSuggestions(input: String): JsonObject =
        post("music/get_search_suggestions") { put("input", input) }

    /** The signed-in account's name, handle and photo (the menu under the avatar). */
    suspend fun accountMenu(): JsonObject = post("account/account_menu") {}

    suspend fun browse(browseId: String, params: String? = null): JsonObject =
        post("browse") {
            put("browseId", browseId)
            if (params != null) put("params", params)
        }

    /** The next page of a section list (Home shelves), from its `nextContinuationData`. */
    suspend fun browseContinuation(token: String): JsonObject {
        val encoded = URLEncoder.encode(token, "UTF-8")
        return post("browse", query = "&ctoken=$encoded&continuation=$encoded&type=next") {}
    }

    /** The next page from a `continuationItemRenderer` (playlists past 100 songs). */
    suspend fun browseContinuationCommand(token: String): JsonObject =
        post("browse") { put("continuation", token) }

    /** The watch page's "Up next" panel for [videoId]; with [WatchParser.RADIO_PARAMS], a radio of it. */
    suspend fun next(videoId: String, playlistId: String? = null, params: String? = null): JsonObject =
        post("next") {
            put("videoId", videoId)
            if (playlistId != null) put("playlistId", playlistId)
            if (params != null) put("params", params)
            put("isAudioOnly", true)
        }

    /** More of a radio, from its `nextRadioContinuationData`. */
    suspend fun nextContinuation(token: String): JsonObject =
        post("next") {
            put("continuation", token)
            put("isAudioOnly", true)
        }

    // ---- Signed in: changes to your account ----

    /** Like [videoId] (adds it to Liked songs), or with [like] false, remove the like. */
    suspend fun like(videoId: String, like: Boolean): JsonObject =
        post(if (like) "like/like" else "like/removelike") {
            putJsonObject("target") { put("videoId", videoId) }
        }

    /** Your playlists, each saying whether [videoId] is in it already. */
    suspend fun addToPlaylistOptions(videoId: String): JsonObject =
        post("playlist/get_add_to_playlist") {
            putJsonArray("videoIds") { add(kotlinx.serialization.json.JsonPrimitive(videoId)) }
        }

    /** Add [videoId] to your playlist [playlistId] (no "VL" prefix). */
    suspend fun addToPlaylist(playlistId: String, videoId: String): JsonObject =
        post("browse/edit_playlist") {
            put("playlistId", playlistId)
            putJsonArray("actions") {
                addJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                    // CHECK refuses a song that's already there (SKIP would add it again).
                    put("dedupeOption", "DEDUPE_OPTION_CHECK")
                }
            }
        }

    /** Remove one entry ([setVideoId]) of [videoId] from your playlist [playlistId]. */
    suspend fun removeFromPlaylist(playlistId: String, videoId: String, setVideoId: String): JsonObject =
        post("browse/edit_playlist") {
            put("playlistId", playlistId)
            putJsonArray("actions") {
                addJsonObject {
                    put("action", "ACTION_REMOVE_VIDEO")
                    put("removedVideoId", videoId)
                    put("setVideoId", setVideoId)
                }
            }
        }

    private suspend fun post(
        endpoint: String,
        query: String = "",
        fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): JsonObject {
        val locale = locale()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", CLIENT_NAME)
                    put("clientVersion", CLIENT_VERSION)
                    put("hl", locale.hl)
                    put("gl", locale.gl)
                }
            }
            fields()
        }
        val session = auth?.invoke()?.takeIf { YouTubeAuth.isSignedIn(it.cookie) }
        // A failed visitor lookup shouldn't fail the request; it just gets fewer results.
        val visitor = session?.visitorData ?: try {
            visitorId?.invoke()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val request = Request.Builder()
            .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false$query")
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            // The browser music.youtube.com expects; signed-in sessions are tied to the web client.
            .header("User-Agent", VisitorData.WEB_USER_AGENT)
            .apply { if (visitor != null) header("X-Goog-Visitor-Id", visitor) }
            .apply {
                if (session != null) {
                    header("Cookie", session.cookie)
                    YouTubeAuth.authorization(session.cookie, ORIGIN, System.currentTimeMillis() / 1000)
                        ?.let { header("Authorization", it) }
                    header("X-Goog-AuthUser", "0")
                }
            }
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        val response = withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                if (session != null && (response.code == 401 || response.code == 403)) {
                    null
                } else {
                    if (!response.isSuccessful) throw IOException("InnerTube $endpoint: HTTP ${response.code}")
                    json.parseToJsonElement(response.body.string()).jsonObject
                }
            }
        }
        if (response == null) {
            onAuthRejected()
            throw SignedOutException()
        }
        return response
    }

    companion object {
        const val ORIGIN = "https://music.youtube.com"
        const val CLIENT_NAME = "WEB_REMIX"

        // ytm-rs reads the current version from the site's HTML and only falls back to a
        // fixed one; do the same in Phase 1.
        const val CLIENT_VERSION = "1.20261006.10.00"

        private val JSON_TYPE = "application/json".toMediaType()
    }
}

/** YouTube rejected the signed-in session; the user has to sign in again. */
class SignedOutException : IOException("Your YouTube Music sign-in has expired. Sign in again in Settings.")
