package app.musicplayer.ui.screens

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

/** Runs [onGranted] once the user grants write access to the song (API 30+ consent dialog). */
@Composable
private fun rememberWriteAccess(onGranted: () -> Unit): (Song) -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { if (it.resultCode == Activity.RESULT_OK) onGranted() }
    return { song ->
        // Folder-granted documents are already writable; MediaStore songs need the consent dialog.
        if (Build.VERSION.SDK_INT >= 30 && !song.isDocument) {
            val req = MediaStore.createWriteRequest(ctx.contentResolver, listOf(song.uri))
            launcher.launch(IntentSenderRequest.Builder(req.intentSender).build())
        } else onGranted()
    }
}

@Composable
fun TagEditorScreen(id: Long) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val lib by app.repository.library.collectAsState()
    val song = lib.byId[id] ?: return
    val values = remember { mutableStateMapOf<String, String>() }
    val original = remember { mutableStateMapOf<String, String>() }
    var discard by remember { mutableStateOf(false) }
    var embedded by remember { mutableStateOf<ByteArray?>(null) }
    var coverEdit by remember { mutableStateOf<TagWriter.CoverEdit?>(null) }
    var tagSearch by remember { mutableStateOf(false) }
    var coverSearch by remember { mutableStateOf(false) }
    LaunchedEffect(id) {
        TagWriter.read(ctx, song).let { values.putAll(it); original.putAll(it) }
        embedded = TagWriter.readCover(ctx, song)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { coverEdit = TagWriter.CoverEdit(it) }
    }
    val changed = TagWriter.FIELDS.keys.count { (values[it] ?: "") != (original[it] ?: "") } + (if (coverEdit != null) 1 else 0)
    val write = rememberWriteAccess {
        app.scope.launch {
            val r = TagWriter.write(ctx, song, values.filterKeys { it in TagWriter.FIELDS.keys }, coverEdit)
            actions.toast(if (r.isSuccess) "Tags saved successfully" else "Error: ${r.exceptionOrNull()?.message}")
            if (r.isSuccess) { kotlinx.coroutines.delay(800); app.repository.refresh(); actions.nav.popBackStack() }
        }
    }
    androidx.activity.compose.BackHandler(enabled = changed > 0) { discard = true }
    Column(Modifier.fillMaxSize().imePadding()) {
        SimpleTopBar("Tag editor", if (changed == 0) "No changes" else "$changed ${if (changed == 1) "CHANGE" else "CHANGES"}") {
            IconButton(enabled = changed > 0, onClick = { write(song) }) { Icon(Icons.Default.Check, "Save") }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                val shown: Any? = coverEdit?.let { it.bytes } ?: embedded ?: song.artUri
                Artwork(shown, Modifier.size(80.dp), RoundedCornerShape(13.dp))
                Spacer(Modifier.width(13.dp))
                Column {
                    Text(song.fileName, style = MaterialTheme.typography.titleMedium)
                    Text(song.path, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                AssistChip(onClick = { tagSearch = true }, label = { Text("Download tags") }, leadingIcon = { Icon(Icons.Outlined.CloudDownload, null) })
                AssistChip(onClick = { pickImage.launch("image/*") }, label = { Text("Change cover") }, leadingIcon = { Icon(Icons.Outlined.Image, null) })
                AssistChip(onClick = { coverSearch = true }, label = { Text("Fetch cover art") }, leadingIcon = { Icon(Icons.Outlined.ImageSearch, null) })
                if ((coverEdit?.bytes ?: embedded) != null) AssistChip(onClick = { coverEdit = TagWriter.CoverEdit(null) }, label = { Text("Remove") }, leadingIcon = { Icon(Icons.Outlined.HideImage, null) })
            }
            TagWriter.FIELDS.keys.forEach { label ->
                OutlinedTextField(
                    value = values[label] ?: "", onValueChange = { values[label] = it }, label = { Text(label) }, singleLine = true,
                    keyboardOptions = if (label in listOf("Year", "Track number", "Track total", "Disc number", "Disc total")) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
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
fun LyricsEditorScreen(id: Long) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val lib by app.repository.library.collectAsState()
    val song = lib.byId[id] ?: return
    val stored by app.db.dao().lyrics(id).collectAsState(initial = null)
    var text by remember { mutableStateOf<String?>(null) }
    var askEmbed by remember { mutableStateOf(false) }
    LaunchedEffect(stored) {
        if (text == null) text = stored?.text ?: Lyrics.sidecar(song) ?: TagWriter.read(ctx, song)["Lyrics"].orEmpty()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) text = ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
    }
    val embed = rememberWriteAccess {
        app.scope.launch {
            val r = TagWriter.write(ctx, song, mapOf("Lyrics" to text.orEmpty()))
            actions.toast(if (r.isSuccess) "Lyrics embedded successfully" else "Error: ${r.exceptionOrNull()?.message}")
            actions.nav.popBackStack()
        }
    }
    val parsed = remember(text) { text?.let { Lyrics.parse(it) } }
    Column(Modifier.fillMaxSize().imePadding()) {
        SimpleTopBar("Edit lyrics", song.title) {
            IconButton(onClick = {
                app.scope.launch { app.db.dao().saveLyrics(LyricsEntity(id, text.orEmpty())) }
                askEmbed = true
            }) { Icon(Icons.Default.Check, "Save lyrics") }
        }
        Row(Modifier.padding(horizontal = 13.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AssistChip(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (clip.isNullOrEmpty()) actions.toast("Clipboard is empty") else text = clip
            }, label = { Text("Paste from clipboard") }, leadingIcon = { Icon(Icons.Outlined.ContentPaste, null) })
            AssistChip(onClick = { picker.launch(arrayOf("*/*")) }, label = { Text("Open .lrc / .ttml / .txt file") }, leadingIcon = { Icon(Icons.Outlined.FileOpen, null) })
        }
        Text(
            when { parsed == null || text.isNullOrEmpty() -> "Plain or synced"; parsed.synced -> "Lrc · Synced · ${parsed.lines.size} lines"; else -> "Plain text · ${parsed.lines.size} lines" },
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 17.dp, vertical = 7.dp),
        )
        OutlinedTextField(
            value = text.orEmpty(), onValueChange = { text = it }, placeholder = { Text("Paste synced or normal lyrics here") },
            modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 13.dp, vertical = 7.dp),
        )
    }
    if (askEmbed) AlertDialog(
        onDismissRequest = { askEmbed = false; actions.nav.popBackStack() },
        title = { Text("Embed lyrics in the song?") },
        text = { Text("Lyrics are saved in the app. Embedding also writes them into the audio file's tags.") },
        confirmButton = { TextButton(onClick = { askEmbed = false; embed(song) }) { Text("Embed") } },
        dismissButton = { TextButton(onClick = { askEmbed = false; actions.nav.popBackStack() }) { Text("Save") } },
    )
}
