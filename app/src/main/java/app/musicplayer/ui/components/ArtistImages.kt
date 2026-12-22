package app.musicplayer.ui.components

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.core.content.edit
import app.musicplayer.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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

    private fun get(url: String): String? = runCatching {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "OwnMusic/${app.musicplayer.BuildConfig.VERSION_NAME} (Android)")
        c.inputStream.bufferedReader().use { it.readText() }.also { c.disconnect() }
    }.getOrNull()

    suspend fun fetchImage(name: String): String? {
        if (name.isBlank() || name == "Unknown") return null
        val key = "img:" + name.lowercase()
        memory[key]?.let { return it }
        if (prefs.contains(key)) return prefs.getString(key, null)?.ifEmpty { null }.also { memory[key] = it }
        if (!allowed()) return null
        val url = gate.withPermit {
            withContext(Dispatchers.IO) {
                val json = get("https://api.deezer.com/search/artist?limit=1&q=" + URLEncoder.encode(name, "UTF-8")) ?: return@withContext null
                runCatching {
                    val arr = JSONObject(json).getJSONArray("data")
                    if (arr.length() == 0) "" else {
                        val o = arr.getJSONObject(0)
                        o.optString("picture_xl").takeUnless { it.contains("/artist//") } ?: ""
                    }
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
    fun image(name: String): State<String?> = produceState(memory["img:" + name.lowercase()], name) { value = fetchImage(name) }

    fun clearCache() { prefs.edit { clear() }; memory.clear() }

    @Suppress("unused")
    private val unused = mutableStateOf(0)
}
