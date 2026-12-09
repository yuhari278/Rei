package app.tunebox.core.stream

import app.tunebox.core.model.AudioQuality
import kotlinx.serialization.json.JsonObject

/**
 * The visionOS client's AAC audio as HLS (itag 234). Some networks get a YouTube
 * experiment that cuts the progressive files off at 1 MiB; the HLS segments still play
 * there. One quality only (~128 kbps). ExoPlayer plays the media playlist this returns directly. ytm-rs: `hls_audio`.
 */
class VisionOsHlsResolver(
    private val player: YouTubePlayer,
    private val client: PlayerClient = PlayerClient.VISION_OS,
) : StreamResolver {
    override val name = "visionOS HLS"

    override suspend fun resolve(videoId: String, quality: AudioQuality): ResolvedStream? {
        val response = player.player(videoId, client)
        val masterUrl = response["streamingData"]
            ?.let { it as? JsonObject }
            ?.string("hlsManifestUrl")
            ?: return null
        val master = player.getText(masterUrl, client.userAgent)
        val mediaUrl = audioPlaylistUrl(master, group = "234") ?: return null
        return ResolvedStream(
            url = mediaUrl,
            mimeType = "application/x-mpegURL",
            isHls = true,
            expiresAtMillis = expiryOf(masterUrl),
        )
    }

    companion object {
        /** The URI of the master playlist's audio rendition in [group]. */
        fun audioPlaylistUrl(master: String, group: String): String? =
            master.lineSequence()
                .filter { it.startsWith("#EXT-X-MEDIA:") && "TYPE=AUDIO" in it && "GROUP-ID=\"$group\"" in it }
                .firstNotNullOfOrNull { Regex("URI=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }

        /** A media playlist's segment URLs. */
        fun segmentUrls(media: String): List<String> =
            media.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
    }
}
