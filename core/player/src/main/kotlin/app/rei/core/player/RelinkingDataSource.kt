package app.rei.core.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import okhttp3.OkHttpClient

/**
 * Gets a song a new link when YouTube refuses the one [streams] has saved, then tries once
 * more. A saved link can go bad hours before its expiry time: googlevideo links only work
 * from the network they were made on, so one saved on Wi-Fi is refused (HTTP 403) on mobile
 * data. Without this the song wouldn't play until the saved link expired. The idle
 * connections go too, so the new link isn't asked for over the old network (see
 * [NetworkSwitches]).
 *
 * [upstream] must resolve song URIs through [streams] each time it's opened.
 */
@OptIn(UnstableApi::class)
class RelinkingDataSource(
    private val upstream: DataSource,
    private val streams: StreamUrlCache,
    private val http: OkHttpClient,
) : DataSource by upstream {
    override fun open(dataSpec: DataSpec): Long {
        val videoId = StreamUrlCache.videoIdOf(dataSpec.uri)
        try {
            return upstream.open(dataSpec)
        } catch (e: InvalidResponseCodeException) {
            if (videoId == null || e.responseCode !in REFUSED) throw e
            Log.i("Rei", "$videoId: link refused (HTTP ${e.responseCode}); getting a new one")
            upstream.close()
            http.connectionPool.evictAll()
            streams.forget(videoId)
            return upstream.open(dataSpec)
        }
    }

    // A Java default method, so `by upstream` doesn't pass it on: without this, the chunked
    // reader above sees no Content-Range, can't tell the file's size and stops at 2 MiB.
    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    class Factory(
        private val upstream: DataSource.Factory,
        private val streams: StreamUrlCache,
        private val http: OkHttpClient,
    ) : DataSource.Factory {
        override fun createDataSource() = RelinkingDataSource(upstream.createDataSource(), streams, http)
    }

    private companion object {
        /** Forbidden (expired, or made for another network) and Gone. */
        val REFUSED = setOf(403, 410)
    }
}
