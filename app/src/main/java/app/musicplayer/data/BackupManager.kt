package app.musicplayer.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.musicplayer.App
import app.musicplayer.data.db.BlacklistEntity
import app.musicplayer.data.db.FavoriteEntity
import app.musicplayer.data.db.LyricsEntity
import app.musicplayer.data.db.PinnedEntity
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
 * Library backup: playlists, favourites, history, lyrics, pins, blacklist and settings, as JSON.
 * Restore also reads Oto Music backups (see [OtoBackup]).
 * Songs are referenced by file path so a backup survives a MediaStore rebuild.
 */
object BackupManager {
    enum class Part(val label: String) { PLAYLISTS("Playlists, favorites, lyrics & pins"), HISTORY("Play history"), SETTINGS("App settings, blacklist and equalizer presets") }

    /** What a restore brought back; [message] is what to tell the user. */
    data class Restored(val count: Int, val message: String)

    suspend fun create(ctx: Context, target: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val app = App.instance
            val dao = app.db.dao()
            val lib = app.repository.library.first { it.loaded }
            val songs = lib.all.associateBy { it.id }
            // A song that can't be found right now (card out) still goes in, under the path it had
            val lastSeen = dao.songRefs().associate { it.songId to it.path }
            val pathOf = { id: Long -> songs[id]?.path ?: lastSeen[id] }
            val root = JSONObject().put("version", 1).put("created", System.currentTimeMillis())
            val playlists = dao.allPlaylists()
            root.put("playlists", JSONArray().apply {
                playlists.forEach { p ->
                    val o = JSONObject().put("name", p.name).put("created", p.created).put("songs", JSONArray(dao.playlistSongIds(p.id).mapNotNull(pathOf)))
                    dao.playlistFolder(p.id)?.let { o.put("folder", it.path).put("subfolders", it.subfolders) }
                    put(o)
                }
            })
            // Oldest first, so that a restore puts them back in the same order
            root.put("favorites", JSONArray(dao.allFavorites().sortedBy { it.added }.mapNotNull { pathOf(it.songId) }))
            root.put("history", JSONArray().apply {
                dao.allEvents().forEach { e -> pathOf(e.songId)?.let { put(JSONObject().put("p", it).put("t", e.timestamp).put("ms", e.listenedMs)) } }
            })
            root.put("lyrics", JSONArray().apply {
                dao.allLyrics().forEach { l -> pathOf(l.songId)?.let { put(JSONObject().put("p", it).put("text", l.text).put("fileKind", l.fileKind)) } }
            })
            root.put("pins", JSONArray().apply {
                dao.pinned().first().forEach { pin ->
                    // Ids mean nothing on another phone: a pin is saved by what it points at
                    val o = when (pin.type) {
                        "song" -> pin.key.toLongOrNull()?.let(pathOf)?.let { JSONObject().put("p", it) }
                        "album" -> lib.all.firstOrNull { it.albumId.toString() == pin.key }?.let { JSONObject().put("album", it.album).put("artist", it.albumArtist) }
                        "playlist" -> playlists.firstOrNull { it.id.toString() == pin.key }?.let { JSONObject().put("name", it.name) }
                        else -> JSONObject().put("key", pin.key)
                    }
                    if (o != null) put(o.put("type", pin.type).put("added", pin.added))
                }
            })
            root.put("blacklist", JSONArray(dao.blacklist().first()))
            root.put("settings", JSONObject(app.settings.exportAll()))
            ctx.contentResolver.openOutputStream(target, "wt")!!.bufferedWriter().use { it.write(root.toString()) }
        }
    }

    /** Adds what the backup has to what is there. Restoring the same backup twice adds nothing the second time. */
    suspend fun restore(ctx: Context, source: Uri, parts: Set<Part>): Result<Restored> = withContext(Dispatchers.IO) {
        runCatching {
            val app = App.instance
            val dao = app.db.dao()
            val bytes = ctx.contentResolver.openInputStream(source)!!.use { it.readBytes() }
            val library = app.repository.library.first { it.loaded }
            val missing = HashSet<String>()
            if (OtoBackup.isOtoBackup(bytes)) {
                val n = OtoBackup.restore(ctx, bytes, parts, missing)
                if (n == 0) error("Nothing in this backup matches your library")
                return@runCatching Restored(n, message(missing.size, emptyList()))
            }
            val text = bytes.decodeToString()
            val root = runCatching { JSONObject(text) }.getOrNull()?.takeIf { it.has("version") } ?: error("That file isn't a valid backup")
            val byPath = library.all.associateBy { it.path }
            val byId = library.all.associateBy { it.id }
            fun find(path: String): Song? = byPath[path].also { if (it == null) missing += path }
            val notes = mutableListOf<String>()
            var count = 0
            if (Part.PLAYLISTS in parts) {
                val playlistIds = HashMap<String, Long>()
                // Each playlist in the backup takes one of the same name; only the ones without are created
                val before = dao.allPlaylists().sortedBy { it.id }.groupBy { it.name }.mapValues { ArrayDeque(it.value) }
                root.optJSONArray("playlists").objects().forEach { o ->
                    val name = o.getString("name")
                    val songs = o.getJSONArray("songs").strings().mapNotNull(::find)
                    val existing = before[name]?.removeFirstOrNull()
                    val id = existing?.id?.also { app.playlists.addMissing(it, songs) } ?: app.playlists.create(name, songs)
                    playlistIds[name] = id
                    count++
                    val folder = o.optString("folder")
                    val sub = o.optBoolean("subfolders", true)
                    // Following a folder takes out what isn't in it: not for a playlist that holds other songs
                    if (folder.isNotEmpty() && app.playlists.folderOf(id) == null &&
                        dao.playlistSongIds(id).mapNotNull(byId::get).all { PlaylistRepository.inFolder(it, folder, sub) }
                    ) app.playlists.follow(id, folder, sub)
                }
                val favorites = dao.allFavorites().mapTo(HashSet()) { it.songId }
                val now = System.currentTimeMillis()
                root.optJSONArray("favorites").strings().forEachIndexed { i, p ->
                    find(p)?.let { count++; if (favorites.add(it.id)) dao.addFavorite(FavoriteEntity(it.id, now + i)) }
                }
                // Lyrics already in the app are kept: they may be newer than the backup
                val withLyrics = dao.allLyrics().mapTo(HashSet()) { it.songId }
                root.optJSONArray("lyrics").objects().forEach { o ->
                    find(o.getString("p"))?.let {
                        count++
                        if (withLyrics.add(it.id)) dao.saveLyrics(LyricsEntity(it.id, o.getString("text"), o.optInt("fileKind", 2)))
                    }
                }
                root.optJSONArray("pins").objects().forEach { o ->
                    val type = o.optString("type")
                    val key = when (type) {
                        "song" -> find(o.getString("p"))?.id?.toString()
                        "album" -> library.all.firstOrNull { it.album == o.optString("album") && it.albumArtist == o.optString("artist") }?.albumId?.toString()
                        "playlist" -> o.optString("name").let { n -> playlistIds[n] ?: dao.allPlaylists().firstOrNull { it.name == n }?.id }?.toString()
                        else -> o.optString("key").takeIf { it.isNotEmpty() }
                    }
                    if (key != null) { dao.pin(PinnedEntity(type, key, o.optLong("added", now))); count++ }
                }
            }
            if (Part.HISTORY in parts) {
                val seen = dao.allEvents().mapTo(HashSet()) { it.songId to it.timestamp }
                val events = ArrayList<PlayEvent>()
                root.optJSONArray("history").objects().forEach { o ->
                    val song = find(o.getString("p")) ?: return@forEach
                    val time = o.getLong("t")
                    count++
                    if (seen.add(song.id to time)) events += PlayEvent(songId = song.id, timestamp = time, listenedMs = o.getLong("ms"))
                }
                dao.insertEvents(events)
            }
            if (Part.SETTINGS in parts) {
                root.optJSONArray("blacklist").strings().forEach { dao.addBlacklist(BlacklistEntity(it)); count++ }
                root.optJSONObject("settings")?.let { s ->
                    val values = s.keys().asSequence().associateWith { s.getString(it) }.toMutableMap()
                    checkFolders(ctx, values, library, notes)
                    app.settings.importAll(values)
                    count++
                }
            }
            if (count == 0) error(if (missing.isEmpty()) "This backup has nothing to restore" else "Nothing in this backup matches your library")
            Restored(count, message(missing.size, notes))
        }
    }

    private fun message(missing: Int, notes: List<String>): String {
        val lost = when (missing) { 0 -> null; 1 -> "1 song wasn't found"; else -> "$missing songs weren't found" }
        return (listOfNotNull("Backup restored", lost) + notes).joinToString(". ")
    }

    /** Folder settings from another phone (or an earlier install) can point at nothing here. */
    private suspend fun checkFolders(ctx: Context, values: MutableMap<String, String>, library: Library, notes: MutableList<String>) {
        fun folders(key: String) = values[key]?.substringAfter(':')?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

        // A folder for extra formats only works with the access given by picking it
        val wanted = folders("extra_folders")
        val granted = ctx.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.mapTo(HashSet()) { it.uri.toString() }
        val (usable, unusable) = wanted.partition { it in granted }
        if (unusable.isNotEmpty()) {
            values["extra_folders"] = "s:" + (App.instance.settings.awaitLoaded().extraFolders + usable).distinct().joinToString("\n")
            notes += "Pick your extra formats folders again in Settings › Library"
        }

        val only = folders("only_folders")
        if (only.isNotEmpty() && library.all.isNotEmpty() && library.all.none { MediaRepository.isListed(it.path, only, emptyList()) }) {
            values.remove("only_folders")
            notes += "The backup's whitelist has none of your music in it, so it wasn't applied"
        }
    }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }

    /** Writes a dated backup into a SAF tree folder (automatic backups). */
    suspend fun createInFolder(ctx: Context, tree: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = DocumentFile.fromTreeUri(ctx, tree) ?: error("Choose the backup folder again")
            val name = "OwnMusic-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
            val file = dir.createFile("application/json", name) ?: error("Couldn't write to the backup folder")
            // A backup that failed half way must not pass for a good one
            create(ctx, file.uri).onFailure { runCatching { file.delete() } }.getOrThrow()
        }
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
            app.repository.library.first { it.loaded && it.all.isNotEmpty() }
            // Not stopped halfway when the activity goes away (e.g. the screen rotates), or the next one would write it again
            withContext(NonCancellable) {
                createInFolder(ctx, folder).fold(
                    { prefs.edit().putLong("last", System.currentTimeMillis()).remove("lastError").apply() },
                    { prefs.edit().putString("lastError", it.message ?: "Couldn't create backup").apply() },
                )
            }
        }
    }
}
