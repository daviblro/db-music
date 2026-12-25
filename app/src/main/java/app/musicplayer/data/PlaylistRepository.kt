package app.musicplayer.data

import android.content.Context
import android.net.Uri
import android.os.Environment
import app.musicplayer.data.db.MusicDao
import app.musicplayer.data.db.PlaylistEntity
import app.musicplayer.data.db.PlaylistFolderEntity
import app.musicplayer.data.db.PlaylistSongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

class PlaylistRepository(
    private val context: Context,
    private val dao: MusicDao,
    repo: MediaRepository,
    scope: CoroutineScope,
) {
    val playlists: StateFlow<List<Playlist>> = combine(dao.playlists(), dao.playlistSongs(), dao.playlistFolders(), repo.library) { pls, songs, links, lib ->
        val bySongs = songs.groupBy { it.playlistId }
        val linkOf = links.associateBy { it.playlistId }
        pls.map { p ->
            val link = linkOf[p.id]
            Playlist(p.id, p.name, bySongs[p.id].orEmpty().sortedBy { it.position }.mapNotNull { lib.byId[it.songId] }, p.created,
                link?.path, link?.subfolders ?: true)
        }
    }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /** One change at a time, each saved whole: two quick edits, or the app being killed, must not lose songs. */
    private val writes = repo.writeLock

    init {
        // Folder-following playlists: whenever the library is rescanned (songs added, removed, moved or
        // edited) or a link changes, bring each linked playlist in step with its folder.
        scope.launch {
            combine(dao.playlistFolders(), repo.library) { links, lib -> links to lib }.collect { (links, lib) ->
                if (lib.loaded) links.forEach { syncFolder(it, lib) }
            }
        }
    }

    /**
     * Brings the playlist in step with its folder, see [folderSongs]. Goes by every song found, so hiding songs or
     * changing the length limits takes nothing out. Returns whether anything changed.
     */
    private suspend fun syncFolder(link: PlaylistFolderEntity, lib: Library): Boolean {
        val inFolder = lib.all.filter { inFolder(it, link.path, link.subfolders) }.sortedBy { it.path.lowercase() }.map { it.id }
        // A folder that is gone (renamed, card out, or a path that never was one) says nothing about what to keep
        if (inFolder.isEmpty() && !File(link.path).isDirectory) return false
        val present = lib.all.mapTo(HashSet()) { it.id }
        return edit(link.playlistId) { folderSongs(it, inFolder, present) }
    }

    /** What turning a folder into a playlist does: updates [playlistId], or creates [name] when it is null. */
    data class FolderPlan(val path: String, val name: String, val playlistId: Long?, val subfolders: Boolean)

    data class FolderResult(val created: Int, val updated: Int, val unchanged: Int)

    private val turnLock = Mutex()

    /** Turns each folder (with its subfolders) into a playlist that follows it. See [planFolders] for which playlists are reused. */
    suspend fun turnIntoPlaylists(paths: List<String>, lib: Library): FolderResult = turnLock.withLock {
        val links = dao.playlistFolders().first().associateBy { it.playlistId }
        val existing = dao.allPlaylists().map { p -> Playlist(p.id, p.name, emptyList(), p.created, links[p.id]?.path, links[p.id]?.subfolders ?: true) }
        var created = 0; var updated = 0; var unchanged = 0
        planFolders(paths, existing, lib).forEach { plan ->
            val id = plan.playlistId ?: create(plan.name)
            val link = PlaylistFolderEntity(id, plan.path, plan.subfolders)
            val linked = links[id] == link
            val changed = syncFolder(link, lib)
            if (!linked) dao.setPlaylistFolder(link)
            when { plan.playlistId == null -> created++; changed || !linked -> updated++; else -> unchanged++ }
        }
        FolderResult(created, updated, unchanged)
    }

    /** Makes the playlist follow [path]; its songs become the folder's songs right away. */
    suspend fun follow(id: Long, path: String, subfolders: Boolean) {
        val folder = path.trimEnd('/')
        if (folder.isNotEmpty()) dao.setPlaylistFolder(PlaylistFolderEntity(id, folder, subfolders))
    }

    /** Stops following; the songs it has now stay. */
    suspend fun unfollow(id: Long) = dao.clearPlaylistFolder(id)

    suspend fun folderOf(id: Long): PlaylistFolderEntity? = dao.playlistFolder(id)

    companion object {
        fun inFolder(s: Song, path: String, subfolders: Boolean): Boolean =
            s.folder == path || (subfolders && s.folder.startsWith("$path/"))

        fun folderName(path: String): String =
            if (path == "/storage/emulated/0") "Internal storage" else path.substringAfterLast('/')

        /**
         * A folder playlist's songs: those still in the folder, in their order, then the folder's new ones. A song is
         * dropped only when it is known to be elsewhere ([present] but not [inFolder]): one that can't be found
         * right now keeps its place.
         */
        fun folderSongs(current: List<Long>, inFolder: List<Long>, present: Set<Long>): List<Long> {
            val wanted = inFolder.toHashSet()
            val kept = current.filter { it in wanted || it !in present }.distinct()
            val keptSet = kept.toHashSet()
            return kept + inFolder.filterNot { it in keptSet }
        }

        /** [ids] without [songId]: every copy, or only the [occurrence]th one (0 is the first). */
        fun without(ids: List<Long>, songId: Long, occurrence: Int?): List<Long> {
            var seen = 0
            return ids.filterNot { it == songId && (occurrence == null || seen++ == occurrence) }
        }

        /** What [wanted] has that [current] doesn't, counting copies, in the order of [wanted]. */
        fun missingFrom(current: List<Long>, wanted: List<Long>): List<Long> {
            val have = current.groupingBy { it }.eachCount().toMutableMap()
            return wanted.filter { id ->
                val n = have[id] ?: 0
                if (n > 0) have[id] = n - 1
                n == 0
            }
        }

        const val MAX_M3U_BYTES = 4 * 1024 * 1024

        /** The text of a playlist file: UTF-8, else Windows-1252. Null when it is too big or isn't text. */
        fun readM3u(input: InputStream): String? {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_M3U_BYTES) return null
            }
            var bytes = out.toByteArray()
            if (bytes.any { it == 0.toByte() }) return null
            if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes = bytes.copyOfRange(3, bytes.size)
            val utf8 = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            return runCatching { utf8.decode(ByteBuffer.wrap(bytes)).toString() }.getOrElse { String(bytes, Charset.forName("windows-1252")) }
        }

        /**
         * The song each playlist entry means: the one at that path, else the one whose path ends like the entry's (a
         * relative path, or one from another device), else the only one with that file name. Null when unsure.
         */
        fun matchEntries(entries: List<String>, songs: List<Song>): List<Song?> {
            val byPath = songs.associateBy { it.path }
            val byPathIgnoringCase = songs.associateBy { it.path.lowercase() }
            val byName = songs.groupBy { it.fileName.lowercase() }
            return entries.map { entry ->
                val path = entry.replace('\\', '/')
                byPath[path] ?: byPathIgnoringCase[path.lowercase()] ?: run {
                    val parts = path.lowercase().split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
                    val named = parts.lastOrNull()?.let(byName::get) ?: return@run null
                    for (n in parts.size downTo 2) {
                        val tail = "/" + parts.takeLast(n).joinToString("/")
                        val hits = named.filter { it.path.lowercase().endsWith(tail) }
                        if (hits.isNotEmpty()) return@run hits.singleOrNull()
                    }
                    named.singleOrNull()
                }
            }
        }

        // A card that is out: its folder isn't empty, it just can't be seen
        private fun isAway(path: String): Boolean {
            val state = runCatching { Environment.getExternalStorageState(File(path)) }.getOrNull() ?: return false
            return state != Environment.MEDIA_MOUNTED && state != Environment.MEDIA_MOUNTED_READ_ONLY
        }

        /**
         * Which playlist each folder becomes: the one already following it, else one with the folder's name, else a
         * new one. A playlist of the same name that follows another folder still holding songs is left alone, and the
         * new one gets the parent folder in its name ("Live (Artist)").
         */
        fun planFolders(paths: List<String>, playlists: List<Playlist>, lib: Library): List<FolderPlan> {
            val used = HashSet<Long>()
            val names = playlists.mapTo(HashSet()) { it.name.trim().lowercase() }
            fun inUse(p: Playlist) = p.folder != null && (p.folder in paths || isAway(p.folder) || lib.all.any { inFolder(it, p.folder, p.subfolders) })
            return paths.map { it.trimEnd('/') }.distinct().map { path ->
                val name = folderName(path)
                val same = playlists.filter { it.id !in used && it.name.trim().equals(name, true) && !inUse(it) }
                val reuse = playlists.firstOrNull { it.folder == path } ?: same.firstOrNull { it.folder == null } ?: same.firstOrNull()
                if (reuse != null) {
                    used += reuse.id
                    FolderPlan(path, reuse.name, reuse.id, if (reuse.folder == path) reuse.subfolders else true)
                } else {
                    val withParent = "$name (${folderName(path.substringBeforeLast('/'))})"
                    val free = (sequenceOf(name, withParent) + generateSequence(2) { it + 1 }.map { "$withParent $it" }).first { it.lowercase() !in names }
                    names += free.lowercase()
                    FolderPlan(path, free, null, true)
                }
            }
        }

        /** Playlists that would lose songs from outside the folder they are about to follow. */
        fun losingSongs(plans: List<FolderPlan>, playlists: List<Playlist>): List<Playlist> = plans.mapNotNull { plan ->
            playlists.firstOrNull { it.id == plan.playlistId }?.takeIf { p -> p.songs.any { !inFolder(it, plan.path, plan.subfolders) } }
        }

        /** Every folder holding songs, plus their parents (for "include subfolders"), under the storage roots. */
        fun folderChoices(lib: Library): List<String> {
            val out = sortedSetOf<String>()
            lib.songs.map { it.folder }.distinct().forEach { f ->
                var p = f
                while (p.isNotEmpty() && p.count { it == '/' } > 3) { out += p; p = p.substringBeforeLast('/', "") }
                if (p.isNotEmpty()) out += p
            }
            return out.toList()
        }
    }

    suspend fun create(name: String, songs: List<Song> = emptyList()): Long {
        val id = dao.insertPlaylist(PlaylistEntity(name = name))
        if (songs.isNotEmpty()) add(id, songs)
        return id
    }

    /** Adds songs, returning those that were already present (and skipped). */
    suspend fun add(id: Long, songs: List<Song>, allowDuplicates: Boolean = false): List<Song> = writes.withLock {
        val existing = dao.playlistSongIds(id)
        val have = existing.toHashSet()
        val dupes = songs.filter { it.id in have }
        val toAdd = if (allowDuplicates) songs else songs.filterNot { it.id in have }
        dao.insertPlaylistSongs(toAdd.mapIndexed { i, s -> PlaylistSongEntity(id, existing.size + i, s.id) })
        dupes
    }

    /** Adds what of [songs] isn't there yet, so that restoring the same backup twice adds nothing. */
    suspend fun addMissing(id: Long, songs: List<Song>) = edit(id) { ids -> ids + missingFrom(ids, songs.map { it.id }) }

    private suspend fun edit(id: Long, change: (List<Long>) -> List<Long>): Boolean = writes.withLock {
        val current = dao.playlistSongIds(id)
        val next = change(current)
        if (next != current) dao.replacePlaylistSongs(id, next.mapIndexed { i, s -> PlaylistSongEntity(id, i, s) })
        next != current
    }

    suspend fun setSongs(id: Long, ids: List<Long>) = edit(id) { ids }

    /** Puts the songs on screen in the order [shown]; ones the library hides right now (blacklist, SD card out) go last instead of away. */
    suspend fun reorder(id: Long, shown: List<Long>) = edit(id) { ids -> val s = shown.toHashSet(); shown + ids.filterNot { it in s } }

    /** Takes the song out: every copy of it, or only the [occurrence]th (0 is the first). */
    suspend fun remove(id: Long, songId: Long, occurrence: Int? = null) = edit(id) { without(it, songId, occurrence) }

    suspend fun move(id: Long, from: Int, to: Int) = edit(id) { ids ->
        if (from !in ids.indices || to !in ids.indices) ids else ids.toMutableList().apply { add(to, removeAt(from)) }
    }

    suspend fun removeDuplicates(id: Long) = edit(id) { it.distinct() }

    suspend fun rename(id: Long, name: String) = dao.renamePlaylist(id, name)

    suspend fun delete(id: Long) = dao.removePlaylist(id)

    data class External(val id: Long, val name: String, val count: Int)

    /** Playlists other apps saved in MediaStore ("External playlist"). */
    @Suppress("DEPRECATION")
    suspend fun externalPlaylists(): List<External> = withContext(Dispatchers.IO) {
        runCatching {
            val out = mutableListOf<External>()
            context.contentResolver.query(android.provider.MediaStore.Audio.Playlists.EXTERNAL_CONTENT_URI,
                arrayOf(android.provider.MediaStore.Audio.Playlists._ID, android.provider.MediaStore.Audio.Playlists.NAME), null, null,
                android.provider.MediaStore.Audio.Playlists.NAME)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    out += External(id, c.getString(1) ?: "Playlist", externalMembers(id).size)
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    @Suppress("DEPRECATION")
    private fun externalMembers(id: Long): List<Long> {
        val ids = mutableListOf<Long>()
        context.contentResolver.query(android.provider.MediaStore.Audio.Playlists.Members.getContentUri("external", id),
            arrayOf(android.provider.MediaStore.Audio.Playlists.Members.AUDIO_ID), null, null,
            android.provider.MediaStore.Audio.Playlists.Members.PLAY_ORDER)?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
        return ids
    }

    /**
     * Copies a MediaStore playlist into the app's playlists. Returns the new id and the number of missing songs.
     * When it can't be read or none of its songs are in the library, nothing is created and the id is -1.
     */
    suspend fun importExternal(e: External, lib: Library): Pair<Long, Int> = withContext(Dispatchers.IO) {
        val members = runCatching { externalMembers(e.id) }.getOrNull()
        val songs = members.orEmpty().mapNotNull { lib.byId[it] }
        if (songs.isEmpty()) -1L to (members?.size ?: e.count)
        else create(e.name, songs) to (members.orEmpty().size - songs.size)
    }

    /** Imports an .m3u/.m3u8 file, matching its entries against the library. Null when it can't be read. */
    suspend fun importM3u(uri: Uri, lib: Library): Pair<Long, Int>? = withContext(Dispatchers.IO) {
        val text = runCatching { context.contentResolver.openInputStream(uri)?.use { readM3u(it) } }.getOrNull() ?: return@withContext null
        val name = displayName(uri)?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() } ?: "Imported playlist"
        val entries = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val matched = matchEntries(entries, lib.songs).filterNotNull()
        val id = create(name, matched)
        id to (entries.size - matched.size)
    }

    /** The file's name as the provider reports it; a document URI's last segment is often an id such as "msf:1234". */
    private fun displayName(uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')

    suspend fun exportM3u(p: Playlist, target: Uri) = withContext(Dispatchers.IO) {
        // "wt": writing over a longer file must not leave its end behind
        context.contentResolver.openOutputStream(target, "wt")?.bufferedWriter()?.use { w ->
            w.write("#EXTM3U\n")
            p.songs.forEach { s -> w.write("#EXTINF:${s.duration / 1000},${s.artist} - ${s.title}\n${s.path}\n") }
        }
    }
}
