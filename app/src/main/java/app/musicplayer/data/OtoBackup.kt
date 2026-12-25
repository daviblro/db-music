package app.musicplayer.data

import android.content.Context
import androidx.core.content.edit
import androidx.media3.common.Player
import app.musicplayer.App
import app.musicplayer.data.db.FavoriteEntity
import app.musicplayer.data.db.PinnedEntity
import app.musicplayer.data.db.PlayEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

/**
 * Imports a backup made by Oto Music (`OtoMusic-Backup-*.otobak.zip`): a zip with `manifest.json`,
 * `database.json` (playlists, playlist songs, pinned items, play events) and `preferences.json`
 * (only the settings changed from Oto's defaults). Songs are referenced by file path.
 *
 * The format was read from backups made with Oto Music 5.1.8 (backup formatVersion 1). Oto's
 * recommendation statistics (playlistImpressions) have no counterpart here and are skipped, as are
 * preferences without a matching setting.
 */
object OtoBackup {
    fun isOtoBackup(bytes: ByteArray) = bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

    private fun entries(bytes: ByteArray): Map<String, String> {
        val out = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && e.name.endsWith(".json")) out[e.name.substringAfterLast('/')] = z.readBytes().decodeToString()
            }
        }
        return out
    }

    /** Oto preference key → (our DataStore key, type tag used by [SettingsStore.importAll]). */
    private val prefMap = mapOf(
        "pref_extra_controls" to ("extra_controls" to "b"),
        "pref_show_volume_bar" to ("volume_slider" to "b"),
        "pref_song_info" to ("song_info" to "b"),
        "show_see_all_button" to ("see_all" to "b"),
        "pref_use_media_store_images" to ("mediastore_art" to "b"),
        "pref_gapless_playback" to ("gapless" to "b"),
        "pref_auto_play" to ("auto_play" to "b"),
        "pref_shuffle_mode" to ("keep_shuffle" to "b"),
        "pref_reduce_volume_on_focal_loss" to ("duck" to "b"),
        "pref_song_duration_filter" to ("min_duration" to "i"),
        "pref_song_duration_filter_max" to ("max_duration" to "i"),
    )

    /** [missing] collects the paths of songs the backup names that aren't on this device. */
    suspend fun restore(ctx: Context, bytes: ByteArray, parts: Set<BackupManager.Part>, missing: MutableSet<String>): Int {
        val files = entries(bytes)
        val db = files["database.json"]?.let(::JSONObject) ?: error("That file isn't a valid Oto Music backup")
        val app = App.instance
        val dao = app.db.dao()
        val songs = app.repository.library.value.all
        val byId = songs.associateBy { it.id }
        val byPath = songs.associateBy { it.path }
        val byName = songs.groupBy { it.fileName.lowercase() }.filterValues { it.size == 1 }.mapValues { it.value.first() }
        fun song(path: String?): Song? = path?.takeIf { it.isNotEmpty() }?.let {
            val found = byPath[it] ?: byName[it.substringAfterLast('/').lowercase()]
            if (found == null) missing += it
            found
        }
        var count = 0

        if (BackupManager.Part.PLAYLISTS in parts) {
            val songsOf = mutableMapOf<Long, MutableList<Pair<Int, String>>>()
            db.optJSONArray("playlistSongs").forEachObject { o ->
                songsOf.getOrPut(o.optLong("playlistId")) { mutableListOf() } += o.optInt("position") to o.optString("songPath")
            }
            // Merge into a playlist of the same name, so restoring twice doesn't duplicate it
            val before = dao.allPlaylists().sortedBy { it.id }.groupBy { it.name }.mapValues { ArrayDeque(it.value) }
            val favorites = dao.allFavorites().mapTo(HashSet()) { it.songId }
            val idMap = mutableMapOf<Long, Long>()
            db.optJSONArray("playlists").forEachObject { o ->
                val list = songsOf[o.optLong("id")].orEmpty().sortedBy { it.first }.mapNotNull { song(it.second) }
                if (o.optBoolean("isFavorite")) {
                    list.forEach { if (favorites.add(it.id)) dao.addFavorite(FavoriteEntity(it.id)); count++ }
                } else {
                    val name = o.optString("name").ifBlank { "Imported playlist" }
                    val id = before[name]?.removeFirstOrNull()?.id?.also { app.playlists.addMissing(it, list) } ?: app.playlists.create(name, list)
                    idMap[o.optLong("id")] = id
                    count++
                }
            }
            db.optJSONArray("pinned").forEachObject { o ->
                val key = o.optString("key")
                val pin = when (o.optString("kind")) {
                    "folder" -> PinnedEntity("folder", key)
                    "song" -> (key.toLongOrNull()?.let { byId[it] } ?: song(key))?.let { PinnedEntity("song", "${it.id}") }
                    "album" -> key.toLongOrNull()?.let { PinnedEntity("album", "$it") }
                    "artist" -> PinnedEntity("artist", key)
                    "playlist" -> key.toLongOrNull()?.let { idMap[it] }?.let { PinnedEntity("playlist", "$it") }
                    else -> null
                }
                pin?.let { dao.pin(it.copy(added = o.optLong("pinnedAt", System.currentTimeMillis()))); count++ }
            }
        }

        if (BackupManager.Part.HISTORY in parts) {
            val seen = dao.allEvents().map { it.songId to it.timestamp }.toHashSet()
            val events = ArrayList<PlayEvent>()
            db.optJSONArray("playEvents").forEachObject { o ->
                val s = song(o.optString("songPath")) ?: return@forEachObject
                val t = o.optLong("startedAt")
                count++
                if (seen.add(s.id to t)) events += PlayEvent(songId = s.id, timestamp = t, listenedMs = o.optLong("playedMs"))
            }
            dao.insertEvents(events)
        }

        if (BackupManager.Part.SETTINGS in parts) {
            val values = mutableMapOf<String, String>()
            var shuffle: Boolean? = null
            var repeat: Int? = null
            files["preferences.json"]?.let(::JSONObject)?.optJSONArray("entries").forEachObject { e ->
                val key = e.optString("key"); val v = e.optString("value")
                prefMap[key]?.let { (name, type) -> values[name] = "$type:$v" }
                when (key) {
                    "SHUFFLE_MODE_2" -> shuffle = !v.equals("NONE", true)
                    "REPEAT_MODE_2" -> repeat = when { v.contains("one", true) -> Player.REPEAT_MODE_ONE; v.contains("all", true) -> Player.REPEAT_MODE_ALL; else -> Player.REPEAT_MODE_OFF }
                }
            }
            if (values.isNotEmpty()) { app.settings.importAll(values); count += values.size }
            ctx.getSharedPreferences("queue", Context.MODE_PRIVATE).edit {
                shuffle?.let { putBoolean("shuffle", it) }
                repeat?.let { putInt("repeat", it) }
            }
        }
        return count
    }

    private inline fun JSONArray?.forEachObject(block: (JSONObject) -> Unit) {
        if (this == null) return
        for (i in 0 until length()) optJSONObject(i)?.let(block)
    }
}
