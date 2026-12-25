package app.musicplayer.data

import app.musicplayer.BuildConfig
import app.musicplayer.ui.player.LyricsFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Tag and cover lookups for the tag editor and albums ("Tags & covers"). */
object OnlineMetadata {
    enum class Source(val title: String) { MUSICBRAINZ("MusicBrainz"), DEEZER("Deezer"), ITUNES("iTunes") }

    /** One candidate set of tags. Empty strings are fields the source does not provide. */
    data class TagMatch(
        val title: String, val artist: String, val album: String, val albumArtist: String = "",
        val year: String = "", val track: String = "", val trackTotal: String = "", val disc: String = "",
        val genre: String = "", val coverUrl: String = "", val source: Source, val detailId: String = "",
    ) {
        /** Values keyed by the tag editor's field labels (see TagWriter.FIELDS). */
        fun fields(): Map<String, String> = linkedMapOf(
            "Title" to title, "Artist" to artist, "Album" to album, "Album artist" to albumArtist, "Genre" to genre,
            "Year" to year, "Track number" to track, "Track total" to trackTotal, "Disc number" to disc,
        ).filterValues { it.isNotBlank() }
    }

    data class Cover(val thumbUrl: String, val imageUrl: String, val label: String)

    /** A lyrics result from LRCLIB. Any of the texts may be empty. */
    data class LyricsMatch(val title: String, val artist: String, val album: String, val durationSec: Int, val plain: String, val synced: String, val wordSynced: String)

    /** Searches LRCLIB (lrclib.net), a free and open lyrics database with plain lyrics and ones timed by line or by word. */
    suspend fun searchLyrics(title: String, artist: String): List<LyricsMatch> = withContext(Dispatchers.IO) {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().apply {
            if (artist.isNotBlank() && artist != "Unknown") { addQueryParameter("track_name", title); addQueryParameter("artist_name", artist) }
            else addQueryParameter("q", title)
        }.build().toString()
        val arr = JSONArray(getJson(url) ?: return@withContext emptyList())
        (0 until arr.length()).map { arr.getJSONObject(it) }.map { o ->
            LyricsMatch(o.optString("trackName"), o.optString("artistName"), o.optString("albumName"), o.optDouble("duration", 0.0).toInt(),
                if (o.isNull("plainLyrics")) "" else o.optString("plainLyrics"), if (o.isNull("syncedLyrics")) "" else o.optString("syncedLyrics"),
                if (o.optBoolean("hasWordSync")) LyricsFile.toWordSyncedLrc(o.optString("lyricsfile")).orEmpty() else "")
        }.filter { it.plain.isNotBlank() || it.synced.isNotBlank() || it.wordSynced.isNotBlank() }
    }

