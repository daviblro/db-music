package app.musicplayer.ui.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.KeyboardHide
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableLongState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import app.musicplayer.App
import app.musicplayer.data.Song
import app.musicplayer.data.TagWriter
import app.musicplayer.data.db.LyricsEntity
import app.musicplayer.data.formatDuration
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.player.EditLine
import app.musicplayer.ui.player.FullMotion
import app.musicplayer.ui.player.Lyrics
import app.musicplayer.ui.player.LyricsDoc
import app.musicplayer.ui.player.ThinSeekBar
import app.musicplayer.ui.player.decodeLyrics
import app.musicplayer.ui.player.spokenTime
import app.musicplayer.ui.theme.MonoFamily
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val mono = TextStyle(fontFamily = MonoFamily, fontFeatureSettings = "tnum")

/** `mm:ss.d` */
private fun clock(ms: Long) = String.format(Locale.ROOT, "%02d:%02d.%d", ms / 60_000, ms / 1000 % 60, ms / 100 % 10)
private fun offsetLabel(ms: Long) = (if (ms > 0) "+" else "") + String.format(Locale.US, "%,d ms", ms)

/**
 * Playback of the song being edited. When the player has another song loaded, that one is left alone and
 * [LyricsEditorState.idlePosition] is where this one will start.
 */
private class EditorPlayer(private val app: App, private val s: LyricsEditorState, val song: Song, private val pos: MutableLongState) {
    var scrubbing by mutableStateOf(false)
    val isCurrent: Boolean get() = app.player.state.value.current?.id == song.id
    /** The position to stamp: read from the player, not from the last refresh. */
    val now: Long get() = if (isCurrent) app.player.livePosition() else s.idlePosition
    private val end: Long get() = (app.player.state.value.duration.takeIf { isCurrent && it > 0 } ?: song.duration).coerceAtLeast(1)

    fun refresh() { if (!scrubbing) pos.longValue = now.coerceIn(0, end) }

    fun toggle() {
        val at = if (now >= end - 400) 0 else now
        when {
            !isCurrent -> app.player.playNow(song, at)
            app.player.state.value.isPlaying -> app.player.togglePlay()
            else -> { if (at != now) app.player.seekTo(at); app.player.togglePlay() }
        }
    }

    /** Plays from [ms], also when paused. */
    fun playFrom(ms: Long) {
        seek(ms)
        if (!isCurrent || !app.player.state.value.isPlaying) toggle()
    }

    fun seek(ms: Long) {
        val to = ms.coerceIn(0, end)
        if (isCurrent) app.player.seekTo(to) else s.idlePosition = to
        pos.longValue = to
    }
}

@Composable
fun LyricsEditorScreen(id: Long) {
    val lib by App.instance.repository.library.collectAsState()
    LyricsEditor(lib.byId[id] ?: return)
}

