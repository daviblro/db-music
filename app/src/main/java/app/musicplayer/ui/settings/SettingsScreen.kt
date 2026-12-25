package app.musicplayer.ui.settings

import androidx.compose.material3.Switch
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Autorenew
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.OutlinedButton
import app.musicplayer.R
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import android.content.SharedPreferences
import android.text.format.DateUtils
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import app.musicplayer.ui.components.ArtistImages
import app.musicplayer.ui.screens.eqGainsFor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.zIndex
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.DragHandle
import app.musicplayer.ui.player.NowPlayingBackground
import app.musicplayer.update.ChangelogSheet
import app.musicplayer.update.PROJECT_URL
import app.musicplayer.update.UpdateDialog
import app.musicplayer.update.UpdateState
import app.musicplayer.update.Updater
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlin.math.roundToInt
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.ui.theme.MonoFamily
import app.musicplayer.data.NameSplitter
import app.musicplayer.App
import app.musicplayer.BuildConfig
import app.musicplayer.data.BackupManager
import app.musicplayer.data.BottomTab
import app.musicplayer.data.ExtraFormats
import app.musicplayer.data.HomeRow
import app.musicplayer.data.NowPlayingTheme
import app.musicplayer.data.Palette
import app.musicplayer.data.ThemeMode
import app.musicplayer.data.db.BlacklistEntity
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.theme.seedScheme
import kotlinx.coroutines.launch

private data class Entry(val icon: ImageVector, val title: String, val summary: String, val page: String, val keywords: String)

private val SECTIONS = listOf(
    "Look & feel" to listOf(
        Entry(Icons.Outlined.Palette, "Themes & Colors", "Change theme, accent color and highlight color", "themes", "theme dark light amoled material you palette color"),
        Entry(Icons.Outlined.PlayCircle, "Now playing", "Themes, extra controls and display content", "nowplaying", "now playing theme volume song info extra controls"),
        Entry(Icons.Outlined.Dashboard, "Customization", "Home tabs, details page", "customization", "tabs home rows see all"),
    ),
    "Content" to listOf(
        Entry(Icons.Outlined.LibraryMusic, "Library", "Multiple artists and genres, Filters, navigation", "library", "blacklist whitelist folders separators symbols split artists genres singles duration range filter album artist"),
        Entry(Icons.AutoMirrored.Filled.QueueMusic, "Playlists", "Recently added and recently played playlist duration, import and export", "playlists", "playlist export last added recently played"),
        Entry(Icons.Outlined.Image, "Images", "Artwork, metadata downloads and the image cache", "images", "cache images mediastore artwork metadata"),
    ),
    "Playback" to listOf(
        Entry(Icons.Outlined.VolumeUp, "Audio", "Fade audio, replay gain, gapless playback etc", "audio", "fade crossfade gapless replaygain equalizer auto play headset ducking"),
    ),
    "App" to listOf(
        Entry(Icons.Outlined.Backup, "Backup & restore", "Save playlists, settings and history to a file", "backup", "backup restore automatic"),
        Entry(Icons.Outlined.Info, "About", "App version, licenses and credits", "about", "about version licenses"),
    ),
)

@Composable
fun SettingsScreen() {
    val actions = LocalActions.current
    var query by rememberSaveable { mutableStateOf("") }
    fun open(page: String) = actions.navigate(when (page) { "about" -> Routes.ABOUT; "equalizer" -> Routes.EQUALIZER; else -> Routes.settings(page) })
    SettingsPageScaffold("Settings") {
        item {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(52.dp)) {
                Row(Modifier.padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.text.BasicTextField(
                        query, { query = it }, singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, letterSpacing = 0.sp),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                        decorationBox = { inner -> if (query.isEmpty()) Text("Find a setting", fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant); inner() },
                    )
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") }
                }
            }
        }
        val q = query.trim()
        if (q.isEmpty()) SECTIONS.forEach { (section, entries) ->
            group(section) {
                entries.forEachIndexed { i, e -> if (i > 0) Divider(); NavRow(e.icon, e.title, e.summary) { open(e.page) } }
            }
        } else {
            val pages = SECTIONS.flatMap { it.second }.filter { (it.title + " " + it.summary + " " + it.keywords).contains(q, true) }
            val settings = findSettings(q).filter { Build.VERSION.SDK_INT >= 31 || it.title != "Use system Material You" }
            if (pages.isEmpty() && settings.isEmpty()) item { Text("No settings match", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
            if (settings.isNotEmpty()) group("Settings") {
                settings.forEachIndexed { i, hit -> if (i > 0) Divider(); ClickRow(hit.title, "In ${PAGE_TITLES[hit.page]}") { open(hit.page) } }
            }
            if (pages.isNotEmpty()) group("Pages") {
                pages.forEachIndexed { i, e -> if (i > 0) Divider(); NavRow(e.icon, e.title, e.summary) { open(e.page) } }
            }
        }
    }
}

