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

/** What YouTube Music suggests while a search is being typed. */
data class SearchSuggestions(
    val queries: List<String> = emptyList(),
    val songs: List<Song> = emptyList(),
)

/** Songs of a radio, and the token for more (radios don't end). */
data class RadioPage(
    val songs: List<Song>,
    val continuation: String?,
)

data class ArtistRef(val id: String?, val name: String)

data class AlbumRef(val id: String, val title: String)

data class Artist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    /** "178K monthly audience". */
    val subtitle: String? = null,
)

/** A list to play from YouTube's watch page: a song plus the playlist it starts (shuffle, mix). */
data class WatchTarget(val videoId: String, val playlistId: String, val params: String? = null)

/** An artist's page. */
data class ArtistPage(
    val id: String,
    val name: String,
    /** A wide banner photo. */
    val bannerUrl: String? = null,
    /** "54M monthly audience". */
    val audience: String? = null,
    val description: String? = null,
    val topSongs: List<Song> = emptyList(),
    /** The playlist of all their top songs ("See all"). */
    val topSongsBrowseId: String? = null,
    /** The artist's songs, shuffled. */
    val shuffle: WatchTarget? = null,
    /** Their songs mixed with similar artists'. */
    val mix: WatchTarget? = null,
    /** Albums, singles, videos, playlists, similar artists. */
    val shelves: List<HomeShelf> = emptyList(),
)

enum class CollectionKind { ALBUM, PLAYLIST }

/** An album or playlist as a card on Home; opening it loads a [CollectionPage]. */
data class CollectionCard(
    val browseId: String,
    val kind: CollectionKind,
    val title: String,
    /** "Single • Anirudh Ravichander", "Playlist • YouTube Music". */
    val subtitle: String,
    val thumbnailUrl: String? = null,
)

/** An album's or playlist's page: its header and songs. */
data class CollectionPage(
    val browseId: String,
    val kind: CollectionKind,
    val title: String,
    /** "Album • 2026", "Playlist • 2026". */
    val subtitle: String,
    /** "12 songs • 45 minutes". */
    val info: String,
    val artists: List<ArtistRef> = emptyList(),
    val thumbnailUrl: String? = null,
    val songs: List<Song> = emptyList(),
    /** More songs to load (playlists past 100 songs). */
    val continuation: String? = null,
)

/** A page of more songs for a [CollectionPage]. */
data class SongsPage(val songs: List<Song>, val continuation: String?)

sealed interface HomeItem {
    data class SongItem(val song: Song) : HomeItem
    data class CollectionItem(val card: CollectionCard) : HomeItem
    data class ArtistItem(val artist: Artist) : HomeItem
}

data class HomeShelf(val title: String, val items: List<HomeItem>)

data class HomePage(val shelves: List<HomeShelf>, val continuation: String?)

/** Albums or playlists saved in the signed-in account's library. */
data class LibraryPage(
    val cards: List<CollectionCard>,
    val continuation: String?,
    /** [continuation] is a newer `continuationCommand` token rather than a `ctoken`. */
    val continuationIsCommand: Boolean = false,
)