@Composable
private fun LyricsEditor(song: Song) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Keyed by song: opening the editor for another song over this one reuses the navigation entry and its ViewModels
    val s = viewModel(key = "lyrics-${song.id}") { LyricsEditorState(createSavedStateHandle()) }
    val settings by app.settings.state.collectAsState()
    val ps by app.player.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val pos = remember { mutableLongStateOf(0L) }
    val player = remember(song.id) { EditorPlayer(app, s, song, pos) }
    val playing = ps.isPlaying && ps.current?.id == song.id
    var search by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf(false) }
    var offsetDialog by remember { mutableStateOf(false) }
    val rawFocus = remember { FocusRequester() }
    var focusRaw by remember { mutableStateOf(false) }

    LaunchedEffect(s) {
        if (s.loaded && s.embedded != null) return@LaunchedEffect
        val inFile = TagWriter.readLyrics(ctx, song).orEmpty()
        s.sidecar = withContext(Dispatchers.IO) { Lyrics.sidecar(song) }
        // Already loaded when unsaved changes were restored
        if (!s.loaded) s.load(Lyrics.choose(app.db.dao().lyrics(song.id).first(), Lyrics.best(inFile, s.sidecar)).orEmpty())
        s.embedded = inFile
    }
    // Follows playback closely while the screen is showing
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player, playing) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    // Stay on this song when it ends instead of moving on to the next one in the queue
                    app.player.stopAtEnd.value = player.isCurrent
                    player.refresh(); delay(if (playing) 33 else 200)
                }
            } finally { app.player.stopAtEnd.value = false }
        }
    }
    LaunchedEffect(focusRaw, s.rawMode) { if (focusRaw && s.rawMode) { rawFocus.requestFocus(); focusRaw = false } }

    fun say(msg: String, undo: Boolean = false) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(msg, if (undo) "Undo" else null, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) s.undo()
        }
    }
    val entry = LocalViewModelStoreOwner.current as? NavBackStackEntry
    /** Whether the editor is still the screen showing: not left, nor covered by another. */
    fun onTop() = actions.nav.currentBackStackEntry?.id == entry?.id
    // Only once, however often it is asked for: a second pop would close the screen behind
    fun leave() { if (onTop()) actions.nav.popBackStack() }
    /** Says how saving went: here, or over whatever shows once the editor is gone. */
    fun finish(msg: String) {
        if (s.leaveAfterSave || !onTop()) actions.toast(msg) else say(msg)
        if (s.leaveAfterSave) leave()
    }
    val embed = rememberWriteAccess(onDenied = { s.saving = false; finish("Lyrics saved in the app only") }) {
        app.scope.launch {
            // Android may have closed the app while its dialog was up: then write what was saved in the app
            val text = if (s.loaded) s.text else app.db.dao().lyrics(song.id).first()?.text ?: return@launch
            val r = TagWriter.write(ctx, song, mapOf("Lyrics" to text))
            withContext(Dispatchers.Main) {
                if (r.isSuccess) {
                    s.embedded = text
                    app.db.dao().saveLyrics(LyricsEntity(song.id, text, s.fileKind.ordinal))
                    // The player may be reading the file that was just rewritten
                    app.player.reloadIfCurrent(song.id)
                }
                s.saving = false
                finish(if (r.isSuccess) "Saved and embedded in the file" else "Saved in the app, but not in the file: ${r.exceptionOrNull()?.message}")
            }
        }
    }
    fun save(thenLeave: Boolean = false) {
        // One write of the file at a time; changes made meanwhile stay unsaved
        if (s.saving) { say("Still saving"); return }
        s.leaveAfterSave = thenLeave
        val text = s.text
        val saved = LyricsEntity(song.id, text, s.fileKind.ordinal)
        app.scope.launch { app.db.dao().saveLyrics(saved) }
        s.markSaved()
        val untimed = s.doc.textLines - s.doc.timedTextLines
        when {
            settings.embedLyrics && !TagWriter.canWrite(song) -> finish("Lyrics saved in the app only: this file's format can't be edited")
            settings.embedLyrics -> {
                s.saving = true
                runCatching { embed(listOf(song)) }.onFailure { s.saving = false; finish("Saved in the app, but not in the file: ${it.message}") }
            }
            s.doc.synced && untimed > 0 -> finish("Lyrics saved. Lines without a time won't show while playing ($untimed)")
            else -> finish("Lyrics saved")
        }
    }
    fun replace(text: String, what: String) {
        if (text.isBlank()) { say("$what is empty"); return }
        val had = s.text.isNotBlank()
        s.replace(text)
        if (had) say("Lyrics replaced", undo = true)
    }
    fun paste() {
        val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.coerceToText(ctx)
        replace(clip?.toString().orEmpty(), "Clipboard")
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val text = readTextFile(ctx, uri)
            if (text == null) say("That isn't a lyrics file") else replace(text, "File")
        }
    }
    val back = { if (s.dirty) leaving = true else leave() }
    BackHandler(enabled = s.dirty) { leaving = true }

    val empty = !s.rawMode && s.text.isBlank()
    val ime = WindowInsets.ime.getBottom(LocalDensity.current) > WindowInsets.navigationBars.getBottom(LocalDensity.current)
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        val embedPending = settings.embedLyrics && s.text.isNotBlank() && s.embedded != null && s.embedded?.trim() != s.text.trim()
        EditorTopBar(
            song, s, showSearch = !empty, canSave = s.loaded && s.embedded != null && !s.saving && (s.dirty || embedPending), embed = settings.embedLyrics,
            onBack = back, onSearch = { search = true }, onPaste = ::paste, onOpen = { picker.launch(arrayOf("*/*")) },
            onEmbed = app.settings::setEmbedLyrics, onSave = { save() },
        )
        ModeStrip(s, empty)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                !s.loaded -> {}
                empty -> EmptyLyrics({ search = true }, ::paste, { picker.launch(arrayOf("*/*")) }) { focusRaw = true; s.openRaw(true) }
                s.rawMode -> RawEditor(s, rawFocus)
                else -> TimingList(s, player, pos, playing)
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        if (ime) ImeBar(s, player, pos, playing) else Dock(s, player, pos, playing, ps.duration.takeIf { ps.current?.id == song.id && it > 0 } ?: song.duration) { offsetDialog = true }
    }

    if (search) LyricsSearchSheet(song, onDismiss = { search = false }) { search = false; replace(it, "Result") }
    if (offsetDialog) OffsetDialog(s.doc.offsetMs, onDismiss = { offsetDialog = false }) { s.setOffset(it); offsetDialog = false }
    if (leaving) AlertDialog(
        onDismissRequest = { leaving = false },
        title = { Text("Save changes?") },
        text = { Text("The lyrics of this song have changes that aren't saved.") },
        confirmButton = { FilledTonalButton(onClick = { leaving = false; save(thenLeave = true) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { leaving = false; leave() }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = { leaving = false }) { Text("Cancel") }
            }
        },
    )
}

