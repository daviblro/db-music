package app.musicplayer.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.musicplayer.App
import app.musicplayer.data.db.BlacklistEntity
import app.musicplayer.data.db.FavoriteEntity
import app.musicplayer.data.db.LyricsEntity
import app.musicplayer.data.db.PlayEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Library backup: playlists, favourites, history, lyrics, blacklist and settings, as JSON.
 * Restore also reads Oto Music backups (see [OtoBackup]).
 * Songs are referenced by file path so a backup survives a MediaStore rebuild.
 */
object BackupManager {
    enum class Part(val label: String) { PLAYLISTS("Playlists & favorites"), HISTORY("Play history"), SETTINGS("App settings and equalizer presets") }

    suspend fun create(ctx: Context, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val app = App.instance
            val dao = app.db.dao()
            val lib = app.repository.library.first { it.loaded }
            val pathOf = { id: Long -> lib.byId[id]?.path }
            val root = JSONObject().put("version", 1).put("created", System.currentTimeMillis())
            root.put("playlists", JSONArray().apply {
                dao.allPlaylists().forEach { p ->
                    val o = JSONObject().put("name", p.name).put("created", p.created).put("songs", JSONArray(dao.playlistSongIds(p.id).mapNotNull(pathOf)))
                    dao.playlistFolder(p.id)?.let { o.put("folder", it.path).put("subfolders", it.subfolders) }
                    put(o)
                }
            })
            root.put("favorites", JSONArray(dao.allFavorites().mapNotNull { pathOf(it.songId) }))
            root.put("history", JSONArray().apply {
                dao.allEvents().forEach { e -> pathOf(e.songId)?.let { put(JSONObject().put("p", it).put("t", e.timestamp).put("ms", e.listenedMs)) } }
            })
            root.put("blacklist", JSONArray(dao.blacklist().first()))
            root.put("settings", JSONObject(app.settings.exportAll()))
            ctx.contentResolver.openOutputStream(target, "wt")!!.bufferedWriter().use { it.write(root.toString()) }
        }
    }

    suspend fun restore(ctx: Context, source: Uri, parts: Set<Part>): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val app = App.instance
            val dao = app.db.dao()
            val bytes = ctx.contentResolver.openInputStream(source)!!.use { it.readBytes() }
            val library = app.repository.library.first { it.loaded }
            if (OtoBackup.isOtoBackup(bytes)) {
                val n = OtoBackup.restore(ctx, bytes, parts)
                if (n == 0) error("Nothing in this backup matches your library")
                return@runCatching n
            }
            val text = bytes.decodeToString()
            val root = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.has("version") } ?: error("That file isn't a valid backup")
            val byPath = library.songs.associateBy { it.path }
            var count = 0
            if (Part.PLAYLISTS in parts) {
                root.optJSONArray("playlists")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val songs = o.getJSONArray("songs").let { s -> (0 until s.length()).mapNotNull { byPath[s.getString(it)] } }
                        val id = app.playlists.create(o.getString("name"), songs); count++
                        o.optString("folder").takeIf { it.isNotEmpty() }?.let { app.playlists.follow(id, it, o.optBoolean("subfolders", true)) }
                    }
                }
                root.optJSONArray("favorites")?.let { arr -> for (i in 0 until arr.length()) byPath[arr.getString(i)]?.let { dao.addFavorite(FavoriteEntity(it.id)); count++ } }
                root.optJSONArray("blacklist")?.let { arr -> for (i in 0 until arr.length()) dao.addBlacklist(BlacklistEntity(arr.getString(i))) }
            }
            if (Part.HISTORY in parts) {
                root.optJSONArray("history")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        byPath[o.getString("p")]?.let { dao.insertEvent(PlayEvent(songId = it.id, timestamp = o.getLong("t"), listenedMs = o.getLong("ms"))); count++ }
                    }
                }
            }
            if (Part.SETTINGS in parts) {
                root.optJSONObject("settings")?.let { s -> app.settings.importAll(s.keys().asSequence().associateWith { s.getString(it) }); count++ }
            }
            if (count == 0) error("This backup has nothing to restore")
            count
        }
    }

    /** Writes a dated backup into a SAF tree folder (automatic backups). */
    suspend fun createInFolder(ctx: Context, tree: Uri): Result<Unit> {
        val dir = DocumentFile.fromTreeUri(ctx, tree) ?: return Result.failure(IllegalStateException("Choose folder"))
        val name = "OwnMusic-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
        val file = dir.createFile("application/json", name) ?: return Result.failure(IllegalStateException("Couldn't create backup"))
        return create(ctx, file.uri)
    }

    private val autoBackupLock = Mutex()

    /**
     * Called on app start: runs an automatic backup when one is due. Waits for the stored settings and for songs in
     * the library (without them the backup would have empty playlists), so it does nothing until music can be read.
     */
    suspend fun runIfDue(ctx: Context) {
        autoBackupLock.withLock {
            val app = App.instance
            val s = app.settings.awaitLoaded()
            if (!s.autoBackup) return
            val prefs = ctx.getSharedPreferences("backup", Context.MODE_PRIVATE)
            val folder = prefs.getString("folder", null)?.let(Uri::parse) ?: return
            val interval = when (s.backupFrequency) { 1 -> 7L; 2 -> 30L; else -> 1L } * 86_400_000L
            if (System.currentTimeMillis() - prefs.getLong("last", 0) < interval) return
            app.repository.library.first { it.loaded && it.songs.isNotEmpty() }
            // Not stopped halfway when the activity goes away (e.g. the screen rotates), or the next one would write it again
            withContext(NonCancellable) {
                if (createInFolder(ctx, folder).isSuccess) prefs.edit().putLong("last", System.currentTimeMillis()).apply()
            }
        }
    }

    @Suppress("unused")
    private fun lyricsUnused(l: LyricsEntity) = l
}
