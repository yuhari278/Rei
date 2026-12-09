package app.tunebox.core.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.Song

/** Metadata extras: the first linked artist's channel ID, for "go to artist". */
internal const val EXTRA_ARTIST_ID = "app.tunebox.ARTIST_ID"

/** Metadata extras: the song's details, to save it (history, downloads) from a queue item. */
private const val EXTRA_ARTIST_NAMES = "app.tunebox.ARTIST_NAMES"
private const val EXTRA_ARTIST_IDS = "app.tunebox.ARTIST_IDS"
private const val EXTRA_ALBUM_ID = "app.tunebox.ALBUM_ID"
private const val EXTRA_DURATION_MS = "app.tunebox.DURATION_MS"
private const val EXTRA_THUMBNAIL = "app.tunebox.THUMBNAIL"

/** Metadata extras: the song was added by a radio, so songs queued by hand go before it. */
internal const val EXTRA_FROM_RADIO = "app.tunebox.FROM_RADIO"

/** Set on the starting item of a setMediaItems call: follow the song with its radio. */
internal const val EXTRA_START_RADIO = "app.tunebox.START_RADIO"

/**
 * A queue item for [this] song. The URI is a placeholder that the service resolves when
 * the song is read ([StreamUrlCache.songUri]); controllers lose it anyway.
 */
internal fun Song.toMediaItem(startRadio: Boolean = false, fromRadio: Boolean = false): MediaItem = MediaItem.Builder()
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
            .setExtras(
                Bundle().apply {
                    artists.firstNotNullOfOrNull { it.id }?.let { putString(EXTRA_ARTIST_ID, it) }
                    if (fromRadio) putBoolean(EXTRA_FROM_RADIO, true)
                    putStringArrayList(EXTRA_ARTIST_NAMES, ArrayList(artists.map { it.name }))
                    // Bundles can't hold nulls in a string list; "" stands for "no link".
                    putStringArrayList(EXTRA_ARTIST_IDS, ArrayList(artists.map { it.id.orEmpty() }))
                    album?.let { putString(EXTRA_ALBUM_ID, it.id) }
                    durationMs?.let { putLong(EXTRA_DURATION_MS, it) }
                    thumbnailUrl?.let { putString(EXTRA_THUMBNAIL, it) }
                },
            )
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

/** The song a queue item was made from ([toMediaItem]); null for items from elsewhere. */
internal fun MediaItem.toSong(): Song? {
    val extras = mediaMetadata.extras ?: return null
    val names = extras.getStringArrayList(EXTRA_ARTIST_NAMES) ?: return null
    val ids = extras.getStringArrayList(EXTRA_ARTIST_IDS).orEmpty()
    val albumId = extras.getString(EXTRA_ALBUM_ID)
    val albumTitle = mediaMetadata.albumTitle?.toString()
    return Song(
        id = mediaId,
        title = mediaMetadata.title?.toString() ?: return null,
        artists = names.mapIndexed { i, name -> ArtistRef(ids.getOrNull(i)?.ifEmpty { null }, name) },
        album = if (albumId != null && albumTitle != null) AlbumRef(albumId, albumTitle) else null,
        durationMs = extras.getLong(EXTRA_DURATION_MS, -1L).takeIf { it >= 0 },
        thumbnailUrl = extras.getString(EXTRA_THUMBNAIL),
    )
}