@Composable
fun SettingsPage(page: String) {
    when (page) {
        "themes" -> ThemesPage()
        "nowplaying" -> NowPlayingPage()
        "customization" -> CustomizationPage()
        "tabs" -> ReorderPage("Bottom tabs", "Reorder and set visibility of bottom tabs", BottomTab.entries.map { it to it.title }, App.instance.settings.state.collectAsState().value.tabs, minSelected = 2, maxSelected = 5) { App.instance.settings.setTabs(it) }
        "homerows" -> ReorderPage("Home rows", "Reorder and set visibility of home rows", HomeRow.entries.map { it to it.title }, App.instance.settings.state.collectAsState().value.homeRows, minSelected = 1) { App.instance.settings.setHomeRows(it) }
        "library" -> LibraryPage()
        "blacklist" -> BlacklistPage()
        "whitelist" -> WhitelistPage()
        "playlists" -> PlaylistsPage()
        "images" -> ImagesPage()
        "audio" -> AudioPage()
        "backup" -> BackupPage()
        else -> SettingsScreen()
    }
}

@Composable
private fun ThemesPage() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Themes & Colors", "How the app looks. Pick the brightness, then choose a palette that flavours every surface.") {
        group("Appearance") {
            SegmentRow("App theme", "Follow the system, or pin to light or dark.", listOf(ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark", ThemeMode.SYSTEM to "System"), s.themeMode, app.settings::setTheme)
            Divider()
            if (Build.VERSION.SDK_INT >= 31) {
                SwitchRow("Use system Material You", "Match the colours from your phone's wallpaper. Turn off to pick a curated palette below.", s.materialYou, onChange = app.settings::setMaterialYou)
                Divider()
            }
            SwitchRow("Use extra dark colors", "Use darker colors for small battery savings on AMOLED screens.", s.amoled, enabled = s.themeMode != ThemeMode.LIGHT, onChange = app.settings::setAmoled)
        }
        group("Custom palette") {
            val dark = s.themeMode != ThemeMode.LIGHT
            val enabled = !(s.materialYou && Build.VERSION.SDK_INT >= 31)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(10.dp)) {
                Palette.entries.forEach { p ->
                    ColorDot(seedScheme(p.seed, dark, false).primary, s.palette == p && enabled, p.title) {
                        app.settings.setPalette(p); if (!enabled) app.settings.setMaterialYou(false)
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPlayingPage() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Now playing", "How the now-playing screen looks and what controls it shows.") {
        group(null) {
            var themeOpen by rememberSaveable { mutableStateOf(false) }
            ClickRow("Now Playing Theme", null, s.nowPlayingTheme.title, dropdown = true) { themeOpen = true }
            if (themeOpen) NowPlayingThemeDialog(s.nowPlayingTheme, { themeOpen = false }) { app.settings.setNowPlayingTheme(it); themeOpen = false }
            Divider()
            SwitchRow("Show song info", "Show song information such as file format, bitrate and frequency in the main player", s.showSongInfo, onChange = app.settings::setShowSongInfo)
            Divider()
            SwitchRow("Show volume slider", "Show volume slider in the main player", s.showVolumeSlider, onChange = app.settings::setShowVolume)
            Divider()
            SwitchRow("Extra controls", "Add previous and forward button in the mini player", s.extraControls, onChange = app.settings::setExtraControls)
        }
    }
}

@Composable
private fun CustomizationPage() {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    var tabsOpen by rememberSaveable { mutableStateOf(false) }
    var rowsOpen by rememberSaveable { mutableStateOf(false) }
    if (tabsOpen) SlotSheet(
        "Tab bar", "Five fit at the bottom of every screen. Drag to reorder. Tap − to hide, + to show.",
        BottomTab.entries.map { it to it.title }, s.tabs, max = 5, fullMessage = "Tab bar is full. Hide one to add another.",
        minMessage = "Keep at least one tab in the bar.", onDismiss = { tabsOpen = false },
    ) { app.settings.setTabs(it) }
    if (rowsOpen) SlotSheet(
        "Home rows", "Drag to reorder. Tap − to hide, + to show. Keep at least one row.",
        HomeRow.entries.map { it to it.title }, s.homeRows, max = Int.MAX_VALUE, fullMessage = "",
        minMessage = "Keep at least one row.", onDismiss = { rowsOpen = false },
    ) { app.settings.setHomeRows(it) }
    SettingsPageScaffold("Customization", "Tailor what you see on the home and details screens.") {
        group("Home") {
            ClickRow("Manage bottom tabs", "Reorder and set visibility of bottom tabs") { tabsOpen = true }
            Divider()
            ClickRow("Manage home rows", "Reorder or hide sections shown on the home tab") { rowsOpen = true }
        }
        group("Details") {
            SwitchRow("Show See all button", "Show or hide See all button in details page.", s.showSeeAll, onChange = app.settings::setShowSeeAll)
        }
    }
}

@Composable
private fun <T> ReorderPage(title: String, desc: String, all: List<Pair<T, String>>, current: List<T>, minSelected: Int, maxSelected: Int = Int.MAX_VALUE, onSave: (List<T>) -> Unit) {
    val actions = LocalActions.current
    // ordered list: enabled ones first in saved order, then the hidden ones
    val ordered = current + all.map { it.first }.filter { it !in current }
    val label = all.toMap()
    SettingsPageScaffold(title, desc) {
        group(null) {
            ordered.forEachIndexed { i, item ->
                if (i > 0) Divider()
                val on = item in current
                Row(Modifier.fillMaxWidth().padding(start = 7.dp, end = 7.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { checked ->
                        val next = if (checked) (current + item) else current - item
                        when {
                            next.size < minSelected -> actions.toast("Select at least $minSelected")
                            next.size > maxSelected -> actions.toast("You can select up to $maxSelected")
                            else -> onSave(ordered.filter { it in next })
                        }
                    })
                    Text(label[item].orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(enabled = i > 0, onClick = { onSave(ordered.toMutableList().apply { add(i - 1, removeAt(i)) }.filter { it in current }) }) { Icon(Icons.Default.ArrowUpward, "Move up") }
                    IconButton(enabled = i < ordered.lastIndex, onClick = { onSave(ordered.toMutableList().apply { add(i + 1, removeAt(i)) }.filter { it in current }) }) { Icon(Icons.Default.ArrowDownward, "Move down") }
                }
            }
        }
    }
}

/** Slot editor: the enabled items in order (drag to reorder, − to hide), then the available ones (+ to show). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun <T> SlotSheet(
    title: String, desc: String, all: List<Pair<T, String>>, current: List<T>, max: Int,
    fullMessage: String, minMessage: String, onDismiss: () -> Unit, onSave: (List<T>) -> Unit,
) {
    val actions = LocalActions.current
    val label = all.toMap()
    var on by rememberSaveable { mutableStateOf(current.filter { it in label }) }
    var dragFrom by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableStateOf(0f) }
    val rowPx = with(androidx.compose.ui.platform.LocalDensity.current) { 64.dp.toPx() }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 20.dp).verticalScroll(rememberScrollState())) {
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
            Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
                Text("IN YOUR BAR".takeIf { max != Int.MAX_VALUE } ?: "SHOWN", fontFamily = MonoFamily, letterSpacing = 2.sp, fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.weight(1f))
                Text(if (max == Int.MAX_VALUE) "${on.size}" else "${on.size}/$max", fontFamily = MonoFamily, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            on.forEachIndexed { i, item ->
                val dragging = i == dragFrom
                Surface(
                    shape = RoundedCornerShape(18.dp), color = if (dragging) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).height(58.dp).zIndex(if (dragging) 1f else 0f)
                        .then(if (dragging) Modifier.offset { androidx.compose.ui.unit.IntOffset(0, dragOffset.roundToInt()) } else Modifier),
                ) {
                    val moves = listOfNotNull(("Move up" to i - 1).takeIf { i > 0 }, ("Move down" to i + 1).takeIf { i < on.lastIndex }).map { (name, to) ->
                        CustomAccessibilityAction(name) { on = on.toMutableList().apply { add(to, removeAt(i)) }; true }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics(mergeDescendants = true) { customActions = moves }.padding(start = 2.dp, end = 6.dp)) {
                        Icon(Icons.Default.DragHandle, "Drag to reorder", modifier = Modifier.pointerInput(i, on) {
                            detectDragGestures(
                                onDragStart = { dragFrom = i; dragOffset = 0f },
                                onDragEnd = {
                                    val to = (dragFrom + (dragOffset / rowPx).roundToInt()).coerceIn(0, on.lastIndex)
                                    if (to != dragFrom) on = on.toMutableList().apply { add(to, removeAt(dragFrom)) }
                                    dragFrom = -1; dragOffset = 0f
                                },
                                onDragCancel = { dragFrom = -1; dragOffset = 0f },
                            ) { ch, d -> ch.consume(); dragOffset += d.y }
                        }.padding(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("SLOT %02d".format(i + 1), fontFamily = MonoFamily, fontSize = 10.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(label[item].orEmpty(), style = MaterialTheme.typography.titleMedium)
                        }
                        IconButton(onClick = { if (on.size <= 1) actions.toast(minMessage) else on = on - item }) { Icon(Icons.Default.Remove, "Hide") }
                    }
                }
            }
            val available = all.map { it.first }.filter { it !in on }
            if (available.isNotEmpty()) {
                Text("AVAILABLE", fontFamily = MonoFamily, letterSpacing = 2.sp, fontSize = 12.sp, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
                available.forEach { item ->
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).height(54.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 18.dp, end = 6.dp)) {
                            Text(label[item].orEmpty(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            IconButton(onClick = { if (on.size >= max) actions.toast(fullMessage) else on = on + item }) { Icon(Icons.Default.Add, "Show") }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                androidx.compose.material3.Button(onClick = { onSave(on); onDismiss() }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
        }
    }
}

private fun sepList(seps: String) = seps.toList().joinToString(" ")

private val SYMBOL_NAMES = mapOf(',' to "Comma", '&' to "Ampersand", ';' to "Semicolon", '/' to "Slash", '|' to "Vertical bar", '+' to "Plus", '\u00B7' to "Middle dot")

@Composable
private fun LibraryPage() {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    val blacklist by app.db.dao().blacklist().collectAsState(initial = emptyList())
    var editSep by rememberSaveable { mutableStateOf<Boolean?>(null) } // true = artists, false = genres
    var extraFolders by rememberSaveable { mutableStateOf(false) }
    SettingsPageScaffold("Library", "What surfaces in your library, and how artists and genres are grouped.") {
        group("Multiple artists") {
            SwitchRow("Multiple artists support", "Split artist and album-artist tags with (${sepList(s.artistSeparators)}) separators.", s.multipleArtists, onChange = app.settings::setMultipleArtists)
            Divider()
            ClickRow("Symbols to split artists", "Add separators based on which artists will be split", s.artistSeparators.toList().joinToString(" ")) { editSep = true }
            Divider()
            SwitchRow("Always navigate to first artist", "When go to artist option is clicked, always navigate to the first artist", s.alwaysFirstArtist, onChange = app.settings::setAlwaysFirstArtist)
        }
        group("Multiple genres") {
            SwitchRow("Multiple genres support", "Split genre tags with (${sepList(s.genreSeparators)}) separators.", s.multipleGenres, onChange = app.settings::setMultipleGenres)
            Divider()
            ClickRow("Symbols to split genres", "Add separators based on which genres will be split", s.genreSeparators.toList().joinToString(" ")) { editSep = false }
        }
        group("Filter") {
            ClickRow("Whitelist", "Only show songs from the folders you choose, such as Music", if (s.onlyFolders.isEmpty()) null else "${s.onlyFolders.size}") { actions.navigate(Routes.settings("whitelist")) }
            Divider()
            ClickRow("Blacklist", "Songs from the blacklisted folders will be hidden from your library", if (blacklist.isEmpty()) null else "${blacklist.size}") { actions.navigate(Routes.settings("blacklist")) }
            Divider()
            DurationRangeRow(s.minDurationSec, s.maxDurationSec) { min, max -> app.settings.setDurationRange(min, max) }
        }
        group("More") {
            SwitchRow("Album artists", "Show album artists instead of track artists in the Artists tab", s.showAlbumArtist, onChange = app.settings::setShowAlbumArtist)
            Divider()
            SwitchRow("Include Singles", "Show albums with a single song in the Albums tab", s.includeSingles, onChange = app.settings::setIncludeSingles)
            Divider()
            ClickRow("Extra formats folders", "Folders with APE, WavPack and DSD files. Android doesn't list these as music, so pick where they are.",
                if (s.extraFolders.isEmpty()) null else "${s.extraFolders.size}") { extraFolders = true }
        }
    }
    if (extraFolders) ExtraFoldersDialog { extraFolders = false }
    editSep?.let { artists -> SeparatorSheet(artists) { editSep = null } }
}

/** "Where do we split?": symbol chips, word separators and a live preview. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SeparatorSheet(artists: Boolean, onDismiss: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    val chars = listOf(',', '&', ';', '/', '|', '+', '\u00B7')
    var sel by rememberSaveable { mutableStateOf((if (artists) s.artistSeparators else s.genreSeparators).toList()) }
    var words by rememberSaveable { mutableStateOf((if (artists) s.artistWords else s.genreWords).split('|').filter { it.isNotBlank() }) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var newWord by rememberSaveable { mutableStateOf("") }
    val lib by app.repository.library.collectAsState()
    val sample = remember(lib) {
        val all = if (artists) lib.songs.map { it.artist } else lib.songs.map { it.genre }
        all.firstOrNull { v -> chars.any { it in v } || Regex("\\s(feat\\.|ft\\.|x|and)\\s", RegexOption.IGNORE_CASE).containsMatchIn(v) }
            ?: if (artists) "Artist One, Artist Two & Artist Three feat. Guest" else "Rock; Pop / Indie"
    }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 24.dp)) {
            Text(if (artists) "ARTISTS" else "GENRES", fontFamily = MonoFamily, letterSpacing = 2.sp, fontSize = 13.sp, color = MaterialTheme.colorScheme.tertiary)
            Text("Where do we split?", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 4.dp))
            Text(if (artists) "Add separators based on which artists will be split" else "Add separators based on which genres will be split",
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            PillSegments(listOf("Symbols", "Words"), tab) { tab = it }
            Spacer(Modifier.height(14.dp))
            if (tab == 0) {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chars.forEach { c ->
                        val on = c in sel
                        Surface(shape = RoundedCornerShape(14.dp), color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp))
                                .toggleable(value = on, role = Role.Checkbox) { sel = if (on) sel - c else sel + c }
                                .semantics { contentDescription = SYMBOL_NAMES[c] ?: "$c" }) {
                            Box(contentAlignment = Alignment.Center) { Text("$c", fontSize = 20.sp, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            } else {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    words.forEach { w -> androidx.compose.material3.InputChip(selected = true, onClick = { words = words - w }, label = { Text(w) },
                        trailingIcon = { Icon(Icons.Default.Close, "Remove", Modifier.size(16.dp)) }) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    androidx.compose.material3.OutlinedTextField(newWord, { newWord = it }, placeholder = { Text("feat.") }, singleLine = true, modifier = Modifier.weight(1f))
                    TextButton(onClick = { val w = newWord.trim(); if (w.isNotEmpty() && w !in words) words = words + w; newWord = "" }) { Text("Add") }
                }
            }
            Text("PREVIEW", fontFamily = MonoFamily, letterSpacing = 2.sp, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 20.dp, bottom = 6.dp))
            Text(sample, fontFamily = MonoFamily, fontSize = 13.sp)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                NameSplitter.split(sample, sel.joinToString(""), words.joinToString("|")).forEach {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) { Text(it, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) }
                }
            }
            Text("In your music tag, put \\ before any symbol (like AC\\/DC) and we won't split that name.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                androidx.compose.material3.Button(onClick = {
                    if (sel.isEmpty() && words.isEmpty()) actions.toast("Pick at least one separator.") else {
                        val v = sel.joinToString(""); val w = words.joinToString("|")
                        if (artists) { app.settings.setArtistSeparators(v); app.settings.setArtistWords(w) } else { app.settings.setGenreSeparators(v); app.settings.setGenreWords(w) }
                        onDismiss()
                    }
                }, modifier = Modifier.weight(1f)) { Text("Save") }
            }
        }
    }
}

@Composable
private fun BlacklistPage() {
    val app = App.instance
    val list by app.db.dao().blacklist().collectAsState(initial = emptyList())
    FolderListPage("Hidden folders", "Songs inside these paths won't appear anywhere in your library.", "No hidden folders", list,
        onAdd = { path -> app.scope.launch { app.db.dao().addBlacklist(BlacklistEntity(path)) } },
        onRemove = { path -> app.scope.launch { app.db.dao().removeBlacklist(path) } })
}

@Composable
private fun WhitelistPage() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    FolderListPage("Whitelist", "Only songs inside these folders and their subfolders appear in your library. Blacklisted folders stay hidden.",
        "No folders yet, so songs from every folder are shown", s.onlyFolders,
        onAdd = { path -> if (path !in s.onlyFolders) app.settings.setOnlyFolders(s.onlyFolders + path) },
        onRemove = { path -> app.settings.setOnlyFolders(s.onlyFolders - path) })
}

/** A list of folders, added with the system folder picker. */
@Composable
private fun FolderListPage(title: String, subtitle: String, empty: String, list: List<String>, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    val actions = LocalActions.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val path = ExtraFormats.folderPath(uri)
        if (path == null) actions.toast("Pick a folder from the phone's storage or SD card") else onAdd(path)
    }
    SettingsPageScaffold(title, subtitle) {
        item {
            TextButton(onClick = { picker.launch(null) }, modifier = Modifier.padding(horizontal = 13.dp)) { Text("Add folder") }
        }
        if (list.isEmpty()) item { Text(empty, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
        items(list) { path ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Folder, null)
                Spacer(Modifier.width(13.dp))
                Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { onRemove(path) }) { Icon(Icons.Default.Close, "Remove") }
            }
        }
    }
}

@Composable
private fun PlaylistsPage() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("playlists", 0) }
    var exportPath by remember { mutableStateOf(prefs.getString("export", null)) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs.edit().putString("export", uri.toString()).apply(); exportPath = uri.toString()
    }
    val intervals = listOf(1 to "Today", 7 to "Past week", 30 to "Past month", 90 to "Past three months", 365 to "This year")
    SettingsPageScaffold("Playlists", "Where exported playlists are saved, and how recent counts are sliced.") {
        group(null) {
            ClickRow("Playlist export path", exportPath?.let { Uri.decode(it).substringAfterLast(':').ifEmpty { "/" } } ?: "Not set") { pick.launch(null) }
            Divider()
            ChoiceRow("Last added playlist interval", null, intervals, s.lastAddedIntervalDays, onSelect = app.settings::setLastAddedInterval)
            Divider()
            ChoiceRow("Recently played playlist interval", null, intervals, s.recentlyPlayedIntervalDays, onSelect = app.settings::setRecentlyPlayedInterval)
        }
    }
}

