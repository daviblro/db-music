package app.musicplayer.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.musicplayer.data.OnlineMetadata
import app.musicplayer.ui.components.Artwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Download tags": search a metadata source and pick a match. */
@Composable
fun TagSearchDialog(initialQuery: String, onPick: (OnlineMetadata.TagMatch) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var source by remember { mutableStateOf(OnlineMetadata.Source.MUSICBRAINZ) }
    var results by remember { mutableStateOf<List<OnlineMetadata.TagMatch>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var run by remember { mutableIntStateOf(0) }
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(run, source) {
        if (query.isBlank()) { loading = false; error = "Enter a title or artist to search"; return@LaunchedEffect }
        loading = true; error = null
        runCatching { OnlineMetadata.searchTags(query.trim(), source) }
            .onSuccess { results = it; if (it.isEmpty()) error = "No tag matches found" }
            .onFailure { e ->
                // A newer search replaced this one: it says nothing about the sources
                if (e is CancellationException) throw e
                android.util.Log.w("OnlineMetadata", "tag search failed", e); results = emptyList(); error = "Couldn't reach tag sources"
            }
        loading = false
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Download tags") },
        text = {
            Column {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, label = { Text("Search online") },
                    placeholder = { Text("Enter a title or artist to search") },
                    trailingIcon = { IconButton(onClick = { run++ }) { Icon(Icons.Default.Search, "Search") } },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Choose metadata source", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OnlineMetadata.Source.entries.forEach { s ->
                        FilterChip(selected = source == s, onClick = { source = s }, label = { Text(s.title) })
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 360.dp), contentAlignment = Alignment.Center) {
                    when {
                        loading -> CircularProgressIndicator()
                        error != null -> Text(error!!, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        else -> LazyColumn {
                            items(results.orEmpty()) { m ->
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = !picking) {
                                        picking = true
                                        scope.launch { onPick(OnlineMetadata.details(m)) }
                                    }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (m.coverUrl.isNotBlank()) {
                                        Artwork(m.coverUrl, Modifier.size(44.dp), RoundedCornerShape(8.dp))
                                        Spacer(Modifier.width(10.dp))
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(m.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            listOf(m.artist, m.album, m.year).filter { it.isNotBlank() }.joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

/** "Fetch cover art" from the MusicBrainz Cover Art Archive; [onPick] gets the downloaded image. */
@Composable
fun CoverSearchDialog(album: String, artist: String, onPick: (ByteArray) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var covers by remember { mutableStateOf<List<OnlineMetadata.Cover>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<OnlineMetadata.Cover?>(null) }
    var downloading by remember { mutableStateOf(false) }
    var downloadFailed by remember { mutableStateOf(false) }
    LaunchedEffect(album, artist) {
        runCatching { OnlineMetadata.searchCovers(album, artist) }
            .onSuccess { covers = it; if (it.isEmpty()) error = "No cover art found" }
            .onFailure { e ->
                if (e is CancellationException) throw e
                android.util.Log.w("OnlineMetadata", "cover search failed", e); covers = emptyList(); error = "Couldn't reach Cover Art Archive"
            }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Choose cover art") },
        text = {
            Column {
                Text("from MusicBrainz Cover Art Archive", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                if (downloadFailed) Text("Couldn't download cover", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(bottom = 8.dp))
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 420.dp), contentAlignment = Alignment.Center) {
                    when {
                        error != null -> Text(error!!, textAlign = TextAlign.Center)
                        covers == null -> CircularProgressIndicator()
                        else -> LazyVerticalGrid(GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(covers.orEmpty()) { c ->
                                Column(Modifier.clickable { selected = c }) {
                                    Artwork(
                                        c.thumbUrl,
                                        Modifier.fillMaxWidth().aspectRatio(1f).then(
                                            if (selected == c) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier
                                        ),
                                        RoundedCornerShape(12.dp),
                                    )
                                    Text(
                                        c.label, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        color = if (selected == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = selected != null && !downloading, onClick = {
                val c = selected ?: return@TextButton
                downloading = true; downloadFailed = false
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { OnlineMetadata.download(c.imageUrl) } }
                        .onSuccess { onPick(it); onClose() }
                        .onFailure { if (it is CancellationException) throw it; downloadFailed = true }
                    downloading = false
                }
            }) { Text(if (downloading) "Downloading…" else "Use cover") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
