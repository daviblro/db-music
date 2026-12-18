package app.musicplayer.update

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.musicplayer.BuildConfig

/** Dialog for an update: offer → download progress → install / permission / error. */
@Composable
fun UpdateDialog(state: UpdateState, onClose: () -> Unit) {
    val ctx = LocalContext.current
    when (state) {
        is UpdateState.Available -> {
            val r = state.release
            AlertDialog(
                onDismissRequest = onClose,
                title = { Text("Version ${r.version} is available") },
                text = {
                    Column {
                        Text(
                            "You have ${BuildConfig.VERSION_NAME}." + (if (r.apkSize > 0) " Download size ${"%.1f".format(r.apkSize / 1_048_576f)} MB." else "") +
                                (if (r.prerelease) " This is a pre-release." else ""),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (r.notes.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            ReleaseNotes(r.notes, Modifier.heightIn(max = 320.dp))
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { Updater.install(ctx, r) }) { Text("Update") } },
                dismissButton = {
                    Column {
                        TextButton(onClick = { Updater.skip(ctx, r.version); onClose() }) { Text("Skip this version") }
                        TextButton(onClick = onClose) { Text("Later") }
                    }
                },
            )
        }
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Downloading ${state.release.version}") },
            text = {
                Column {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    Text("${(state.progress * 100).toInt()}%", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = Updater::cancelDownload) { Text("Cancel") } },
        )
        is UpdateState.Installing -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Installing ${state.release.version}") },
            text = { Text("The app restarts when the update is installed.") },
            confirmButton = {},
        )
        is UpdateState.NeedsPermission -> {
            // Back from Android's settings with the permission granted: carry on with the install
            LifecycleResumeEffect(state) {
                if (ctx.packageManager.canRequestPackageInstalls()) Updater.install(ctx, state.release)
                onPauseOrDispose {}
            }
            AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Allow updates") },
            text = { Text("To install updates, Android needs your permission once: turn on \"Allow from this source\" for this app, then come back and tap Install.") },
            confirmButton = {
                TextButton(onClick = {
                    if (ctx.packageManager.canRequestPackageInstalls()) Updater.install(ctx, state.release)
                    else ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
                }) { Text(if (ctx.packageManager.canRequestPackageInstalls()) "Install" else "Open settings") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
            )
        }
        is UpdateState.Failed -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Update failed") },
            text = { Text(state.message) },
            confirmButton = {
                if (state.release != null) TextButton(onClick = { Updater.install(ctx, state.release) }) { Text("Try again") }
                else TextButton(onClick = onClose) { Text("OK") }
            },
            dismissButton = { if (state.release != null) TextButton(onClick = onClose) { Text("Close") } },
        )
        UpdateState.UpToDate -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("You're up to date") },
            text = { Text("${BuildConfig.VERSION_NAME} is the newest version.") },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
        )
        UpdateState.Idle, UpdateState.Checking -> Unit
    }
}

@Composable
fun WhatsNewDialog(version: String, notes: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("What's new in $version") },
        text = { if (notes.isBlank()) Text("Updated to $version.") else ReleaseNotes(notes, Modifier.heightIn(max = 420.dp)) },
        confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
    )
}

/** Renders the changelog section: "### Category" headings, "- " entries (with wrapped lines) and **bold**. */
@Composable
fun ReleaseNotes(markdown: String, modifier: Modifier = Modifier) {
    val blocks = mutableListOf<Pair<Boolean, String>>() // heading?, text
    for (line in markdown.lines()) {
        when {
            line.startsWith("### ") -> blocks += true to line.removePrefix("### ").trim()
            line.startsWith("- ") -> blocks += false to line.removePrefix("- ").trim()
            line.startsWith("  ") && blocks.isNotEmpty() && !blocks.last().first -> blocks[blocks.lastIndex] = false to blocks.last().second + " " + line.trim()
            line.isNotBlank() -> blocks += false to line.trim()
        }
    }
    Column(modifier.verticalScroll(rememberScrollState())) {
        blocks.forEach { (heading, text) ->
            if (heading) Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            else Text(buildAnnotatedString { append("•  "); append(bold(text)) }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
        }
    }
}

private fun bold(text: String): AnnotatedString = buildAnnotatedString {
    val parts = text.split("**")
    parts.forEachIndexed { i, p -> if (i % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(p) } else append(p) }
}
