package app.musicplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.musicplayer.App
import app.musicplayer.playback.AutoEq
import app.musicplayer.ui.LocalActions
import kotlinx.coroutines.launch

/** Equalizer card for AutoEq headphone correction. */
@Composable
fun HeadphonesCard() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    var picking by remember { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 6.dp)) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Headphones, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("AutoEq", style = MaterialTheme.typography.titleLarge)
                Text(
                    if (s.autoEqName.isBlank()) "No headphones selected" else s.autoEqName,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text(
                    when {
                        s.autoEqName.isBlank() -> "No correction applied"
                        s.engine == "system" -> "Needs the Enhanced playback engine"
                        else -> "Headphone correction curves for flat, accurate sound."
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(onClick = { picking = true }) {
                Text("Select\nheadphones", textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (picking) HeadphonePicker(onClose = { picking = false })
}

@Composable
private fun HeadphonePicker(onClose: () -> Unit) {
    val app = App.instance
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var all by remember { mutableStateOf<List<AutoEq.Headphone>?>(null) }
    var error by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var applying by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { AutoEq.index(ctx) }.onSuccess { all = it }.onFailure { error = true }
    }
    val shown = remember(all, query) {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        all.orEmpty().filter { h -> words.all { h.label.lowercase().contains(it) } }.take(200)
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Headphones") },
        text = {
            Column {
                Text("Pick your model for a tuned correction curve", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search headphones") },
                    leadingIcon = { Icon(Icons.Default.Search, null) }, modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp), contentAlignment = Alignment.Center) {
                    when {
                        error -> Text("Couldn't reach AutoEq. Check your connection and try again.", textAlign = TextAlign.Center)
                        all == null -> CircularProgressIndicator()
                        shown.isEmpty() -> Text("No matches", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(shown, key = { it.path }) { h ->
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = applying == null) {
                                        applying = h.path
                                        scope.launch {
                                            runCatching { AutoEq.profile(h) }
                                                .onSuccess { p -> app.settings.setAutoEq(h.label, p.encode()); actions.toast("${h.name} correction applied"); onClose() }
                                                .onFailure { actions.toast("Couldn't reach AutoEq. Check your connection and try again.") }
                                            applying = null
                                        }
                                    }.padding(vertical = 10.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(h.name, style = MaterialTheme.typography.bodyLarge)
                                        Text(h.source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (applying == h.path) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
        dismissButton = {
            if (s.autoEqName.isNotBlank()) TextButton(onClick = { app.settings.setAutoEq("", ""); onClose() }) { Text("Remove correction") }
        },
    )
}
