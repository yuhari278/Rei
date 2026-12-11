package app.tunebox.core.player

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import app.tunebox.core.data.AccountRepository
import app.tunebox.core.data.LocalLibrary
import app.tunebox.core.data.MusicRepository
import app.tunebox.core.innertube.BrowseParser
import app.tunebox.core.innertube.resizedThumbnail
import app.tunebox.core.model.CollectionCard
import app.tunebox.core.model.DownloadStatus
import app.tunebox.core.model.HomeItem
import app.tunebox.core.model.HomePage
import app.tunebox.core.model.HomeShelf
import app.tunebox.core.model.Song
import app.tunebox.core.model.quickPicksFirst
import kotlinx.coroutines.flow.first
import java.util.Collections

/**
 * What Android Auto (and other media browsers) can browse: Home (every shelf's songs and
 * albums in one list, under the shelf's title), your downloads, and your library (history, and with an account liked songs, playlists and
 * albums). Folders' IDs start with "@"; songs' IDs are their video IDs, as in the queue.
 *
 * Remembers the songs of the folders it listed, so a song picked from one plays the rest
 * of that folder after it ([queueFor]).
 */
@OptIn(UnstableApi::class)
internal class BrowseTree(
    context: Context,
    private val repository: MusicRepository,
    private val accounts: AccountRepository,
    private val library: LocalLibrary,
    private val downloads: Downloads,
) {
    private val artworkAuthority = ArtworkProvider.authority(context)
    private val packageName = context.packageName

    /** The last few folders' songs by folder ID, and which folder each song was last listed in. */
    private val folders = Collections.synchronizedMap(
        object : LinkedHashMap<String, List<Song>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Song>>) = size > MAX_FOLDERS
        },
    )
    private val folderOf = Collections.synchronizedMap(HashMap<String, String>())

    @Volatile
    private var home: Pair<Long, HomePage>? = null

    fun root(): MediaItem = folder(ROOT, "Tunebox")

    suspend fun children(parentId: String): List<MediaItem> = when {
        parentId == ROOT -> listOf(
            folder(HOME, "Home", grid = true, songsGrid = true),
            folder(DOWNLOADS, "Downloads"),
            folder(LIBRARY, "Library", grid = true),
        )
        // Car screens show items with the same group title under one heading; a song
        // picked from a shelf plays the rest of that shelf after it.
        parentId == HOME -> home().shelves.flatMapIndexed { i, shelf ->
            remember("$SHELF$i", shelf.items.filterIsInstance<HomeItem.SongItem>().map { it.song })
            shelf.items.mapNotNull { item ->
                when (item) {
                    is HomeItem.SongItem -> song(item.song)
                    is HomeItem.CollectionItem -> collection(item.card)
                    is HomeItem.ArtistItem -> null
                }?.inGroup(shelf.title)
            }
        }
        parentId == DOWNLOADS -> {
            val states = downloads.states.value
            val songs = library.downloads.first().filter { states[it.id]?.state == DownloadStatus.State.DONE }
            songsIn(parentId, songs)
        }
        parentId == LIBRARY -> buildList {
            add(folder(HISTORY, "History", icon = "ic_auto_history"))
            if (signedIn()) {
                add(folder("$COLLECTION${BrowseParser.LIKED_SONGS}", "Liked songs", icon = "ic_auto_liked"))
                add(folder(PLAYLISTS, "Playlists", icon = "ic_auto_playlists"))
                add(folder(ALBUMS, "Albums", icon = "ic_auto_albums"))
            }
        }
        parentId == HISTORY -> songsIn(parentId, library.history.first())
        parentId == PLAYLISTS -> repository.library(BrowseParser.LIBRARY_PLAYLISTS).cards
            .filterNot { it.browseId == BrowseParser.LIKED_SONGS }
            .map(::collection)
        parentId == ALBUMS -> repository.library(BrowseParser.LIBRARY_ALBUMS).cards.map(::collection)
        parentId.startsWith(COLLECTION) ->
            songsIn(parentId, repository.collection(parentId.removePrefix(COLLECTION)).songs)
        else -> emptyList()
    }

    suspend fun search(query: String): List<MediaItem> = songsIn("$SEARCH$query", repository.searchSongs(query))

    /** A listed item by ID: a folder isn't looked up again, so only songs are known. */
    fun item(mediaId: String): MediaItem? {
        val folder = folderOf[mediaId] ?: return null
        return folders[folder]?.firstOrNull { it.id == mediaId }?.let(::song)
    }

    /**
     * What to play for a song picked while browsing: its folder's songs from it on (or, for
     * a search result, the song followed by its radio). Null for songs this didn't list.
     */
    fun queueFor(mediaId: String): Queue? {
        val folder = folderOf[mediaId] ?: return null
        val songs = folders[folder] ?: return null
        val index = songs.indexOfFirst { it.id == mediaId }.takeIf { it >= 0 } ?: return null
        if (folder.startsWith(SEARCH)) return Queue(listOf(songs[index].toMediaItem(startRadio = true)), 0)
        return Queue(songs.map { it.toMediaItem() }, index)
    }

    data class Queue(val items: List<MediaItem>, val startIndex: Int)

    /** Home's first few pages: the first alone often has only a couple of shelves. */
    private suspend fun home(): HomePage {
        home?.let { (at, page) -> if (System.currentTimeMillis() - at < HOME_FRESH_MS) return page }
        var page = repository.home()
        var pages = 1
        while (pages < HOME_PAGES && page.shelves.count(::hasPlayable) < HOME_MIN_SHELVES) {
            val token = page.continuation ?: break
            val more = runCatching { repository.homeMore(token) }.getOrNull() ?: break
            page = HomePage(page.shelves + more.shelves, more.continuation)
            pages++
        }
        // In the same order as on the phone.
        page = page.copy(
            shelves = page.shelves.filter(::hasPlayable).map { it.copy(items = fullRows(it.items)) }.quickPicksFirst(),
        )
        home = System.currentTimeMillis() to page
        return page
    }

    /**
     * Drops the songs that would sit alone on a grid's last row (9 → 8), so car screens
     * show full rows. Shelves with fewer songs than a row keep them all.
     */
    private fun fullRows(items: List<HomeItem>): List<HomeItem> {
        val songs = items.count { it is HomeItem.SongItem }
        var extra = if (songs < GRID_COLUMNS) 0 else songs % GRID_COLUMNS
        // Drop the shelf's last few songs, leaving everything else where it is.
        val kept = ArrayList<HomeItem>(items.size)
        for (item in items.asReversed()) {
            if (item is HomeItem.SongItem && extra > 0) extra-- else kept += item
        }
        return kept.asReversed()
    }

    private fun hasPlayable(shelf: HomeShelf) = shelf.items.any { it !is HomeItem.ArtistItem }

    private fun MediaItem.inGroup(title: String): MediaItem {
        val extras = Bundle(mediaMetadata.extras ?: Bundle.EMPTY)
        extras.putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, title)
        return buildUpon().setMediaMetadata(mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    private suspend fun signedIn() = accounts.account.first()?.let { !it.expired } == true

    private fun songsIn(folder: String, songs: List<Song>): List<MediaItem> {
        remember(folder, songs)
        return songs.map(::song)
    }

    private fun remember(folder: String, songs: List<Song>) {
        folders[folder] = songs
        songs.forEach { folderOf[it.id] = folder }
    }

    private fun song(song: Song): MediaItem {
        val item = song.toMediaItem()
        // Car screens load artwork only from content URIs.
        return item.buildUpon()
            .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(artwork(song.thumbnailUrl)).build())
            .build()
    }

    private fun collection(card: CollectionCard) = folder(
        id = "$COLLECTION${card.browseId}",
        title = card.title,
        subtitle = card.subtitle,
        artworkUrl = card.thumbnailUrl,
        grid = false,
    )

    private fun folder(
        id: String,
        title: String,
        subtitle: String? = null,
        artworkUrl: String? = null,
        /** A drawable in this module, for folders with no artwork of their own. */
        icon: String? = null,
        grid: Boolean = false,
        songsGrid: Boolean = false,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setArtworkUri(icon?.let { Uri.parse("android.resource://$packageName/drawable/$it") } ?: artwork(artworkUrl))
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .setExtras(
                    Bundle().apply {
                        val style = if (grid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                        else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, style)
                        val songs = if (songsGrid) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                        else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, songs)
                    },
                )
                .build(),
        )
        .build()

    private fun artwork(url: String?): Uri? =
        url?.let { ArtworkProvider.uri(artworkAuthority, resizedThumbnail(it, ARTWORK_PX)) }

    companion object {
        const val ROOT = "root"
        private const val HOME = "@home"
        private const val SHELF = "@home/"
        private const val DOWNLOADS = "@downloads"
        private const val LIBRARY = "@library"
        private const val HISTORY = "@history"
        private const val PLAYLISTS = "@playlists"
        private const val ALBUMS = "@albums"
        private const val COLLECTION = "@collection/"
        private const val SEARCH = "@search/"

        private const val MAX_FOLDERS = 20
        private const val HOME_FRESH_MS = 10 * 60 * 1000L
        private const val HOME_PAGES = 3
        private const val HOME_MIN_SHELVES = 6

        /** Columns in a car's grid: Android Auto picks it, and shows 4 on a typical screen. */
        private const val GRID_COLUMNS = 4
        private const val ARTWORK_PX = 320
    }
}
