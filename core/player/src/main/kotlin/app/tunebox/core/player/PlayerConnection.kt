package app.tunebox.core.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.Song
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the UI needs to draw the player. */
data class PlayerState(
    val hasMedia: Boolean = false,
    val title: String? = null,
    val artist: String? = null,
    val artworkUrl: String? = null,
    val isPlaying: Boolean = false,
    /** Waiting for the stream (resolving or buffering). */
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * The UI's link to [PlaybackService], through a [MediaController]. Connect while the UI is
 * visible (onStart) and release when it isn't (onStop); playback carries on in the service.
 */
class PlayerConnection(private val context: Context) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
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

    /** Replace the queue with [songs] and play from [startIndex]. */
    fun play(songs: List<Song>, startIndex: Int) {
        val player = controller ?: return
        player.setMediaItems(songs.map(::mediaItemOf), startIndex, 0L)
        player.prepare()
        player.play()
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
            artworkUrl = metadata.artworkUri?.toString(),
            isPlaying = player.isPlaying,
            isLoading = player.playbackState == Player.STATE_BUFFERING,
            error = player.playerError?.let { it.cause?.message ?: it.errorCodeName },
        )
    }

    private fun mediaItemOf(song: Song): MediaItem = MediaItem.Builder()
        .setMediaId(song.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artists.joinToString(", ") { it.name })
                .setAlbumTitle(song.album?.title)
                .setArtworkUri(song.thumbnailUrl?.let { Uri.parse(resizedThumbnail(it, 544)) })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build(),
        )
        .build()
}
