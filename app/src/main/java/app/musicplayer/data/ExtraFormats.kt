package app.musicplayer.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.musicplayer.playback.decoder.NativeDecoder
import org.json.JSONObject
import java.io.File

/**
 * APE, WavPack and DSD files. Android's media scanner files them as generic data, so they never reach
 * MediaStore.Audio; the user picks folders instead (Storage Access Framework) and this walks them,
 * reading tags and length with the native decoder. Results are cached by document, size and date.
 */
object ExtraFormats {
    private const val CACHE = "extra_formats.json"

    private data class Entry(val size: Long, val modified: Long, val tags: List<String>, val durationMs: Long, val rate: Int)

    fun scan(context: Context, treeUris: List<String>): List<Song> {
        if (treeUris.isEmpty() || !NativeDecoder.available) return emptyList()
        val cacheFile = File(context.filesDir, CACHE)
        val cache = load(cacheFile)
        val seen = HashMap<String, Entry>()
        val out = ArrayList<Song>()
        treeUris.forEach { tree ->
            runCatching {
                val treeUri = tree.toUri()
                walk(context, treeUri, DocumentsContract.getTreeDocumentId(treeUri)) { docUri, docId, name, size, modified ->
                    val key = docUri.toString()
                    val e = cache[key]?.takeIf { it.size == size && it.modified == modified }
                        ?: NativeDecoder.open(context, docUri)?.use { d -> Entry(size, modified, d.tags(), d.durationUs / 1000, d.sampleRate) }
                        ?: return@walk
                    seen[key] = e
                    out += toSong(docUri, docId, name, e)
                }
            }
        }
        save(cacheFile, seen)
        return out
    }

    private fun walk(context: Context, tree: Uri, parentId: String, onFile: (Uri, String, String, Long, Long) -> Unit) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val dirs = ArrayList<String>()
        context.contentResolver.query(children, cols, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) { dirs += id; continue }
                if (name.substringAfterLast('.', "").lowercase() !in NativeDecoder.EXTENSIONS) continue
                onFile(DocumentsContract.buildDocumentUriUsingTree(tree, id), id, name, c.getLong(3), c.getLong(4))
            }
        }
        dirs.forEach { walk(context, tree, it, onFile) }
    }

    /** "primary:Music/a.ape" -> "/storage/emulated/0/Music/a.ape", other volumes -> "/storage/<id>/...". */
    fun pathFor(docId: String): String {
        val volume = docId.substringBefore(':')
        val rel = docId.substringAfter(':', docId)
        return if (volume == "primary") "/storage/emulated/0/$rel" else "/storage/$volume/$rel"
    }

    /** The path of a folder chosen in the system folder picker; null when it isn't a folder on the device's storage. */
    fun folderPath(tree: Uri): String? {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val path = when {
            tree.authority != "com.android.externalstorage.documents" -> docId.removePrefix("raw:").takeIf { it.startsWith("/storage/") }
            docId.startsWith("home:") -> pathFor("primary:Documents/" + docId.removePrefix("home:"))
            else -> pathFor(docId)
        }
        return path?.trimEnd('/')
    }

    private fun stableId(s: String): Long {
        var h = -0x340d631b7bdddcdbL  // FNV-1a 64
        for (ch in s) { h = h xor ch.code.toLong(); h *= 0x100000001b3L }
        return -((h ushr 1).coerceAtLeast(1))
    }

    private fun toSong(uri: Uri, docId: String, name: String, e: Entry): Song {
        val t = e.tags + List(7) { "" }
        val title = t[0].ifBlank { name.substringBeforeLast('.') }
        val artist = t[1].ifBlank { "Unknown" }
        val album = t[2].ifBlank { "Unknown" }
        val albumArtist = t[3].ifBlank { artist }
        val ext = name.substringAfterLast('.').lowercase()
        return Song(
            id = stableId(uri.toString()),
            title = title, artist = artist, album = album,
            albumId = stableId("album:${album.lowercase()}|${albumArtist.lowercase()}"),
            albumArtist = albumArtist,
            artistId = stableId("artist:${artist.lowercase()}"),
            duration = e.durationMs,
            track = t[6].substringBefore('/').trim().toIntOrNull() ?: 0,
            year = t[5].take(4).toIntOrNull() ?: 0,
            path = pathFor(docId),
            dateAdded = e.modified, dateModified = e.modified, size = e.size,
            mimeType = when (ext) { "ape" -> "audio/x-ape"; "wv" -> "audio/x-wavpack"; "dff" -> "audio/x-dff"; else -> "audio/x-dsf" },
            genre = t[4], composer = "",
            bitrate = if (e.durationMs > 0) (e.size * 8 / e.durationMs).toInt() * 1000 else 0,
            docUri = uri.toString(),
        )
    }

    private fun load(f: File): Map<String, Entry> = runCatching {
        val o = JSONObject(f.readText())
        o.keys().asSequence().associateWith { k ->
            val e = o.getJSONObject(k)
            val tags = e.getJSONArray("tags").let { a -> List(a.length()) { a.getString(it) } }
            Entry(e.getLong("size"), e.getLong("modified"), tags, e.getLong("duration"), e.optInt("rate"))
        }
    }.getOrDefault(emptyMap())

    private fun save(f: File, entries: Map<String, Entry>) {
        val o = JSONObject()
        entries.forEach { (k, e) ->
            o.put(k, JSONObject().put("size", e.size).put("modified", e.modified).put("duration", e.durationMs).put("rate", e.rate)
                .put("tags", org.json.JSONArray(e.tags)))
        }
        runCatching { f.writeText(o.toString()) }
    }
}
