package app.tunebox.core.stream

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Progressive audio files from the visionOS client: Opus (itag 251) when there is one,
 * else AAC (140, then 139). Plain URLs, so nothing to decipher. ytm-rs: `audio_stream`.
 */
class VisionOsResolver(
    private val player: YouTubePlayer,
    private val client: PlayerClient = PlayerClient.VISION_OS,
) : StreamResolver {
    override val name = "visionOS"

    override suspend fun resolve(videoId: String): ResolvedStream? =
        pickAudio(player.player(videoId, client).adaptiveFormats())

    internal companion object {
        private val PREFERRED_ITAGS = listOf(251, 140, 139)

        fun pickAudio(formats: List<JsonObject>): ResolvedStream? {
            for (itag in PREFERRED_ITAGS) {
                val format = formats.firstOrNull { it.itag() == itag } ?: continue
                val url = format.string("url") ?: continue
                return ResolvedStream(
                    url = url,
                    mimeType = format.string("mimeType")?.substringBefore(';') ?: "audio/*",
                    bitrate = (format["averageBitrate"] ?: format["bitrate"])?.jsonPrimitive?.intOrNull,
                    contentLength = format.string("contentLength")?.toLongOrNull(),
                    expiresAtMillis = expiryOf(url),
                )
            }
            return null
        }
    }
}
