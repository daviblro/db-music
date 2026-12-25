package app.musicplayer.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.musicplayer.BuildConfig
import kotlinx.coroutines.launch

/** An update from offer to install, in one sheet; the results of a check that found none are small dialogs. */
@Composable
fun UpdateDialog(state: UpdateState, onClose: () -> Unit) {
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.NeedsPermission -> state.release
        is UpdateState.Installing -> state.release
        is UpdateState.Failed -> state.release
        else -> null
    }
    // One call for every step, so the sheet stays open while the update moves on
    if (release != null) UpdateSheet(release, state, onClose)
    else if (state is UpdateState.Failed) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Update failed") },
        text = { Text(state.message) },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
    else if (state is UpdateState.UpToDate) AlertDialog(
        onDismissRequest = onClose,
        title = { Text("You're up to date") },
        text = { Text("${BuildConfig.VERSION_NAME} is the newest version.") },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
}

/** What the update brings, in the changelog's layout, above buttons that turn into the download's progress. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateSheet(release: Release, state: UpdateState, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val busy = state is UpdateState.Downloading
    val close: () -> Unit = { scope.launch { sheet.hide() }.invokeOnCompletion { onClose() } }
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = sheet,
        sheetGesturesEnabled = !busy,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = !busy, shouldDismissOnClickOutside = !busy),
    ) {
        LazyColumn(Modifier.weight(1f, fill = false), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
            item { SheetTitle("New version", "Update available") }
            item {
                val size = if (release.apkSize > 0) " · ${"%.1f".format(release.apkSize / 1_048_576f)} MB download" else ""
                VersionCard(release.changes, "Latest", "You have v${BuildConfig.VERSION_NAME}$size")
            }
            timeline("Also in this update", release.skipped, null)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 12.dp)) { UpdateActions(release, state, close) }
    }
}

@Composable
private fun UpdateActions(release: Release, state: UpdateState, close: () -> Unit) {
    val ctx = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    when (state) {
        is UpdateState.Downloading -> {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Downloading…", style = MaterialTheme.typography.titleSmall)
                Text("${(state.progress * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = muted)
            }
            LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp))
            TextButton(onClick = Updater::cancelDownload, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
        is UpdateState.Installing -> {
            Text("Installing…", style = MaterialTheme.typography.titleSmall)
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
            Text("The app closes when the update is installed.", style = MaterialTheme.typography.bodyMedium, color = muted)
            // Android's answer can take a while, or never come if its dialog was left open
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Close") }
        }
        is UpdateState.NeedsPermission -> {
            // Back from Android's settings with the permission granted: carry on with the install
            LifecycleResumeEffect(release) {
                if (ctx.packageManager.canRequestPackageInstalls()) Updater.install(ctx, release)
                onPauseOrDispose {}
            }
            ActionText("Allow updates", "Android needs your permission once: turn on \"Allow from this source\" for this app, then come back.")
            PrimaryAction("Open settings") {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
            }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
        is UpdateState.Failed -> {
            ActionText("Update failed", state.message, error = true)
            PrimaryAction("Try again") { Updater.install(ctx, release) }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Close") }
        }
        else -> {
            PrimaryAction("Update") { Updater.install(ctx, release) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { Updater.skip(ctx, release.version); close() }, modifier = Modifier.weight(1f)) { Text("Skip this version") }
                TextButton(onClick = close, modifier = Modifier.weight(1f)) { Text("Later") }
            }
        }
    }
}

@Composable
private fun PrimaryAction(label: String, onClick: () -> Unit) =
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp).heightIn(min = 52.dp)) { Text(label, style = MaterialTheme.typography.titleMedium) }

@Composable
private fun ActionText(title: String, text: String, error: Boolean = false) {
    Column(Modifier.padding(bottom = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
    }
}
