package app.tunebox.core.stream

import app.tunebox.core.model.AudioQuality
import kotlinx.coroutines.CancellationException
import java.io.IOException

/**
 * Turns a YouTube video ID into a playable audio URL.
 *
 * This is the part YouTube breaks most often, so each way of resolving a stream is its own
 * small implementation, tried in order by [StreamResolverChain]. Planned implementations:
 * 1. A direct InnerTube `/player` call with a client that returns plain URLs
 *    (ytm-rs: `innertube.rs`).
 * 2. NewPipe Extractor, which solves the signature/throttling challenges
 *    (ytm-rs's equivalent is the yt-dlp fallback).
 *
 * Stream URLs expire after a few hours: resolve them when playback needs the bytes and
 * never store them.
 */
interface StreamResolver {
    val name: String

    /**
     * The stream closest to [quality]. Returns null when this resolver can't handle
     * [videoId]; may throw on network errors.
     */
    suspend fun resolve(videoId: String, quality: AudioQuality = AudioQuality.HIGH): ResolvedStream?
}

data class ResolvedStream(
    val url: String,
    val mimeType: String,
    /** Bits per second. */
    val bitrate: Int? = null,
    /** Bytes, for a single file. */
    val contentLength: Long? = null,
    val expiresAtMillis: Long? = null,
    /** An HLS playlist rather than a single file. */
    val isHls: Boolean = false,
    /**
     * How much louder than YouTube's target loudness (-14 LUFS) the song is, in dB; null if
     * unknown. Volume levelling turns the song down by this much.
     */
    val loudnessDb: Float? = null,
    /** Which resolver produced it, for diagnosing breakage. */
    val resolvedBy: String = "",
)

/**
 * Tries each resolver in order and returns the first success. Null when none has a stream;
 * but if one failed reading the network, that failure is thrown instead, so the player
 * knows to retry rather than give up on the song.
 */
class StreamResolverChain(
    private val resolvers: List<StreamResolver>,
    private val log: (String) -> Unit = {},
) : StreamResolver {
    override val name = "chain"

    override suspend fun resolve(videoId: String, quality: AudioQuality): ResolvedStream? {
        var networkFailure: IOException? = null
        for (resolver in resolvers) {
            try {
                val stream = resolver.resolve(videoId, quality)
                if (stream != null) {
                    log("$videoId resolved by ${resolver.name}")
                    return stream.copy(resolvedBy = resolver.name)
                }
                log("$videoId: ${resolver.name} returned nothing")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("$videoId: ${resolver.name} failed: ${e.message}")
                if (networkFailure == null) networkFailure = e.ioCause()
            }
        }
        networkFailure?.let { throw IOException("Couldn't reach YouTube for $videoId", it) }
        return null
    }
}

/** The I/O failure behind [this], if any (resolvers wrap them in their own exceptions). */
private fun Throwable.ioCause(): IOException? =
    generateSequence(this) { it.cause }.take(8).filterIsInstance<IOException>().firstOrNull()
