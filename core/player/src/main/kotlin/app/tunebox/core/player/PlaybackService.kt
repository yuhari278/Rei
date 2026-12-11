package app.tunebox.core.player

import androidx.media3.common.PlaybackParameters
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import app.tunebox.core.data.CacheSettings
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.data.Settings
import app.tunebox.core.stream.PlayerClient
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.koin.android.ext.android.inject
import androidx.media3.common.PlaybackException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import app.tunebox.core.model.Song
import kotlinx.coroutines.flow.first
import app.tunebox.core.data.AccountRepository
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.CancellationException
import com.google.common.util.concurrent.SettableFuture
import androidx.media3.session.MediaConstants
import android.graphics.Bitmap
import kotlinx.coroutines.withContext

/**
 * Owns the player. Everything that controls playback — the app's UI, the notification,
 * the lock screen, Bluetooth, Android Auto, widgets — talks to this one session.
 *
 * A song's MediaItem carries a placeholder URI ([StreamUrlCache.songUri]); the real
 * stream URL is resolved only when ExoPlayer starts reading it, because URLs expire.
 */
class PlaybackService : MediaLibraryService() {
    private val http: OkHttpClient by inject()
    private val streams: StreamUrlCache by inject()
    private val songCache: SongCache by inject()
    private val settings: Settings by inject()
    private val repository: MusicRepository by inject()
    private val library: LocalLibrary by inject()
    private val downloads: Downloads by inject()
    private val accounts: AccountRepository by inject()
    private val nowPlaying: NowPlaying by inject()
    private val loudness: LoudnessStore by inject()
    private var levelling = true
    private val sleepTimer: SleepTimer by inject()
    private val effects by lazy { AudioEffects(this) }
    private var sleepJob: Job? = null

    /** 1, or less while the sleep timer fades the song out; applied on top of levelling. */
    private var fade = 1f

    /** The current song's artwork for the widgets, by artwork URI. */
    private var artwork: Pair<Uri, Bitmap?>? = null
    private var artworkJob: Job? = null
    private lateinit var browseTree: BrowseTree
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var session: MediaLibrarySession? = null
    private lateinit var prebufferer: Prebufferer
    private lateinit var radio: Radio

    @Volatile
    private var cacheSettings = CacheSettings()

    /** Waiting to retry a song the network failed, and how many times that's happened in a row. */
    private var recovery: Job? = null
    private var recoveries = 0

