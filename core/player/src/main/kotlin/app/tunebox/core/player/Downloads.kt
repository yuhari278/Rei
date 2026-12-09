package app.tunebox.core.player

import android.app.Notification
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.media3.exoplayer.scheduler.Scheduler
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.data.Settings
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.model.Song
import app.tunebox.core.stream.PlayerClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.koin.android.ext.android.inject
import java.io.File
import java.util.concurrent.Executors
import app.tunebox.core.data.MusicRepository
import kotlinx.coroutines.CancellationException

/**
 * Songs saved for offline listening. They live in their own cache that is never cleaned
 * up automatically (unlike [SongCache]), keyed by video ID, one copy per song at the
 * Wi-Fi audio quality of when it was downloaded. Media3's [DownloadManager] does the work
 * in [TuneboxDownloadService]; [LocalLibrary] keeps the songs' details for showing them
 * offline.
 *
 * Create on the main thread (the download manager reports there).
 */
@OptIn(UnstableApi::class)
class Downloads(
    private val context: Context,
    http: OkHttpClient,
    streams: StreamUrlCache,
    database: Media3Database,
    private val library: LocalLibrary,
    private val settings: Settings,
    private val repository: MusicRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val cache: Cache = SimpleCache(File(context.filesDir, "downloads"), NoOpCacheEvictor(), database.provider)

    private val keyFactory = CacheKeyFactory { spec -> StreamUrlCache.videoIdOf(spec.uri) ?: spec.key ?: spec.uri.toString() }

    /** Downloads: the stream at the URI's fixed quality, in ranges, into [cache]. */
    private val downloadSources: CacheDataSource.Factory = run {
        val network = OkHttpDataSource.Factory(http).setUserAgent(PlayerClient.VISION_OS.userAgent)
        val resolving = ResolvingDataSource.Factory(network) { spec ->
            val videoId = StreamUrlCache.videoIdOf(spec.uri) ?: return@Factory spec
            val quality = StreamUrlCache.qualityOf(spec.uri) ?: return@Factory spec
            spec.withUri(Uri.parse(streams.get(videoId, quality).url))
        }
        CacheDataSource.Factory()
            .setCache(cache)
            .setCacheKeyFactory(keyFactory)
            .setUpstreamDataSourceFactory(ChunkedDataSource.Factory(resolving))
    }

    /** Playback of finished downloads: from [cache] only, never writing. */
    val playbackSources: DataSource.Factory = CacheDataSource.Factory()
        .setCache(cache)
        .setCacheKeyFactory(keyFactory)
        .setCacheWriteDataSinkFactory(null)

    val manager = DownloadManager(
        context,
        database.provider,
        cache,
        downloadSources,
        Executors.newFixedThreadPool(MAX_PARALLEL),
    ).apply {
        maxParallelDownloads = MAX_PARALLEL
    }

    private val _states = MutableStateFlow<Map<String, DownloadStatus>>(emptyMap())

    /** Every download by video ID. */
    val states: StateFlow<Map<String, DownloadStatus>> = _states.asStateFlow()

    private var progressJob: Job? = null

    init {
        manager.addListener(object : DownloadManager.Listener {
            override fun onInitialized(downloadManager: DownloadManager) = refresh()
            override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
                if (finalException != null) Log.i(TAG, "${download.request.id} failed: ${finalException.message}")
                // Just this song: re-reading every download from the database on each change
                // made a big playlist's download stutter the app.
                _states.value = _states.value + (download.request.id to download.status())
                watchProgress()
            }
            override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                _states.value = _states.value - download.request.id
            }
        })
        // Read once so the manager loads its index now, not when the service first starts.
        refresh()
    }

    /** Whether all of [videoId] is on the phone. Safe from any thread. */
    fun isDownloaded(videoId: String): Boolean {
        val length = ContentMetadata.getContentLength(cache.getContentMetadata(videoId))
        return length > 0 && cache.isCached(videoId, 0, length)
    }

    /** Bytes the downloads take. */
    val usedBytes: Long get() = cache.cacheSpace

    /** Download [songs] (songs already downloaded are left as they are). */
    fun download(songs: List<Song>) {
        if (songs.isEmpty()) return
        scope.launch {
            library.addDownloads(songs)
            start(songs)
        }
    }

    /**
     * Download all of an album's or playlist's songs, including those of a long playlist
     * not loaded yet, and remember it as downloaded.
     */
    fun download(page: CollectionPage) {
        if (page.songs.isEmpty()) return
        scope.launch {
            val songs = page.songs + rest(page)
            library.addCollection(page, songs)
            start(songs)
        }
    }

    /**
     * Remember [page] as downloaded if all its songs already are (downloaded one by one, or
     * before albums and playlists were kept track of), so it's ticked like the others.
     */
    fun adopt(page: CollectionPage) {
        scope.launch { library.adoptCollection(page, page.songs) }
    }

    /** The songs of a long playlist past [page]'s; as many as could be loaded if loading fails. */
    private suspend fun rest(page: CollectionPage): List<Song> {
        val known = page.songs.mapTo(HashSet()) { it.id }
        val rest = mutableListOf<Song>()
        var token = page.continuation
        var pages = 0
        try {
            while (token != null && pages++ < MAX_PAGES) {
                val more = repository.collectionMore(token)
                more.songs.filterTo(rest) { known.add(it.id) }
                token = more.continuation
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "${page.browseId}: downloading the ${page.songs.size + rest.size} songs loaded: ${e.message}")
        }
        return rest
    }

    private suspend fun start(songs: List<Song>) {
        val quality = settings.wifiQuality.first()
        songs.forEach { song ->
            val request = DownloadRequest.Builder(song.id, StreamUrlCache.songUri(song.id, quality))
                .setCustomCacheKey(song.id)
                .build()
            DownloadService.sendAddDownload(context, TuneboxDownloadService::class.java, request, false)
        }
    }

    /** Delete an album's or playlist's downloads, but songs another downloaded one has. */
    fun removeCollection(browseId: String, songIds: List<String>) {
        scope.launch {
            library.removeCollection(browseId, songIds).forEach {
                DownloadService.sendRemoveDownload(context, TuneboxDownloadService::class.java, it, false)
            }
        }
    }

    /** Delete these downloads, files and all. */
    fun remove(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.forEach { DownloadService.sendRemoveDownload(context, TuneboxDownloadService::class.java, it, false) }
        scope.launch { library.removeDownloads(ids) }
    }

    fun removeAll() {
        DownloadService.sendRemoveAllDownloads(context, TuneboxDownloadService::class.java, false)
        scope.launch { library.removeAllDownloads() }
    }

    /** Every download, read from the database: at start only. */
    private fun refresh() {
        _states.value = manager.currentDownloads.associate { it.request.id to it.status() } + completedAndFailed()
        watchProgress()
    }

    /** Percentages aren't reported as they change; ask while something is downloading. */
    private fun watchProgress() {
        val downloading = _states.value.values.any { it.state == DownloadStatus.State.DOWNLOADING }
        if (downloading && progressJob?.isActive != true) {
            progressJob = scope.launch {
                while (isActive) {
                    delay(PROGRESS_EVERY_MS)
                    val current = manager.currentDownloads
                    if (current.none { it.state == Download.STATE_DOWNLOADING }) break
                    _states.value = _states.value + current.associate { it.request.id to it.status() }
                }
            }
        }
    }

    /** Finished and failed downloads aren't in currentDownloads; read them from the index. */
    private fun completedAndFailed(): Map<String, DownloadStatus> = buildMap {
        manager.downloadIndex.getDownloads(Download.STATE_COMPLETED, Download.STATE_FAILED).use { cursor ->
            while (cursor.moveToNext()) put(cursor.download.request.id, cursor.download.status())
        }
    }

    private fun Download.status() = DownloadStatus(
        state = when (state) {
            Download.STATE_COMPLETED -> DownloadStatus.State.DONE
            Download.STATE_DOWNLOADING -> DownloadStatus.State.DOWNLOADING
            Download.STATE_FAILED -> DownloadStatus.State.FAILED
            else -> DownloadStatus.State.QUEUED
        },
        percent = percentDownloaded.takeIf { it >= 0 },
    )

    private companion object {
        const val TAG = "Tunebox"
        const val MAX_PARALLEL = 2

        /** Pages of 100 songs: playlists stop at 5,000 songs. */
        const val MAX_PAGES = 50
        const val PROGRESS_EVERY_MS = 1_000L
    }
}

/** Runs downloads in the background, with a progress notification. */
@OptIn(UnstableApi::class)
class TuneboxDownloadService : DownloadService(
    NOTIFICATION_ID,
    DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    CHANNEL_ID,
    R.string.downloads_channel,
    0,
) {
    private val downloads: Downloads by inject()
    private val notifications by lazy { DownloadNotificationHelper(this, CHANNEL_ID) }

    override fun getDownloadManager(): DownloadManager = downloads.manager

    // Downloads wait for the network by themselves while the app is around; no job scheduler.
    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(downloads: MutableList<Download>, notMetRequirements: @Requirements.RequirementFlags Int): Notification =
        notifications.buildProgressNotification(
            this,
            R.drawable.ic_notification_download,
            null,
            if (downloads.size == 1) null else "${downloads.size} songs",
            downloads,
            notMetRequirements,
        )

    private companion object {
        const val NOTIFICATION_ID = 2
        const val CHANNEL_ID = "downloads"
    }
}
