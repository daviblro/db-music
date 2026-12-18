package app.musicplayer.ui.screens

import app.musicplayer.data.OnlineMetadata
import app.musicplayer.ui.theme.MonoFamily
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.musicplayer.App
import app.musicplayer.data.Song
import app.musicplayer.data.TagWriter
import app.musicplayer.data.db.LyricsEntity
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.player.Lyrics
import kotlinx.coroutines.launch

/** Runs [onGranted] once the user grants write access to the songs (API 30+ consent dialog). */
@Composable
private fun rememberWriteAccess(onGranted: () -> Unit): (List<Song>) -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) onGranted() }
    return { songs ->
        // Folder-granted documents are already writable; MediaStore songs need the consent dialog.
        val media = songs.filter { !it.isDocument }
        if (Build.VERSION.SDK_INT >= 30 && media.isNotEmpty()) {
            val req = MediaStore.createWriteRequest(ctx.contentResolver, media.map { it.uri })
            launcher.launch(IntentSenderRequest.Builder(req.intentSender).build())
        } else onGranted()
    }
}

private val NUMERIC = listOf("Year", "Track number", "Track total", "Disc number", "Disc total")
/** Fields offered when editing a whole album at once. */
private val ALBUM_FIELDS = listOf("Album", "Album artist", "Composer", "Genre", "Year", "Disc total")

@Composable
fun TagEditorScreen(id: Long) {
    val lib by App.instance.repository.library.collectAsState()
    val song = lib.byId[id] ?: return
    TagEditor(listOf(song), TagWriter.FIELDS.keys.toList())
}

@Composable
fun AlbumTagEditorScreen(albumId: Long) {
    val lib by App.instance.repository.library.collectAsState()
    val album = lib.album(albumId) ?: return
    TagEditor(album.songs, ALBUM_FIELDS)
}

