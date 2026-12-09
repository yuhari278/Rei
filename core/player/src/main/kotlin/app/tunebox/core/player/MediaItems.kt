package app.tunebox.core.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.Song

/** Metadata extras: the first linked artist's channel ID, for "go to artist". */
internal const val EXTRA_ARTIST_ID = "app.tunebox.ARTIST_ID"

/** Set on the starting item of a setMediaItems call: follow the song with its radio. */
internal const val EXTRA_START_RADIO = "app.tunebox.START_RADIO"

/**
 * A queue item for [this] song. The URI is a placeholder that the service resolves when
 * the song is read ([StreamUrlCache.songUri]); controllers lose it anyway.
 */
internal fun Song.toMediaItem(startRadio: Boolean = false): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(StreamUrlCache.songUri(id))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artists.joinToString(", ") { it.name })
            .setAlbumTitle(album?.title)
            .setArtworkUri(thumbnailUrl?.let { Uri.parse(resizedThumbnail(it, 544)) })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply {
                artists.firstNotNullOfOrNull { it.id }?.let { id ->
                    setExtras(Bundle().apply { putString(EXTRA_ARTIST_ID, id) })
                }
            }
            .build(),
    )
    .apply {
        if (startRadio) {
            setRequestMetadata(
                MediaItem.RequestMetadata.Builder()
                    .setExtras(Bundle().apply { putBoolean(EXTRA_START_RADIO, true) })
                    .build(),
            )
        }
    }
    .build()
