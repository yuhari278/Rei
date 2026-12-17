package app.rei.core.player

import android.net.Uri
import android.util.Log
import app.rei.core.model.AudioQuality
import app.rei.core.stream.ResolvedStream
import app.rei.core.stream.StreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Resolved stream URLs per video, kept until shortly before they expire. ExoPlayer asks
 * again for every range it reads (start, each seek), so without this every seek would
 * call YouTube.
 *
 * Each song is pinned to the quality it was first asked for: its bytes in the disk cache
 * and in the player must all come from the same file. A quality change applies to songs
 * not yet started ([setQuality]).
 */
class StreamUrlCache(private val resolver: StreamResolver, private val loudness: LoudnessStore? = null) {
    private val cache = ConcurrentHashMap<String, ResolvedStream>()
    private val pins = ConcurrentHashMap<String, AudioQuality>()

    @Volatile
    var quality = AudioQuality.HIGH
        private set

    /**
     * Use [quality] from now on. Songs in [keep] (the one playing, the next one, which the
     * player may already be loading) stay at the quality they started with.
     */
    fun setQuality(quality: AudioQuality, keep: Set<String>) {
        this.quality = quality
        unpinAllBut(keep)
    }

    /** Forget the pins of songs that aren't in [keep], so they pick up the current quality. */
    fun unpinAllBut(keep: Set<String>) {
        pins.keys.retainAll(keep)
    }

    fun qualityOf(videoId: String): AudioQuality = pins.getOrPut(videoId) { quality }

    /** The disk cache key: the video ID for high quality (as before qualities), else with the quality. */
    fun cacheKey(videoId: String): String = when (val q = qualityOf(videoId)) {
        AudioQuality.HIGH -> videoId
        else -> "$videoId@${q.name.lowercase()}"
    }
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetching = ConcurrentHashMap.newKeySet<String>()

    /** Resolve [videoId] in the background (the next song), so it starts without waiting. */
    fun prefetch(videoId: String) {
        if (cache["$videoId@${qualityOf(videoId)}"]?.isFresh() == true || !prefetching.add(videoId)) return
        prefetchScope.launch {
            try {
                get(videoId)
            } catch (e: Exception) {
                Log.i("Rei", "prefetch of $videoId failed: ${e.message}")
            } finally {
                prefetching.remove(videoId)
            }
        }
    }

    /** Blocking: called on ExoPlayer's loading thread. */
    fun get(videoId: String): ResolvedStream = get(videoId, qualityOf(videoId))

    /** Blocking: [videoId] at [quality], without pinning it (downloads). */
    fun get(videoId: String, quality: AudioQuality): ResolvedStream {
        val key = "$videoId@$quality"
        cache[key]?.takeIf { it.isFresh() }?.let { return it }
        val started = System.nanoTime()
        val stream = runBlocking { resolver.resolve(videoId, quality) }
            ?: throw IOException("No playable stream for $videoId")
        Log.i(
            "Rei",
            "$videoId resolved in ${(System.nanoTime() - started) / 1_000_000} ms: " +
                "$quality, ${stream.mimeType}, ${stream.bitrate?.div(1000)} kbps",
        )
        cache[key] = stream
        stream.loudnessDb?.let { loudness?.put(videoId, it) }
        return stream
    }

    /** Drop [videoId]'s saved links (YouTube refused one), so the next [get] asks again. */
    fun forget(videoId: String) {
        cache.keys.removeIf { it.startsWith("$videoId@") }
    }

    /** Drop every saved link (the phone changed network). */
    fun forgetAll() {
        cache.clear()
    }

    private fun ResolvedStream.isFresh(): Boolean {
        val expires = expiresAtMillis ?: return true
        return expires - System.currentTimeMillis() > MARGIN_MILLIS
    }

    companion object {
        private const val MARGIN_MILLIS = 10 * 60 * 1000L
        const val SCHEME = "rei"

        /** The placeholder URI a song's MediaItem carries until it's resolved. */
        fun songUri(videoId: String): Uri =
            Uri.Builder().scheme(SCHEME).authority("song").appendQueryParameter("id", videoId).build()

        /** A download's URI: always fetched at [quality], whatever is playing. */
        fun songUri(videoId: String, quality: AudioQuality): Uri =
            songUri(videoId).buildUpon().appendQueryParameter("q", quality.name).build()

        fun videoIdOf(uri: Uri): String? =
            if (uri.scheme == SCHEME) uri.getQueryParameter("id") else null

        /** The fixed quality of a download URI; null for songs being played. */
        fun qualityOf(uri: Uri): AudioQuality? =
            uri.getQueryParameter("q")?.let { q -> AudioQuality.entries.firstOrNull { it.name == q } }
    }
}
