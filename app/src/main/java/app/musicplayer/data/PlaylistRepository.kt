package app.musicplayer.data

import android.content.Context
import android.net.Uri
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

    private val syncLock = Mutex()

    init {
        // Folder-following playlists: whenever the library is rescanned (songs added, removed, moved or
        // edited) or a link changes, bring each linked playlist in step with its folder.
        scope.launch {
            combine(dao.playlistFolders(), repo.library) { links, lib -> links to lib }.collect { (links, lib) ->
                if (lib.loaded && lib.songs.isNotEmpty()) links.forEach { syncFolder(it, lib) }
            }
        }
    }

    /**
     * Keeps the songs still in the folder in their current order, drops the ones that left it and
     * appends new ones (by file path). Songs added by hand from elsewhere are not kept: the folder decides.
     * Returns whether anything changed.
     */
    private suspend fun syncFolder(link: PlaylistFolderEntity, lib: Library): Boolean = syncLock.withLock {
        val inFolder = lib.songs.filter { inFolder(it, link.path, link.subfolders) }.sortedBy { it.path.lowercase() }
        val ids = inFolder.mapTo(LinkedHashSet()) { it.id }
        val current = dao.playlistSongIds(link.playlistId)
        val kept = current.filter { it in ids }.distinct()
        val target = kept + inFolder.map { it.id }.filterNot { it in kept.toSet() }
        if (target != current) setSongs(link.playlistId, target)
        target != current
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
    suspend fun follow(id: Long, path: String, subfolders: Boolean) = dao.setPlaylistFolder(PlaylistFolderEntity(id, path.trimEnd('/'), subfolders))

    /** Stops following; the songs it has now stay. */
    suspend fun unfollow(id: Long) = dao.clearPlaylistFolder(id)

    suspend fun folderOf(id: Long): PlaylistFolderEntity? = dao.playlistFolder(id)

    companion object {
        fun inFolder(s: Song, path: String, subfolders: Boolean): Boolean =
            s.folder == path || (subfolders && s.folder.startsWith("$path/"))

        fun folderName(path: String): String =
            if (path == "/storage/emulated/0") "Internal storage" else path.substringAfterLast('/')

        /**
         * Which playlist each folder becomes: the one already following it, else one with the folder's name, else a
         * new one. A playlist of the same name that follows another folder still holding songs is left alone, and the
         * new one gets the parent folder in its name ("Live (Artist)").
         */
        fun planFolders(paths: List<String>, playlists: List<Playlist>, lib: Library): List<FolderPlan> {
            val used = HashSet<Long>()
            val names = playlists.mapTo(HashSet()) { it.name.trim().lowercase() }
            fun inUse(p: Playlist) = p.folder != null && (p.folder in paths || lib.songs.any { inFolder(it, p.folder, p.subfolders) })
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
    suspend fun add(id: Long, songs: List<Song>, allowDuplicates: Boolean = false): List<Song> {
        val existing = dao.playlistSongIds(id)
        val dupes = songs.filter { it.id in existing }
        val toAdd = if (allowDuplicates) songs else songs.filterNot { it.id in existing }
        dao.insertPlaylistSongs(toAdd.mapIndexed { i, s -> PlaylistSongEntity(id, existing.size + i, s.id) })
        return dupes
    }

    suspend fun setSongs(id: Long, ids: List<Long>) {
        dao.clearPlaylist(id)
        dao.insertPlaylistSongs(ids.mapIndexed { i, s -> PlaylistSongEntity(id, i, s) })
    }

    suspend fun remove(id: Long, songId: Long) = setSongs(id, dao.playlistSongIds(id).filter { it != songId })

    suspend fun move(id: Long, from: Int, to: Int) {
        val ids = dao.playlistSongIds(id).toMutableList()
        if (from !in ids.indices || to !in ids.indices) return
        ids.add(to, ids.removeAt(from))
        setSongs(id, ids)
    }

    suspend fun removeDuplicates(id: Long) = setSongs(id, dao.playlistSongIds(id).distinct())

    suspend fun rename(id: Long, name: String) = dao.renamePlaylist(id, name)

    suspend fun delete(id: Long) { dao.clearPlaylistFolder(id); dao.clearPlaylist(id); dao.deletePlaylist(id) }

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

    /** Copies a MediaStore playlist into the app's playlists. Returns the new id and the number of missing songs. */
    suspend fun importExternal(e: External, lib: Library): Pair<Long, Int> = withContext(Dispatchers.IO) {
        val members = runCatching { externalMembers(e.id) }.getOrDefault(emptyList())
        val songs = members.mapNotNull { lib.byId[it] }
        create(e.name, songs) to (members.size - songs.size)
    }

    /** Imports an .m3u/.m3u8 file, matching entries against library paths / file names. */
    suspend fun importM3u(uri: Uri, lib: Library): Pair<Long, Int>? = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@withContext null
        val name = displayName(uri)?.substringBeforeLast('.')?.trim()?.takeIf { it.isNotEmpty() } ?: "Imported playlist"
        val entries = text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        val byPath = lib.songs.associateBy { it.path }
        val byName = lib.songs.associateBy { it.fileName.lowercase() }
        val matched = entries.mapNotNull { e -> byPath[e] ?: byName[e.replace('\\', '/').substringAfterLast('/').lowercase()] }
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
        context.contentResolver.openOutputStream(target)?.bufferedWriter()?.use { w ->
            w.write("#EXTM3U\n")
            p.songs.forEach { s -> w.write("#EXTINF:${s.duration / 1000},${s.artist} - ${s.title}\n${s.path}\n") }
        }
    }
}