    /** Songs whose missing details are being looked up, so a lookup isn't started twice. */
    private val fillingIn = java.util.Collections.synchronizedSet(HashSet<String>())

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val debug = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val network = OkHttpDataSource.Factory(http)
            .setUserAgent(PlayerClient.VISION_OS.userAgent)
            .setTransferListener(if (debug) NetworkTimingLogger() else null)
        val resolving = ResolvingDataSource.Factory(network) { spec ->
            val videoId = StreamUrlCache.videoIdOf(spec.uri) ?: return@Factory spec
            spec.withUri(Uri.parse(streams.get(videoId).url))
        }
        // Range requests: googlevideo throttles open-ended ones to ~2x the audio bitrate.
        val streaming = ChunkedDataSource.Factory(resolving)
        // Songs are read through the disk cache, so a song played before (or downloaded
        // ahead) starts without touching the network. With the cache off, stream directly.
        val cached = CacheDataSource.Factory()
            .setCache(songCache.cache)
            .setCacheKeyFactory(SongCache.keyFactory(streams))
            .setUpstreamDataSourceFactory(streaming)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val notDownloaded = DataSource.Factory {
            if (cacheSettings.enabled) cached.createDataSource() else streaming.createDataSource()
        }
        // Downloaded songs play from their download, even offline.
        val dataSources = DownloadedFirstDataSource.Factory(downloads, notDownloaded)
        prebufferer = Prebufferer(cached, songCache, streams, scope, isDownloaded = downloads::isDownloaded)
        radio = Radio(repository, scope)
        browseTree = BrowseTree(this, repository, accounts, library, downloads)
        // Start after 1 s of audio instead of the default 2.5 s, so music starts sooner.
        // Buffer whole songs (a few MB of audio; ExoPlayer's ~13 MB audio cap still
        // applies): a song that's fully loaded survives network drops, and once it is,
        // the network is free for downloading the next songs ahead. The 15 minutes would
        // also take in the next few songs; CurrentSongLoadControl stops at this one.
        val loadControl = CurrentSongLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15 * 60_000,
                    /* maxBufferMs = */ 15 * 60_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_000,
                )
                .build(),
        )
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(dataSources).setLoadErrorHandlingPolicy(NetworkRetryPolicy()),
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        if (debug) {
            player.addAnalyticsListener(EventLogger("TuneboxPlayer"))
        }
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                if (error.isNetworkFailure()) resumeWhenOnline(player)
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                effects.attach(audioSessionId)
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                // Set from Now Playing: keep it for next time.
                val speed = playbackParameters.speed
                scope.launch { if (settings.playbackSpeed.first() != speed) settings.setPlaybackSpeed(speed) }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // The sleep timer's "end of this song" has paused it: that timer is done.
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) sleepTimer.cancel()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    recoveries = 0
                    // Back online after a failed lookup: try the song's details again.
                    fillInDetails(player)
                }
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) {
                    applyLevel(player)
                    recordPlay(player)
                    fillInDetails(player)
                }
                if (events.containsAny(
                        Player.EVENT_MEDIA_METADATA_CHANGED,
                        Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_PLAY_WHEN_READY_CHANGED,
                        Player.EVENT_TIMELINE_CHANGED,
                    )
                ) {
                    updateNowPlaying(player)
                }
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
                    streams.unpinAllBut(currentAndNext(player))
                    prefetchNext(player)
                }
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) {
                    radio.topUp(player)
                }
                if (events.containsAny(
                        Player.EVENT_MEDIA_ITEM_TRANSITION,
                        Player.EVENT_TIMELINE_CHANGED,
                        Player.EVENT_IS_LOADING_CHANGED,
                        Player.EVENT_PLAYBACK_STATE_CHANGED,
                        Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                        Player.EVENT_REPEAT_MODE_CHANGED,
                    )
                ) {
                    prebuffer(player)
                }
            }
        })
        scope.launch {
            sleepTimer.state.collect { followSleepTimer(player, it) }
        }
        effects.attach(player.audioSessionId)
        scope.launch {
            settings.equalizer.collect { effects.apply(it) }
        }
        scope.launch {
            // The speed you last chose, from the start.
            val speed = settings.playbackSpeed.first()
            if (player.playbackParameters.speed != speed) player.setPlaybackSpeed(speed)
        }
        scope.launch {
            settings.volumeLevelling.collect {
                levelling = it
                applyLevel(player)
            }
        }
        // The first time a song plays, its loudness arrives with its stream, just after it starts.
        loudness.onLearned = { videoId ->
            scope.launch { if (player.currentMediaItem?.mediaId == videoId) applyLevel(player) }
        }
        scope.launch {
            settings.cache.collect {
                cacheSettings = it
                songCache.setMaxBytes(it.maxMegabytes * 1024L * 1024L)
                prebuffer(player)
            }
        }
        scope.launch {
            combine(settings.wifiQuality, settings.mobileQuality, meteredChanges()) { wifi, mobile, metered ->
                if (metered) mobile else wifi
            }.distinctUntilChanged().collect { quality ->
                if (quality == streams.quality) return@collect
                Log.i("Tunebox", "audio quality: $quality")
                // The song playing (and the next, maybe loading already) finish at the old quality.
                streams.setQuality(quality, currentAndNext(player))
                prebufferer.stop()
                prebuffer(player)
                prefetchNext(player)
            }
        }
        scope.launch {
            settings.autoplay.collect {
                radio.autoplay = it
                radio.topUp(player)
            }
        }
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .apply { openPlayerIntent()?.let(::setSessionActivity) }
            // Covers as squares everywhere Android draws them, never squeezed.
            .setBitmapLoader(CacheBitmapLoader(SquareBitmapLoader(this)))
            .build()
    }

    /**
     * A song that came with only its title (Home's quick picks) gets its artist, album and
     * length looked up once it plays, and the queue item updated in place: same stream, so
     * playback carries on. History is saved again with the details.
     */
    private fun fillInDetails(player: Player) {
        val item = player.currentMediaItem ?: return
        if (!item.mediaMetadata.artist.isNullOrBlank()) return
        val videoId = item.mediaId
        if (!fillingIn.add(videoId)) return
        scope.launch {
            // A dropped connection shouldn't leave the song without an artist for good.
            var song: Song? = null
            for (wait in DETAILS_RETRY_MS) {
                delay(wait)
                song = try {
                    repository.songDetails(videoId)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    fillingIn.remove(videoId)
                    throw e
                } catch (e: Exception) {
                    Log.w("Tunebox", "song details not loaded: ${e.message}")
                    null
                }
                if (song != null) break
            }
            fillingIn.remove(videoId)
            if (song == null) return@launch
            // The queue may have moved on meanwhile: update the item wherever it is now.
            val index = (0 until player.mediaItemCount).firstOrNull { player.getMediaItemAt(it).mediaId == videoId } ?: return@launch
            val current = player.getMediaItemAt(index)
            val filled = song.copy(thumbnailUrl = song.thumbnailUrl ?: current.toSong()?.thumbnailUrl).toMediaItem()
            player.replaceMediaItem(index, current.buildUpon().setMediaMetadata(filled.mediaMetadata).build())
            if (player.currentMediaItemIndex == index) recordPlay(player)
        }
    }

    /** Tell the widgets what's playing; fetches the artwork when the song changes. */
    @OptIn(UnstableApi::class) // the session's bitmap loader
    private fun updateNowPlaying(player: Player) {
        val metadata = player.mediaMetadata
        val uri = metadata.artworkUri
        val bitmap = artwork?.takeIf { it.first == uri }?.second
        nowPlaying.update(
            NowPlaying.Info(
                hasMedia = player.mediaItemCount > 0,
                title = metadata.title?.toString(),
                artist = metadata.artist?.toString(),
                artwork = bitmap,
                // Paused-but-about-to-play (buffering) shows as playing, like the notification.
                isPlaying = player.playWhenReady,
            ),
        )
        if (uri == null || artwork?.first == uri) return
        artwork = uri to null
        artworkJob?.cancel()
        val loading = session?.bitmapLoader?.loadBitmap(uri) ?: return
        artworkJob = scope.launch {
            val loaded = try {
                withContext(Dispatchers.IO) { loading.get() }.let(::scaledForWidget)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (artwork?.first != uri) return@launch
            artwork = uri to loaded
            updateNowPlaying(player)
        }
    }

    /** Volume levelling: the playing song at YouTube's target loudness (full volume when off). */
    private fun applyLevel(player: Player) {
        val videoId = player.currentMediaItem?.mediaId
        val known = videoId?.let(loudness::get)
        // Played from a download or the cache, so its stream (which carries the loudness)
        // wasn't looked up: look it up in the background; onLearned applies it.
        if (levelling && videoId != null && known == null) streams.prefetch(videoId)
        val level = if (levelling && videoId != null) LoudnessStore.volumeFor(known) else 1f
        val volume = level * fade
        if (player.volume != volume && fade == 1f) Log.i("Tunebox", "volume ${"%.2f".format(volume)} for $videoId (loudness $known dB)")
        player.volume = volume
    }

    /**
     * Carry out the sleep timer: at its time, fade the song out over [SLEEP_FADE_MS] and
     * pause; or pause when the song ends. A new setting replaces the old one.
     */
    @OptIn(UnstableApi::class) // pauseAtEndOfMediaItems
    private fun followSleepTimer(player: ExoPlayer, state: SleepTimer.State) {
        sleepJob?.cancel()
        player.pauseAtEndOfMediaItems = state == SleepTimer.State.EndOfSong
        if (fade != 1f) {
            fade = 1f
            applyLevel(player)
        }
        if (state !is SleepTimer.State.At) return
        sleepJob = scope.launch {
            delay((state.remainingMs() - SLEEP_FADE_MS).coerceAtLeast(0L))
            val steps = 20
            for (step in steps - 1 downTo 0) {
                fade = step / steps.toFloat()
                applyLevel(player)
                delay(SLEEP_FADE_MS / steps)
            }
            player.pause()
            fade = 1f
            applyLevel(player)
            Log.i("Tunebox", "sleep timer: paused")
            sleepTimer.cancel()
        }
    }

    /** Tapping the notification: the app, opened on Now Playing. */
    private fun openPlayerIntent(): PendingIntent? {
        val launch = packageManager.getLaunchIntentForPackage(packageName) ?: return null
        launch.action = ACTION_OPEN_PLAYER
        launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** Add the song that's starting to the listening history. */
    private fun recordPlay(player: Player) {
        val song = player.currentMediaItem?.toSong() ?: return
        scope.launch(Dispatchers.IO) {
            try {
                library.recordPlay(song)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Tunebox", "history not saved: ${e.message}")
            }
        }
    }

    /** Resolve the next song's URL early: cheap, and saves ~200 ms when the cache misses. */
    private fun prefetchNext(player: Player) {
        val next = player.nextMediaItemIndex
        if (next != C.INDEX_UNSET) streams.prefetch(player.getMediaItemAt(next).mediaId)
    }

    /**
     * Download the next songs in play order (shuffle and repeat included). Waits while the
     * player is loading, so the song being played never shares the network with them.
     */
    private fun prebuffer(player: Player) {
        val settings = cacheSettings
        // Buffering: the song that's starting hasn't begun loading yet, so wait for it too.
        val busy = player.isLoading || player.playbackState == Player.STATE_BUFFERING
        if (!settings.enabled || (settings.wifiOnly && isMetered()) || busy) {
            prebufferer.stop()
            return
        }
        prebufferer.update(upcomingSongs(player, settings.prebufferCount))
    }

    private fun upcomingSongs(player: Player, count: Int): List<String> {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return emptyList()
        val current = player.currentMediaItemIndex
        // Repeat-one would return the same song forever; look past it as if repeat were off.
        val repeatMode = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        val ids = LinkedHashSet<String>()
        var index = current
        repeat(count) {
            index = timeline.getNextWindowIndex(index, repeatMode, player.shuffleModeEnabled)
            if (index == C.INDEX_UNSET || index == current) return ids.toList()
            ids += player.getMediaItemAt(index).mediaId
        }
        return ids.toList()
    }

    private fun currentAndNext(player: Player): Set<String> = buildSet {
        player.currentMediaItem?.let { add(it.mediaId) }
        val next = player.nextMediaItemIndex
        if (next != C.INDEX_UNSET) add(player.getMediaItemAt(next).mediaId)
    }

    /**
     * After the player gives up on a song because of the network, carry on by itself once
     * the phone is online again (right away if it already is). A few times at most, so a
     * song that keeps failing doesn't loop forever; it resets once something plays.
     */
    private fun resumeWhenOnline(player: Player) {
        if (recoveries >= MAX_RECOVERIES) return
        recoveries++
        recovery?.cancel()
        recovery = scope.launch {
            onlineChanges().first { it }
            delay(RECOVERY_DELAY_MS)
            // Unless the user did something else meanwhile (skipped, played, cleared the queue).
            if (player.playerError != null && player.mediaItemCount > 0) {
                Log.i("Tunebox", "back online; retrying ${player.currentMediaItem?.mediaId}")
                player.prepare()
            }
        }
    }

    /** Whether the phone has a working internet connection, now and whenever it changes. */
    private fun onlineChanges(): Flow<Boolean> = callbackFlow {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        fun online() = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
            }

            override fun onLost(network: Network) {
                trySend(online())
            }
        }
        trySend(online())
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    /** Whether the network is metered (mobile data), now and whenever it changes. */
    private fun meteredChanges(): Flow<Boolean> = callbackFlow {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
            }
        }
        trySend(isMetered())
        connectivity.registerDefaultNetworkCallback(callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()

    private fun isMetered(): Boolean {
        val connectivity = getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return true
        return !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        // Keep playing in the background after the app is swiped away; stop otherwise.
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        effects.release()
        loudness.onLearned = null
        // Nothing left to stop.
        sleepTimer.cancel()
        prebufferer.stop()
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    // The connection result and onSetMediaItems use Media3 APIs still marked unstable.
    @OptIn(UnstableApi::class)
    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon()
                .add(START_RADIO)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        /** [START_RADIO]: replace the songs after the current one with its radio. */
        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction != START_RADIO.customAction) {
                return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
            }
            val current = session.player.currentMediaItem
                ?: return Futures.immediateFuture(SessionResult(SessionError.ERROR_INVALID_STATE))
            radio.start(session.player, current.mediaId)
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        /** A new queue: the old radio is over. Start the new song's radio if asked to. */
        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // Android Auto and other apps send just the picked song's ID, or a voice search.
            if (controller.packageName != packageName && mediaItems.size == 1) {
                val item = mediaItems.single()
                val query = item.requestMetadata.searchQuery
                if (query != null) return scope.future { playSearch(mediaSession, controller, query) }
                browseTree.queueFor(item.mediaId)?.let { queue ->
                    radio.reset()
                    val items = queue.items.toMutableList()
                    return super.onSetMediaItems(mediaSession, controller, items, queue.startIndex, startPositionMs)
                }
            }
            radio.reset()
            val start = mediaItems.getOrNull(if (startIndex == C.INDEX_UNSET) 0 else startIndex)
            if (start?.requestMetadata?.extras?.getBoolean(EXTRA_START_RADIO) == true) {
                // Fetching takes longer than setting the queue, so the song is current by then.
                radio.start(mediaSession.player, start.mediaId)
            }
            return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build(),
                )
                .build()
            // Lists, not grids, unless a folder asks otherwise.
            val style = LibraryParams.Builder()
                .setExtras(
                    Bundle().apply {
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
                    },
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, style))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            try {
                val children = browseTree.children(parentId)
                val from = (page.toLong() * pageSize).coerceAtMost(children.size.toLong()).toInt()
                val to = (from + pageSize).coerceAtMost(children.size)
                LibraryResult.ofItemList(children.subList(from, to), params)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Tunebox", "browsing $parentId failed: ${e.message}")
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
            browseTree.item(mediaId)?.let { LibraryResult.ofItem(it, null) }
                ?: LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
        )

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val count = try {
                    browseTree.search(query).size
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Tunebox", "search failed: ${e.message}")
                    0
                }
                session.notifySearchResultChanged(browser, query, count, params)
            }
            return Futures.immediateFuture(LibraryResult.ofVoid())
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.future {
            try {
                val results = browseTree.search(query)
                val from = (page.toLong() * pageSize).coerceAtMost(results.size.toLong()).toInt()
                LibraryResult.ofItemList(results.subList(from, (from + pageSize).coerceAtMost(results.size)), params)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LibraryResult.ofError(SessionError.ERROR_IO)
            }
        }

        /** "Play … on Tunebox": the top song for [query], followed by its radio. */
        private suspend fun playSearch(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            query: String,
        ): MediaSession.MediaItemsWithStartPosition {
            val song = if (query.isBlank()) null else repository.searchSongs(query).firstOrNull()
            if (song != null) {
                radio.reset()
                radio.start(session.player, song.id)
                return MediaSession.MediaItemsWithStartPosition(listOf(song.toMediaItem()), 0, C.TIME_UNSET)
            }
            // Nothing named ("play music on Tunebox") or found: carry on with the queue,
            // or else replay what was played last.
            val player = session.player
            if (player.mediaItemCount > 0) {
                val queue = (0 until player.mediaItemCount).map(player::getMediaItemAt)
                return MediaSession.MediaItemsWithStartPosition(queue, player.currentMediaItemIndex, player.currentPosition)
            }
            radio.reset()
            val recent = library.history.first().take(RECENT_SONGS).map { it.toMediaItem() }
            return MediaSession.MediaItemsWithStartPosition(recent, 0, C.TIME_UNSET)
        }

        /**
         * Items from controllers arrive without their URI (Media3 strips it), so rebuild
         * it from the media ID, which is the video ID.
         */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.map { it.buildUpon().setUri(StreamUrlCache.songUri(it.mediaId)).build() }.toMutableList(),
        )
    }

    companion object {
        const val ROOT_ID = "root"

        /** Custom command: start a radio of the current song. */
        val START_RADIO = SessionCommand("app.tunebox.START_RADIO", Bundle.EMPTY)

        private const val MAX_RECOVERIES = 3

        /** How long the sleep timer takes to fade a song out before pausing. */
        private const val SLEEP_FADE_MS = 10_000L

        /** Played for "play music" with nothing queued. */
        private const val RECENT_SONGS = 50

        /** Give a network that just came back a moment to settle. */
        private const val RECOVERY_DELAY_MS = 1_000L
    }
}

/** Run [block] in this scope as a [ListenableFuture], as Media3's callbacks want. */
private fun <T> CoroutineScope.future(block: suspend () -> T): ListenableFuture<T> {
    val future = SettableFuture.create<T>()
    launch {
        try {
            future.set(block())
        } catch (e: kotlinx.coroutines.CancellationException) {
            future.cancel(false)
            throw e
        } catch (e: Throwable) {
            future.setException(e)
        }
    }
    return future
}

/** Widgets get their images in a size-limited parcel: keep artwork small. */
private fun scaledForWidget(bitmap: Bitmap): Bitmap {
    val max = 300
    if (bitmap.width <= max && bitmap.height <= max) return bitmap
    val scale = max.toFloat() / maxOf(bitmap.width, bitmap.height)
    return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true)
}

/** Waits before each try at looking up a song's details: at once, then after a pause. */
private val DETAILS_RETRY_MS = longArrayOf(0L, 3_000L, 10_000L)