    private val userAgent = "OwnMusic/${BuildConfig.VERSION_NAME} ( https://github.com/${BuildConfig.UPDATE_REPO} )"
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    private fun getJson(url: String): String? {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).header("Accept", "application/json").build()
        // MusicBrainz answers 503 above one request per second: wait and try again.
        repeat(3) { attempt ->
            http.newCall(req).execute().use { r ->
                if (r.code == 404) return null
                if (r.code == 503 && attempt < 2) { Thread.sleep(1100L * (attempt + 1)); return@use }
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                return r.body.string()
            }
        }
        throw IOException("HTTP 503")
    }

    fun download(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return r.body.bytes()
        }
    }

    /** Throws IOException when the source cannot be reached. */
    suspend fun searchTags(query: String, source: Source): List<TagMatch> = withContext(Dispatchers.IO) {
        when (source) {
            Source.MUSICBRAINZ -> musicBrainz(query)
            Source.DEEZER -> deezer(query)
            Source.ITUNES -> itunes(query)
        }
    }

    /** Fills in what a search result leaves out (Deezer needs a second request for track and album details). */
    suspend fun details(m: TagMatch): TagMatch = withContext(Dispatchers.IO) {
        if (m.source != Source.DEEZER || m.detailId.isEmpty()) return@withContext m
        runCatching {
            val t = JSONObject(getJson("https://api.deezer.com/track/${m.detailId}") ?: return@runCatching m)
            val albumId = t.optJSONObject("album")?.optLong("id") ?: 0
            val a = if (albumId > 0) getJson("https://api.deezer.com/album/$albumId")?.let(::JSONObject) else null
            m.copy(
                track = t.optInt("track_position").takeIf { it > 0 }?.toString() ?: m.track,
                disc = t.optInt("disk_number").takeIf { it > 0 }?.toString() ?: m.disc,
                year = t.optString("release_date").take(4).ifBlank { a?.optString("release_date")?.take(4).orEmpty() },
                albumArtist = a?.optJSONObject("artist")?.optString("name").orEmpty().ifBlank { m.albumArtist },
                trackTotal = a?.optInt("nb_tracks")?.takeIf { it > 0 }?.toString() ?: m.trackTotal,
                genre = a?.optJSONObject("genres")?.optJSONArray("data")?.optJSONObject(0)?.optString("name").orEmpty(),
            )
        }.getOrDefault(m)
    }

    private fun musicBrainz(query: String): List<TagMatch> {
        val url = "https://musicbrainz.org/ws/2/recording".toHttpUrl().newBuilder()
            .addQueryParameter("query", query).addQueryParameter("fmt", "json").addQueryParameter("limit", "20").build().toString()
        val recs = JSONObject(getJson(url) ?: return emptyList()).optJSONArray("recordings") ?: return emptyList()
        val out = ArrayList<TagMatch>()
        for (i in 0 until recs.length()) {
            val r = recs.getJSONObject(i)
            val artist = credit(r.optJSONArray("artist-credit"))
            val releases = r.optJSONArray("releases")
            val rel = releases?.optJSONObject(0)
            val medium = rel?.optJSONArray("media")?.optJSONObject(0)
            out += TagMatch(
                title = r.optString("title"), artist = artist,
                album = rel?.optString("title").orEmpty(),
                albumArtist = credit(rel?.optJSONArray("artist-credit")).ifBlank { artist },
                year = (rel?.optString("date") ?: r.optString("first-release-date")).take(4),
                track = medium?.optJSONArray("track")?.optJSONObject(0)?.optString("number").orEmpty(),
                trackTotal = medium?.optInt("track-count")?.takeIf { it > 0 }?.toString().orEmpty(),
                disc = medium?.optInt("position")?.takeIf { it > 0 }?.toString().orEmpty(),
                genre = r.optJSONArray("tags")?.optJSONObject(0)?.optString("name").orEmpty(),
                source = Source.MUSICBRAINZ,
            )
        }
        return out
    }

    private fun credit(a: JSONArray?): String {
        if (a == null) return ""
        val sb = StringBuilder()
        for (i in 0 until a.length()) {
            val c = a.getJSONObject(i)
            sb.append(c.optString("name").ifBlank { c.optJSONObject("artist")?.optString("name").orEmpty() }).append(c.optString("joinphrase"))
        }
        return sb.toString().trim()
    }

    private fun deezer(query: String): List<TagMatch> {
        val url = "https://api.deezer.com/search".toHttpUrl().newBuilder().addQueryParameter("q", query).addQueryParameter("limit", "20").build().toString()
        val data = JSONObject(getJson(url) ?: return emptyList()).optJSONArray("data") ?: return emptyList()
        return List(data.length()) { i ->
            val t = data.getJSONObject(i)
            val album = t.optJSONObject("album")
            TagMatch(
                title = t.optString("title"), artist = t.optJSONObject("artist")?.optString("name").orEmpty(),
                album = album?.optString("title").orEmpty(), coverUrl = album?.optString("cover_xl").orEmpty(),
                source = Source.DEEZER, detailId = t.optLong("id").toString(),
            )
        }
    }

    private fun itunes(query: String): List<TagMatch> {
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder().addQueryParameter("term", query)
            .addQueryParameter("entity", "song").addQueryParameter("limit", "20").build().toString()
        val res = JSONObject(getJson(url) ?: return emptyList()).optJSONArray("results") ?: return emptyList()
        return List(res.length()) { i ->
            val t = res.getJSONObject(i)
            fun n(k: String) = t.optInt(k).takeIf { it > 0 }?.toString().orEmpty()
            TagMatch(
                title = t.optString("trackName"), artist = t.optString("artistName"), album = t.optString("collectionName"),
                albumArtist = t.optString("collectionArtistName").ifBlank { t.optString("artistName") },
                year = t.optString("releaseDate").take(4), track = n("trackNumber"), trackTotal = n("trackCount"), disc = n("discNumber"),
                genre = t.optString("primaryGenreName"), coverUrl = t.optString("artworkUrl100").replace("100x100", "600x600"),
                source = Source.ITUNES,
            )
        }
    }

    /** Front covers from the MusicBrainz Cover Art Archive for releases matching the album and artist. */
    suspend fun searchCovers(album: String, artist: String): List<Cover> = withContext(Dispatchers.IO) {
        fun esc(s: String) = s.replace(Regex("""([+\-!(){}\[\]^"~*?:\\/]|&&|\|\|)"""), "\\\\$1")
        val q = buildString {
            append("release:\"").append(esc(album)).append('"')
            if (artist.isNotBlank() && !artist.equals("Unknown", true)) append(" AND artist:\"").append(esc(artist)).append('"')
        }
        val url = "https://musicbrainz.org/ws/2/release".toHttpUrl().newBuilder()
            .addQueryParameter("query", q).addQueryParameter("fmt", "json").addQueryParameter("limit", "12").build().toString()
        val releases = JSONObject(getJson(url) ?: return@withContext emptyList()).optJSONArray("releases") ?: return@withContext emptyList()
        val list = List(releases.length()) { releases.getJSONObject(it) }
        coroutineScope {
            list.map { r ->
                async {
                    runCatching {
                        val json = getJson("https://coverartarchive.org/release/${r.getString("id")}") ?: return@runCatching null
                        val images = JSONObject(json).optJSONArray("images") ?: return@runCatching null
                        val front = (0 until images.length()).map { images.getJSONObject(it) }.firstOrNull { it.optBoolean("front") }
                            ?: return@runCatching null
                        val th = front.optJSONObject("thumbnails")
                        val label = listOf(r.optString("title"), r.optString("date").take(4), r.optString("country")).filter { it.isNotBlank() }.joinToString(" · ")
                        fun secure(u: String) = u.replaceFirst("http://", "https://")
                        Cover(
                            thumbUrl = secure(th?.optString("250")?.ifBlank { null } ?: th?.optString("small") ?: front.getString("image")),
                            imageUrl = secure(th?.optString("500")?.ifBlank { null } ?: th?.optString("large")?.ifBlank { null } ?: front.getString("image")),
                            label = label,
                        )
                    }
                }
            }.awaitAll().also { found ->
                // Releases without art are normal; only when not one could be asked is it the connection
                if (found.isNotEmpty() && found.all { it.isFailure }) throw IOException("Cover Art Archive unreachable", found.first().exceptionOrNull())
            }.mapNotNull { it.getOrNull() }.distinctBy { it.imageUrl }
        }
    }
}
