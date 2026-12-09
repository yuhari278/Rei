package app.tunebox.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.TreeSet

/** Media3's own database (the song cache's and the downloads' indexes); one per app. */
@OptIn(UnstableApi::class)
class Media3Database(context: Context) {
    internal val provider = StandaloneDatabaseProvider(context.applicationContext)
}

/**
 * Songs on disk, keyed by video ID and quality ([StreamUrlCache.cacheKey]; stream URLs
 * change every time they're resolved, so they can't be the key). Holds songs that were played and songs downloaded ahead; when
 * it's full, the songs used longest ago are dropped first.
 *
 * One instance per process: SimpleCache locks its folder.
 */
@OptIn(UnstableApi::class)
class SongCache(context: Context, database: Media3Database) {
    private val evictor = ResizableLruEvictor(DEFAULT_MAX_BYTES)

    val cache: Cache = SimpleCache(
        File(context.filesDir, "song_cache"),
        evictor,
        database.provider,
    )

    /** Bytes in use. */
    val usedBytes: Long get() = cache.cacheSpace

    /** Change the size limit; shrinking it drops songs right away. */
    fun setMaxBytes(bytes: Long) {
        evictor.maxBytes = bytes
        synchronized(cache) { evictor.evict(cache, 0) }
    }

    fun isFullyCached(key: String): Boolean {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(key))
        return length > 0 && cache.isCached(key, 0, length)
    }

    fun clear() {
        cache.keys.toList().forEach(cache::removeResource)
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 512L * 1024 * 1024

        /** Song URIs are cached under their video ID and quality. */
        fun keyFactory(streams: StreamUrlCache) = CacheKeyFactory { spec ->
            StreamUrlCache.videoIdOf(spec.uri)?.let(streams::cacheKey) ?: spec.key ?: spec.uri.toString()
        }
    }
}

/** Least-recently-used eviction, like Media3's, but the size limit can change at runtime. */
@OptIn(UnstableApi::class)
private class ResizableLruEvictor(@Volatile var maxBytes: Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan> { a, b ->
        if (a.lastTouchTimestamp != b.lastTouchTimestamp) {
            a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
        } else {
            a.compareTo(b)
        }
    }
    private var currentBytes = 0L

    override fun requiresCacheSpanTouches() = true

    override fun onCacheInitialized() = Unit

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        currentBytes += span.length
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        spans.remove(span)
        currentBytes -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    /** Callers hold the cache's lock (SimpleCache calls in with it held). */
    fun evict(cache: Cache, requiredBytes: Long) {
        while (currentBytes + requiredBytes > maxBytes && spans.isNotEmpty()) {
            cache.removeSpan(spans.first())
        }
    }
}
