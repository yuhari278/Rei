package app.tunebox.core.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.TypeConverter
import app.tunebox.core.model.AlbumRef
import app.tunebox.core.model.ArtistRef
import app.tunebox.core.model.Song
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** A song's details, kept so downloads and history show without the network. */
@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val albumId: String?,
    val albumTitle: String?,
    val durationMs: Long?,
    val thumbnailUrl: String?,
) {
    fun toSong() = Song(
        id = id,
        title = title,
        artists = artists,
        album = if (albumId != null && albumTitle != null) AlbumRef(albumId, albumTitle) else null,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
    )

    companion object {
        fun of(song: Song) = SongEntity(
            id = song.id,
            title = song.title,
            artists = song.artists,
            albumId = song.album?.id,
            albumTitle = song.album?.title,
            durationMs = song.durationMs,
            thumbnailUrl = song.thumbnailUrl,
        )
    }
}

/** A song you chose to download. Whether its bytes are all there is the download manager's business. */
@Entity(
    tableName = "downloads",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["id"], childColumns = ["songId"])],
)
data class DownloadEntity(
    @PrimaryKey val songId: String,
    val addedAt: Long,
)

/** An album or playlist downloaded with its Download button, to list downloads by. */
@Entity(tableName = "download_collections")
data class CollectionEntity(
    @PrimaryKey val browseId: String,
    /** A [app.tunebox.core.model.CollectionKind] name. */
    val kind: String,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val addedAt: Long,
)

/** A song of a downloaded album or playlist, in its place there. */
@Entity(
    tableName = "download_collection_songs",
    primaryKeys = ["collectionId", "songId"],
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["browseId"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(entity = SongEntity::class, parentColumns = ["id"], childColumns = ["songId"]),
    ],
    indices = [Index("songId")],
)
data class CollectionSongEntity(
    val collectionId: String,
    val songId: String,
    val position: Int,
)

/** One play of a song. */
@Entity(
    tableName = "history",
    foreignKeys = [ForeignKey(entity = SongEntity::class, parentColumns = ["id"], childColumns = ["songId"])],
    indices = [Index("songId"), Index("playedAt")],
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val playedAt: Long,
)

internal class Converters {
    @Serializable
    private data class StoredArtist(val id: String? = null, val name: String)

    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun artistsToJson(artists: List<ArtistRef>): String = json.encodeToString(artists.map { StoredArtist(it.id, it.name) })

    @TypeConverter
    fun artistsFromJson(text: String): List<ArtistRef> =
        json.decodeFromString<List<StoredArtist>>(text).map { ArtistRef(it.id, it.name) }
}
