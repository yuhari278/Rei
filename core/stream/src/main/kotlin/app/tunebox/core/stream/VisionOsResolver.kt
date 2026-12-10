package app.tunebox.core.stream

import kotlinx.serialization.json.floatOrNull
import app.tunebox.core.model.AudioQuality
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Progressive audio files from the visionOS client, the format closest to the quality
 * asked for (see [ITAGS]). Plain URLs, so nothing to decipher. ytm-rs: `audio_stream`.
 */
class VisionOsResolver(
    private val player: YouTubePlayer,
    private val client: PlayerClient = PlayerClient.VISION_OS,
) : StreamResolver {
    override val name = "visionOS"

    override suspend fun resolve(videoId: String, quality: AudioQuality): ResolvedStream? =
        pickAudio(player.player(videoId, client).adaptiveFormats(), quality)

    internal companion object {
        /**
         * Formats to try, best match first. Opus 251 (~130-160 kbps), 250 (~70), 249 (~50);
         * AAC 140 (128), 139 (48). Each falls back to the nearest quality there is.
         */
        val ITAGS = mapOf(
            AudioQuality.HIGH to listOf(251, 140, 250, 249, 139),
            AudioQuality.NORMAL to listOf(250, 249, 251, 140, 139),
            AudioQuality.LOW to listOf(249, 139, 250, 251, 140),
        )

        fun pickAudio(formats: List<JsonObject>, quality: AudioQuality = AudioQuality.HIGH): ResolvedStream? {
            for (itag in ITAGS.getValue(quality)) {
                val format = formats.firstOrNull { it.itag() == itag } ?: continue
                val url = format.string("url") ?: continue
                return ResolvedStream(
                    url = url,
                    mimeType = format.string("mimeType")?.substringBefore(';') ?: "audio/*",
                    bitrate = (format["averageBitrate"] ?: format["bitrate"])?.jsonPrimitive?.intOrNull,
                    contentLength = format.string("contentLength")?.toLongOrNull(),
                    expiresAtMillis = expiryOf(url),
                    loudnessDb = format["loudnessDb"]?.jsonPrimitive?.floatOrNull,
                )
            }
            return null
        }
    }
}
