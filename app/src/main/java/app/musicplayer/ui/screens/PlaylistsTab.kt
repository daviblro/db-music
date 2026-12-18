package app.musicplayer.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.CoverStore
import app.musicplayer.data.Playlist
import app.musicplayer.data.PlaylistRepository
import app.musicplayer.data.SortKey
import app.musicplayer.data.SortOrder
import app.musicplayer.data.db.PinnedEntity
import app.musicplayer.ui.ListKind
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.EmptyState
import app.musicplayer.ui.components.SortBar
import app.musicplayer.ui.components.rememberArtworkPicker
import kotlinx.coroutines.launch

private fun List<Playlist>.sortedPlaylists(o: SortOrder): List<Playlist> {
    val c: Comparator<Playlist> = when (o.key) {
        SortKey.SONG_COUNT -> compareBy { it.songs.size }
        SortKey.DATE_ADDED -> compareBy { it.created }
        else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    }
    return if (o.ascending) sortedWith(c) else sortedWith(c.reversed())
}

@Composable
fun PlaylistsScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val playlists by app.playlists.playlists.collectAsState()
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val artVersion by CoverStore.version.collectAsState()
    val scope = rememberCoroutineScope()
    var fabMenu by remember { mutableStateOf(false) }
    var menuFor by remember { mutableStateOf<Playlist?>(null) }
    var external by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            actions.toast("Importing songs...")
            val r = app.playlists.importM3u(uri, lib)
            actions.toast(if (r == null) "Error: invalid" else if (r.second > 0) "Missing songs: ${r.second}" else "Songs added successfully")
        }
    }
    val sorted = remember(playlists, s.playlistSort, artVersion) { playlists.sortedPlaylists(s.playlistSort) }
    Box(Modifier.fillMaxSize()) {
        if (playlists.isEmpty()) {
            EmptyState(Icons.AutoMirrored.Filled.PlaylistAdd, "No playlists found", "You can either create a new playlist or import a playlist by clicking on the '+' button")
        } else LazyVerticalGrid(
            GridCells.Fixed(if (s.playlistsGrid) 2 else 1), Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(if (s.playlistsGrid) 14.dp else 2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BigShortcut(Icons.Default.FavoriteBorder, "Favorites", Color(0xFF55405F), Color(0xFFF6D9FF), Modifier.weight(1f)) { actions.navigate(Routes.list(ListKind.FAVORITES)) }
                    BigShortcut(Icons.Default.History, "History", Color(0xFF1F4A75), Color(0xFFA6CBFF), Modifier.weight(1f)) { actions.navigate(Routes.list(ListKind.HISTORY)) }
                }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SortBar(s.playlistSort, listOf(SortKey.NAME, SortKey.SONG_COUNT, SortKey.DATE_ADDED), app.settings::setPlaylistSort,
                    grid = s.playlistsGrid, onGrid = app.settings::setPlaylistsGrid, bottomPadding = 4.dp, eyebrow = "Playlists")
            }
            items(sorted, key = { it.id }) { pl ->
                if (s.playlistsGrid) PlaylistGridCard(pl, onMenu = { menuFor = pl }) else PlaylistListRow(pl, onMenu = { menuFor = pl })
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            FloatingActionButton(onClick = { fabMenu = true }, containerColor = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.size(80.dp)) {
                Icon(Icons.Default.Add, "Create playlist", Modifier.size(32.dp))
            }
            DropdownMenu(fabMenu, { fabMenu = false }) {
                DropdownMenuItem(text = { Text("External playlist") }, leadingIcon = { Icon(Icons.Outlined.LibraryMusic, null) }, onClick = { fabMenu = false; external = true })
                DropdownMenuItem(text = { Text("Import playlist(.m3u file)") }, leadingIcon = { Icon(Icons.Outlined.FileOpen, null) }, onClick = { fabMenu = false; importer.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "*/*")) })
                DropdownMenuItem(text = { Text("Create playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }, onClick = { fabMenu = false; actions.createPlaylistWith = emptyList() })
            }
        }
    }
    // The menu sheet closes before its action runs, so the dialogs and pickers it opens live here.
    var deleteFor by remember { mutableStateOf<Playlist?>(null) }
    var artFor by remember { mutableStateOf<Playlist?>(null) }
    var saveFor by remember { mutableStateOf<Playlist?>(null) }
    val pickArt = rememberArtworkPicker { bytes -> artFor?.let { CoverStore.setCustom("playlist:${it.id}", bytes); actions.toast("Artwork saved") } }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        val pl = saveFor
        if (uri != null && pl != null) app.scope.launch { app.playlists.exportM3u(pl, uri); actions.toast("Saved at location ${uri.lastPathSegment}") }
    }
    menuFor?.let { pl ->
        PlaylistMenu(pl, onDismiss = { menuFor = null }, onDelete = { deleteFor = pl }, onArtwork = { artFor = pl; pickArt() },
            onSave = { saveFor = pl; savePlaylist(pl, exporter::launch, actions::toast) })
    }
    deleteFor?.let { pl ->
        AlertDialog(
            onDismissRequest = { deleteFor = null },
            title = { Text("Delete playlist") }, text = { Text("Are you sure you want to delete ${pl.name}?") },
            confirmButton = { TextButton(onClick = { deleteFor = null; app.scope.launch { app.playlists.delete(pl.id) }; actions.toast("Deleted playlists successfully") }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleteFor = null }) { Text("Cancel") } },
        )
    }
    if (external) ExternalPlaylistsDialog { external = false }
}