/** The file as text, or null when it is too big or binary to be lyrics. */
private suspend fun readTextFile(ctx: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        ctx.contentResolver.openInputStream(uri)?.use { input ->
            val buf = ByteArray(512 * 1024 + 1); var n = 0
            while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
            if (n == buf.size) null else decodeLyrics(buf, n).takeIf { '\u0000' !in it }
        }
    }.getOrNull()
}

// ---------------------------------------------------------------- top

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorTopBar(
    song: Song, s: LyricsEditorState, showSearch: Boolean, canSave: Boolean, embed: Boolean,
    onBack: () -> Unit, onSearch: () -> Unit, onPaste: () -> Unit, onOpen: () -> Unit, onEmbed: (Boolean) -> Unit, onSave: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Column {
                Text("Edit lyrics", style = MaterialTheme.typography.titleLarge, maxLines = 1)
                Text("${song.title} · ${song.artist}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") } },
        actions = {
            if (showSearch) IconButton(onClick = onSearch) { Icon(Icons.Outlined.TravelExplore, "Search online") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    @Composable
                    fun item(icon: ImageVector, label: String, enabled: Boolean = true, close: Boolean = true, onClick: () -> Unit) =
                        DropdownMenuItem(text = { Text(label) }, leadingIcon = { Icon(icon, null) }, enabled = enabled, onClick = { if (close) menu = false; onClick() })
                    item(Icons.AutoMirrored.Filled.Undo, "Undo", s.canUndo, close = false) { s.undo() }
                    item(Icons.AutoMirrored.Filled.Redo, "Redo", s.canRedo, close = false) { s.redo() }
                    HorizontalDivider()
                    item(Icons.Outlined.ContentPaste, "Paste from clipboard", onClick = onPaste)
                    item(Icons.Outlined.FileOpen, "Open .lrc / .txt file", onClick = onOpen)
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Column { Text("Embed in audio file"); Text("When saving", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                        trailingIcon = { Switch(embed, onCheckedChange = null) }, onClick = { onEmbed(!embed) },
                    )
                }
            }
            FilledIconButton(
                onClick = onSave, enabled = canSave, modifier = Modifier.padding(horizontal = 4.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
            ) { Icon(Icons.Default.Check, "Save lyrics") }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.statusBarsPadding(), windowInsets = WindowInsets(0),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeStrip(s: LyricsEditorState, empty: Boolean) {
    val d = s.doc
    val total = d.textLines
    val lines = if (total == 1) "LINE" else "LINES"
    val label = when {
        !s.loaded -> ""
        total == 0 -> "EMPTY"
        s.showTimes && d.timedTextLines < total -> "SYNCING · ${d.timedTextLines}/$total"
        d.wordSynced -> "WORD-SYNCED · $total"
        d.synced -> "SYNCED · $total $lines"
        else -> "PLAIN · $total $lines"
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 19.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = mono.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), color = MaterialTheme.colorScheme.primary, maxLines = 1, modifier = Modifier.weight(1f))
        if (!empty && s.loaded) SingleChoiceSegmentedButtonRow(Modifier.width(176.dp).height(36.dp)) {
            listOf(false to if (s.showTimes) "Timing" else "Lines", true to "Raw").forEachIndexed { i, (raw, name) ->
                SegmentedButton(
                    selected = s.rawMode == raw, onClick = { s.openRaw(raw) }, shape = SegmentedButtonDefaults.itemShape(i, 2), icon = {},
                    contentPadding = PaddingValues(horizontal = 6.dp),
                ) { Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1) }
            }
        }
    }
}

