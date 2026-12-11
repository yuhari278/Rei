package app.tunebox.core.model

/** A playable track. [id] is the YouTube video ID. */
data class Song(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val album: AlbumRef? = null,
    val durationMs: Long? = null,
    val thumbnailUrl: String? = null,
    /** This song's entry in a playlist, which removing it needs (a song can be in one twice). */
    val setVideoId: String? = null,
)

/** One of your playlists, for "Save to playlist". */
data class PlaylistOption(
    /** Without the "VL" prefix browse IDs have. */
    val playlistId: String,
    val title: String,
    /** "14 tracks". */
    val subtitle: String = "",
    val thumbnailUrl: String? = null,
)

/** Thrown when YouTube didn't make a change to your account (like, playlist edit). */
class AccountEditFailed(message: String) : Exception(message)

/** What YouTube Music suggests while a search is being typed. */
data class SearchSuggestions(
    val queries: List<String> = emptyList(),
    val artists: List<Artist> = emptyList(),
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
    /** Your own playlist: songs can be removed from it. */
    val editable: Boolean = false,
)

/** A page of more songs for a [CollectionPage]. */
data class SongsPage(val songs: List<Song>, val continuation: String?)

sealed interface HomeItem {
    data class SongItem(val song: Song) : HomeItem
    data class CollectionItem(val card: CollectionCard) : HomeItem
    data class ArtistItem(val artist: Artist) : HomeItem
}

data class HomeShelf(
    val title: String,
    val items: List<HomeItem>,
    /** The page with all of them (an artist's albums or singles), when there's more. */
    val more: BrowseTarget? = null,
    val style: Style = Style.NORMAL,
) {
    enum class Style {
        NORMAL,

        /** Home's top grid of songs you play often (YouTube's "speed dial"). */
        QUICK_PICKS,

        /** Music videos, shown as wide video thumbnails. */
        VIDEOS,
    }
}

/** A browse page to open: an ID plus the params some pages need. */
data class BrowseTarget(val browseId: String, val params: String? = null)

/** A page of cards, like all of an artist's singles. */
data class GridPage(val title: String, val items: List<HomeItem>)

data class HomePage(val shelves: List<HomeShelf>, val continuation: String?)

/**
 * Home's shelves as Tunebox shows them, on the phone and in the car: Quick picks first and
 * Song mixes second, the rest in YouTube's order.
 */
fun List<HomeShelf>.quickPicksFirst(): List<HomeShelf> = sortedBy { shelf ->
    when {
        shelf.style == HomeShelf.Style.QUICK_PICKS -> 0
        shelf.title.trim().equals(SONG_MIXES, ignoreCase = true) -> 1
        else -> 2
    }
}

private const val SONG_MIXES = "Song mixes"

/** Albums or playlists saved in the signed-in account's library. */
data class LibraryPage(
    val cards: List<CollectionCard>,
    val continuation: String?,
    /** [continuation] is a newer `continuationCommand` token rather than a `ctoken`. */
    val continuationIsCommand: Boolean = false,
)


/** Where a song's download is at. */
data class DownloadStatus(
    val state: State,
    /** 0-100 while downloading, when known. */
    val percent: Float? = null,
) {
    enum class State { QUEUED, DOWNLOADING, DONE, FAILED }
}

/** A song's lyrics: timed lines (synced, they follow the song) or plain text lines. */
data class Lyrics(
    val lines: List<LyricLine>,
    /** Where they're from, shown under them ("LRCLIB", or YouTube's own credit). */
    val source: String,
) {
    val synced: Boolean get() = lines.isNotEmpty() && lines.all { it.startMs != null }
}

/** One line of lyrics; [startMs] is when it's sung, for synced lyrics. Blank between verses. */
data class LyricLine(val text: String, val startMs: Long? = null)

/** What to look a song's lyrics up by. */
data class LyricsRequest(
    val videoId: String,
    val title: String,
    val artist: String?,
    val album: String?,
    /** Null until the stream's length is known. */
    val durationMs: Long?,
)
