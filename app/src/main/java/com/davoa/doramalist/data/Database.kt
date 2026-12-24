package com.davoa.doramalist.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "shows")
data class ShowEntity(
    @PrimaryKey val id: Int,
    val title: String,
    val originalTitle: String,
    val englishTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val year: String,
    val country: String,
    val status: String,
    val rating: Int = 0,
    val note: String = "",
    /** Серии по сезонам: "1:16,2:12". */
    val seasons: String = "",
    val totalEpisodes: Int = 0,
    val airedEpisodes: Int = 0,
    val nextAirDate: String? = null,
    val updatedAt: Long = 0,
) {
    val watchStatus: WatchStatus
        get() = WatchStatus.entries.firstOrNull { it.name == status } ?: WatchStatus.PLANNED

    val seasonList: List<Pair<Int, Int>>
        get() = seasons.split(",").mapNotNull {
            val parts = it.split(":")
            val number = parts.getOrNull(0)?.toIntOrNull()
            val count = parts.getOrNull(1)?.toIntOrNull()
            if (number != null && count != null) number to count else null
        }
}

@Serializable
@Entity(
    tableName = "watched",
    primaryKeys = ["showId", "season", "episode"],
    indices = [Index("showId")],
)
data class WatchedEntity(
    val showId: Int,
    val season: Int,
    val episode: Int,
    val watchedAt: Long,
)

/** Файл серии на телефоне. Несколько файлов одной серии это разные озвучки. */
@Entity(tableName = "files", indices = [Index("showId")])
data class FileEntity(
    @PrimaryKey val uri: String,
    val showId: Int,
    val season: Int,
    val episode: Int,
    val name: String,
    val dub: String,
) {
    val dubTitle: String get() = dub.ifBlank { "Без названия" }
}

@Entity(tableName = "playback", primaryKeys = ["showId", "season", "episode"])
data class PlaybackEntity(
    val showId: Int,
    val season: Int,
    val episode: Int,
    val position: Long,
    val duration: Long,
)

@Dao
interface ShowDao {
    @Query("SELECT * FROM shows ORDER BY updatedAt DESC")
    fun shows(): Flow<List<ShowEntity>>

    @Query("SELECT * FROM shows WHERE id = :id")
    fun show(id: Int): Flow<ShowEntity?>

    @Query("SELECT * FROM shows WHERE id = :id")
    suspend fun find(id: Int): ShowEntity?

    @Query("SELECT * FROM shows")
    suspend fun allShows(): List<ShowEntity>

    @Query("SELECT * FROM watched")
    fun watched(): Flow<List<WatchedEntity>>

    @Query("SELECT * FROM watched WHERE showId = :id")
    fun watchedOf(id: Int): Flow<List<WatchedEntity>>

    @Query("SELECT * FROM watched")
    suspend fun allWatched(): List<WatchedEntity>

    @Query("SELECT COUNT(*) FROM watched WHERE showId = :id")
    suspend fun watchedCount(id: Int): Int

    @Upsert
    suspend fun save(show: ShowEntity)

    @Query(
        "UPDATE shows SET seasons = :seasons, totalEpisodes = :total, airedEpisodes = :aired, " +
            "nextAirDate = :next WHERE id = :id"
    )
    suspend fun updateMeta(id: Int, seasons: String, total: Int, aired: Int, next: String?)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun mark(items: List<WatchedEntity>)

    @Query("DELETE FROM watched WHERE showId = :id AND season = :season AND episode = :episode")
    suspend fun unmark(id: Int, season: Int, episode: Int)

    @Query("DELETE FROM shows WHERE id = :id")
    suspend fun deleteShow(id: Int)

    @Query("DELETE FROM watched WHERE showId = :id")
    suspend fun deleteWatched(id: Int)

    @Query("SELECT * FROM files WHERE showId = :id ORDER BY season, episode, name")
    fun files(id: Int): Flow<List<FileEntity>>

    @Query("SELECT * FROM files WHERE showId = :id ORDER BY season, episode, name")
    suspend fun fileList(id: Int): List<FileEntity>

    @Query("SELECT * FROM files WHERE uri = :uri")
    suspend fun fileByUri(uri: String): FileEntity?

    @Upsert
    suspend fun saveFiles(files: List<FileEntity>)

    @Query("DELETE FROM files WHERE uri = :uri")
    suspend fun deleteFile(uri: String)

    @Query("DELETE FROM files WHERE showId = :id")
    suspend fun deleteFiles(id: Int)

    @Query("SELECT * FROM playback WHERE showId = :id")
    fun playback(id: Int): Flow<List<PlaybackEntity>>

    @Query("SELECT * FROM playback WHERE showId = :id AND season = :season AND episode = :episode")
    suspend fun playbackAt(id: Int, season: Int, episode: Int): PlaybackEntity?

    @Upsert
    suspend fun savePlayback(item: PlaybackEntity)

    @Query("DELETE FROM playback WHERE showId = :id")
    suspend fun deletePlayback(id: Int)

    @Transaction
    suspend fun remove(id: Int) {
        deleteFiles(id)
        deletePlayback(id)
        deleteWatched(id)
        deleteShow(id)
    }

    @Transaction
    suspend fun importAll(shows: List<ShowEntity>, watched: List<WatchedEntity>) {
        shows.forEach { save(it) }
        mark(watched)
    }
}

private val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `files` (`uri` TEXT NOT NULL, `showId` INTEGER NOT NULL, " +
                "`season` INTEGER NOT NULL, `episode` INTEGER NOT NULL, `name` TEXT NOT NULL, " +
                "`dub` TEXT NOT NULL, PRIMARY KEY(`uri`))"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_files_showId` ON `files` (`showId`)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `playback` (`showId` INTEGER NOT NULL, `season` INTEGER NOT NULL, " +
                "`episode` INTEGER NOT NULL, `position` INTEGER NOT NULL, `duration` INTEGER NOT NULL, " +
                "PRIMARY KEY(`showId`, `season`, `episode`))"
        )
    }
}

@Database(
    entities = [ShowEntity::class, WatchedEntity::class, FileEntity::class, PlaybackEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): ShowDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "doramalist.db")
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
