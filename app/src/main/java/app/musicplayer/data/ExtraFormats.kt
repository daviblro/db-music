package app.musicplayer.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import app.musicplayer.playback.decoder.NativeDecoder
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.id3.ID3v22Tag
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Tag
import org.jaudiotagger.tag.reference.GenreTypes
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * APE, WavPack and DSD files. Android's media scanner files them as generic data, so they never reach
 * MediaStore.Audio; the user picks folders instead (Storage Access Framework) and this walks them,
 * reading tags and length with the native decoder. Results are cached by document, size and date.
 */
object ExtraFormats {
    private const val CACHE = "extra_formats.json"
    private const val CACHE_VERSION = 2 // raise when what is read from a file changes

    private data class Entry(val size: Long, val modified: Long, val tags: List<String>, val durationMs: Long, val rate: Int)

    /**
     * [unreadable] gets every folder of [treeUris] that could not be read completely (permission gone, SD card out):
     * what is missing from the result may still be there. [legacy] gets the ids an earlier release gave to the songs found.
     */
    fun scan(
        context: Context, treeUris: List<String>, unreadable: MutableCollection<String> = mutableListOf(), legacy: MutableMap<Long, Long> = HashMap(),
    ): List<Song> {
        if (treeUris.isEmpty()) return emptyList()
        if (!NativeDecoder.available) { unreadable += treeUris; return emptyList() }
        val cacheFile = File(context.filesDir, CACHE)
        val cache = load(cacheFile)
        val seen = HashMap<String, Entry>()
        val out = ArrayList<Song>()
        treeUris.forEach { tree ->
            val complete = runCatching {
                val treeUri = tree.toUri()
                walk(context, treeUri, DocumentsContract.getTreeDocumentId(treeUri)) { docUri, docId, parentId, name, size, modified ->
                    val key = docUri.toString()
                    val e = cache[key]?.takeIf { it.size == size && it.modified == modified }
                        ?: NativeDecoder.open(context, docUri)?.use { d ->
                            val tags = (if (name.endsWith(".dsf", ignoreCase = true)) dsfTags(context, docUri) else null) ?: d.tags()
                            Entry(size, modified, tags, d.durationUs / 1000, d.sampleRate)
                        }
                        ?: return@walk
                    seen[key] = e
                    out += toSong(docUri, docId, parentId, name, e)
                }
            }.getOrDefault(false)
            if (!complete) {
                unreadable += tree
                // What was read from it before is kept for when it can be read again
                cache.forEach { (k, e) -> if (k.startsWith("$tree/document/")) seen.getOrPut(k) { e } }
            }
        }
        save(cacheFile, seen)
        // Folders can overlap: one entry per file, which also gets what was kept for the others
        val kept = LinkedHashMap<String, Song>()
        out.forEach { s -> legacy[legacyId(s.docUri)] = kept.getOrPut(s.path) { s }.id }
        return kept.values.toList()
    }