// ---------------------------------------------------------------- empty

@Composable
private fun EmptyLyrics(onSearch: () -> Unit, onPaste: () -> Unit, onOpen: () -> Unit, onType: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.Lyrics, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("No lyrics yet", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 10.dp))
        Text("Add plain or synced (.lrc) lyrics", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 20.dp))
        Surface(onClick = onSearch, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.TravelExplore, null)
                Text("Search online (LRCLIB)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SourceCard(Icons.Outlined.ContentPaste, "Paste", onPaste)
            SourceCard(Icons.Outlined.FileOpen, "Open file", onOpen)
        }
        TextButton(onClick = onType, modifier = Modifier.padding(top = 10.dp)) {
            Icon(Icons.Outlined.Edit, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Start typing")
        }
    }
}

@Composable
private fun RowScope.SourceCard(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(16.dp), color = Color.Transparent, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.weight(1f).height(52.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(10.dp)); Text(label, style = MaterialTheme.typography.titleSmall)
        }
    }
}

// ---------------------------------------------------------------- raw text

/** Colours the time tags so a new line is easy to tell from a wrapped one. */
private data class TimeTagColors(private val line: Color, private val word: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        fun spans(tag: Regex, style: SpanStyle) = tag.findAll(text.text).map { AnnotatedString.Range(style, it.range.first, it.range.last + 1) }
        return TransformedText(
            AnnotatedString(text.text, (spans(LyricsDoc.timeTag, SpanStyle(color = line, fontWeight = FontWeight.Medium)) + spans(LyricsDoc.wordTag, SpanStyle(color = word))).toList()),
            OffsetMapping.Identity,
        )
    }
}

@Composable
private fun RawEditor(s: LyricsEditorState, focus: FocusRequester) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    OutlinedTextField(
        value = s.raw, onValueChange = s::type, placeholder = { Text("Type or paste plain or synced lyrics") },
        textStyle = if (s.doc.synced) mono.copy(fontSize = 14.sp, lineHeight = 22.sp) else MaterialTheme.typography.bodyLarge,
        visualTransformation = remember(primary, muted) { TimeTagColors(primary, muted) },
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp).padding(bottom = 8.dp).focusRequester(focus),
    )
}

// ---------------------------------------------------------------- timing

