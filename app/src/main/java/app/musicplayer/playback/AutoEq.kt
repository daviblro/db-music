package app.musicplayer.playback

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

/**
 * AutoEq headphone correction (https://github.com/jaakkopasanen/AutoEq, MIT licensed data).
 * The index lists every measured model; a profile is a preamp plus parametric filters that flatten
 * the headphone's response. Profiles are applied by [EffectsProcessor] before the user's equalizer.
 */
object AutoEq {
    private const val BASE = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
    private const val INDEX_MAX_AGE_MS = 7L * 24 * 3600 * 1000

    /** One measured model. [path] is relative to results/ and still URL-encoded. */
    data class Headphone(val name: String, val source: String, val path: String) {
        val label: String get() = "$name · $source"
        /** Over-ear, In-ear or Earbud, read from the result folder. */
        val form: String get() {
            val p = URLDecoder.decode(path, "UTF-8").lowercase()
            return when { "earbud" in p -> "Earbud"; "in-ear" in p || "iem" in p -> "In-ear"; else -> "Over-ear" }
        }
        val brand: String get() = name.substringBefore(' ').uppercase()
    }

    /** Tonal targets layered on top of the correction (Neutral = correction only). */
    enum class Target(val title: String, val extra: List<Filter>) {
        NEUTRAL("Neutral", emptyList()),
        BASS("Bass+", listOf(Filter('L', 105.0, 4.0, 0.7))),
        TREBLE("Treble+", listOf(Filter('H', 8000.0, 3.0, 0.7))),
        V_SHAPE("V-shape", listOf(Filter('L', 105.0, 4.0, 0.7), Filter('H', 8000.0, 3.0, 0.7))),
    }

    /** The profile with the target's filters added; the preamp drops by the largest boost so nothing clips. */
    fun withTarget(p: Profile, t: Target): Profile =
        if (t.extra.isEmpty()) p else Profile(p.preampDb - t.extra.maxOf { it.gainDb }, p.filters + t.extra)

    /** Response in dB of the profile's filters (without preamp) at [freqs], for drawing the curve. */
    fun responseDb(p: Profile, freqs: DoubleArray, fs: Double = 48000.0): DoubleArray = DoubleArray(freqs.size) { i ->
        val w = 2 * Math.PI * freqs[i] / fs
        p.filters.sumOf { f ->
            val a = Math.pow(10.0, f.gainDb / 40); val w0 = 2 * Math.PI * f.fc / fs
            val alpha = Math.sin(w0) / (2 * f.q); val cs = Math.cos(w0)
            val (b, aa) = when (f.type) {
                'L' -> { val sa = 2 * Math.sqrt(a) * alpha
                    doubleArrayOf(a * ((a + 1) - (a - 1) * cs + sa), 2 * a * ((a - 1) - (a + 1) * cs), a * ((a + 1) - (a - 1) * cs - sa)) to
                        doubleArrayOf((a + 1) + (a - 1) * cs + sa, -2 * ((a - 1) + (a + 1) * cs), (a + 1) + (a - 1) * cs - sa) }
                'H' -> { val sa = 2 * Math.sqrt(a) * alpha
                    doubleArrayOf(a * ((a + 1) + (a - 1) * cs + sa), -2 * a * ((a - 1) + (a + 1) * cs), a * ((a + 1) + (a - 1) * cs - sa)) to
                        doubleArrayOf((a + 1) - (a - 1) * cs + sa, 2 * ((a - 1) - (a + 1) * cs), (a + 1) - (a - 1) * cs - sa) }
                else -> doubleArrayOf(1 + alpha * a, -2 * cs, 1 - alpha * a) to doubleArrayOf(1 + alpha / a, -2 * cs, 1 - alpha / a)
            }
            fun mag(c: DoubleArray): Double {
                val re = c[0] + c[1] * Math.cos(w) + c[2] * Math.cos(2 * w); val im = -c[1] * Math.sin(w) - c[2] * Math.sin(2 * w)
                return Math.sqrt(re * re + im * im)
            }
            20 * Math.log10(mag(b) / mag(aa))
        }
    }

    data class Filter(val type: Char, val fc: Double, val gainDb: Double, val q: Double)

    data class Profile(val preampDb: Double, val filters: List<Filter>) {
        /** "preamp;type,fc,gain,q;..." as stored in settings. */
        fun encode(): String = (listOf("$preampDb") + filters.map { "${it.type},${it.fc},${it.gainDb},${it.q}" }).joinToString(";")

        companion object {
            fun decode(s: String): Profile? {
                if (s.isBlank()) return null
                val parts = s.split(';')
                val pre = parts.first().toDoubleOrNull() ?: return null
                val filters = parts.drop(1).mapNotNull { f ->
                    val v = f.split(',')
                    if (v.size != 4) null else Filter(v[0].firstOrNull() ?: return@mapNotNull null, v[1].toDouble(), v[2].toDouble(), v[3].toDouble())
                }
                return Profile(pre, filters)
            }
        }
    }

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    private fun get(url: String): String {
        http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            return r.body.string()
        }
    }

    private val line = Regex("""^- \[(.+)]\(\./(.+)\) by (.+?)(?: on .+)?$""")

    /** All models, cached for a week. Throws when the index cannot be downloaded and there is no cache. */
    suspend fun index(context: Context): List<Headphone> = withContext(Dispatchers.IO) {
        val cache = File(context.cacheDir, "autoeq_index.md")
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < INDEX_MAX_AGE_MS
        val text = if (fresh) cache.readText() else runCatching { get("$BASE/INDEX.md").also { cache.writeText(it) } }
            .getOrElse { e -> if (cache.exists()) cache.readText() else throw e }
        parseIndex(text)
    }

    fun parseIndex(text: String): List<Headphone> = text.lineSequence().mapNotNull { l ->
        line.matchEntire(l.trim())?.let { m -> Headphone(m.groupValues[1], m.groupValues[3], m.groupValues[2]) }
    }.toList()

    suspend fun profile(h: Headphone): Profile = withContext(Dispatchers.IO) {
        val name = URLDecoder.decode(h.path.substringAfterLast('/'), "UTF-8")
        val file = java.net.URLEncoder.encode("$name ParametricEQ.txt", "UTF-8").replace("+", "%20")
        parseProfile(get("$BASE/${h.path}/$file"))
    }

    /** Parses an Equalizer APO "ParametricEQ.txt" file. */
    fun parseProfile(text: String): Profile {
        var pre = 0.0
        val filters = ArrayList<Filter>()
        val filter = Regex("""Filter\s*\d*:\s*ON\s+(PK|LSC|HSC|LS|HS)\s+Fc\s+([\d.]+)\s*Hz\s+Gain\s+(-?[\d.]+)\s*dB\s+Q\s+([\d.]+)""", RegexOption.IGNORE_CASE)
        text.lineSequence().forEach { l ->
            Regex("""Preamp:\s*(-?[\d.]+)\s*dB""", RegexOption.IGNORE_CASE).find(l)?.let { pre = it.groupValues[1].toDouble() }
            filter.find(l)?.let { m ->
                val type = when (m.groupValues[1].uppercase()) { "PK" -> 'P'; "LSC", "LS" -> 'L'; else -> 'H' }
                filters += Filter(type, m.groupValues[2].toDouble(), m.groupValues[3].toDouble(), m.groupValues[4].toDouble())
            }
        }
        require(filters.isNotEmpty()) { "No filters in profile" }
        return Profile(pre, filters)
    }
}