@Composable
private fun ImagesPage() {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Images", "Album artwork and metadata downloads.") {
        group("Storage") {
            ClickRow("Clear image cache", "Remove downloaded artist images and cached artwork") {
                val loader = coil3.SingletonImageLoader.get(ctx)
                val songArt = File(ctx.cacheDir, "song_art")
                loader.memoryCache?.clear()
                ArtistImages.clearCache()
                app.scope.launch {
                    withContext(Dispatchers.IO) { loader.diskCache?.clear(); songArt.deleteRecursively() }
                    actions.toast("Image cache cleared")
                }
            }
        }
        group("Metadata") {
            SwitchRow("Use MediaStore provided artworks", "Faster artwork loading time, but can show incorrect artwork", s.mediaStoreArt, onChange = app.settings::setMediaStoreArt)
            Divider()
            ChoiceRow("Auto download metadata", "Auto download metadata (artist images, artist bio etc)", listOf(0 to "Always", 1 to "Only Wifi", 2 to "Never"), s.autoDownloadMeta, onSelect = app.settings::setAutoDownloadMeta)
        }
    }
}

@Composable
private fun AudioPage() {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Audio", "How tracks crossfade, duck for system sounds, and which audio engine is used.") {
        group("Playback") {
            StepSliderRow("Fade music on play / pause", "Smooth fade when you play or pause with the app's own buttons.", listOf(0, 250, 500, 750, 1000), listOf("OFF", "250", "500", "750", "1000"), s.fadeMs, badge = "BETA", onChange = app.settings::setFade)
            Divider()
            StepSliderRow("Crossfade", "Overlap the end of one track with the start of the next.", listOf(0, 3, 6, 9, 12), listOf("OFF", "3s", "6s", "9s", "12s"), s.crossfadeSec, badge = "BETA", onChange = app.settings::setCrossfade)
            Divider()
            SwitchRow("Gapless playback", "Trim the silence at the very start and end of songs. Nothing inside a song is cut.", s.gapless, onChange = app.settings::setGapless)
            Divider()
            SwitchRow("Keep shuffle mode", "Shuffle mode won't turn off when playing a new list of songs.", s.keepShuffle, onChange = app.settings::setKeepShuffle)
        }
        group(null) {
            ClickRow("Equalizer", "Tune EQ bands, bass boost, surround sound and headphone correction.") { actions.navigate(Routes.EQUALIZER) }
        }
        group("Engine") {
            ChoiceRow("Playback engine", "Which equalizer and sound effects are applied to your music.", listOf("enhanced" to "Enhanced", "system" to "System"), s.engine,
                descriptions = mapOf(
                    "system" to "Your phone's built-in equalizer and effects (\u00B112 dB). No headphone correction.",
                    "enhanced" to "The app's own equalizer and effects (\u00B115 dB), with headphone correction.",
                ), onSelect = app.settings::setEngine)
            Divider()
            SwitchRow("Custom decoder", "Plays Monkey's Audio (APE), WavPack and DSD (DSF, DFF) files. Restart to apply.", s.customDecoder, onChange = app.settings::setCustomDecoder)
            Divider()
            val stored = s.eqBands.split(',').mapNotNull { it.toIntOrNull() }
            val bands = stored.size.takeIf { it in listOf(10, 16, 32) } ?: 10
            ChoiceRow("EQ Band Count", "More bands = finer tone control, slightly more CPU.", listOf(10 to "10 Bands", 16 to "16 Bands", 32 to "32 Bands"), bands) { n ->
                if (n != bands) app.settings.setEqBands(eqGainsFor(n, stored, s.eqPreset))
            }
        }
        group("ReplayGain") {
            ChoiceRow("ReplayGain source mode", "Normalize track-to-track loudness.", listOf(0 to "None", 1 to "Track", 2 to "Album"), s.replayGainMode, onSelect = app.settings::setReplayGainMode)
            Divider()
            var preampOpen by rememberSaveable { mutableStateOf(false) }
            ClickRow("ReplayGain preamp", "Set preamp when ReplayGain is enabled", "${dbLabel(s.replayGainPreamp)} / ${dbLabel(s.replayGainPreampUntagged)}", dropdown = true) { preampOpen = true }
            if (preampOpen) PreampSheet(s.replayGainPreamp, s.replayGainPreampUntagged) { preampOpen = false }
        }
        group("Misc") {
            SwitchRow("Lower volume on focal loss", "Lower the volume when a system sound is played or a notification is received", s.duckOnFocusLoss, onChange = app.settings::setDuck)
            Divider()
            SwitchRow("Auto play", "Resume when wired or USB headphones, or Bluetooth audio, connect, while the app is open or was paused in the last 10 minutes.", s.autoPlay, onChange = app.settings::setAutoPlay)
        }
    }
}