@Composable
private fun TagEditor(songs: List<Song>, fields: List<String>) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val song = songs.first()
    val values = remember { mutableStateMapOf<String, String>() }
    val original = remember { mutableStateMapOf<String, String>() }
    var discard by remember { mutableStateOf(false) }
    var embedded by remember { mutableStateOf<ByteArray?>(null) }
    var coverEdit by remember { mutableStateOf<TagWriter.CoverEdit?>(null) }
    var tagSearch by remember { mutableStateOf(false) }
    var coverSearch by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(song.id) {
        TagWriter.read(ctx, song).let { values.putAll(it); original.putAll(it) }
        embedded = TagWriter.readCover(ctx, song)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { coverEdit = TagWriter.CoverEdit(it) }
    }
    val changedFields = fields.filter { (values[it] ?: "") != (original[it] ?: "") }
    val changed = changedFields.size + (if (coverEdit != null) 1 else 0)
    val write = rememberWriteAccess {
        saving = true
        app.scope.launch {
            val edits = if (songs.size == 1) values.filterKeys { it in fields } else changedFields.associateWith { values[it].orEmpty() }
            val failures = songs.map { TagWriter.write(ctx, it, edits, coverEdit) }.filter { it.isFailure }
            saving = false
            actions.toast(if (failures.isEmpty()) "Tags saved successfully" else "Error: ${failures.first().exceptionOrNull()?.message}")
            if (failures.isEmpty()) { kotlinx.coroutines.delay(800); app.repository.refresh(); actions.nav.popBackStack() }
        }
    }
    androidx.activity.compose.BackHandler(enabled = changed > 0) { discard = true }
    androidx.compose.material3.Scaffold(
        topBar = { SimpleTopBar("Tag editor", if (songs.size > 1) "${song.album} · ${songs.size} songs" else if (changed == 0) "No changes" else "$changed ${if (changed == 1) "CHANGE" else "CHANGES"}") },
        floatingActionButton = {
            androidx.compose.material3.FloatingActionButton(onClick = { if (changed > 0 && !saving) write(songs) else if (changed == 0) actions.toast("No changes") },
                containerColor = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) {
                if (saving) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Check, "Save")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 19.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                val shown: Any? = coverEdit?.let { it.bytes } ?: embedded ?: song.artUri
                androidx.compose.foundation.layout.Box {
                    Artwork(shown, Modifier.size(220.dp), RoundedCornerShape(24.dp))
                    Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CoverButton(Icons.Outlined.Edit, "Change cover") { pickImage.launch("image/*") }
                        CoverButton(Icons.Outlined.CloudDownload, "Fetch cover art") { coverSearch = true }
                        if ((coverEdit?.bytes ?: embedded) != null) CoverButton(Icons.Outlined.Delete, "Remove") { coverEdit = TagWriter.CoverEdit(null) }
                    }
                }
            }
            if (songs.size == 1) {
                Text(song.fileName, style = MaterialTheme.typography.bodySmall, fontFamily = MonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                androidx.compose.material3.FilledTonalButton(onClick = { tagSearch = true }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(52.dp)) {
                    Icon(Icons.Outlined.CloudDownload, null); Spacer(Modifier.width(8.dp)); Text("Download tags")
                }
            }
            Text("METADATA · ${fields.size} FIELDS", fontFamily = MonoFamily, letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
            fields.forEach { label ->
                OutlinedTextField(
                    value = values[label] ?: "", onValueChange = { values[label] = it }, label = { Text(if (label == "Genre") "Genres" else label) }, singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = if (label in NUMERIC) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(96.dp))
        }
    }
    if (tagSearch) TagSearchDialog(
        initialQuery = listOf(values["Title"] ?: song.title, values["Artist"] ?: song.artist).filter { it.isNotBlank() && it != "Unknown" }.joinToString(" "),
        onPick = { m -> values.putAll(m.fields()); tagSearch = false },
        onClose = { tagSearch = false },
    )
    if (coverSearch) CoverSearchDialog(
        album = values["Album"] ?: song.album, artist = (values["Album artist"] ?: "").ifBlank { values["Artist"] ?: song.artist },
        onPick = { coverEdit = TagWriter.CoverEdit(it) }, onClose = { coverSearch = false },
    )
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("Discard changes?") }, text = { Text("You haven't saved.") },
        confirmButton = { TextButton(onClick = { discard = false; actions.nav.popBackStack() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
    )
}

@Composable
private fun CoverButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    androidx.compose.material3.Surface(onClick = onClick, shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f), modifier = Modifier.size(44.dp)) {
        Icon(icon, label, Modifier.padding(11.dp))
    }
}

