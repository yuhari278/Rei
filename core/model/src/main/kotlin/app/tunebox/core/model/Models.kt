package app.tunebox.core.model

/** A playable track. [id] is the YouTube video ID. */
data class Song(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val album: AlbumRef? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
)

data class ArtistRef(val id: String?, val name: String)

data class AlbumRef(val id: String, val title: String)

data class Album(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val year: Int? = null,
    val thumbnailUrl: String? = null,
    val songs: List<Song> = emptyList(),
)

data class Artist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
)

data class Playlist(
    val id: String,
    val title: String,
    val author: String? = null,
    val thumbnailUrl: String? = null,
    val songs: List<Song> = emptyList(),
)