/** "Now Playing Theme": a carousel of live previews of every theme. */
@Composable
private fun NowPlayingThemeDialog(current: NowPlayingTheme, onDismiss: () -> Unit, onApply: (NowPlayingTheme) -> Unit) {
    var sel by rememberSaveable { mutableStateOf(current) }
    val accent = MaterialTheme.colorScheme.tertiary
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(NowPlayingTheme.entries.indexOf(current).coerceAtLeast(0))
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Column(Modifier.padding(vertical = 24.dp)) {
                Text("Now Playing Theme", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = 24.dp))
                Text("Choose how the now-playing screen looks", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
                androidx.compose.foundation.lazy.LazyRow(state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 24.dp, vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(NowPlayingTheme.entries.size) { i ->
                        val t = NowPlayingTheme.entries[i]
                        val on = t == sel
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(132.dp).clip(RoundedCornerShape(20.dp)).selectable(selected = on, role = Role.RadioButton) { sel = t }) {
                            Box(Modifier.width(132.dp).height(236.dp).clip(RoundedCornerShape(20.dp))
                                .border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))) {
                                NowPlayingBackground(t, null, accent, bg, Modifier.matchParentSize().background(bg))
                                ThemeMock(t, accent)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                Text(t.title, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.Bold else null, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                if (t.animated) Text(" ✦", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Text("✦ Animated themes adapt to the album's color palette", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp))
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    androidx.compose.material3.Button(onClick = { onApply(sel) }, modifier = Modifier.padding(start = 8.dp)) { Text("Apply") }
                }
            }
        }
    }
}

