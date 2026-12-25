package app.musicplayer.update

import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.content.edit
import app.musicplayer.App
import app.musicplayer.BuildConfig
import app.musicplayer.MainActivity
import kotlinx.coroutines.CancellationException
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
    /** The release's SHA256SUMS.txt; the download is not installed without it. */
    val sumsUrl: String?,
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
    /** The one check, or download and install, that is running. */
    private var job: Job? = null
    /** Android's confirmation of an install, waiting for the app to be on screen. */
    private var pendingConfirm: Intent? = null
    /** The install session whose results count: null in a new process, 0 while the next one is being prepared. */
    @Volatile private var session: Int? = null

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
        val now = _state.value
        if (now is UpdateState.Checking || now is UpdateState.Downloading || now is UpdateState.Installing) return
        if (quiet && (now is UpdateState.NeedsPermission || job?.isActive == true)) return
        // A check the user asked for takes over from a quiet one
        job?.cancel()
        val app = ctx.applicationContext
        if (!quiet) _state.value = UpdateState.Checking
        job = scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { latest(includePrereleases(app)) }
                prefs(app).edit { putLong("last_check", System.currentTimeMillis()) }
                if (r != null) { _state.value = UpdateState.Available(r); onFound(r) }
                else _state.value = if (quiet) UpdateState.Idle else UpdateState.UpToDate
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A quiet check that fails leaves whatever is on screen
                if (!quiet) _state.value = UpdateState.Failed(e.message ?: "Couldn't check for updates")
            }
        }
    }

    /** A download, or an APK still being handed to Android. Waiting for Android's answer does not count. */
    private fun busy() = _state.value is UpdateState.Downloading || (_state.value is UpdateState.Installing && job?.isActive == true)

    fun dismiss() {
        if (!busy()) _state.value = UpdateState.Idle
    }

    /** Downloads, verifies and installs [release]. */
    fun install(ctx: Context, release: Release) {
        val app = ctx.applicationContext
        if (busy()) return
        if (!app.packageManager.canRequestPackageInstalls()) { _state.value = UpdateState.NeedsPermission(release); return }
        job?.cancel()
        clearConfirm(app)
        session = 0
        _state.value = UpdateState.Downloading(release, 0f)
        job = scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { download(app, release) }
                _state.value = UpdateState.Installing(release)
                // What's new is shown on the first start of the new version
                prefs(app).edit { putString("pending_version", release.version); putString("pending_notes", release.notes) }
                // A silent update would cut the music off without warning: Android asks first then
                val silent = !App.instance.player.state.value.isPlaying
                try {
                    withContext(Dispatchers.IO) { commit(app, apk, silent) }
                } finally {
                    apk.delete() // the install session has its own copy
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = UpdateState.Failed(e.message ?: "The update failed", release)
            }
        }
    }

    fun cancelDownload() {
        val s = _state.value
        if (s is UpdateState.Downloading) { job?.cancel(); _state.value = UpdateState.Available(s.release) }
    }

    /** Whether a result of install session [id] is about the latest attempt. */
    internal fun isCurrent(id: Int) = id < 0 || session.let { it == null || it == id }

    /** Android wants the user's confirmation. It can only be shown while the app is on screen, or from a notification. */
    internal fun confirm(ctx: Context, intent: Intent) {
        if (MainActivity.visible) {
            runCatching { ctx.startActivity(intent) }
        } else {
            pendingConfirm = intent
            notifyUpdate(ctx, CONFIRM_NOTIFICATION, "Update ready to install", "Tap to confirm", intent)
        }
    }

    /** From MainActivity's resume: shows a confirmation that arrived while the app was not on screen. */
    fun confirmPending(activity: Activity) {
        val intent = pendingConfirm ?: return
        clearConfirm(activity)
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        // Already answered from the notification
        if (id >= 0 && activity.packageManager.packageInstaller.getSessionInfo(id) == null) return
        runCatching { activity.startActivity(intent) }
    }

    private fun clearConfirm(ctx: Context) {
        pendingConfirm = null
        ctx.getSystemService(NotificationManager::class.java)?.cancel(CONFIRM_NOTIFICATION)
    }

    /** Called by [UpdateInstallReceiver] when Android reports the install result. */
    internal fun onInstallResult(ctx: Context, ok: Boolean, message: String?) {
        clearConfirm(ctx)
        val r = (_state.value as? UpdateState.Installing)?.release ?: return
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
                sumsUrl = sums,
                pageUrl = r.optString("html_url"),
                prerelease = pre,
            )
            bestVersion = v
        }
        val found = bestVersion ?: return null
        return best?.copy(skipped = newer.filter { it.first < found }.sortedByDescending { it.first }.map { it.second })
    }

    /** The hash of [file] in the text of a SHA256SUMS.txt. */
    internal fun checksumFor(sums: String, file: String): String? =
        sums.lineSequence()
            .map { it.trim().split(Regex("\\s+"), limit = 2) }
            .firstOrNull { it.size == 2 && it[1].removePrefix("*") == file }?.get(0)?.lowercase()

    private fun expectedHash(release: Release): String {
        val none = "This release has no checksum, so the download can't be checked."
        val url = release.sumsUrl ?: throw IOException(none)
        val sums = try {
            get(url).use { it.body.string() }
        } catch (e: IOException) {
            throw IOException("Couldn't get the checksum for the download. Try again.", e)
        }
        return checksumFor(sums, release.apkName) ?: throw IOException(none)
    }

    private fun get(url: String) = http.newCall(
        Request.Builder().url(url).header("Accept", "application/vnd.github+json").header("User-Agent", "OwnMusic-updater").build(),
    ).execute().also { if (!it.isSuccessful) { it.close(); throw IOException("Update server answered ${it.code}") } }

    internal fun updatesDir(ctx: Context) = File(ctx.cacheDir, "updates")

    private suspend fun download(ctx: Context, release: Release): File {
        val expected = expectedHash(release)
        kotlinx.coroutines.yield() // cancelled meanwhile: leave the next download's file alone
        val dir = updatesDir(ctx).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        // A name of its own: a cancelled download that is still reading must not touch the next one's file
        val out = File(dir, "update-${System.nanoTime()}.apk")
        try {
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
            if (hash != expected) throw IOException("The download is damaged (checksum mismatch). Try again.")
            return out
        } catch (e: Throwable) {
            out.delete()
            throw e
        }
    }

    private fun commit(ctx: Context, apk: File, silent: Boolean) {
        val installer = ctx.packageManager.packageInstaller
        // Sessions of earlier attempts keep their copy of the APK until they are abandoned
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            setSize(apk.length())
            if (Build.VERSION.SDK_INT >= 31 && silent) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        session = id
        try {
            installer.openSession(id).use { s ->
                s.openWrite("base.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    s.fsync(out)
                }
                val intent = Intent(ctx, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION)
                val pending = PendingIntent.getBroadcast(ctx, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(pending.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    /** Release notes without the footer the release page adds after a "---" rule, and without the title line. */
    fun notesText(body: String): String {
        val lines = body.replace("\r\n", "\n").lines()
        val cut = lines.indexOfFirst { it.trim() == "---" }.let { if (it < 0) lines.size else it }
        return lines.subList(0, cut).dropWhile { it.isBlank() || it.startsWith("## ") }.joinToString("\n").trim()
    }
}
