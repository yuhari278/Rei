package app.tunebox.core.innertube

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * YouTube Music's InnerTube API, called the way music.youtube.com calls it (the `WEB_REMIX`
 * client), anonymously. Mirrors ytm-rs's `ytmapi.rs`. Parsing responses into
 * [app.tunebox.core.model] types happens in separate parsers (Phase 1).
 */
class InnerTubeClient(
    private val http: OkHttpClient,
    private val json: Json,
    private val locale: Locale = Locale(),
) {
    data class Locale(val hl: String = "en", val gl: String = "US")

    suspend fun search(query: String, params: String? = null): JsonObject =
        post("search") {
            put("query", query)
            if (params != null) put("params", params)
        }

    suspend fun browse(browseId: String, params: String? = null): JsonObject =
        post("browse") {
            put("browseId", browseId)
            if (params != null) put("params", params)
        }

    private suspend fun post(
        endpoint: String,
        fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ): JsonObject {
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
        val request = Request.Builder()
            .url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .header("Origin", ORIGIN)
            .header("X-Origin", ORIGIN)
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        return withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("InnerTube $endpoint: HTTP ${response.code}")
                json.parseToJsonElement(response.body.string()).jsonObject
            }
        }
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