@Composable
private fun TimingList(s: LyricsEditorState, player: EditorPlayer, pos: MutableLongState, playing: Boolean) {
    val doc = s.doc
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var follow by remember { mutableStateOf(true) }
    val activeId by remember { derivedStateOf { s.doc.let { d -> d.lines.getOrNull(d.activeIndex(pos.longValue))?.id } } }
    val activeAt = doc.lines.firstOrNull { it.id == activeId }?.let(doc::shownAt) ?: -1
    var editing by remember { mutableStateOf<Pair<EditLine, Boolean>?>(null) } // line, and whether to add one below it instead
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) follow = false }
    LaunchedEffect(playing) { if (playing) follow = true }
    // Keeps the playing line (or, while tapping along, the next one to time) a third of the way down
    val stamping = s.selected != null && !s.trayOpen
    LaunchedEffect(activeId, s.selected, stamping, follow, doc.synced) {
        if (!follow) return@LaunchedEffect
        val target = doc.lines.indexOfFirst { it.id == if (stamping) s.selected else activeId }
        if (target < 0) return@LaunchedEffect
        val picked = if (s.trayOpen) doc.lines.indexOfFirst { it.id == s.selected } else -1
        // Don't scroll away the line whose tools are open
        if (picked >= 0 && picked !in target - 1..target + 1) { follow = false; return@LaunchedEffect }
        list.glideTo(target + 1)
    }
    // Opened tools scroll up clear of the dock and the Follow button, as they unfold
    val clear = with(LocalDensity.current) { 64.dp.roundToPx() }
    LaunchedEffect(s.selected, s.trayOpen) {
        if (s.trayOpen) withTimeoutOrNull(500) {
            snapshotFlow { list.layoutInfo.run { visibleItemsInfo.firstOrNull { it.key == s.selected }?.let { it.offset + it.size + clear - viewportEndOffset } ?: 0 } }
                .collect { if (it > 0) list.scrollBy(it.toFloat()) }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = list, contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 72.dp), modifier = Modifier.fillMaxSize()) {
            item(key = "top") {
                if (!s.showTimes) SyncPrompt { s.startSyncing() }
                else {
                    val first = doc.lines.mapNotNull(doc::shownAt).minOrNull()
                    Text(
                        if (first == null) "PLAY, THEN TAP STAMP AS EACH LINE STARTS" else "FIRST LINE AT ${LyricsDoc.formatTime(first)}",
                        style = mono.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (first == null || activeAt < 0) 1f else 0.45f),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    )
                }
            }
            items(doc.lines, key = { it.id }) { line ->
                val at = doc.shownAt(line)
                if (at == null && line.text.isBlank()) { Spacer(Modifier.height(14.dp)); return@items }
                LineRow(
                    line, at, clamped = line.timeMs != null && line.timeMs + doc.offsetMs < 0, showTime = s.showTimes,
                    active = line.id == activeId, past = at != null && at < activeAt, selected = line.id == s.selected,
                    // Playback stays where it is, so the line can be set to that moment
                    onClick = { s.select(line.id) },
                    onStamp = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); s.setTime(line.id, player.now) },
                ) {
                    LineTools(
                        line, s, pos,
                        onNow = { following ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (following) s.shiftFrom(line.id, player.now) else s.setTime(line.id, player.now)
                        },
                        onPlay = { at?.let(player::playFrom) }, onEdit = { below -> editing = line to below },
                    )
                }
            }
        }
        FollowPill(visible = !follow && doc.synced) {
            s.deselect(); follow = true
            scope.launch { doc.lines.indexOfFirst { it.id == activeId }.let { if (it >= 0) list.glideTo(it + 1) } }
        }
    }
    editing?.let { (line, below) ->
        LineDialog(if (below) "New line" else "Edit line", if (below) "" else line.text, onDismiss = { editing = null }) {
            if (below) s.insertBelow(line.id, it) else s.setText(line.id, it)
            editing = null
        }
    }
}

private suspend fun LazyListState.glideTo(index: Int) = withContext(FullMotion) {
    animateScrollToItem(index, -(layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset) / 3)
}

