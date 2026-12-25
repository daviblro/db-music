package app.musicplayer.ui.screens

import app.musicplayer.data.OnlineMetadata
import app.musicplayer.ui.theme.MonoFamily
import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import app.musicplayer.App
import app.musicplayer.data.CoverStore
import app.musicplayer.data.Song
import app.musicplayer.data.TagWriter
import app.musicplayer.data.decodePicked
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.components.Artwork
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/** Runs [onGranted] once the user grants write access to the songs: a consent dialog on API 30+, the storage permission before. */
@Composable
internal fun rememberWriteAccess(onDenied: () -> Unit = {}, onGranted: () -> Unit): (List<Song>) -> Unit {
    val ctx = LocalContext.current
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) onGranted() else onDenied() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) onGranted() else onDenied() }
    return { songs ->
        // Folder-granted documents are already writable; MediaStore songs need the user's consent.
        val media = songs.filter { !it.isDocument }
        when {
            media.isEmpty() -> onGranted()
            Build.VERSION.SDK_INT >= 30 -> try {
                val req = MediaStore.createWriteRequest(ctx.contentResolver, media.map { it.uri })
                consent.launch(IntentSenderRequest.Builder(req.intentSender).build())
            } catch (_: Exception) { onDenied() }
            ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED -> onGranted()
            else -> permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

private val NUMERIC = listOf("Year", "Track number", "Track total", "Disc number", "Disc total")
/** Fields offered when editing a whole album at once. */
private val ALBUM_FIELDS = listOf("Album", "Album artist", "Composer", "Genre", "Year", "Disc total")
private const val EDITS = "edits"

/** The editor's state: it outlives rotation and a save outlives the screen. Typed text also survives the app being killed. */
private class TagEditorState(private val saved: SavedStateHandle) : ViewModel() {
    /** What the user typed or picked from a search; a field that isn't here is as in the file. */
    val edits = mutableStateMapOf<String, String>().apply { saved.get<HashMap<String, String>>(EDITS)?.let { putAll(it) } }
    val original = mutableStateMapOf<String, String>()
    var embedded by mutableStateOf<ByteArray?>(null)
    var cover by mutableStateOf<TagWriter.CoverEdit?>(null)
    var loaded by mutableStateOf(false)
    var unreadable by mutableStateOf(false)
    /** An interrupted save left a song that still has to be restored. */
    var interrupted by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var done by mutableStateOf(false)
    private var loading = false

    fun value(label: String) = edits[label] ?: original[label].orEmpty()

    fun edit(label: String, value: String) { edits[label] = value; saved[EDITS] = HashMap(edits) }

    fun changed(fields: List<String>) = fields.filter { f -> edits[f].let { it != null && it != original[f].orEmpty() } }

    fun load(songs: List<Song>) {
        if (loading) return
        loading = true
        viewModelScope.launch {
            val app = App.instance
            interrupted = songs.count { !TagWriter.restore(app, it) } > 0
            val sources = songs.filter(TagWriter::canWrite)
            if (!interrupted && sources.isNotEmpty()) {
                val contents = sources.firstNotNullOfOrNull { TagWriter.read(app, it) }
                contents?.let { original.putAll(it.values); embedded = it.cover }
                unreadable = contents == null
            }
            loaded = true
        }
    }

    /** After write access was granted for an interrupted save: restore, then show the file. */
    fun reload(songs: List<Song>) { loading = false; loaded = false; load(songs) }

    fun pick(uri: Uri, report: (String) -> Unit) {
        viewModelScope.launch {
            val picture = decodePicked(App.instance, uri, 1500)
            if (picture == null) { report("Couldn't read that picture"); return@launch }
            cover = TagWriter.CoverEdit(withContext(Dispatchers.Default) {
                ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()
            })
        }
    }

    fun save(songs: List<Song>, fields: List<String>, report: (String) -> Unit) {
        if (saving) return
        saving = true
        val app = App.instance
        val targets = songs.filter(TagWriter::canWrite)
        // Only what the user changed: rewriting the rest would flatten multiple artists or genres
        val changes = changed(fields).associateWith { value(it) }
        val coverEdit = cover
        val albumId = songs.first().albumId
        val albumSize = app.repository.library.value.songs.count { it.albumId == albumId }
        // Not viewModelScope: leaving the screen must not stop a save half way through an album
        app.scope.launch {
            var written = 0
            var error: String? = null
            targets.forEach { song ->
                TagWriter.write(app, song, changes, coverEdit)
                    .onSuccess { written++; app.player.reloadIfCurrent(song.id) }
                    .onFailure { error = error ?: it.message ?: "Couldn't save" }
            }
            var note = ""
            // The downloaded cover hides what is in the files; it can only go once every song of the album has the new one
            if (coverEdit != null && written > 0 && CoverStore.has(albumId)) {
                if (written >= albumSize) CoverStore.remove(albumId) else note = ". The album still shows its downloaded cover"
            }
            val skipped = songs.size - targets.size
            if (skipped > 0) note += ". $skipped in a format that can't be edited"
            val failed = targets.size - written
            report(when {
                failed == 0 -> "Tags saved successfully$note"
                songs.size == 1 -> "Error: $error"
                else -> "Couldn't save $failed of ${targets.size} songs: $error"
            })
            if (failed == 0) delay(800)
            done = failed == 0
            saving = false
            if (written > 0) app.repository.refresh()
        }
    }
}

@Composable
fun TagEditorScreen(id: Long) {
    val lib by App.instance.repository.library.collectAsState()
    val song = lib.byId[id]
    if (song == null) MissingSong(lib.loaded) else key(id) { TagEditor("tags-$id", listOf(song), TagWriter.FIELDS.keys.toList()) }
}

@Composable
fun AlbumTagEditorScreen(albumId: Long) {
    val lib by App.instance.repository.library.collectAsState()
    val album = lib.album(albumId)
    if (album == null) MissingSong(lib.loaded) else key(albumId) { TagEditor("albumtags-$albumId", album.songs, ALBUM_FIELDS) }
}

@Composable
private fun MissingSong(loaded: Boolean) {
    Column(Modifier.fillMaxSize()) {
        SimpleTopBar("Tag editor")
        if (loaded) Text("This is no longer in the library", Modifier.padding(19.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TagEditor(stateKey: String, songs: List<Song>, fields: List<String>) {
    val actions = LocalActions.current
    val ctx = LocalContext.current.applicationContext
    val song = songs.first()
    val state = viewModel(key = stateKey) { TagEditorState(createSavedStateHandle()) }
    var discard by rememberSaveable { mutableStateOf(false) }
    var tagSearch by rememberSaveable { mutableStateOf(false) }
    var coverSearch by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) { state.load(songs) }
    val entry = LocalViewModelStoreOwner.current as? NavBackStackEntry
    // Only while this is still the screen showing: a second pop would close the one behind
    fun leave() { if (actions.nav.currentBackStackEntry?.id == entry?.id) actions.nav.popBackStack() }
    LaunchedEffect(state.done) { if (state.done) leave() }
    // Said over whatever shows, as the save goes on after the screen is left
    val report: (String) -> Unit = { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) state.pick(uri, report) }
    val writable = songs.any(TagWriter::canWrite)
    val editable = state.loaded && writable && !state.unreadable && !state.interrupted && !state.saving
    val changed = state.changed(fields).size + (if (state.cover != null) 1 else 0)
    val write = rememberWriteAccess(onDenied = { report("Not saved: no access to the file") }) {
        if (state.interrupted) state.reload(songs) else state.save(songs, fields, report)
    }
    fun back() { if (changed > 0 && !state.saving) discard = true else leave() }
    androidx.activity.compose.BackHandler(enabled = changed > 0 && !state.saving) { discard = true }
    androidx.compose.material3.Scaffold(
        topBar = {
            SimpleTopBar(
                "Tag editor", if (songs.size > 1) "${song.album} · ${songs.size} songs" else if (changed == 0) "No changes" else "$changed ${if (changed == 1) "CHANGE" else "CHANGES"}",
                onBack = { back() },
            )
        },
        floatingActionButton = {
            if (state.saving || state.interrupted || editable) androidx.compose.material3.FloatingActionButton(
                onClick = {
                    when {
                        state.saving -> {}
                        state.interrupted -> write(songs)
                        changed > 0 -> write(songs.filter(TagWriter::canWrite))
                        else -> actions.toast("No changes")
                    }
                },
                containerColor = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(18.dp),
            ) {
                if (state.saving) androidx.compose.material3.CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Check, "Save")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 19.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                val edit = state.cover
                val shown: Any? = if (edit != null) edit.bytes else state.embedded ?: song.artUri
                androidx.compose.foundation.layout.Box {
                    Artwork(shown, Modifier.size(220.dp), RoundedCornerShape(24.dp))
                    if (editable) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CoverButton(Icons.Outlined.Edit, "Change cover") { pickImage.launch("image/*") }
                        CoverButton(Icons.Outlined.CloudDownload, "Fetch cover art") { coverSearch = true }
                        if (if (edit != null) edit.bytes != null else state.embedded != null) CoverButton(Icons.Outlined.Delete, "Remove") { state.cover = TagWriter.CoverEdit(null) }
                    }
                }
            }
            val problem = when {
                state.interrupted -> "Saving this was interrupted. Tap ✓ to restore the file."
                !writable -> "This file format's tags can't be edited"
                state.unreadable -> "Couldn't read this file's tags"
                else -> null
            }
            if (problem != null) Text(problem, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            if (songs.size == 1) {
                Text(song.fileName, style = MaterialTheme.typography.bodySmall, fontFamily = MonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                androidx.compose.material3.FilledTonalButton(onClick = { tagSearch = true }, enabled = editable, modifier = Modifier.fillMaxWidth().padding(top = 14.dp).height(52.dp)) {
                    Icon(Icons.Outlined.CloudDownload, null); Spacer(Modifier.width(8.dp)); Text("Download tags")
                }
            }
            Text("METADATA · ${fields.size} FIELDS", fontFamily = MonoFamily, letterSpacing = androidx.compose.ui.unit.TextUnit(2f, androidx.compose.ui.unit.TextUnitType.Sp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
            fields.forEach { label ->
                OutlinedTextField(
                    value = state.value(label), onValueChange = { state.edit(label, it) }, label = { Text(if (label == "Genre") "Genres" else label) }, singleLine = true,
                    enabled = editable, shape = RoundedCornerShape(14.dp),
                    keyboardOptions = if (label in NUMERIC) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(96.dp))
        }
    }
    if (tagSearch) TagSearchDialog(
        initialQuery = listOf(state.value("Title").ifBlank { song.title }, state.value("Artist").ifBlank { song.artist }).filter { it.isNotBlank() && it != "Unknown" }.joinToString(" "),
        onPick = { m -> m.fields().forEach { (label, v) -> state.edit(label, v) }; tagSearch = false },
        onClose = { tagSearch = false },
    )
    if (coverSearch) CoverSearchDialog(
        album = state.value("Album").ifBlank { song.album }, artist = state.value("Album artist").ifBlank { state.value("Artist").ifBlank { song.artist } },
        onPick = { state.cover = TagWriter.CoverEdit(it) }, onClose = { coverSearch = false },
    )
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Text("Discard changes?") }, text = { Text("You haven't saved.") },
        confirmButton = { TextButton(onClick = { discard = false; leave() }) { Text("Discard") } },
        dismissButton = { TextButton(onClick = { discard = false }) { Text("Keep editing") } },
    )
}

@Composable
private fun CoverButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    androidx.compose.material3.Surface(onClick = onClick, shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f), modifier = Modifier.size(44.dp)) {
        Icon(icon, label, Modifier.padding(11.dp))
    }
}

/** LRCLIB search: each result offers the kinds of lyrics it has, normal, synced by line or synced by word. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun LyricsSearchSheet(song: Song, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf(song.title) }
    var artist by remember { mutableStateOf(if (song.artist == "Unknown") "" else song.artist) }
    var results by remember { mutableStateOf<List<OnlineMetadata.LyricsMatch>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var token by remember { mutableStateOf(0) }
    LaunchedEffect(token) {
        results = null; error = null
        runCatching { OnlineMetadata.searchLyrics(query, artist) }
            .onSuccess { results = it }.onFailure {
                if (it is CancellationException) throw it
                error = it.message ?: "Network error"; results = emptyList()
            }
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
                            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                if (r.plain.isNotBlank()) AssistChip(onClick = { onPick(r.plain) }, label = { Text("Normal lyrics") })
                                if (r.synced.isNotBlank()) AssistChip(onClick = { onPick(r.synced) }, label = { Text("Synced lyrics") })
                                if (r.wordSynced.isNotBlank()) AssistChip(onClick = { onPick(r.wordSynced) }, label = { Text("Word-synced lyrics") })
                            }
                        }
                    }
                }
            }
        }
    }
}