/** Miniature now-playing layout drawn over a theme preview. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ThemeMock(t: NowPlayingTheme, accent: androidx.compose.ui.graphics.Color) {
    Column(Modifier.matchParentSize().padding(14.dp), horizontalAlignment = if (t.editorial) Alignment.Start else Alignment.CenterHorizontally) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(12.dp)).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.4f)))))
        Spacer(Modifier.height(12.dp))
        if (t.editorial) {
            Box(Modifier.width(44.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(accent))
            Spacer(Modifier.height(5.dp))
            Box(Modifier.width(90.dp).height(11.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface))
        } else {
            Box(Modifier.width(76.dp).height(7.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurface))
            Spacer(Modifier.height(5.dp))
            Box(Modifier.width(48.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant))
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            repeat(2) { Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant)) }
            Box(Modifier.size(24.dp).clip(CircleShape).background(if (t == NowPlayingTheme.MATERIAL_YOU || t == NowPlayingTheme.COLORED) accent else MaterialTheme.colorScheme.primary))
            repeat(2) { Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant)) }
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)))
    }
}

private fun dbLabel(v: Float) = "${if (v > 0) "+" else ""}${"%.1f".format(v)} dB"

private fun halfDb(v: Float) = (v * 2).roundToInt() / 2f

/** Two preamps, like the original: one for tracks with ReplayGain tags and one for tracks without. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PreampSheet(tagged: Float, untagged: Float, onDismiss: () -> Unit) {
    val app = App.instance
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss) {
        androidx.compose.foundation.layout.Column(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp)) {
            Text("ReplayGain preamp", style = MaterialTheme.typography.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold))
            Text("Set preamp when ReplayGain is enabled", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
            listOf(Triple("With ReplayGain tags", tagged, app.settings::setReplayGainPreamp), Triple("Without ReplayGain tags", untagged, app.settings::setReplayGainPreampUntagged)).forEach { (label, v, set) ->
                SavedSlider(label, v, -15f..15f, shown = { dbLabel(halfDb(it)) }, onSave = { set(halfDb(it)) }, steps = 59, live = true) { value ->
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 14.dp)) {
                        Text(label, style = RowTitle, modifier = Modifier.weight(1f))
                        Text(value, fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun BackupPage() {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    val prefs = remember { ctx.getSharedPreferences("backup", 0) }
    var folder by remember { mutableStateOf(prefs.getString("folder", null)) }
    var restoreUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var enableAfterPick by rememberSaveable { mutableStateOf(false) }
    var status by remember { mutableStateOf(backupStatus(ctx, prefs)) }
    DisposableEffect(prefs) {
        // An automatic backup can finish while the page is open
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { p, _ -> status = backupStatus(ctx, p) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        status = backupStatus(ctx, prefs)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        actions.toast("Creating backup…")
        app.scope.launch { actions.toast(if (BackupManager.create(ctx, uri).isSuccess) "Backup created" else "Couldn't create backup") }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val enable = enableAfterPick
        enableAfterPick = false
        uri ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        // The failure belonged to the folder used before
        prefs.edit().putString("folder", uri.toString()).remove("lastError").apply(); folder = uri.toString()
        if (enable) app.settings.setAutoBackup(true)
    }
    SettingsPageScaffold("Backup & restore", "Save your library to a file, and bring it back any time.") {
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Audio files aren't backed up, only your library data. Cover and artist pictures you chose in the app aren't included either.", style = RowSummary.copy(fontSize = 14.sp, lineHeight = 17.sp))
                }
            }
        }
        group("Manual") {
            ClickRow("Create backup", "Save a backup file to a location you choose") { create.launch("OwnMusic-backup.json") }
            Divider()
            ClickRow("Restore from backup", "Merge data from a backup file into the app") { open.launch(arrayOf("application/json", "application/zip", "*/*")) }
        }
        group("Automatic") {
            SwitchRow("Automatic backups", "Periodically save a backup to a folder", s.autoBackup && folder != null) {
                // Without a folder it stays off until one is picked
                if (it && folder == null) { enableAfterPick = true; pickFolder.launch(null) } else app.settings.setAutoBackup(it)
            }
            Divider()
            ChoiceRow("Backup frequency", null, listOf(0 to "Daily", 1 to "Weekly", 2 to "Monthly"), s.backupFrequency, onSelect = app.settings::setBackupFrequency)
            Divider()
            ClickRow("Backup folder", status.takeIf { folder != null }, folder?.let { Uri.decode(it).substringAfterLast(':').ifEmpty { "/" } } ?: "Not set") { pickFolder.launch(null) }
        }
    }
    restoreUri?.let { uri ->
        var parts by rememberSaveable { mutableStateOf(BackupManager.Part.entries.toSet()) }
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text("Restore from backup") },
            text = {
                Column {
                    BackupManager.Part.entries.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().toggleable(value = p in parts, role = Role.Checkbox) { parts = if (it) parts + p else parts - p }) {
                            Checkbox(p in parts, null); Text(p.label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = parts.isNotEmpty(), onClick = {
                    restoreUri = null
                    app.scope.launch {
                        val r = BackupManager.restore(ctx, uri, parts)
                        r.fold({ restoreMessage = it.message }, { actions.toast(it.message ?: "Couldn't restore backup") })
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } },
        )
    }
    // A dialog, not a snackbar: it can be a few sentences about what was left out
    restoreMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { restoreMessage = null },
            title = { Text("Restore from backup") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { restoreMessage = null }) { Text("OK") } },
        )
    }
}

