package app.tunebox.core.player

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import app.tunebox.core.model.Song
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A song in the queue, in list order. */
data class QueueItem(
    /** Unique within the queue, even when a song is in it twice. */
    val key: String,
    val songId: String,
    val title: String,
    val artist: String?,
    val artworkUrl: String?,
)

enum class RepeatMode { OFF, ALL, ONE }

/** What the UI needs to draw the player. */
data class PlayerState(
    val hasMedia: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    /** The artist's channel ID, when the song came with a link to it. */
    val artistId: String? = null,
    val album: String? = null,
    val artworkUrl: String? = null,
    /** Null until the stream's length is known. */
    val durationMs: Long? = null,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queue: List<QueueItem> = emptyList(),
    /** Index of the current song in [queue]. */
    val currentIndex: Int = 0,
    val shuffle: Boolean = false,
    val repeat: RepeatMode = RepeatMode.OFF,
    val isPlaying: Boolean = false,
    /** Waiting for the stream (resolving or buffering). */
    val isLoading: Boolean = false,
    val error: String? = null,
    /** Playback speed, 1 = normal. */
    val speed: Float = 1f,
)

/**
 * The UI's link to [PlaybackService], through a [MediaController]. Connect while the UI is
 * visible (onStart) and release when it isn't (onStop); playback carries on in the service.
 */
class PlayerConnection(private val context: Context, val sleepTimer: SleepTimer = SleepTimer()) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    /**
     * The queue as last built. Rebuilding it means a call per song (hundreds for a big
     * playlist), and most events (buffering, play/pause, a seek) don't change it.
     */
    private var queue: List<QueueItem> = emptyList()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED)) queue = queueOf(player)
            publish(player)
        }
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val pending = MediaController.Builder(context, token).buildAsync()
        future = pending
        pending.addListener(
            {
                if (future !== pending) return@addListener
                val connected = pending.get()
                connected.addListener(listener)
                controller = connected
                queue = queueOf(connected)
                publish(connected)
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun release() {
        controller?.removeListener(listener)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
    }

    /**
     * Replace the queue with [songs] and play from [startIndex]. [shuffle] turns shuffle on
     * or off (an album's Play and Shuffle buttons); null leaves it as it is.
     */
    fun play(songs: List<Song>, startIndex: Int, shuffle: Boolean? = null) {
        val player = controller ?: return
        if (shuffle != null) player.shuffleModeEnabled = shuffle
        player.setMediaItems(songs.map { it.toMediaItem() }, startIndex, 0L)
        player.prepare()
        player.play()
    }

    /** Play [song], followed by its radio (songs like it, added as they're loaded). */
    fun playRadio(song: Song) {
        val player = controller ?: return
        player.shuffleModeEnabled = false
        player.setMediaItems(listOf(song.toMediaItem(startRadio = true)), 0, 0L)
        player.prepare()
        player.play()
    }

    /** Put [song] right after the current one; with nothing playing, play it. */
    fun playNext(song: Song) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return play(listOf(song), 0)
        player.addMediaItem(player.currentMediaItemIndex + 1, song.toMediaItem())
    }

    /**
     * Add [song] after the songs queued by hand, before any radio songs (like YouTube
     * Music); with nothing playing, play it.
     */
    fun addToQueue(song: Song) {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return play(listOf(song), 0)
        val firstFromRadio = (player.currentMediaItemIndex + 1 until player.mediaItemCount).firstOrNull { i ->
            player.getMediaItemAt(i).mediaMetadata.extras?.getBoolean(EXTRA_FROM_RADIO) == true
        }
        player.addMediaItem(firstFromRadio ?: player.mediaItemCount, song.toMediaItem())
    }

    /** The song playing now, with its details; null when nothing is, or it came from elsewhere. */
    fun currentSong(): Song? = controller?.currentMediaItem?.toSong()

    /** Play at [speed] (1 = normal); the service remembers it. */
    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
    }

    /** Replace the songs after the current one with a radio of it. */
    fun startRadio() {
        controller?.sendCustomCommand(PlaybackService.START_RADIO, Bundle.EMPTY)
    }

    /** Current position; read it on a timer while a progress bar is visible. */
    fun positionMs(): Long = controller?.currentPosition ?: 0L

    fun bufferedPositionMs(): Long = controller?.bufferedPosition ?: 0L

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs)
    }

    fun next() {
        controller?.seekToNext()
    }

    /** Restarts the song if it's a few seconds in, else goes to the previous one. */
    fun previous() {
        controller?.seekToPrevious()
    }

    /** The previous song itself, however far into this one (a swipe on the mini player). */
    fun previousSong() {
        controller?.seekToPreviousMediaItem()
    }

    /** Jump to the song at [index] in the queue. */
    fun playAt(index: Int) {
        val player = controller ?: return
        player.seekTo(index, 0L)
        player.play()
    }

    fun moveQueueItem(from: Int, to: Int) {
        if (from != to) controller?.moveMediaItem(from, to)
    }

    fun removeQueueItem(index: Int) {
        controller?.removeMediaItem(index)
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
    }

    /** Off → all → one → off. */
    fun cycleRepeat() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun togglePlayPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    private fun publish(player: Player) {
        val metadata = player.mediaMetadata
        _state.value = PlayerState(
            hasMedia = player.mediaItemCount > 0,
            title = metadata.title?.toString(),
            artist = metadata.artist?.toString(),
            artistId = player.currentMediaItem?.mediaMetadata?.extras?.getString(EXTRA_ARTIST_ID),
            album = metadata.albumTitle?.toString(),
            artworkUrl = metadata.artworkUri?.toString(),
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && it > 0 },
            hasNext = player.hasNextMediaItem(),
            hasPrevious = player.hasPreviousMediaItem(),
            queue = queue,
            currentIndex = player.currentMediaItemIndex,
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            isPlaying = player.isPlaying,
            isLoading = player.playbackState == Player.STATE_BUFFERING,
            speed = player.playbackParameters.speed,
            error = player.playerError?.let { error ->
                // The service retries these by itself once the phone is back online.
                if (error.isNetworkFailure()) "no connection, retrying when back online"
                else error.cause?.message ?: error.errorCodeName
            },
        )
    }

    private fun queueOf(player: Player): List<QueueItem> {
        val seen = HashMap<String, Int>()
        return List(player.mediaItemCount) { i ->
            val item = player.getMediaItemAt(i)
            val n = seen.merge(item.mediaId, 1, Int::plus)!!
            QueueItem(
                key = "${item.mediaId}#$n",
                songId = item.mediaId,
                title = item.mediaMetadata.title?.toString() ?: item.mediaId,
                artist = item.mediaMetadata.artist?.toString(),
                artworkUrl = item.mediaMetadata.artworkUri?.toString(),
            )
        }
    }
}

/** The intent action that opens the app on Now Playing: the notification and widgets send it. */
const val ACTION_OPEN_PLAYER = "app.tunebox.action.OPEN_PLAYER"
