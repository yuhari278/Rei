package app.tunebox.core.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * The on-device library: song details, downloads and listening history. Every schema
 * change needs a migration (schemas are exported to core/data/schemas).
 */
@Database(
    entities = [
        SongEntity::class,
        DownloadEntity::class,
        HistoryEntity::class,
        CollectionEntity::class,
        CollectionSongEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // 2: downloaded albums and playlists.
        AutoMigration(from = 1, to = 2),
    ],
)
@TypeConverters(Converters::class)
abstract class TuneboxDatabase : RoomDatabase() {
    abstract fun library(): LibraryDao

    companion object {
        fun create(context: Context): TuneboxDatabase =
            Room.databaseBuilder(context.applicationContext, TuneboxDatabase::class.java, "tunebox.db").build()
    }
}