@Composable
private fun BigShortcut(icon: ImageVector, label: String, bg: Color, fg: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(150.dp).clip(RoundedCornerShape(30.dp)).background(bg).clickable(onClick = onClick)) {
        Icon(icon, null, tint = fg.copy(alpha = 0.18f), modifier = Modifier.size(150.dp).align(Alignment.BottomEnd).offset(x = 30.dp, y = 30.dp))
        Box(Modifier.padding(22.dp).size(46.dp).clip(CircleShape).background(fg), contentAlignment = Alignment.Center) { Icon(icon, label, tint = bg, modifier = Modifier.size(24.dp)) }
        Text(label, color = fg, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(start = 22.dp, bottom = 22.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistGridCard(pl: Playlist, onMenu: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    Column(Modifier.combinedClickable(onClick = { actions.navigate(Routes.playlist(pl.id)) }, onLongClick = onMenu)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(30.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
            Artwork(pl.artUri, Modifier.fillMaxSize(), RoundedCornerShape(30.dp), Icons.AutoMirrored.Filled.QueueMusic)
            IconButton(onClick = onMenu, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)) { Icon(Icons.Default.MoreVert, "More options") }
            Surface(onClick = { if (pl.songs.isNotEmpty()) app.player.play(pl.songs) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).size(48.dp)) { Icon(Icons.Default.PlayArrow, "Play", Modifier.padding(12.dp)) }
        }
        Text(pl.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text("${pl.songs.size} ${if (pl.songs.size == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlaylistListRow(pl: Playlist, onMenu: () -> Unit) {
    val actions = LocalActions.current
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = { actions.navigate(Routes.playlist(pl.id)) }, onLongClick = onMenu).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(pl.artUri, Modifier.size(56.dp), RoundedCornerShape(14.dp), Icons.AutoMirrored.Filled.QueueMusic)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${pl.songs.size} ${if (pl.songs.size == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "More options") }
    }
}

/** The playlist's sheet: Play next, Play, Add to queue, Add to playlist, Pin to home, Choose artwork, Rename, Save as file, Delete playlist. */
@Composable
private fun PlaylistMenu(pl: Playlist, onDismiss: () -> Unit, onDelete: () -> Unit, onArtwork: () -> Unit, onSave: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val n = pl.songs.size
    MenuSheet(
        onDismiss = onDismiss,
        header = { SheetHeader(pl.name, "$n ${if (n == 1) "Song" else "Songs"}", pl.artUri) },
        groups = listOf(
            listOf(
                MenuItem(Icons.Outlined.Redo, "Play next") { app.player.playNext(pl.songs); actions.toast("Added $n songs to the playing queue.") },
                MenuItem(Icons.Default.PlayArrow, "Play") { if (n > 0) app.player.play(pl.songs) },
                MenuItem(Icons.Outlined.AddBox, "Add to queue") { app.player.addToQueue(pl.songs); actions.toast("Added $n songs to the playing queue.") },
                MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { actions.addToPlaylist = pl.songs },
                MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("playlist", "${pl.id}")) }; actions.toast("Pinned to home") },
            ),
            listOfNotNull(
                MenuItem(Icons.Outlined.Image, "Choose artwork") { onArtwork() },
                if (CoverStore.customUri("playlist:${pl.id}") != null) MenuItem(Icons.Outlined.Image, "Remove artwork") { CoverStore.removeCustom("playlist:${pl.id}") } else null,
                MenuItem(Icons.Outlined.DriveFileRenameOutline, "Rename") { actions.playlistMenu = pl },
                MenuItem(Icons.Outlined.Save, "Save as file") { onSave() },
            ),
            listOf(MenuItem(Icons.Default.Delete, "Delete playlist") { onDelete() }),
        ),
    )
}

/** Lists playlists other apps saved in MediaStore; tapping one copies it into the app. */
@Composable
private fun ExternalPlaylistsDialog(onDismiss: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    var list by remember { mutableStateOf<List<PlaylistRepository.External>?>(null) }
    LaunchedEffect(Unit) { list = app.playlists.externalPlaylists() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("External playlist") },
        text = {
            when {
                list == null -> androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                list!!.isEmpty() -> Text("No playlists found")
                else -> androidx.compose.foundation.lazy.LazyColumn(Modifier.height(320.dp)) {
                    items(list!!.size) { i ->
                        val e = list!![i]
                        Row(Modifier.fillMaxWidth().clickable {
                            app.scope.launch {
                                val (_, missing) = app.playlists.importExternal(e, lib)
                                actions.toast(if (missing > 0) "Missing songs: $missing" else "Songs added successfully")
                            }
                            onDismiss()
                        }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, null)
                            Spacer(Modifier.width(14.dp))
                            Column {
                                Text(e.name, style = MaterialTheme.typography.titleMedium)
                                Text("${e.count} ${if (e.count == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
