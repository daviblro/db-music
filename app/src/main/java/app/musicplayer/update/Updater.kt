package app.musicplayer.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.edit
import app.musicplayer.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A published release that is newer than the running app. */
data class Release(
    val version: String,
    /** The changelog section as text, kept for the first start of the new version. */
    val notes: String,
    val changes: ReleaseNotes,
    /** The releases between the running version and this one, newest first. */
    val skipped: List<ReleaseNotes>,
    val apkUrl: String,
    val apkName: String,
    val apkSize: Long,
    val sha256: String?,
    val pageUrl: String,
    val prerelease: Boolean,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    /** Android must be told once that this app may install updates. */
    data class NeedsPermission(val release: Release) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * In-app updater: reads the GitHub releases of [BuildConfig.UPDATE_REPO], downloads the APK of the newest
 * version, checks it against the release's SHA256SUMS.txt and installs it with PackageInstaller (Android
 * shows its confirmation once, or not at all on Android 12+ once this app installed itself).
 */
object Updater {
    private const val PREFS = "updates"
    private const val AUTO_INTERVAL_MS = 60 * 60 * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
    private var job: Job? = null

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun autoCheck(ctx: Context) = prefs(ctx).getBoolean("auto", true)
    fun setAutoCheck(ctx: Context, on: Boolean) = prefs(ctx).edit { putBoolean("auto", on) }
    fun includePrereleases(ctx: Context) = prefs(ctx).getBoolean("beta", BuildConfig.VERSION_NAME.contains('-'))
    fun setIncludePrereleases(ctx: Context, on: Boolean) = prefs(ctx).edit { putBoolean("beta", on) }
    fun skip(ctx: Context, version: String) = prefs(ctx).edit { putString("skipped", version) }

    /** Each time the app comes to the foreground: checks at most once an hour; offers the release unless the user skipped it. */
    fun checkOnStart(ctx: Context, onFound: (Release) -> Unit) {
        val p = prefs(ctx)
        if (!autoCheck(ctx) || System.currentTimeMillis() - p.getLong("last_check", 0) < AUTO_INTERVAL_MS) return
        check(ctx, quiet = true) { if (it.version != p.getString("skipped", null)) onFound(it) }
    }

