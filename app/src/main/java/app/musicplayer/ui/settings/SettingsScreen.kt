package app.musicplayer.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
        Entry(Icons.Outlined.PlayCircle, "Now playing", "Themes, extra controls, display content, lockscreen", "nowplaying", "now playing theme volume song info extra controls"),
        Entry(Icons.Outlined.Dashboard, "Customization", "Home tabs, details page", "customization", "tabs home rows see all"),
    ),
    "Content" to listOf(
        Entry(Icons.Outlined.LibraryMusic, "Library", "Multiple artists and genres, Filters, navigation", "library", "blacklist separators symbols split artists genres singles duration range filter album artist"),
        Entry(Icons.AutoMirrored.Filled.QueueMusic, "Playlists", "Recently added and recently played playlist duration, import and export", "playlists", "playlist export last added recently played"),
        Entry(Icons.Outlined.Image, "Images", "Enable image caching, metadata download etc", "images", "cache images mediastore artwork metadata lockscreen blur"),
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
    fun open(e: Entry) = actions.navigate(if (e.page == "about") Routes.ABOUT else Routes.settings(e.page))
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
        SECTIONS.forEach { (section, entries) ->
            val shown = if (q.isEmpty()) entries else entries.filter { (it.title + " " + it.summary + " " + it.keywords).contains(q, true) }
            if (shown.isNotEmpty()) group(section) {
                shown.forEachIndexed { i, e -> if (i > 0) Divider(); NavRow(e.icon, e.title, e.summary) { open(e) } }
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
            ChoiceRow("Now Playing Theme", null, NowPlayingTheme.entries.map { it to it.title }, s.nowPlayingTheme, app.settings::setNowPlayingTheme)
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
    SettingsPageScaffold("Customization", "Tailor what you see on the home and details screens.") {
        group("Home") {
            ClickRow("Manage bottom tabs", "Reorder and set visibility of bottom tabs") { actions.navigate(Routes.settings("tabs")) }
            Divider()
            ClickRow("Manage home rows", "Reorder or hide sections shown on the home tab") { actions.navigate(Routes.settings("homerows")) }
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

private fun sepList(seps: String) = seps.toList().joinToString(" ")

@Composable
private fun LibraryPage() {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    val blacklist by app.db.dao().blacklist().collectAsState(initial = emptyList())
    var editSep by remember { mutableStateOf<Boolean?>(null) } // true = artists, false = genres
    var extraFolders by remember { mutableStateOf(false) }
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
    editSep?.let { artists ->
        val chars = listOf(',', ';', '&', '/', '|', '+')
        var sel by remember { mutableStateOf((if (artists) s.artistSeparators else s.genreSeparators).toSet()) }
        AlertDialog(
            onDismissRequest = { editSep = null },
            title = { Text(if (artists) "Artist separators" else "Genre separators") },
            text = {
                Column {
                    Text(if (artists) "Add separators based on which artists will be split" else "Add separators based on which genres will be split")
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        chars.forEach { c ->
                            val on = c in sel
                            Surface(shape = CircleShape, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                                modifier = Modifier.size(33.dp).clip(CircleShape).clickable { sel = if (on) sel - c else sel + c }) {
                                Text("$c", color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(8.dp), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (sel.isEmpty()) actions.toast("Pick at least one separator.") else {
                        val v = sel.joinToString(""); if (artists) app.settings.setArtistSeparators(v) else app.settings.setGenreSeparators(v); editSep = null
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editSep = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun BlacklistPage() {
    val app = App.instance
    val ctx = LocalContext.current
    val list by app.db.dao().blacklist().collectAsState(initial = emptyList())
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        // primary:Music/Foo -> /storage/emulated/0/Music/Foo
        val docId = android.provider.DocumentsContract.getTreeDocumentId(uri)
        val path = if (docId.startsWith("primary:")) "/storage/emulated/0/" + docId.removePrefix("primary:") else "/storage/" + docId.replace(':', '/')
        app.scope.launch { app.db.dao().addBlacklist(BlacklistEntity(path.trimEnd('/'))) }
    }
    SettingsPageScaffold("Blacklist", "Songs from the blacklisted folders will be hidden from your library") {
        item {
            TextButton(onClick = { picker.launch(null) }, modifier = Modifier.padding(horizontal = 13.dp)) { Text("Add folder") }
        }
        if (list.isEmpty()) item { Text("No folders blacklisted", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(20.dp)) }
        items(list) { path ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Folder, null)
                Spacer(Modifier.width(13.dp))
                Text(path, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                IconButton(onClick = { app.scope.launch { app.db.dao().removeBlacklist(path) } }) { Icon(Icons.Default.Close, "Remove") }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = ctx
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
            ChoiceRow("Last added playlist interval", null, intervals, s.lastAddedIntervalDays, app.settings::setLastAddedInterval)
            Divider()
            ChoiceRow("Recently played playlist interval", null, intervals, s.recentlyPlayedIntervalDays, app.settings::setRecentlyPlayedInterval)
        }
    }
}

@Composable
private fun ImagesPage() {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Images", "Album artwork, metadata downloads, and what shows on the lock screen.") {
        group("Storage") {
            SwitchRow("Cache images", "Faster loading of images but will increase app size due to caching.", s.cacheImages, onChange = app.settings::setCacheImages)
            Divider()
            ClickRow("Clear image cache", "Remove downloaded artist images and cached artwork") {
                coil3.SingletonImageLoader.get(ctx).let { it.memoryCache?.clear(); it.diskCache?.clear() }
                ctx.getSharedPreferences("artist_meta", 0).edit().clear().apply()
                actions.toast("Image cache cleared")
            }
        }
        group("Metadata") {
            SwitchRow("Use MediaStore provided artworks", "Faster artwork loading time, but can show incorrect artwork", s.mediaStoreArt, onChange = app.settings::setMediaStoreArt)
            Divider()
            ChoiceRow("Auto download metadata", "Auto download metadata(artist images, artist bio etc)", listOf(0 to "Always", 1 to "Only Wifi", 2 to "Never"), s.autoDownloadMeta, app.settings::setAutoDownloadMeta)
        }
        item {
            Text("Adds album art to the media notification and controls. It may not appear on the lock screen itself on Android 11 and newer.",
                style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 18.dp))
        }
        group("Lockscreen") {
            SwitchRow("Lockscreen album art", "Show album art on the lockscreen", s.lockscreenArt, onChange = app.settings::setLockscreenArt)
            Divider()
            SwitchRow("Blur album cover", "Blur album art on the lockscreen", s.blurLockscreen, enabled = s.lockscreenArt, onChange = app.settings::setBlurLockscreen)
        }
    }
}

@Composable
private fun AudioPage() {
    val app = App.instance
    val actions = LocalActions.current
    val s by app.settings.state.collectAsState()
    SettingsPageScaffold("Audio", "How tracks crossfade, duck for system sounds, and which engine decodes them.") {
        group("Playback") {
            StepSliderRow("Fade music on play / pause", "Smooth fade in/out instead of cutting abruptly.", listOf(0, 250, 500, 750, 1000), listOf("OFF", "250", "500", "750", "1000"), s.fadeMs, badge = "BETA", onChange = app.settings::setFade)
            Divider()
            StepSliderRow("Crossfade", "Overlap the end of one track with the start of the next.", listOf(0, 3, 6, 9, 12), listOf("OFF", "3s", "6s", "9s", "12s"), s.crossfadeSec, badge = "BETA", onChange = app.settings::setCrossfade)
            Divider()
            SwitchRow(
                "Gapless playback",
                if (s.engine == "system") "Switch to the Enhanced engine for fully gapless track changes." else "Remove gaps of silence between the tracks. Might cause playback issues on some devices.",
                s.gapless, onChange = app.settings::setGapless,
            )
        }
        group(null) {
            ClickRow("Equalizer", "Tune EQ bands, bass boost, reverb, and virtualizer.") { actions.navigate(Routes.EQUALIZER) }
        }
        group("Engine") {
            ChoiceRow("Playback engine", "Select the Enhanced engine for best quality and broadest format support.", listOf("enhanced" to "Enhanced", "system" to "System"), s.engine, app.settings::setEngine)
            Divider()
            SwitchRow("Custom decoder", "Plays Monkey's Audio (APE), WavPack and DSD (DSF, DFF) files. Restart to apply.", s.customDecoder, onChange = app.settings::setCustomDecoder)
            Divider()
            val bands = s.eqBands.split(',').count { it.isNotBlank() }.let { if (it in listOf(10, 16, 32)) it else 10 }
            ChoiceRow("EQ Band Count", "More bands = finer tone control, slightly more CPU.", listOf(10 to "10 bands", 16 to "16 bands", 32 to "32 bands"), bands) { n ->
                if (n != bands) { app.settings.setEqBands(List(n) { 0 }); app.settings.setEqPreset("Flat") }
            }
        }
        group("ReplayGain") {
            ChoiceRow("ReplayGain source mode", "Normalize track-to-track loudness.", listOf(0 to "None", 1 to "Track", 2 to "Album"), s.replayGainMode, app.settings::setReplayGainMode)
            Divider()
            ChoiceRow("ReplayGain preamp", "Set preamp when ReplayGain is enabled", (-6..6 step 1).map { it.toFloat() to "${if (it > 0) "+" else ""}$it dB" }, s.replayGainPreamp, app.settings::setReplayGainPreamp)
        }
        group("Misc") {
            SwitchRow("Auto play", "Start playing immediately when a wired headset or bluetooth audio device is plugged in.", s.autoPlay, onChange = app.settings::setAutoPlay)
            Divider()
            SwitchRow("Remember shuffle", "Keep shuffle on when starting a new list", s.keepShuffle, onChange = app.settings::setKeepShuffle)
            Divider()
            SwitchRow("Audio ducking", "Lower the volume briefly for notifications instead of pausing", s.duckOnFocusLoss, onChange = app.settings::setDuck)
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
    var restoreUri by remember { mutableStateOf<Uri?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        actions.toast("Creating backup…")
        app.scope.launch { actions.toast(if (BackupManager.create(ctx, uri).isSuccess) "Backup created" else "Couldn't create backup") }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { restoreUri = it }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        prefs.edit().putString("folder", uri.toString()).apply(); folder = uri.toString()
    }
    SettingsPageScaffold("Backup & restore", "Save your library to a file, and bring it back any time.") {
        item {
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text("Audio files aren't backed up, only your library data. Songs stay on your device.", style = RowSummary.copy(fontSize = 14.sp, lineHeight = 17.sp))
                }
            }
        }
        group("Manual") {
            ClickRow("Create backup", "Save a backup file to a location you choose") { create.launch("music-backup.json") }
            Divider()
            ClickRow("Restore from backup", "Merge data from a backup file into the app") { open.launch(arrayOf("application/json", "application/zip", "*/*")) }
        }
        group("Automatic") {
            SwitchRow("Automatic backups", "Periodically save a backup to a folder", s.autoBackup) {
                if (it && folder == null) pickFolder.launch(null)
                app.settings.setAutoBackup(it)
            }
            Divider()
            ChoiceRow("Backup frequency", null, listOf(0 to "Daily", 1 to "Weekly", 2 to "Monthly"), s.backupFrequency, app.settings::setBackupFrequency)
            Divider()
            ClickRow("Backup folder", folder?.let { Uri.decode(it).substringAfterLast(':') } ?: "Not set") { pickFolder.launch(null) }
        }
    }
    restoreUri?.let { uri ->
        var parts by remember { mutableStateOf(BackupManager.Part.entries.toSet()) }
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text("Restore from backup") },
            text = {
                Column {
                    BackupManager.Part.entries.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { parts = if (p in parts) parts - p else parts + p }) {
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
                        actions.toast(r.fold({ "Backup restored" }, { it.message ?: "Couldn't restore backup" }))
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun AboutScreen() {
    val ctx = LocalContext.current
    val update by app.musicplayer.update.Updater.state.collectAsState()
    var autoCheck by remember { mutableStateOf(app.musicplayer.update.Updater.autoCheck(ctx)) }
    var prerelease by remember { mutableStateOf(app.musicplayer.update.Updater.includePrereleases(ctx)) }
    var showUpdate by remember { mutableStateOf(false) }
    if (showUpdate) app.musicplayer.update.UpdateDialog(update) { app.musicplayer.update.Updater.dismiss(); showUpdate = false }
    SettingsPageScaffold("About", "App version, licenses and credits") {
        group("Updates") {
            ClickRow(
                "Check for updates",
                when (update) {
                    app.musicplayer.update.UpdateState.Checking -> "Checking…"
                    is app.musicplayer.update.UpdateState.Downloading -> "Downloading…"
                    else -> "Installed version ${BuildConfig.VERSION_NAME}"
                },
            ) { showUpdate = true; app.musicplayer.update.Updater.check(ctx) }
            Divider()
            SwitchRow("Check automatically", "Look for a new version when the app starts, at most twice a day.", autoCheck) {
                autoCheck = it; app.musicplayer.update.Updater.setAutoCheck(ctx, it)
            }
            Divider()
            SwitchRow("Include pre-releases", "Also offer beta versions, which may be less stable.", prerelease) {
                prerelease = it; app.musicplayer.update.Updater.setIncludePrereleases(ctx, it)
            }
        }
        group(null) {
            ClickRow("Version", BuildConfig.VERSION_NAME) {}
            Divider()
            ClickRow("Open-source licenses", "Jetpack Compose, Media3, Room, Coil, jaudiotagger") {}
            Divider()
            ClickRow("App info", "Permissions, storage and notifications") {
                ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(27.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Outlined.LibraryMusic, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(15.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text("Made with care for local music.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = Modifier.background(Color.Transparent)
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
                            runCatching { ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(f), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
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
