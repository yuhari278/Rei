package app.tunebox.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * LRCLIB (lrclib.net), a free, open lyrics database with lyrics timed to the music. Only
 * the song's title, artist, album and length are sent.
 */
class LrcLibClient(private val http: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    /** The track matching all four exactly (length within 2 s); null if LRCLIB has none. */
    suspend fun get(title: String, artist: String, album: String, durationSec: Long): JsonElement? = call(
        "get",
        "track_name" to title,
        "artist_name" to artist,
        "album_name" to album,
        "duration" to durationSec.toString(),
    )

    /** Tracks matching [title] (and [artist], if given), best first. */
    suspend fun search(title: String, artist: String?): List<JsonElement> =
        (call("search", "track_name" to title, "artist_name" to artist) as? JsonArray).orEmpty()

    private suspend fun call(endpoint: String, vararg params: Pair<String, String?>): JsonElement? {
        val url = "$ORIGIN/api/$endpoint".toHttpUrl().newBuilder().apply {
            params.forEach { (key, value) -> if (value != null) addQueryParameter(key, value) }
        }.build()
        val request = Request.Builder().url(url).build()
        return withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 404 -> null
                    !response.isSuccessful -> throw IOException("LRCLIB $endpoint: HTTP ${response.code}")
                    else -> json.parseToJsonElement(response.body.string())
                }
            }
        }
    }

    private companion object {
        const val ORIGIN = "https://lrclib.net"
    }
}