/** Outlives the screen, so the outcome is still shown after a rotation. */
private var restoreMessage by mutableStateOf<String?>(null)

/** How the last automatic backup went, from what [BackupManager] records. */
private fun backupStatus(ctx: android.content.Context, prefs: SharedPreferences): String {
    prefs.getString("lastError", null)?.let { return "Last automatic backup failed: $it" }
    val last = prefs.getLong("last", 0)
    if (last == 0L) return "No automatic backup yet"
    return "Last automatic backup: " + DateUtils.formatDateTime(ctx, last, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
}

@Composable
fun AboutScreen() {
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val update by Updater.state.collectAsState()
    var autoCheck by remember { mutableStateOf(Updater.autoCheck(ctx)) }
    var prerelease by remember { mutableStateOf(Updater.includePrereleases(ctx)) }
    var showUpdate by rememberSaveable { mutableStateOf(false) }
    var licenses by rememberSaveable { mutableStateOf(false) }
    if (showUpdate) UpdateDialog(update) { Updater.dismiss(); showUpdate = false }
    if (licenses) LicensesDialog { licenses = false }
    var changelog by rememberSaveable { mutableStateOf(false) }
    if (changelog) ChangelogSheet(onOpen = actions::navigate) { changelog = false }
    fun start(intent: Intent, failure: String) { runCatching { ctx.startActivity(intent) }.onFailure { actions.toast(failure) } }
    fun open(url: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No app can open this link")
    val repo = PROJECT_URL
    val outline = MaterialTheme.colorScheme.outlineVariant
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 27.dp)) {
        item {
            Row(Modifier.statusBarsPadding().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") }
                Text("About", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 12.dp))
            }
        }
        item {
            // App card: icon, name, version chip and project links
            Surface(shape = RoundedCornerShape(32.dp), color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.dp, outline),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(120.dp).clip(RoundedCornerShape(36.dp)), contentAlignment = Alignment.Center) {
                        // Adaptive icon layers: the launcher shows the middle 72 of their 108dp
                        Image(painterResource(R.drawable.ic_launcher_bg), null, Modifier.requiredSize(180.dp))
                        Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.requiredSize(180.dp))
                    }
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(top = 18.dp, bottom = 10.dp))
                    Surface(shape = CircleShape, color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                        Text("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                    }
                    Row(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        listOf(Triple(Icons.Outlined.Code, "GitHub", repo), Triple(Icons.Outlined.NewReleases, "Releases", "$repo/releases")).forEach { (icon, label, url) ->
                            OutlinedButton(onClick = { open(url) }, modifier = Modifier.weight(1f).height(56.dp), shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp)) {
                                Icon(icon, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(label, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
        item {
            AboutCard("Updates") {
                AboutRow(Icons.Outlined.SystemUpdate, "Check for updates", when (update) {
                    UpdateState.Checking -> "Checking…"
                    is UpdateState.Downloading -> "Downloading…"
                    else -> "Installed version ${BuildConfig.VERSION_NAME}"
                }) { showUpdate = true; Updater.check(ctx) }
                AboutSwitch(Icons.Outlined.Autorenew, "Check automatically", "Look for a new version each time you open the app.", autoCheck) { autoCheck = it; Updater.setAutoCheck(ctx, it) }
                AboutSwitch(Icons.Outlined.Science, "Include pre-releases", "Also offer beta versions, which may be less stable.", prerelease) { prerelease = it; Updater.setIncludePrereleases(ctx, it) }
            }
        }
        item {
            AboutCard("Support") {
                AboutRow(Icons.Outlined.History, "Changelog") { changelog = true }
                AboutRow(Icons.Outlined.Info, "Provide feedback") { open("$repo/issues") }
                AboutRow(Icons.Outlined.Assignment, "Open source licences") { licenses = true }
                AboutRow(Icons.Outlined.Settings, "App info") {
                    start(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)), "Couldn't open app info")
                }
            }
        }
        item {
            Text("Made with care for local music.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp))
        }
    }
}

@Composable
private fun AboutCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(32.dp), color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Column(Modifier.padding(vertical = 16.dp)) {
            Text(title.uppercase(), fontFamily = MonoFamily, letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 24.dp, top = 8.dp, bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun AboutRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 20.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun AboutSwitch(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 20.dp, end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, null)
    }
}

/** The libraries the app ships with and their licences. */
@Composable
private fun LicensesDialog(onClose: () -> Unit) {
    val libs = listOf(
        "Jetpack Compose, Material 3, Navigation, Room, DataStore, Media3 (ExoPlayer), MediaRouter, Palette" to "Apache License 2.0",
        "Google Cast SDK" to "Android Software Development Kit License",
        "Coil" to "Apache License 2.0",
        "OkHttp" to "Apache License 2.0",
        "Kotlin, kotlinx.coroutines" to "Apache License 2.0",
        "jaudiotagger" to "GNU LGPL 2.1",
        "AutoEq headphone data" to "MIT License",
        "Google Sans font" to "SIL Open Font License 1.1",
        "Roboto Mono font" to "Apache License 2.0",
    )
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Open source licences") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                libs.forEach { (name, lic) ->
                    Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    Text(lic, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Suppress("unused")
private val unusedPadding = PaddingValues(0.dp)

/** Lists the Storage Access Framework folders scanned for APE, WavPack and DSD files. */
@Composable
private fun ExtraFoldersDialog(onClose: () -> Unit) {
    val app = App.instance
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val s by app.settings.state.collectAsState()
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }.recoverCatching { ctx.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            if (uri.toString() !in s.extraFolders) app.settings.setExtraFolders(s.extraFolders + uri.toString())
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Extra formats folders") },
        text = {
            Column {
                Text("APE, WavPack and DSD files in these folders (and their subfolders) are added to your library.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (s.extraFolders.isEmpty()) Text("No folders yet", modifier = Modifier.padding(top = 12.dp))
                s.extraFolders.forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        val label = runCatching { android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(f)) }.getOrDefault(f)
                        Text(ExtraFormats.pathFor(label).removePrefix("/storage/emulated/0/").ifEmpty { "Internal storage" },
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = {
                            // The same folder may also be where exports or backups go; their access stays
                            val stillUsed = listOf(ctx.getSharedPreferences("playlists", 0).getString("export", null), ctx.getSharedPreferences("backup", 0).getString("folder", null))
                            if (f !in stillUsed) listOf(Intent.FLAG_GRANT_READ_URI_PERMISSION, Intent.FLAG_GRANT_WRITE_URI_PERMISSION).forEach { flag ->
                                runCatching { ctx.contentResolver.releasePersistableUriPermission(Uri.parse(f), flag) }
                            }
                            app.settings.setExtraFolders(s.extraFolders - f)
                        }) { Text("Remove") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { pick.launch(null) }) { Text("Add folder") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Done") } },
    )
}