@Composable
private fun BoxScope.FollowPill(visible: Boolean, onClick: () -> Unit) {
    AnimatedVisibility(visible, Modifier.align(Alignment.BottomEnd).padding(12.dp)) {
        Surface(onClick = onClick, shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 4.dp) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.MyLocation, null, Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                Text("Follow", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SyncPrompt(onStart: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
            Text("UNSYNCED LYRICS", style = mono.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), color = MaterialTheme.colorScheme.primary)
            Text("Tap along while the song plays to time each line.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
            FilledTonalButton(onClick = onStart, modifier = Modifier.align(Alignment.End)) {
                Icon(Icons.Outlined.Timer, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Start syncing")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LineRow(
    line: EditLine, at: Long?, clamped: Boolean, showTime: Boolean, active: Boolean, past: Boolean, selected: Boolean,
    onClick: () -> Unit, onStamp: () -> Unit, tools: @Composable () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    val bg by animateColorAsState(if (active) c.surfaceContainerHighest else Color.Transparent, tween(150), label = "line")
    val fg by animateColorAsState(c.onSurface.copy(alpha = if (active || selected) 1f else if (past) 0.45f else 0.85f), tween(150), label = "text")
    Surface(shape = shape, color = bg, border = if (selected) BorderStroke(1.dp, c.primary) else null, modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        Column(Modifier.drawBehind { if (active) drawRect(c.primary, size = Size(3.dp.toPx(), size.height)) }) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(start = 8.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)) {
                if (showTime) {
                    Text(
                        if (at == null) "--:--.--" else LyricsDoc.formatTime(at) + if (clamped) "!" else "",
                        style = mono.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), maxLines = 1, textAlign = TextAlign.Center,
                        color = when { clamped -> c.tertiary; active -> c.onPrimaryContainer; past -> c.onSurfaceVariant.copy(alpha = 0.6f); else -> c.onSurfaceVariant },
                        modifier = Modifier.widthIn(min = 82.dp).clip(RoundedCornerShape(8.dp)).background(if (active) c.primaryContainer else Color.Transparent)
                            .combinedClickable(onClick = onClick, onLongClickLabel = "Set to the current time", onLongClick = onStamp).padding(horizontal = 4.dp, vertical = 5.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    line.text.ifBlank { "♪" }, color = fg, modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
                )
            }
            if (selected) tools()
        }
    }
}

@Composable
private fun LineTools(
    line: EditLine, s: LyricsEditorState, pos: MutableLongState, onNow: (following: Boolean) -> Unit, onPlay: () -> Unit, onEdit: (below: Boolean) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    AnimatedVisibility(s.trayOpen) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PositionLabel(pos)
            Row(Modifier.fillMaxWidth().padding(end = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NowButton("This line", Icons.Outlined.Timer, true, Modifier.weight(1f)) { onNow(false) }
                NowButton("This + all after", Icons.Default.KeyboardDoubleArrowDown, line.timeMs != null, Modifier.weight(1.35f)) { onNow(true) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                HoldButton("0.1 seconds earlier", line.timeMs != null, onStep = { s.nudge(line.id, -100L) }) { Text("−0.1s", style = mono.copy(fontSize = 13.sp)) }
                HoldButton("0.1 seconds later", line.timeMs != null, onStep = { s.nudge(line.id, 100L) }) { Text("+0.1s", style = mono.copy(fontSize = 13.sp)) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onPlay, enabled = line.timeMs != null, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.PlayArrow, "Play from this line", Modifier.size(22.dp)) }
                IconButton(onClick = { onEdit(false) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.Edit, "Edit line", Modifier.size(20.dp)) }
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.MoreVert, "Line options", Modifier.size(20.dp)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Insert line below") }, onClick = { menu = false; onEdit(true) })
                        DropdownMenuItem(text = { Text("Clear time") }, enabled = line.timeMs != null, onClick = { menu = false; s.clearTime(line.id) })
                        DropdownMenuItem(text = { Text("Delete line") }, onClick = { menu = false; s.delete(line) })
                    }
                }
            }
        }
    }
}

/** On its own, so that only this text is redrawn while the song plays. */
@Composable
private fun PositionLabel(pos: MutableLongState) = Text(
    "MOVE TO ${clock(pos.longValue)}", style = mono.copy(fontSize = 11.sp, letterSpacing = 1.2.sp),
    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp),
)

