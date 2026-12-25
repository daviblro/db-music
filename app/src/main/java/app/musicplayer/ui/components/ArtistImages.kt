package app.musicplayer.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.core.content.edit
import app.musicplayer.App
import coil3.SingletonImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer

/** Whether Deezer's [found] is the artist asked for: its search is fuzzy, and the first hit can be anyone. */
internal fun sameArtist(found: String, asked: String): Boolean {
    fun plain(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "").lowercase().trim()
        .removePrefix("the ").replace("&", "and").filter { it.isLetterOrDigit() }
    val name = plain(found)
    // Names that are all symbols, such as "!!!"
    return if (name.isEmpty()) found.trim().equals(asked.trim(), true) else name == plain(asked)
}

/**
 * Artist metadata download ("Auto download metadata (artist images, artist bio etc)").
 * Images come from Deezer's public search API, biographies from Wikipedia summaries.
 * Results (including misses) are cached in shared preferences.
 */
object ArtistImages {
    private val prefs by lazy { App.instance.getSharedPreferences("artist_meta", Context.MODE_PRIVATE) }
    private val memory = HashMap<String, String?>()
    private val gate = Semaphore(3)

    private fun allowed(): Boolean {
        return when (App.instance.settings.state.value.autoDownloadMeta) {
            2 -> false
            1 -> {
                val cm = App.instance.getSystemService(ConnectivityManager::class.java)
                cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
            }
            else -> true
        }
    }

    /** The body, "" when there is no such page, null when it couldn't be asked. */
    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000
            c.setRequestProperty("User-Agent", "OwnMusic/${app.musicplayer.BuildConfig.VERSION_NAME} (Android)")
            if (c.responseCode == 404) "" else c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }.getOrNull()

    /** The image loader would still download a known picture, so "Never" and "Only Wifi" apply to it unless it has it. */
    private suspend fun usable(url: String) = allowed() || withContext(Dispatchers.IO) {
        SingletonImageLoader.get(App.instance).diskCache?.openSnapshot(url)?.use { true } == true
    }

    suspend fun fetchImage(name: String): String? {
        if (name.isBlank() || name == "Unknown") return null
        val key = "img:" + name.lowercase()
        memory[key]?.let { return it.takeIf { url -> usable(url) } }
        if (prefs.contains(key)) return prefs.getString(key, null)?.ifEmpty { null }.also { memory[key] = it }?.takeIf { usable(it) }
        if (!allowed()) return null
        val url = gate.withPermit {
            withContext(Dispatchers.IO) {
                val json = get("https://api.deezer.com/search/artist?limit=5&q=" + URLEncoder.encode(name, "UTF-8")) ?: return@withContext null
                runCatching {
                    val arr = JSONObject(json).getJSONArray("data")
                    val hit = (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { sameArtist(it.optString("name"), name) }
                    hit?.optString("picture_xl")?.takeUnless { it.contains("/artist//") }.orEmpty()
                }.getOrNull()
            }
        } ?: return null
        prefs.edit { putString(key, url) }
        memory[key] = url.ifEmpty { null }
        return url.ifEmpty { null }
    }

    suspend fun fetchBio(name: String): String? {
        val key = "bio:" + name.lowercase()
        if (prefs.contains(key)) return prefs.getString(key, null)?.ifEmpty { null }
        if (!allowed()) return null
        val bio = withContext(Dispatchers.IO) {
            val json = get("https://en.wikipedia.org/api/rest_v1/page/summary/" + URLEncoder.encode(name.replace(' ', '_'), "UTF-8")) ?: return@withContext null
            if (json.isEmpty()) return@withContext "" // no article: remember that too
            runCatching {
                val o = JSONObject(json)
                val desc = o.optString("description").lowercase()
                val musical = listOf("band", "singer", "musician", "rapper", "group", "duo", "composer", "dj", "producer", "songwriter").any { desc.contains(it) }
                if (musical) o.optString("extract") else ""
            }.getOrNull()
        } ?: return null
        prefs.edit { putString(key, bio) }
        return bio.ifEmpty { null }
    }

    @Composable
    fun image(name: String): State<String?> {
        // A remembered picture shows at once, unless it first has to be checked against the download setting
        val settings by App.instance.settings.state.collectAsState()
        val always = settings.autoDownloadMeta == 0
        return produceState(if (always) memory["img:" + name.lowercase()] else null, name) { value = fetchImage(name) }
    }

    fun clearCache() { prefs.edit { clear() }; memory.clear() }

    @Suppress("unused")
    private val unused = mutableStateOf(0)
}
