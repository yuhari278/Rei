package app.tunebox.core.player

import android.net.Uri
import android.util.Log
import app.tunebox.core.stream.ResolvedStream
import app.tunebox.core.stream.StreamResolver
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
 */
class StreamUrlCache(private val resolver: StreamResolver) {
    private val cache = ConcurrentHashMap<String, ResolvedStream>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefetching = ConcurrentHashMap.newKeySet<String>()

    /** Resolve [videoId] in the background (the next song), so it starts without waiting. */
    fun prefetch(videoId: String) {
        if (cache[videoId]?.isFresh() == true || !prefetching.add(videoId)) return
        prefetchScope.launch {
            try {
                get(videoId)
            } catch (e: Exception) {
                Log.i("Tunebox", "prefetch of $videoId failed: ${e.message}")
            } finally {
                prefetching.remove(videoId)
            }
        }
    }

    /** Blocking: called on ExoPlayer's loading thread. */
    fun get(videoId: String): ResolvedStream {
        cache[videoId]?.takeIf { it.isFresh() }?.let { return it }
        val started = System.nanoTime()
        val stream = runBlocking { resolver.resolve(videoId) }
            ?: throw IOException("No playable stream for $videoId")
        Log.i("Tunebox", "$videoId resolved in ${(System.nanoTime() - started) / 1_000_000} ms")
        cache[videoId] = stream
        return stream
    }

    private fun ResolvedStream.isFresh(): Boolean {
        val expires = expiresAtMillis ?: return true
        return expires - System.currentTimeMillis() > MARGIN_MILLIS
    }

    companion object {
        private const val MARGIN_MILLIS = 10 * 60 * 1000L
        const val SCHEME = "tunebox"

        /** The placeholder URI a song's MediaItem carries until it's resolved. */
        fun songUri(videoId: String): Uri =
            Uri.Builder().scheme(SCHEME).authority("song").appendQueryParameter("id", videoId).build()

        fun videoIdOf(uri: Uri): String? =
            if (uri.scheme == SCHEME) uri.getQueryParameter("id") else null
    }
}
