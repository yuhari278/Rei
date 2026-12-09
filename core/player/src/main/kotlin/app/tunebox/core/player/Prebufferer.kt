package app.tunebox.core.player

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Downloads whole upcoming songs into the [SongCache], one at a time, so skipping to
 * them (or reaching them) starts instantly and survives a network drop. Songs already in
 * the cache are skipped without any network request.
 */
@OptIn(UnstableApi::class)
internal class Prebufferer(
    private val dataSources: CacheDataSource.Factory,
    private val songCache: SongCache,
    private val streams: StreamUrlCache,
    private val scope: CoroutineScope,
    /** Downloaded songs don't need caching too. */
    private val isDownloaded: (String) -> Boolean = { false },
) {
    private var job: Job? = null

    // A cancelled download finishes unwinding before the next one starts, so only one
    // writer is ever running and [writer] always points at it.
    private val oneAtATime = Dispatchers.IO.limitedParallelism(1)
    private var target: List<String> = emptyList()

    @Volatile
    private var writer: CacheWriter? = null

    /** Download [videoIds] in order; a different list replaces the running one. */
    fun update(videoIds: List<String>) {
        if (videoIds == target) return
        stop()
        target = videoIds
        if (videoIds.isEmpty()) return
        job = scope.launch(oneAtATime) {
            for (videoId in videoIds) {
                if (!isActive) break
                download(videoId)
            }
        }
    }

    /** Stop downloading; a later [update] starts again where the cache left off. */
    fun stop() {
        job?.cancel()
        writer?.cancel()
        job = null
        target = emptyList()
    }

    private fun CoroutineScope.download(videoId: String) {
        if (isDownloaded(videoId) || songCache.isFullyCached(streams.cacheKey(videoId))) return
        val started = System.nanoTime()
        val spec = DataSpec.Builder().setUri(StreamUrlCache.songUri(videoId)).build()
        val cacheWriter = CacheWriter(dataSources.createDataSource(), spec, null, null)
        writer = cacheWriter
        // stop() cancels the job before the writer, so this catches a stop in between.
        if (!isActive) return
        try {
            cacheWriter.cache()
            Log.i(TAG, "$videoId cached ahead in ${(System.nanoTime() - started) / 1_000_000} ms")
        } catch (e: IOException) {
            // Cancelled, or the network failed; playback will stream it instead.
            Log.i(TAG, "$videoId not cached ahead: ${e.javaClass.simpleName} ${e.message}")
        } finally {
            writer = null
        }
    }

    private companion object {
        const val TAG = "Tunebox"
    }
}
