package app.musicplayer.data.db

import android.content.Context
import androidx.room.ColumnInfo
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
import kotlinx.coroutines.flow.Flow

/** One listening session of a song (written when a song stops being current). */
@Entity(indices = [Index("songId"), Index("timestamp")])
data class PlayEvent(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val timestamp: Long,
    val listenedMs: Long,
)

@Entity
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val created: Long = System.currentTimeMillis(),
)

@Entity(primaryKeys = ["playlistId", "position"], indices = [Index("playlistId")])
data class PlaylistSongEntity(
    val playlistId: Long,
    val position: Int,
    val songId: Long,
)

/** A playlist that follows a folder: its songs are kept in step with the songs in [path]. */
@Entity
data class PlaylistFolderEntity(@PrimaryKey val playlistId: Long, val path: String, val subfolders: Boolean)

@Entity
data class FavoriteEntity(@PrimaryKey val songId: Long, val added: Long = System.currentTimeMillis())

/** Item pinned to the home screen. type = song | album | artist | playlist */
@Entity(primaryKeys = ["type", "key"])
data class PinnedEntity(val type: String, val key: String, val added: Long = System.currentTimeMillis())

/**
 * Lyrics saved in the app. [fileKind] is the kind (ordinal of LyricsKind) of the song file's own lyrics at that time, so
 * better ones that arrive in the file later can take over. For lyrics saved before 0.1.14 it is 2, synced by line.
 */
@Entity
data class LyricsEntity(@PrimaryKey val songId: Long, val text: String, @ColumnInfo(defaultValue = "2") val fileKind: Int)

@Entity
data class BlacklistEntity(@PrimaryKey val path: String)

@Entity
data class SearchHistoryEntity(@PrimaryKey val query: String, val time: Long = System.currentTimeMillis())

data class SongPlayCount(val songId: Long, val plays: Int, val total: Long)

@Dao
interface MusicDao {
    // ---- history / stats
    @Insert
    suspend fun insertEvent(e: PlayEvent)

    @Query("SELECT * FROM PlayEvent WHERE timestamp >= :since ORDER BY timestamp DESC")
    fun eventsSince(since: Long): Flow<List<PlayEvent>>

    @Query("SELECT songId, COUNT(*) AS plays, SUM(listenedMs) AS total FROM PlayEvent GROUP BY songId ORDER BY plays DESC")
    fun playCounts(): Flow<List<SongPlayCount>>

    @Query("SELECT songId FROM PlayEvent GROUP BY songId ORDER BY MAX(timestamp) DESC LIMIT :limit")
    fun recentlyPlayedIds(limit: Int): Flow<List<Long>>

    @Query("DELETE FROM PlayEvent")
    suspend fun clearHistory()

    @Query("SELECT * FROM PlayEvent")
    suspend fun allEvents(): List<PlayEvent>

    // ---- playlists
    @Query("SELECT * FROM PlaylistEntity ORDER BY name COLLATE NOCASE")
    fun playlists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM PlaylistSongEntity ORDER BY playlistId, position")
    fun playlistSongs(): Flow<List<PlaylistSongEntity>>

    @Insert
    suspend fun insertPlaylist(p: PlaylistEntity): Long

    @Query("UPDATE PlaylistEntity SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM PlaylistEntity WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM PlaylistSongEntity WHERE playlistId = :id")
    suspend fun clearPlaylist(id: Long)

    @Query("SELECT songId FROM PlaylistSongEntity WHERE playlistId = :id ORDER BY position")
    suspend fun playlistSongIds(id: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistSongs(s: List<PlaylistSongEntity>)

    @Query("SELECT * FROM PlaylistEntity")
    suspend fun allPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM PlaylistFolderEntity")
    fun playlistFolders(): Flow<List<PlaylistFolderEntity>>

    @Query("SELECT * FROM PlaylistFolderEntity WHERE playlistId = :id")
    suspend fun playlistFolder(id: Long): PlaylistFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setPlaylistFolder(f: PlaylistFolderEntity)

    @Query("DELETE FROM PlaylistFolderEntity WHERE playlistId = :id")
    suspend fun clearPlaylistFolder(id: Long)

    // ---- favourites
    @Query("SELECT songId FROM FavoriteEntity ORDER BY added DESC")
    fun favoriteIds(): Flow<List<Long>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(f: FavoriteEntity)

    @Query("DELETE FROM FavoriteEntity WHERE songId = :id")
    suspend fun removeFavorite(id: Long)

    @Query("SELECT * FROM FavoriteEntity")
    suspend fun allFavorites(): List<FavoriteEntity>

    // ---- pinned
    @Query("SELECT * FROM PinnedEntity ORDER BY added DESC")
    fun pinned(): Flow<List<PinnedEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pin(p: PinnedEntity)

    @Query("DELETE FROM PinnedEntity WHERE type = :type AND `key` = :key")
    suspend fun unpin(type: String, key: String)

    // ---- lyrics
    @Query("SELECT * FROM LyricsEntity WHERE songId = :id")
    fun lyrics(id: Long): Flow<LyricsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveLyrics(l: LyricsEntity)

    // ---- blacklist
    @Query("SELECT path FROM BlacklistEntity")
    fun blacklist(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addBlacklist(b: BlacklistEntity)

    @Query("DELETE FROM BlacklistEntity WHERE path = :path")
    suspend fun removeBlacklist(path: String)

    // ---- search history
    @Query("SELECT `query` FROM SearchHistoryEntity ORDER BY time DESC LIMIT 10")
    fun searchHistory(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSearch(s: SearchHistoryEntity)

    @Query("DELETE FROM SearchHistoryEntity")
    suspend fun clearSearches()
}

@Database(
    entities = [
        PlayEvent::class, PlaylistEntity::class, PlaylistSongEntity::class, FavoriteEntity::class,
        PinnedEntity::class, LyricsEntity::class, BlacklistEntity::class, SearchHistoryEntity::class,
        PlaylistFolderEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): MusicDao

    companion object {
        /** 0.1.5: folder-following playlists. Explicit, so the fallback never wipes existing data. */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `PlaylistFolderEntity` (`playlistId` INTEGER NOT NULL, `path` TEXT NOT NULL, `subfolders` INTEGER NOT NULL, PRIMARY KEY(`playlistId`))")
            }
        }

        /** 0.1.14: [LyricsEntity.fileKind]. */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `LyricsEntity` ADD COLUMN `fileKind` INTEGER NOT NULL DEFAULT 2")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "music.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration(true)
                .build()
    }
}
