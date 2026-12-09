package app.tunebox.core.data

import android.content.Context
import app.tunebox.core.data.local.DownloadEntity
import app.tunebox.core.data.local.TuneboxDatabase
import app.tunebox.core.data.local.LibraryDao
import app.tunebox.core.data.local.SongEntity
import app.tunebox.core.data.local.CollectionEntity
import app.tunebox.core.model.CollectionPage
import app.tunebox.core.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** What's kept on the phone: downloaded songs and what you've listened to. */
class LocalLibrary(private val dao: LibraryDao) {
    /** Downloaded (or downloading) songs, newest first. */
    val downloads: Flow<List<Song>> = dao.downloads().map { rows -> rows.map(SongEntity::toSong) }

    /** Songs you've played, each once, most recent first. */
    val history: Flow<List<Song>> = dao.recentlyPlayed(HISTORY_SHOWN).map { rows -> rows.map(SongEntity::toSong) }

    /** Browse IDs of albums and playlists downloaded with their Download button. */
    val downloadedCollectionIds: Flow<Set<String>> = dao.downloadedCollectionIds().map { it.toSet() }

    /** Remember [page] as downloaded, with [songs] (its songs loaded so far). */
    suspend fun addCollection(page: CollectionPage, songs: List<Song>) {
        dao.saveCollection(
            CollectionEntity(
                browseId = page.browseId,
                kind = page.kind.name,
                title = page.title,
                subtitle = page.subtitle,
                thumbnailUrl = page.thumbnailUrl,
                addedAt = System.currentTimeMillis(),
            ),
            songs.map(SongEntity::of),
        )
    }

    /** Remember [page] as downloaded, unless it already is. */
    suspend fun adoptCollection(page: CollectionPage, songs: List<Song>) {
        if (songs.isNotEmpty() && !dao.hasCollection(page.browseId)) addCollection(page, songs)
    }

    /**
     * Forget a downloaded album or playlist, and its [songIds] but those another downloaded
     * one has; returns the songs removed, whose files are to be deleted.
     */
    suspend fun removeCollection(browseId: String, songIds: List<String>): List<String> {
        val kept = dao.songsInOtherCollections(browseId, songIds).toSet()
        val removed = songIds.filterNot { it in kept }
        dao.deleteCollection(browseId)
        removeDownloads(removed)
        return removed
    }

    suspend fun addDownloads(songs: List<Song>) {
        dao.upsertSongs(songs.map(SongEntity::of))
        val now = System.currentTimeMillis()
        // Later songs of an album get older timestamps, so newest-first lists them in order.
        dao.insertDownloads(songs.mapIndexed { i, song -> DownloadEntity(song.id, now - i) })
    }

    suspend fun removeDownloads(ids: List<String>) {
        dao.deleteDownloads(ids)
        dao.deleteUnusedSongs()
    }

    suspend fun removeAllDownloads() {
        dao.deleteAllDownloads()
        dao.deleteUnusedSongs()
    }

    suspend fun downloadIds(): List<String> = dao.downloadIds()

    /** Note that [song] started playing, unless it's the same song as the last play. */
    suspend fun recordPlay(song: Song) {
        if (dao.lastPlay()?.songId == song.id) return
        dao.recordPlay(SongEntity.of(song), System.currentTimeMillis(), HISTORY_KEPT)
    }

    suspend fun removeFromHistory(songId: String) {
        dao.removeFromHistory(songId)
        dao.deleteUnusedSongs()
    }

    suspend fun clearHistory() {
        dao.clearHistory()
        dao.deleteUnusedSongs()
    }

    companion object {
        /** The app's library, on its own database. Make one per app. */
        fun create(context: Context) = LocalLibrary(TuneboxDatabase.create(context).library())

        private const val HISTORY_SHOWN = 200
        private const val HISTORY_KEPT = 2000
    }
}