@Composable
private fun NowButton(label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick, enabled = enabled, contentPadding = PaddingValues(horizontal = 10.dp), modifier = modifier.height(40.dp),
        colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    ) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** A button that repeats while held, faster after a while. [onStep] gets how many steps to take at once. */
@Composable
private fun HoldButton(
    label: String, enabled: Boolean = true, modifier: Modifier = Modifier, everyMs: Long = 120, fast: Int = 1,
    onStep: (Int) -> Unit, content: @Composable () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val step by rememberUpdatedState<(Int) -> Unit> { n -> haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onStep(n) }
    var pressed by remember { mutableStateOf(false) }
    Surface(
        shape = CircleShape, color = if (pressed) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.alpha(if (enabled) 1f else 0.38f)
            .semantics(mergeDescendants = true) {
                role = Role.Button; contentDescription = label
                if (enabled) onClick { step(1); true } else disabled()
            }
            .pointerInput(enabled) {
                if (enabled) coroutineScope {
                    awaitEachGesture {
                        awaitFirstDown()
                        pressed = true
                        var repeated = false
                        val hold = launch {
                            delay(400)
                            repeated = true
                            var held = 400L
                            while (true) { step(if (held >= 1500) fast else 1); delay(everyMs); held += everyMs }
                        }
                        val up = waitForUpOrCancellation()
                        hold.cancel(); pressed = false
                        if (up != null) { up.consume(); if (!repeated) step(1) }
                    }
                }
            },
    ) { Box(Modifier.height(40.dp).widthIn(min = 40.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun LineDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(text, { text = it.replace('\n', ' ') }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onDone(text) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun OffsetDialog(initial: Long, onDismiss: () -> Unit, onDone: (Long) -> Unit) {
    var text by remember { mutableStateOf("$initial") }
    val value = text.trim().replace('−', '-').removePrefix("+").toLongOrNull()
    val ok = value != null && abs(value) <= LyricsEditorState.MAX_OFFSET
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Offset") },
        text = {
            Column {
                Text("Minus shows every line earlier, plus shows it later.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    text, { text = it }, singleLine = true, isError = !ok, suffix = { Text("ms") }, textStyle = mono.copy(fontSize = 16.sp),
                    supportingText = { if (!ok) Text("From -30000 to 30000") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(-1000L, -500L, 500L, 1000L).forEach { by ->
                        OutlinedButton(
                            onClick = { text = "${((value ?: 0) + by).coerceIn(-LyricsEditorState.MAX_OFFSET, LyricsEditorState.MAX_OFFSET)}" },
                            contentPadding = PaddingValues(0.dp), modifier = Modifier.weight(1f),
                        ) { Text(if (by > 0) "+$by" else "−${-by}", style = mono.copy(fontSize = 12.sp), maxLines = 1) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { value?.let(onDone) }, enabled = ok) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------- playback

@Composable
private fun PlayButton(playing: Boolean, size: Int, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick, modifier = Modifier.size(size.dp),
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer),
    ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play") }
}

@Composable
private fun JumpButton(seconds: Int, player: EditorPlayer) {
    HoldButton(if (seconds < 0) "Back 3 seconds" else "Forward 3 seconds", everyMs = 300, onStep = { player.seek(player.now + seconds * 1000) }) {
        Text(if (seconds < 0) "−3s" else "+3s", style = mono.copy(fontSize = 13.sp))
    }
}

/** Offset, seek bar and transport, under the lyrics. */
@Composable
private fun Dock(s: LyricsEditorState, player: EditorPlayer, pos: MutableLongState, playing: Boolean, duration: Long, onOffset: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val c = MaterialTheme.colorScheme
    val doc = s.doc
    Surface(shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = c.surfaceContainer, border = BorderStroke(1.dp, c.outlineVariant), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 6.dp)) {
            if (doc.synced) {
                if (doc.clampedLines > 0) Text(
                    if (doc.clampedLines == 1) "1 line held at 00:00.00" else "${doc.clampedLines} lines held at 00:00.00",
                    style = mono.copy(fontSize = 11.sp), color = c.tertiary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                )
                Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("OFFSET", style = mono.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), color = c.primary, modifier = Modifier.weight(1f))
                    HoldButton("Lyrics 0.1 seconds earlier", fast = 5, onStep = { s.setOffset(doc.offsetMs - 100 * it) }) { Icon(Icons.Default.Remove, null, Modifier.size(20.dp)) }
                    Text(
                        offsetLabel(doc.offsetMs), style = mono.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium), textAlign = TextAlign.Center, maxLines = 1,
                        color = if (doc.offsetMs == 0L) c.onSurfaceVariant else c.primary,
                        modifier = Modifier.widthIn(min = 100.dp).clip(CircleShape).clickable(onClickLabel = "Type an offset", onClick = onOffset).padding(vertical = 11.dp),
                    )
                    HoldButton("Lyrics 0.1 seconds later", fast = 5, onStep = { s.setOffset(doc.offsetMs + 100 * it) }) { Icon(Icons.Default.Add, null, Modifier.size(20.dp)) }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        IconButton(onClick = { s.setOffset(0) }, enabled = doc.offsetMs != 0L, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Default.RestartAlt, "Reset offset", Modifier.size(20.dp), tint = if (doc.offsetMs != 0L) c.primary else LocalContentColor.current)
                        }
                    }
                }
            }
            SeekRow(player, pos, duration)
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                JumpButton(-3, player)
                Spacer(Modifier.width(14.dp))
                PlayButton(playing, 48, player::toggle)
                Spacer(Modifier.width(14.dp))
                JumpButton(3, player)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (s.showTimes && !s.rawMode) FilledTonalButton(
                        onClick = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); s.stamp(player.now) },
                        enabled = s.stampTarget != null, contentPadding = PaddingValues(horizontal = 12.dp),
                    ) { Text("Stamp", maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun SeekRow(player: EditorPlayer, pos: MutableLongState, duration: Long) {
    val style = mono.copy(fontSize = 11.sp)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clock(pos.longValue), style = style, color = color, modifier = Modifier.width(54.dp))
        // The bar keeps the first callbacks it gets, so they read the current values
        val p by rememberUpdatedState(player)
        val total by rememberUpdatedState(duration.coerceAtLeast(1))
        ThinSeekBar(
            value = (pos.longValue.toFloat() / total).coerceIn(0f, 1f),
            onChange = { p.scrubbing = true; pos.longValue = (it * total).toLong() },
            onDone = { p.seek(pos.longValue); p.scrubbing = false },
            modifier = Modifier.weight(1f).height(36.dp),
            track = player.song.id,
            spoken = "${spokenTime(pos.longValue)} of ${spokenTime(duration)}",
        )
        Text(formatDuration(duration), style = style, color = color, textAlign = TextAlign.End, modifier = Modifier.width(48.dp))
    }
}

/** The dock's place while the keyboard is open. */
@Composable
private fun ImeBar(s: LyricsEditorState, player: EditorPlayer, pos: MutableLongState, playing: Boolean) {
    val focus = LocalFocusManager.current
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.height(48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlayButton(playing, 40, player::toggle)
            JumpButton(-3, player)
            Text(clock(pos.longValue), style = mono.copy(fontSize = 12.sp), maxLines = 1)
            JumpButton(3, player)
            Spacer(Modifier.weight(1f))
            if (s.rawMode) FilledTonalButton(onClick = { s.insertTime(player.now) }, contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.height(36.dp)) {
                Icon(Icons.Outlined.Timer, "Insert the current time", Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Time", maxLines = 1)
            }
            IconButton(onClick = { focus.clearFocus() }, modifier = Modifier.size(40.dp)) { Icon(Icons.Outlined.KeyboardHide, "Hide keyboard") }
        }
    }
}
