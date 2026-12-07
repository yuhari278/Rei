package app.tunebox.core.player

import android.net.Uri
import app.tunebox.core.stream.ResolvedStream
import app.tunebox.core.stream.StreamResolver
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

    /** Blocking: called on ExoPlayer's loading thread. */
    fun get(videoId: String): ResolvedStream {
        cache[videoId]?.takeIf { it.isFresh() }?.let { return it }
        val stream = runBlocking { resolver.resolve(videoId) }
            ?: throw IOException("No playable stream for $videoId")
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
