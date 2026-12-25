package app.musicplayer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.musicplayer.data.BackupManager
import app.musicplayer.ui.AppRoot
import app.musicplayer.ui.theme.AppTheme
import app.musicplayer.update.Updater
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private var hasPermission by mutableStateOf(false)
    private var openPlayerRequest by mutableIntStateOf(0)
    private var externalUri by mutableStateOf<Uri?>(null)
    private var shortcut by mutableStateOf<Pair<String, Long>?>(null)

    private val audioPermission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private val requestPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        hasPermission = r[audioPermission] == true || checkGranted()
        if (hasPermission) App.instance.repository.refresh()
    }

    private fun checkGranted() = ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    /** Android 9 and 10 change and delete files only with this; with reading already allowed it is granted without asking. */
    private fun needsWrite() = Build.VERSION.SDK_INT <= 29 &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(0), navigationBarStyle = SystemBarStyle.dark(0))
        val app = App.instance
        hasPermission = checkGranted()
        if (hasPermission) app.repository.refresh()
        if (!hasPermission || (savedInstanceState == null && needsWrite())) askPermissions()
        app.player.connect()
        // Not again after a rotation or from Recents: it would restart the opened file or shuffle the queue anew
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) handleIntent(intent)
        lifecycleScope.launch { runCatching { BackupManager.runIfDue(this@MainActivity) } }

        setContent {
            val settings by app.settings.state.collectAsState()
            AppTheme(settings) {
                if (hasPermission) AppRoot(openPlayerRequest, externalUri, shortcut) else PermissionScreen()
            }
        }
        holdFirstFrameForSettings()
    }

    /** So the first frame isn't drawn with the default theme and tabs. Never for longer than the time limit. */
    private fun holdFirstFrameForSettings() {
        var ready = false
        lifecycleScope.launch {
            try { withTimeoutOrNull(SETTINGS_WAIT_MS) { App.instance.settings.awaitLoaded() } } finally { ready = true }
        }
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (ready) content.viewTreeObserver.removeOnPreDrawListener(this)
                return ready
            }
        })
    }

    override fun onStart() {
        super.onStart()
        visible = true
    }

    override fun onStop() {
        visible = false
        super.onStop()
    }

    private fun askPermissions() {
        val perms = buildList {
            add(audioPermission)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT <= 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        requestPermissions.launch(perms.toTypedArray())
    }

    override fun onResume() {
        super.onResume()
        if (!hasPermission && checkGranted()) { hasPermission = true; App.instance.repository.refresh() }
        Updater.confirmPending(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayerRequest++
        if (intent.action == Intent.ACTION_VIEW) intent.data?.let {
            // The same file again: AppRoot only acts on a new value
            if (it == externalUri) { App.instance.player.playUri(it); openPlayerRequest++ } else externalUri = it
        }
        if (intent.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            shortcut = ("PLAY_SEARCH:" + intent.getStringExtra(android.app.SearchManager.QUERY).orEmpty()) to System.nanoTime()
        }
        intent.action?.takeIf { it.startsWith(SHORTCUT_PREFIX) }?.let { shortcut = it.removePrefix(SHORTCUT_PREFIX) to System.nanoTime() }
    }

    @Composable
    private fun PermissionScreen() {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(32.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(72.dp))
            Spacer(Modifier.height(24.dp))
            Text("Allow access to your music", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("The app needs permission to read audio files on this device to build your library.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Button(onClick = {
                if (!hasAskedBefore() || shouldShowRequestPermissionRationale(audioPermission)) askPermissions()
                else startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                getSharedPreferences("perm", 0).edit().putBoolean("asked", true).apply()
            }) { Text("Grant permission") }
        }
    }

    private fun hasAskedBefore() = getSharedPreferences("perm", 0).getBoolean("asked", false)

    companion object {
        private const val SETTINGS_WAIT_MS = 500L

        /** The app is on screen, so it may start activities. */
        var visible = false
            private set

        const val EXTRA_OPEN_PLAYER = "open_player"
        const val SHORTCUT_PREFIX = "app.musicplayer.shortcuts."
    }
}