    fun check(ctx: Context, quiet: Boolean = false, onFound: (Release) -> Unit = {}) {
        if (_state.value is UpdateState.Checking || _state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        val app = ctx.applicationContext
        if (!quiet) _state.value = UpdateState.Checking
        job = scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { latest(includePrereleases(app)) } }
            if (result.isSuccess) prefs(app).edit { putLong("last_check", System.currentTimeMillis()) }
            result.fold(
                onSuccess = { r ->
                    if (r == null) { if (!quiet) _state.value = UpdateState.UpToDate else _state.value = UpdateState.Idle }
                    else { _state.value = UpdateState.Available(r); onFound(r) }
                },
                onFailure = { e -> _state.value = if (quiet) UpdateState.Idle else UpdateState.Failed(e.message ?: "Couldn't check for updates") },
            )
        }
    }

    fun dismiss() {
        if (_state.value !is UpdateState.Downloading && _state.value !is UpdateState.Installing) _state.value = UpdateState.Idle
    }

    /** Downloads, verifies and installs [release]. */
    fun install(ctx: Context, release: Release) {
        val app = ctx.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) { _state.value = UpdateState.NeedsPermission(release); return }
        job?.cancel()
        job = scope.launch {
            try {
                _state.value = UpdateState.Downloading(release, 0f)
                val apk = withContext(Dispatchers.IO) { download(app, release) }
                _state.value = UpdateState.Installing(release)
                // What's new is shown on the first start of the new version
                prefs(app).edit { putString("pending_version", release.version); putString("pending_notes", release.notes) }
                withContext(Dispatchers.IO) { commit(app, apk) }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.value = UpdateState.Failed(e.message ?: "The update failed", release)
            }
        }
    }

    fun cancelDownload() {
        val s = _state.value
        if (s is UpdateState.Downloading) { job?.cancel(); _state.value = UpdateState.Available(s.release) }
    }

    /** Called by [UpdateInstallReceiver] when Android reports the install result. */
    internal fun onInstallResult(ok: Boolean, message: String?) {
        val r = (_state.value as? UpdateState.Installing)?.release
        _state.value = if (ok) UpdateState.Idle else UpdateState.Failed(message ?: "Android didn't install the update", r)
    }

    /** The notes of the version now running, once, right after it was installed by the updater. */
    fun takeWhatsNew(ctx: Context): String? {
        val p = prefs(ctx)
        val v = p.getString("pending_version", null) ?: return null
        if (v != BuildConfig.VERSION_NAME) return null
        val notes = p.getString("pending_notes", null).orEmpty()
        p.edit { remove("pending_version"); remove("pending_notes") }
        return notes
    }

    // ---- GitHub -------------------------------------------------------------------------------

    private fun latest(includePre: Boolean): Release? {
        val url = "${BuildConfig.UPDATE_API}/repos/${BuildConfig.UPDATE_REPO}/releases?per_page=20"
        val body = get(url).use { it.body.string() }
        val releases = JSONArray(body)
        var best: Release? = null
        var bestVersion: SemVer? = null
        val newer = mutableListOf<Pair<SemVer, ReleaseNotes>>()
        val current = SemVer.parse(BuildConfig.VERSION_NAME)
        for (i in 0 until releases.length()) {
            val r = releases.getJSONObject(i)
            if (r.optBoolean("draft")) continue
            val pre = r.optBoolean("prerelease")
            if (pre && !includePre) continue
            val v = SemVer.parse(r.optString("tag_name").removePrefix("v")) ?: continue
            if (current != null && v <= current) continue
            val notes = notesText(r.optString("body"))
            val changes = Changelog.section(v.toString(), Changelog.date(r.optString("published_at")), notes)
            newer += v to changes
            if (bestVersion != null && v <= bestVersion) continue
            val assets = r.optJSONArray("assets") ?: continue
            var apk: Pair<String, Pair<String, Long>>? = null
            var sums: String? = null
            for (j in 0 until assets.length()) {
                val a = assets.getJSONObject(j)
                val name = a.optString("name")
                if (name.endsWith(".apk")) apk = name to (a.optString("browser_download_url") to a.optLong("size"))
                if (name == "SHA256SUMS.txt") sums = a.optString("browser_download_url")
            }
            apk ?: continue
            best = Release(
                version = v.toString(),
                notes = notes,
                changes = changes,
                skipped = emptyList(),
                apkUrl = apk.second.first,
                apkName = apk.first,
                apkSize = apk.second.second,
                sha256 = sums?.let { runCatching { checksumFor(it, apk.first) }.getOrNull() },
                pageUrl = r.optString("html_url"),
                prerelease = pre,
            )
            bestVersion = v
        }
        val found = bestVersion ?: return null
        return best?.copy(skipped = newer.filter { it.first < found }.sortedByDescending { it.first }.map { it.second })
    }

    private fun checksumFor(sumsUrl: String, file: String): String? =
        get(sumsUrl).use { it.body.string() }.lineSequence()
            .map { it.trim().split(Regex("\\s+"), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == file }?.get(0)?.lowercase()

    private fun get(url: String) = http.newCall(
        Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "OwnMusic-updater").build(),
    ).execute().also { if (!it.isSuccessful) { it.close(); throw IOException("Update server answered ${it.code}") } }

    private suspend fun download(ctx: Context, release: Release): File {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "update.apk")
        val digest = MessageDigest.getInstance("SHA-256")
        get(release.apkUrl).use { resp ->
            val total = resp.body.contentLength().takeIf { it > 0 } ?: release.apkSize
            resp.body.byteStream().use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPost = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n); digest.update(buf, 0, n); done += n
                        if (done - lastPost > 256 * 1024 || done == total) {
                            lastPost = done
                            val p = if (total > 0) done.toFloat() / total else 0f
                            withContext(Dispatchers.Main) { _state.value = UpdateState.Downloading(release, p.coerceIn(0f, 1f)) }
                        }
                        kotlinx.coroutines.yield()
                    }
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (release.sha256 != null && hash != release.sha256) { out.delete(); throw IOException("The download is damaged (checksum mismatch). Try again.") }
        return out
    }

    private fun commit(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("base.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION)
            val pending = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            session.commit(pending.intentSender)
        }
    }

    /** Release notes without the footer the release page adds after a "---" rule, and without the title line. */
    fun notesText(body: String): String {
        val lines = body.replace("\r\n", "\n").lines()
        val cut = lines.indexOfFirst { it.trim() == "---" }.let { if (it < 0) lines.size else it }
        return lines.subList(0, cut).dropWhile { it.isBlank() || it.startsWith("## ") }.joinToString("\n").trim()
    }
}
