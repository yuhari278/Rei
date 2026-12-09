package app.tunebox.core.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    @Upsert
    suspend fun upsertSongs(songs: List<SongEntity>)

    // ---- Downloads ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDownloads(downloads: List<DownloadEntity>)

    @Query("DELETE FROM downloads WHERE songId IN (:ids)")
    suspend fun deleteDownloadRows(ids: List<String>)

    @Query("DELETE FROM download_collection_songs WHERE songId IN (:ids)")
    suspend fun deleteCollectionSongs(ids: List<String>)

    /** Albums and playlists none of whose songs are downloaded any more. */
    @Query("DELETE FROM download_collections WHERE browseId NOT IN (SELECT collectionId FROM download_collection_songs)")
    suspend fun deleteEmptyCollections()

    @Transaction
    suspend fun deleteDownloads(ids: List<String>) {
        deleteCollectionSongs(ids)
        deleteDownloadRows(ids)
        deleteEmptyCollections()
    }

    @Query("DELETE FROM download_collection_songs")
    suspend fun deleteAllCollectionSongs()

    @Query("DELETE FROM download_collections")
    suspend fun deleteAllCollections()

    @Query("DELETE FROM downloads")
    suspend fun deleteAllDownloadRows()

    @Transaction
    suspend fun deleteAllDownloads() {
        deleteAllCollectionSongs()
        deleteAllCollections()
        deleteAllDownloadRows()
    }

    @Upsert
    suspend fun upsertCollection(collection: CollectionEntity)

    @Query("DELETE FROM download_collection_songs WHERE collectionId = :browseId")
    suspend fun clearCollectionSongs(browseId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollectionSongs(songs: List<CollectionSongEntity>)

    /** Save (or refresh) a downloaded album or playlist and its songs. */
    @Transaction
    suspend fun saveCollection(collection: CollectionEntity, songs: List<SongEntity>) {
        upsertSongs(songs)
        insertDownloads(songs.mapIndexed { i, song -> DownloadEntity(song.id, collection.addedAt - i) })
        upsertCollection(collection)
        clearCollectionSongs(collection.browseId)
        insertCollectionSongs(songs.mapIndexed { i, song -> CollectionSongEntity(collection.browseId, song.id, i) })
    }

    @Query("SELECT EXISTS(SELECT 1 FROM download_collections WHERE browseId = :browseId)")
    suspend fun hasCollection(browseId: String): Boolean

    @Query("SELECT browseId FROM download_collections")
    fun downloadedCollectionIds(): Flow<List<String>>

    /** Which of [ids] another downloaded album or playlist than [browseId] has. */
    @Query("SELECT DISTINCT songId FROM download_collection_songs WHERE collectionId != :browseId AND songId IN (:ids)")
    suspend fun songsInOtherCollections(browseId: String, ids: List<String>): List<String>

    @Query("DELETE FROM download_collections WHERE browseId = :browseId")
    suspend fun deleteCollection(browseId: String)

    /** Newest first. */
    @Query("SELECT songs.* FROM downloads JOIN songs ON songs.id = downloads.songId ORDER BY downloads.addedAt DESC")
    fun downloads(): Flow<List<SongEntity>>

    @Query("SELECT songId FROM downloads")
    suspend fun downloadIds(): List<String>

    // ---- History ----

    @Insert
    suspend fun insertPlay(play: HistoryEntity)

    /** Each song once, most recently played first. */
    @Query(
        """
        SELECT songs.* FROM songs
        JOIN (SELECT songId, MAX(playedAt) AS lastPlayed FROM history GROUP BY songId) AS plays
          ON songs.id = plays.songId
        ORDER BY plays.lastPlayed DESC
        LIMIT :limit
        """,
    )
    fun recentlyPlayed(limit: Int): Flow<List<SongEntity>>

    /** The latest play, to skip recording the same song twice in a row (seek back, repeat-one). */
    @Query("SELECT * FROM history ORDER BY playedAt DESC LIMIT 1")
    suspend fun lastPlay(): HistoryEntity?

    /** Keep the newest [keep] plays. */
    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY playedAt DESC LIMIT :keep)")
    suspend fun trimHistory(keep: Int)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("DELETE FROM history WHERE songId = :songId")
    suspend fun removeFromHistory(songId: String)

    /** Song details nothing refers to any more. */
    @Query(
        """
        DELETE FROM songs WHERE id NOT IN (SELECT songId FROM downloads)
        AND id NOT IN (SELECT songId FROM history)
        AND id NOT IN (SELECT songId FROM download_collection_songs)
        """,
    )
    suspend fun deleteUnusedSongs()

    @Transaction
    suspend fun recordPlay(song: SongEntity, playedAt: Long, keep: Int) {
        upsertSongs(listOf(song))
        insertPlay(HistoryEntity(songId = song.id, playedAt = playedAt))
        trimHistory(keep)
    }
}
