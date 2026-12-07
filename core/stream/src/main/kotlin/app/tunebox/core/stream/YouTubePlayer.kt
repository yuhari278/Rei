package app.tunebox.core.stream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * An InnerTube client profile to call `/player` as. Mirrors yt-dlp's client definitions
 * (`yt_dlp/extractor/youtube/_base.py`), as ytm-rs does (`innertube.rs`); update together
 * when YouTube changes them.
 */
data class PlayerClient(
    val name: String,
    /** `X-YouTube-Client-Name`. */
    val id: String,
    val version: String,
    val userAgent: String,
    val deviceMake: String,
    val deviceModel: String,
    val osName: String,
    val osVersion: String,
) {
    companion object {
        /** Plain (unciphered) URLs, no PO token, as of Oct 2026. */
        val VISION_OS = PlayerClient(
            name = "VISIONOS",
            id = "101",
            version = "1.02",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = "26.5.23O471",
        )
    }
}

/** YouTube said no: [status] is LOGIN_REQUIRED, UNPLAYABLE, ERROR…, [reason] its words. */
class PlaybackRefused(val status: String, val reason: String) : IOException("$status: $reason")

/** The `/player` call shared by the InnerTube resolvers. */
class YouTubePlayer(
    private val http: OkHttpClient,
    private val json: Json,
    private val visitorData: suspend () -> String,
) {
    suspend fun player(videoId: String, client: PlayerClient): JsonObject {
        val visitor = visitorData()
        val body = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.name)
                    put("clientVersion", client.version)
                    put("deviceMake", client.deviceMake)
                    put("deviceModel", client.deviceModel)
                    put("userAgent", client.userAgent)
                    put("osName", client.osName)
                    put("osVersion", client.osVersion)
                    put("hl", "en")
                    put("gl", "US")
                    put("visitorData", visitor)
                }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val request = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", client.userAgent)
            .header("X-YouTube-Client-Name", client.id)
            .header("X-YouTube-Client-Version", client.version)
            .header("X-Goog-Visitor-Id", visitor)
            .header("Origin", "https://www.youtube.com")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        val response = withContext(Dispatchers.IO) {
            http.newCall(request).execute().use { r ->
                if (!r.isSuccessful) throw IOException("player ${client.name}: HTTP ${r.code}")
                json.parseToJsonElement(r.body.string()).jsonObject
            }
        }
        val status = response["playabilityStatus"]?.jsonObject
        val code = status?.string("status") ?: "UNPLAYABLE"
        if (code != "OK") throw PlaybackRefused(code, status?.string("reason") ?: "no reason given")
        return response
    }

    suspend fun getText(url: String, userAgent: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("GET ${url.take(60)}: HTTP ${r.code}")
            r.body.string()
        }
    }
}

internal fun JsonObject.string(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

internal fun JsonObject.adaptiveFormats(): List<JsonObject> =
    (this["streamingData"]?.jsonObject?.get("adaptiveFormats") as? JsonArray)
        ?.map { it.jsonObject }
        .orEmpty()

internal fun JsonObject.itag(): Int? = this["itag"]?.jsonPrimitive?.intOrNull

/** The `expire` query parameter of a googlevideo URL, in milliseconds. */
internal fun expiryOf(url: String): Long? =
    Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1000)

