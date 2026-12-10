package app.tunebox.core.data

import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.innertube.LrcLibClient
import app.tunebox.core.innertube.LyricsParser
import app.tunebox.core.model.Lyrics
import app.tunebox.core.model.LyricsRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.tunebox.core.innertube.InnerTubeClient
import app.tunebox.core.innertube.SearchParser
import app.tunebox.core.innertube.WatchParser
import app.tunebox.core.model.ArtistPage
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.LibraryPage
import app.tunebox.core.model.RadioPage
import app.tunebox.core.model.SearchSuggestions
import app.tunebox.core.model.SongsPage
import app.tunebox.core.model.Song
import app.tunebox.core.model.WatchTarget
import app.tunebox.core.model.Artist
import app.tunebox.core.model.AccountEditFailed
import app.tunebox.core.model.PlaylistOption
import app.tunebox.core.innertube.PlaylistEditParser
import app.tunebox.core.model.BrowseTarget
import app.tunebox.core.model.GridPage
import app.tunebox.core.model.HomeShelf

/**
 * The single place screens get music data from: combines the network (InnerTube) with
 * the local database (Room, later in Phase 1).
 */
class MusicRepository(
    private val innerTube: InnerTubeClient,
    private val lrcLib: LrcLibClient,
    private val saved: SavedResponses,
) {
    suspend fun searchSongs(query: String): List<Song> =
        SearchParser.songs(innerTube.search(query, params = SearchParser.SONGS_FILTER))

    suspend fun searchArtists(query: String): List<Artist> =
        SearchParser.artists(innerTube.search(query, params = SearchParser.ARTISTS_FILTER))

    /** A page of cards, like all of an artist's singles (a shelf's [HomeShelf.more]). */
    suspend fun grid(target: BrowseTarget): GridPage = BrowseParser.grid(innerTube.browse(target.browseId, target.params))

    suspend fun home(): HomePage = BrowseParser.home(innerTube.browse(BrowseParser.HOME))

    /**
     * Home's first two pages (the first alone is short: 2–3 shelves), saved as [savedAs]
     * for [savedHome] to show next time.
     */
    suspend fun homeStart(savedAs: String): HomePage {
        val first = innerTube.browse(BrowseParser.HOME)
        val responses = mutableListOf(first)
        var page = BrowseParser.home(first)
        page.continuation?.let { token ->
            try {
                val second = innerTube.browseContinuation(token)
                val more = BrowseParser.homeContinuation(second)
                responses += second
                page = HomePage(page.shelves + more.shelves, more.continuation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One page is still a Home.
            }
        }
        try {
            saved.save(savedAs, responses)
        } catch (e: java.io.IOException) {
            // Next time just starts without it.
        }
        return page
    }

    /** Home as [homeStart] last saved it as [savedAs], without its later pages (that link has expired). */
    suspend fun savedHome(savedAs: String): HomePage? {
        val responses = saved.load(savedAs) ?: return null
        return withContext(Dispatchers.Default) {
            val pages = listOf(BrowseParser.home(responses.first())) + responses.drop(1).map(BrowseParser::homeContinuation)
            HomePage(pages.flatMap { it.shelves }, continuation = null)
        }.takeIf { it.shelves.isNotEmpty() }
    }

    /** Forget saved pages whose name contains [part] (a signed-out account's Home). */
    suspend fun forgetSaved(part: String) = saved.delete(part)

    /** What the signed-in account played lately on YouTube Music, newest first. */
    suspend fun accountHistory(): List<Song> = BrowseParser.history(innerTube.browse(BrowseParser.HISTORY))

    suspend fun homeMore(continuation: String): HomePage =
        BrowseParser.homeContinuation(innerTube.browseContinuation(continuation))

    /** An album (`MPREb_…`) or playlist (`VL…`) page. */
    suspend fun collection(browseId: String): CollectionPage =
        BrowseParser.collection(browseId, innerTube.browse(browseId))

    suspend fun collectionMore(continuation: String): SongsPage =
        BrowseParser.songsContinuation(innerTube.browseContinuationCommand(continuation))

    /** Signed in only: your saved playlists or albums ([BrowseParser.LIBRARY_PLAYLISTS] / [BrowseParser.LIBRARY_ALBUMS]). */
    suspend fun library(browseId: String): LibraryPage = BrowseParser.libraryGrid(innerTube.browse(browseId))

    /** The next page after [page]; YouTube uses two kinds of "more" tokens. */
    suspend fun libraryMore(page: LibraryPage): LibraryPage {
        val token = checkNotNull(page.continuation)
        val response = if (page.continuationIsCommand) {
            innerTube.browseContinuationCommand(token)
        } else {
            innerTube.browseContinuation(token)
        }
        return BrowseParser.libraryGridContinuation(response)
    }

    /**
     * Songs like [videoId] (YouTube Music's "Start radio"), personal when signed in. The
     * song itself comes first in the response; it's left out here.
     */
    suspend fun radio(videoId: String): RadioPage {
        val page = WatchParser.radio(
            innerTube.next(videoId, WatchParser.radioPlaylistId(videoId), WatchParser.RADIO_PARAMS),
        )
        return page.copy(songs = page.songs.filter { it.id != videoId })
    }

    /**
     * A song's details (artists, album, length) from its watch page, for songs that came
     * with only a title, like Home's quick picks.
     */
    suspend fun songDetails(videoId: String): Song? = WatchParser.radio(
        innerTube.next(videoId, WatchParser.radioPlaylistId(videoId), WatchParser.RADIO_PARAMS),
    ).songs.firstOrNull { it.id == videoId }

    /** Lyrics looked up this session by video ID; null when a song has none. */
    private val lyricsCache = object : LinkedHashMap<String, Lyrics?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics?>) = size > LYRICS_CACHED
    }

    /**
     * A song's lyrics: synced from LRCLIB if it has them, else YouTube Music's plain ones,
     * else LRCLIB's plain ones. Null if there are none. Throws if nothing was found and a
     * source couldn't be reached, so it can be tried again.
     */
    suspend fun lyrics(request: LyricsRequest): Lyrics? {
        synchronized(lyricsCache) {
            if (lyricsCache.containsKey(request.videoId)) return lyricsCache[request.videoId]
        }
        var failure: Exception? = null
        suspend fun <T> attempt(block: suspend () -> T?): T? = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = e
            null
        }
        val lrc = attempt { lrcLibLyrics(request) }
        val found = lrc?.takeIf { it.synced }
            ?: attempt { youTubeLyrics(request.videoId) }
            ?: lrc
        if (found == null && failure != null) throw failure!!
        synchronized(lyricsCache) { lyricsCache[request.videoId] = found }
        return found
    }

    /** LRCLIB: the exact match, else the best search result of about the same length. */
    private suspend fun lrcLibLyrics(request: LyricsRequest): Lyrics? {
        val seconds = request.durationMs?.let { it / 1000 }
        if (request.artist != null && request.album != null && seconds != null) {
            LyricsParser.lrcLib(lrcLib.get(request.title, request.artist!!, request.album!!, seconds))?.let { return it }
        }
        val title = searchableTitle(request.title, request.artist)
        val results = lrcLib.search(title, request.artist).ifEmpty {
            if (request.artist != null) lrcLib.search(title, null) else emptyList()
        }
        // Same song, same length: a live or extended version's timings would be off.
        val sameLength = results.filter { track ->
            val length = LyricsParser.lrcLibDuration(track)
            seconds == null || length == null || kotlin.math.abs(length - seconds) <= LENGTH_SLACK_SEC
        }
        return sameLength.firstNotNullOfOrNull { LyricsParser.lrcLib(it, allowPlain = false) }
            ?: sameLength.firstNotNullOfOrNull { LyricsParser.lrcLib(it) }
    }

    private suspend fun youTubeLyrics(videoId: String): Lyrics? {
        val browseId = LyricsParser.lyricsBrowseId(innerTube.next(videoId)) ?: return null
        return LyricsParser.youTube(innerTube.browse(browseId))
    }

    /**
     * A video title as a song title: without "(Official MV)", "[Lyrics]" and the like, and
     * without "Artist - " in front.
     */
    private fun searchableTitle(title: String, artist: String?): String {
        var cleaned = title.replace(BRACKETED, " ").replace(Regex("\\s+"), " ").trim()
        if (artist != null) {
            val prefix = "$artist - "
            if (cleaned.startsWith(prefix, ignoreCase = true)) cleaned = cleaned.substring(prefix.length)
        }
        return cleaned.ifBlank { title }
    }

    suspend fun artist(browseId: String): ArtistPage = BrowseParser.artist(browseId, innerTube.browse(browseId))

    /** The songs of a watch-page list, like an artist's Shuffle or Mix. */
    suspend fun watchList(target: WatchTarget): RadioPage =
        WatchParser.radio(innerTube.next(target.videoId, target.playlistId, target.params))

    suspend fun radioMore(continuation: String): RadioPage =
        WatchParser.radio(innerTube.nextContinuation(continuation))

    // ---- Signed in: changes to your account ----

    /** Whether [videoId] is liked; null when signed out. */
    suspend fun isLiked(videoId: String): Boolean? = PlaylistEditParser.likeStatus(innerTube.next(videoId))

    suspend fun setLiked(videoId: String, liked: Boolean) {
        innerTube.like(videoId, liked)
    }

    suspend fun playlistOptions(videoId: String): List<PlaylistOption> =
        PlaylistEditParser.playlistOptions(innerTube.addToPlaylistOptions(videoId))

    /** Add [videoId] to your playlist; Liked Music means liking it. Throws if YouTube refuses (already there). */
    suspend fun addToPlaylist(playlistId: String, videoId: String) {
        if (playlistId == PlaylistEditParser.LIKED_MUSIC) return setLiked(videoId, true)
        val result = PlaylistEditParser.editResult(innerTube.addToPlaylist(playlistId, videoId))
        if (result is PlaylistEditParser.EditResult.Refused) {
            throw AccountEditFailed(result.reason ?: "YouTube didn't add the song")
        }
    }

    /** Remove [song] (its [Song.setVideoId] entry) from your playlist [browseId] (`VL…`). */
    suspend fun removeFromPlaylist(browseId: String, song: Song) {
        val setVideoId = song.setVideoId ?: throw AccountEditFailed("This song can't be removed")
        val response = innerTube.removeFromPlaylist(browseId.removePrefix("VL"), song.id, setVideoId)
        val result = PlaylistEditParser.editResult(response)
        if (result is PlaylistEditParser.EditResult.Refused) throw AccountEditFailed(result.reason ?: "YouTube didn't remove the song")
    }

    suspend fun searchSuggestions(input: String): SearchSuggestions =
        SearchParser.suggestions(innerTube.searchSuggestions(input))

    private companion object {
        const val LYRICS_CACHED = 50
        const val LENGTH_SLACK_SEC = 3
        val BRACKETED = Regex("""[(\[【（「][^)\]】）」]*[)\]】）」]""")
    }
}