    /** False when this folder, or one inside it, could not be listed. */
    private fun walk(context: Context, tree: Uri, parentId: String, onFile: (Uri, String, String, String, Long, Long) -> Unit): Boolean {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        val dirs = ArrayList<String>()
        var complete = runCatching {
            // A null cursor is how a provider says the folder isn't there
            context.contentResolver.query(children, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) { dirs += id; continue }
                    if (name.substringAfterLast('.', "").lowercase() !in NativeDecoder.EXTENSIONS) continue
                    // One file that can't be read doesn't stop the others
                    runCatching { onFile(DocumentsContract.buildDocumentUriUsingTree(tree, id), id, parentId, name, c.getLong(3), c.getLong(4)) }
                }
                !c.extras.getBoolean(DocumentsContract.EXTRA_LOADING) && c.extras.getString(DocumentsContract.EXTRA_ERROR) == null
            } ?: false
        }.getOrDefault(false)
        dirs.forEach { if (!walk(context, tree, it, onFile)) complete = false }
        return complete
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
        return documentPath(tree.authority, docId)?.trimEnd('/')
    }

    /** Where a document is on the device; null when its provider's ids don't say. */
    internal fun documentPath(authority: String?, docId: String): String? = when {
        authority != "com.android.externalstorage.documents" -> docId.removePrefix("raw:").takeIf { it.startsWith("/storage/") }
        docId.startsWith("home:") -> pathFor("primary:Documents/" + docId.removePrefix("home:"))
        else -> pathFor(docId)
    }

    /** The id an earlier release gave a document: it was made from the address inside the granted folder. */
    fun legacyId(docUri: String): Long = stableId(docUri)

    private fun stableId(s: String): Long {
        var h = -0x340d631b7bdddcdbL  // FNV-1a 64
        for (ch in s) { h = h xor ch.code.toLong(); h *= 0x100000001b3L }
        return -((h ushr 1).coerceAtLeast(1))
    }

    /** DSF keeps an ID3v2 tag near the end of the file, which the native decoder doesn't read. */
    private fun dsfTags(context: Context, uri: Uri): List<String>? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd -> FileInputStream(pfd.fileDescriptor).channel.use { dsfTags(it) } }
    }.getOrNull()

    /** The same fields, in the same order, as [NativeDecoder.tags]; null when the file has no tag that can be read. */
    internal fun dsfTags(file: FileChannel): List<String>? = runCatching {
        val head = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
        file.read(head, 0)
        val at = head.getLong(20) // where the tag starts, 0 when there is none
        if (at < 28 || at >= file.size()) return null
        val b = ByteBuffer.allocate(minOf(file.size() - at, 16L shl 20).toInt())
        while (b.hasRemaining() && file.read(b, at + b.position()) > 0) Unit
        b.flip()
        if (b.get(0) != 'I'.code.toByte() || b.get(1) != 'D'.code.toByte() || b.get(2) != '3'.code.toByte()) return null
        val tag = when (b.get(3).toInt()) { 4 -> ID3v24Tag(b, "dsf"); 3 -> ID3v23Tag(b, "dsf"); 2 -> ID3v22Tag(b, "dsf"); else -> return null }
        listOf(
            FieldKey.TITLE, FieldKey.ARTIST, FieldKey.ALBUM, FieldKey.ALBUM_ARTIST,
            FieldKey.GENRE, FieldKey.YEAR, FieldKey.TRACK, FieldKey.DISC_NO,
        ).map { key ->
            val value = runCatching { tag.getFirst(key).trim() }.getOrDefault("")
            if (key == FieldKey.GENRE) genreName(value) else value
        }
    }.getOrNull()

    /** ID3 may give a genre as its number: "17" or "(17)". */
    private fun genreName(value: String) =
        Regex("""\(?(\d{1,3})\)?""").matchEntire(value)?.let { GenreTypes.getInstanceOf().getValueForId(it.groupValues[1].toInt()) } ?: value

    /** As MediaStore holds both in one number: disc 2, track 3 is 2003. */
    internal fun trackOf(track: String, disc: String): Int {
        fun number(s: String) = s.substringBefore('/').trim().toIntOrNull() ?: 0
        val d = number(disc)
        return if (d > 0) d * 1000 + number(track) % 1000 else number(track)
    }

    private fun toSong(uri: Uri, docId: String, parentId: String, name: String, e: Entry): Song {
        val t = e.tags + List(8) { "" }
        val title = t[0].ifBlank { name.substringBeforeLast('.') }
        val artist = t[1].ifBlank { "Unknown" }
        val album = t[2].ifBlank { "Unknown" }
        val albumArtist = t[3].ifBlank { artist }
        val ext = name.substringAfterLast('.').lowercase()
        return Song(
            // Not from the whole address: that names the granted folder too, and changes when another one is picked
            id = stableId("${uri.authority}/$docId"),
            title = title, artist = artist, album = album,
            albumId = stableId("album:${album.lowercase()}|${albumArtist.lowercase()}"),
            albumArtist = albumArtist,
            artistId = stableId("artist:${artist.lowercase()}"),
            duration = e.durationMs,
            track = trackOf(t[6], t[7]),
            year = t[5].take(4).toIntOrNull() ?: 0,
            path = documentPath(uri.authority, docId) ?: "/$parentId/$name",
            dateAdded = e.modified, dateModified = e.modified, size = e.size,
            mimeType = when (ext) { "ape" -> "audio/x-ape"; "wv" -> "audio/x-wavpack"; "dff" -> "audio/x-dff"; else -> "audio/x-dsf" },
            genre = t[4], composer = "",
            bitrate = if (e.durationMs > 0) (e.size * 8 / e.durationMs).toInt() * 1000 else 0,
            docUri = uri.toString(),
        )
    }

    private fun load(f: File): Map<String, Entry> = runCatching {
        val o = JSONObject(f.readText())
        o.keys().asSequence().filter { o.getJSONObject(it).optInt("v") == CACHE_VERSION }.associateWith { k ->
            val e = o.getJSONObject(k)
            val tags = e.getJSONArray("tags").let { a -> List(a.length()) { a.getString(it) } }
            Entry(e.getLong("size"), e.getLong("modified"), tags, e.getLong("duration"), e.optInt("rate"))
        }
    }.getOrDefault(emptyMap())

    private fun save(f: File, entries: Map<String, Entry>) {
        val o = JSONObject()
        entries.forEach { (k, e) ->
            o.put(k, JSONObject().put("v", CACHE_VERSION).put("size", e.size).put("modified", e.modified).put("duration", e.durationMs).put("rate", e.rate)
                .put("tags", org.json.JSONArray(e.tags)))
        }
        runCatching { f.writeText(o.toString()) }
    }
}