@Composable
fun LyricsEditorScreen(id: Long) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val lib by app.repository.library.collectAsState()
    val song = lib.byId[id] ?: return
    val stored by app.db.dao().lyrics(id).collectAsState(initial = null)
    var text by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf(false) }
    var askEmbed by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    LaunchedEffect(stored) {
        if (text == null) text = stored?.text ?: Lyrics.sidecar(song) ?: TagWriter.read(ctx, song)["Lyrics"].orEmpty()
        if (!text.isNullOrEmpty()) editing = true
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }?.let { text = it; editing = true }
    }
    fun paste() {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
        if (clip.isNullOrEmpty()) actions.toast("Clipboard is empty") else { text = clip; editing = true }
    }
    val embed = rememberWriteAccess {
        app.scope.launch {
            val r = TagWriter.write(ctx, song, mapOf("Lyrics" to text.orEmpty()))
            actions.toast(if (r.isSuccess) "Lyrics embedded successfully" else "Error: ${r.exceptionOrNull()?.message}")
            actions.nav.popBackStack()
        }
    }
    val parsed = remember(text) { text?.let { Lyrics.parse(it) } }
    val lineCount = text.orEmpty().lines().count { it.isNotBlank() }
    androidx.compose.material3.Scaffold(
        topBar = { SimpleTopBar("Edit lyrics") },
        floatingActionButton = {
            androidx.compose.material3.FloatingActionButton(onClick = {
                app.scope.launch { app.db.dao().saveLyrics(LyricsEntity(id, text.orEmpty())) }
                askEmbed = true
            }, containerColor = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp)) { Icon(Icons.Default.Check, "Save lyrics") }
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 19.dp, vertical = 8.dp)) {
                Artwork(song.artUri, Modifier.size(56.dp), RoundedCornerShape(12.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Text(
                    "$lineCount ${if (lineCount == 1) "line" else "lines"}${if (parsed?.synced == true) " · synced" else ""}",
                    fontFamily = MonoFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                )
            }
            if (!editing) {
                androidx.compose.material3.Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 10.dp)) {
                    Column {
                        SourceRow(Icons.Outlined.ContentPaste, "Paste from clipboard", "Plain or .lrc") { paste() }
                        SourceRow(Icons.Outlined.TravelExplore, "Search online", "Plain or synced") { search = true }
                        SourceRow(Icons.Outlined.FileOpen, "Open .lrc / .ttml / .txt file", "From device") { picker.launch(arrayOf("*/*")) }
                        SourceRow(Icons.Outlined.Edit, "Start new", "Write from scratch") { text = ""; editing = true }
                    }
                }
            } else {
                OutlinedTextField(
                    value = text.orEmpty(), onValueChange = { text = it }, placeholder = { Text("Paste synced or normal lyrics here") },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = if (parsed?.synced == true) MonoFamily else null),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 19.dp, vertical = 6.dp),
                )
                androidx.compose.material3.Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.padding(start = 19.dp, bottom = 16.dp, top = 4.dp)) {
                    Row(Modifier.padding(horizontal = 6.dp)) {
                        IconButton(onClick = { search = true }) { Icon(Icons.Outlined.TravelExplore, "Search online") }
                        IconButton(onClick = { paste() }) { Icon(Icons.Outlined.ContentPaste, "Paste from clipboard") }
                        IconButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Outlined.FileOpen, "Open .lrc / .ttml / .txt file") }
                    }
                }
            }
        }
    }
    if (search) LyricsSearchSheet(song, onDismiss = { search = false }) { text = it; editing = true; search = false }
    if (askEmbed) AlertDialog(
        onDismissRequest = { askEmbed = false; actions.nav.popBackStack() },
        title = { Text("Embed lyrics in the song?") },
        text = { Text("Lyrics are saved in the app. Embedding also writes them into the audio file's tags.") },
        confirmButton = { TextButton(onClick = { askEmbed = false; embed(listOf(song)) }) { Text("Embed") } },
        dismissButton = { TextButton(onClick = { askEmbed = false; actions.nav.popBackStack() }) { Text("Save") } },
    )
}

@Composable
private fun SourceRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(44.dp)) { Icon(icon, null, Modifier.padding(11.dp)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** LRCLIB search: each result offers its normal and/or synced lyrics. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSearchSheet(song: Song, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(if (song.artist == "Unknown") "" else song.artist) }
    var results by remember { mutableStateOf<List<OnlineMetadata.LyricsMatch>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf(0) }
    LaunchedEffect(token) {
        results = null; error = null
        runCatching { OnlineMetadata.searchLyrics(query, artist) }
            .onSuccess { results = it }.onFailure { error = it.message ?: "Network error"; results = emptyList() }
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 19.dp).padding(bottom = 20.dp)) {
            Text("LYRICS · LRCLIB", fontFamily = MonoFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            Text("Search online", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(bottom = 8.dp))
            OutlinedTextField(query, { query = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(artist, { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            androidx.compose.material3.FilledTonalButton(onClick = { token++ }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { Text("Search") }
            when {
                results == null -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                results!!.isEmpty() -> Text(error ?: "No lyrics found", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.height(380.dp)) {
                    items(results!!.size) { i ->
                        val r = results!![i]
                        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                            Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                            Text("${r.artist} · ${r.album} · ${r.durationSec / 60}:${"%02d".format(r.durationSec % 60)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                if (r.plain.isNotBlank()) AssistChip(onClick = { onPick(r.plain) }, label = { Text("Normal lyrics") })
                                if (r.synced.isNotBlank()) AssistChip(onClick = { onPick(r.synced) }, label = { Text("Synced lyrics") })
                            }
                        }
                    }
                }
            }
        }
    }
}
