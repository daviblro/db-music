package app.musicplayer.ui.screens

import app.musicplayer.ui.theme.MonoFamily
import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.ImageSearch
import app.musicplayer.data.CoverStore
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.outlined.SupervisorAccount
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.Song
import app.musicplayer.data.db.BlacklistEntity
import app.musicplayer.data.db.PinnedEntity
import app.musicplayer.data.formatDuration
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.UiActions
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.shareSongs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

data class MenuItem(val icon: ImageVector, val label: String, val onClick: () -> Unit)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuSheet(
    onDismiss: () -> Unit,
    header: @Composable () -> Unit,
    groups: List<List<MenuItem>>,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            header()
            groups.filter { it.isNotEmpty() }.forEachIndexed { gi, g ->
                if (gi > 0) Spacer(Modifier.height(17.dp))
                MenuGroup(g, onDismiss)
            }
        }
    }
}

@Composable
fun MenuGroup(items: List<MenuItem>, onDismiss: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp)) {
        Column {
            items.forEachIndexed { i, m ->
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clickable { onDismiss(); m.onClick() }.padding(start = 12.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { Icon(m.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Spacer(Modifier.width(6.dp))
                    Text(m.label, style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.sp))
                }
                if (i < items.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
fun SheetHeader(title: String, subtitle: String, art: Any?, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(art, Modifier.size(48.dp), RoundedCornerShape(10.dp))
        Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Song menu actions, shared by the song sheet and the now-playing "more" sheet. */
@Composable
fun songMenuGroups(song: Song, playlistId: Long? = null, queueIndex: Int? = null, compact: Boolean = false, occurrence: Int = 0): List<List<MenuItem>> {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val first = mutableListOf(
        MenuItem(Icons.Outlined.Redo, "Play next") { app.player.playNext(listOf(song)); actions.toast("Added 1 song to the playing queue.") },
        MenuItem(Icons.Outlined.AddBox, "Add to queue") { app.player.addToQueue(listOf(song)); actions.toast("Added 1 song to the playing queue.") },
        MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { actions.addToPlaylist = listOf(song) },
        MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("song", "${song.id}")) }; actions.toast("Pinned to home") },
    )
    if (compact) first.removeAll { it.label == "Play next" || it.label == "Add to queue" || it.label == "Pin to home" }
    if (playlistId != null) first += MenuItem(Icons.Default.RemoveCircleOutline, "Remove from playlist") { app.scope.launch { app.playlists.remove(playlistId, song.id, occurrence) } }
    if (queueIndex != null) first += MenuItem(Icons.Default.RemoveCircleOutline, "Remove") { app.player.removeAt(queueIndex) }
    return listOf(
        first,
        listOf(
            MenuItem(Icons.Default.Album, "Go to album") { actions.openAlbum(song.albumId) },
            MenuItem(Icons.Default.PersonOutline, "Go to artist") { actions.openArtist(song.artist) },
            MenuItem(Icons.Outlined.SupervisorAccount, "Go to album artist") { actions.openAlbumArtist(song.albumArtist) },
            MenuItem(Icons.Default.FolderOpen, "Go to folder") { actions.openFolder(song.folder) },
        ),
        listOf(
            MenuItem(Icons.Default.Edit, "Tag editor") { actions.navigate(Routes.tagEditor(song.id)) },
            MenuItem(Icons.Outlined.Lyrics, "Edit lyrics") { actions.navigate(Routes.lyrics(song.id)) },
        ),
        listOf(
            MenuItem(Icons.Outlined.Block, "Blacklist") {
                app.scope.launch { app.db.dao().addBlacklist(BlacklistEntity(song.path)) }
            },
            MenuItem(Icons.Default.Info, "Details") { actions.details = song },
            MenuItem(Icons.Default.Share, "Share") { shareSongs(ctx, listOf(song)) },
            MenuItem(Icons.Default.Delete, "Delete from device") { actions.deleteSongs = listOf(song) },
        ),
    )
}

/** Hosts every library-level sheet and dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryMenus() {
    val app = App.instance
    val actions = LocalActions.current
    val favs by app.player.favorites.collectAsState()

    actions.songMenu?.let { song ->
        val groups = songMenuGroups(song, actions.songMenuPlaylistId, actions.songMenuQueueIndex, occurrence = actions.songMenuOccurrence)
        MenuSheet(
            onDismiss = { actions.songMenu = null },
            header = {
                SheetHeader(song.title, "${song.artist}  ·  ${song.album}", song.artUri) {
                    Surface(onClick = { app.player.toggleFavorite(song) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(47.dp)) {
                        Icon(if (song.id in favs) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Toggle favorite", Modifier.padding(12.dp), tint = if (song.id in favs) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                }
            },
            groups = groups,
        )
    }

    actions.albumMenu?.let { album ->
        MenuSheet(
            onDismiss = { actions.albumMenu = null },
            header = { SheetHeader(album.title, "${album.artist}  ·  ${album.songs.size} Songs", album.artUri) },
            groups = listOf(
                listOf(
                    MenuItem(Icons.Default.PlayArrow, "Play") { app.player.play(album.songs) },
                    MenuItem(Icons.Default.Shuffle, "Shuffle") { app.player.shuffle(album.songs) },
                    MenuItem(Icons.Outlined.Redo, "Play next") { app.player.playNext(album.songs); actions.toast("Added ${album.songs.size} songs to the playing queue.") },
                    MenuItem(Icons.Outlined.AddBox, "Add to queue") { app.player.addToQueue(album.songs); actions.toast("Added ${album.songs.size} songs to the playing queue.") },
                    MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { actions.addToPlaylist = album.songs },
                    MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("album", "${album.id}")) }; actions.toast("Pinned to home") },
                ),
                listOf(
                    MenuItem(Icons.Default.Album, "Go to album") { actions.openAlbum(album.id) },
                    MenuItem(Icons.Outlined.SupervisorAccount, "Go to album artist") { actions.openAlbumArtist(album.artist) },
                ),
                listOfNotNull(
                    MenuItem(Icons.Outlined.ImageSearch, "Fetch cover art") { actions.fetchCoverFor = album },
                    if (CoverStore.has(album.id)) MenuItem(Icons.Outlined.HideImage, "Remove downloaded cover") {
                        CoverStore.remove(album.id); app.repository.refresh(); actions.toast("Cover removed")
                    } else null,
                ),
                listOf(MenuItem(Icons.Default.Delete, "Delete from device") { actions.deleteSongs = album.songs }),
            ),
        )
    }

    actions.fetchCoverFor?.let { album ->
        CoverSearchDialog(
            album = album.title, artist = album.artist,
            onPick = { bytes -> CoverStore.set(album.id, bytes); app.repository.refresh(); actions.toast("Cover saved") },
            onClose = { actions.fetchCoverFor = null },
        )
    }

    actions.artistMenu?.let { artist ->
        MenuSheet(
            onDismiss = { actions.artistMenu = null },
            header = { SheetHeader(artist.name, "${artist.albums.size} Albums  ·  ${artist.songs.size} Songs", artist.artUri) },
            groups = listOf(
                listOf(
                    MenuItem(Icons.Default.PlayArrow, "Play") { app.player.play(artist.songs) },
                    MenuItem(Icons.Default.Shuffle, "Shuffle") { app.player.shuffle(artist.songs) },
                    MenuItem(Icons.Outlined.Redo, "Play next") { app.player.playNext(artist.songs) },
                    MenuItem(Icons.Outlined.AddBox, "Add to queue") { app.player.addToQueue(artist.songs) },
                    MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { actions.addToPlaylist = artist.songs },
                    MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("artist", artist.name)) }; actions.toast("Pinned to home") },
                ),
                listOf(MenuItem(Icons.Default.Delete, "Delete from device") { actions.deleteSongs = artist.songs }),
            ),
        )
    }

    actions.addToPlaylist?.let { songs -> AddToPlaylistSheet(songs) { actions.addToPlaylist = null } }

    actions.createPlaylistWith?.let { songs ->
        NameDialog("Create playlist", "", confirm = "Create", onDismiss = { actions.createPlaylistWith = null }) { name ->
            app.scope.launch { app.playlists.create(name, songs) }
            actions.toast("Playlist created successfully")
            actions.createPlaylistWith = null
        }
    }

    actions.playlistMenu?.let { pl ->
        NameDialog("Rename playlist", pl.name, confirm = "Rename", onDismiss = { actions.playlistMenu = null }) { name ->
            app.scope.launch { app.playlists.rename(pl.id, name) }
            actions.toast("Playlist renamed successfully")
            actions.playlistMenu = null
        }
    }

    actions.details?.let { song -> DetailsDialog(song) { actions.details = null } }

    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val songs = pendingDelete
        pendingDelete = emptyList()
        if (r.resultCode == Activity.RESULT_OK) {
            // Empty when the app was restarted under the system dialog: the library rescan shows what went
            if (songs.isEmpty()) { app.repository.refresh(); actions.toast("Deleted") } else deleteFiles(songs, approved = true, actions)
        }
    }
    // Android 9 and 10 need the storage permission before MediaStore songs can be deleted
    val storageAccess = rememberWriteAccess(onDenied = { actions.toast(deleteMessage(0, pendingDelete.size)); pendingDelete = emptyList() }) {
        val songs = pendingDelete
        pendingDelete = emptyList()
        deleteFiles(songs, approved = false, actions)
    }
    val ctx = LocalContext.current
    actions.deleteSongs?.let { songs ->
        if (songs.all { it.isDocument }) {
            // Files from an extra formats folder: deleted through the folder grant after a plain confirmation
            AlertDialog(
                onDismissRequest = { actions.deleteSongs = null },
                title = { Text(if (songs.size == 1) "Delete song" else "Delete ${songs.size} songs") },
                text = { Text("Are you sure you want to delete...\n" + songs.take(5).joinToString("\n") { it.title }) },
                confirmButton = {
                    TextButton(onClick = { actions.deleteSongs = null; deleteFiles(songs, approved = false, actions) }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { actions.deleteSongs = null }) { Text("Cancel") } },
            )
        } else if (Build.VERSION.SDK_INT >= 30) {
            androidx.compose.runtime.LaunchedEffect(songs) {
                actions.deleteSongs = null
                runCatching {
                    // The dialog only covers MediaStore songs; folder documents go once it is approved
                    val req = MediaStore.createDeleteRequest(ctx.contentResolver, songs.filterNot { it.isDocument }.map { it.uri })
                    pendingDelete = songs
                    deleteLauncher.launch(IntentSenderRequest.Builder(req.intentSender).build())
                }.onFailure { pendingDelete = emptyList(); actions.toast(deleteMessage(0, songs.size)) }
            }
        } else {
            AlertDialog(
                onDismissRequest = { actions.deleteSongs = null },
                title = { Text(if (songs.size == 1) "Delete songs" else "Delete ${songs.size} songs") },
                text = { Text("Are you sure you want to delete...\n" + songs.take(5).joinToString("\n") { it.title }) },
                confirmButton = {
                    TextButton(onClick = { pendingDelete = songs; actions.deleteSongs = null; storageAccess(songs) }) { Text("Delete") }
                },
                dismissButton = { TextButton(onClick = { actions.deleteSongs = null }) { Text("Cancel") } },
            )
        }
    }
}

/** Songs waiting on a system dialog (delete consent or storage permission); kept here to outlive a recreated activity. */
private var pendingDelete: List<Song> = emptyList()

/** Deletes [songs] and reports how many went. [approved]: the system dialog already removed the MediaStore ones. */
private fun deleteFiles(songs: List<Song>, approved: Boolean, actions: UiActions) {
    val app = App.instance
    app.scope.launch {
        val deleted = withContext(Dispatchers.IO) {
            songs.count { s ->
                runCatching {
                    when {
                        s.isDocument -> android.provider.DocumentsContract.deleteDocument(app.contentResolver, s.uri)
                        approved -> true
                        else -> {
                            val rows = app.contentResolver.delete(s.uri, null, null)
                            File(s.path).delete() || rows > 0
                        }
                    }
                }.getOrDefault(false)
            }
        }
        app.repository.refresh()
        actions.toast(deleteMessage(deleted, songs.size))
    }
}

internal fun deleteMessage(deleted: Int, total: Int): String = when (deleted) {
    total -> if (total == 1) "Deleted" else "Deleted $total songs"
    0 -> if (total == 1) "Couldn't delete the song" else "Couldn't delete $total songs"
    else -> "Deleted $deleted of $total songs"
}

internal fun sampleRateLabel(hz: Int): String = if (hz % 1000 == 0) "${hz / 1000} kHz" else "%.1f kHz".format(hz / 1000f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToPlaylistSheet(songs: List<Song>, onDismiss: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val playlists by app.playlists.playlists.collectAsState()
    val selected = remember { mutableStateListOf<Long>() }
    var adding by remember { mutableStateOf(false) }
    var dupes by remember { mutableStateOf<Pair<List<Long>, List<Song>>?>(null) }
    dupes?.let { (ids, d) ->
        AlertDialog(
            onDismissRequest = { dupes = null; onDismiss() },
            title = { Text("Duplicate songs") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("The following songs are already in the playlist:")
                    Spacer(Modifier.height(8.dp))
                    d.take(20).forEach { Text("• ${it.title}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    if (d.size > 20) Text("and ${d.size - 20} more", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = {
                app.scope.launch { ids.forEach { id -> app.playlists.add(id, d, allowDuplicates = true) }; actions.toast(if (ids.size == 1) "Added to playlist" else "Added to ${ids.size} playlists") }
                dupes = null; onDismiss()
            }) { Text("Add anyway") } },
            dismissButton = { TextButton(onClick = { dupes = null; onDismiss() }) { Text("Cancel") } },
        )
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 13.dp)) {
            Text("Add to playlist", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Pick one or more playlists", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 3.dp))
            Spacer(Modifier.height(7.dp))
            MenuGroup(listOf(MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Create new playlist") { actions.createPlaylistWith = songs }), onDismiss)
            Spacer(Modifier.height(7.dp))
            Column(Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false)) {
                playlists.forEach { pl ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(value = pl.id in selected, role = Role.Checkbox) { if (it) selected.add(pl.id) else selected.remove(pl.id) }.padding(horizontal = 17.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(pl.artUri, Modifier.size(40.dp), icon = Icons.AutoMirrored.Filled.QueueMusic)
                        Spacer(Modifier.width(13.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium)
                            Text("${pl.songs.size} Songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Checkbox(pl.id in selected, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            if (playlists.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 13.dp)) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Cancel") }
                TextButton(enabled = selected.isNotEmpty() && !adding, onClick = {
                    adding = true
                    val ids = selected.toList()
                    app.scope.launch {
                        val skipped = ids.flatMap { app.playlists.add(it, songs) }.distinctBy { it.id }
                        if (skipped.isEmpty()) { actions.toast(if (ids.size == 1) "Added to playlist" else "Added to ${ids.size} playlists"); onDismiss() } else dupes = ids to skipped
                    }
                }) { Text("Add") }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by rememberSaveable(initial) { mutableStateOf(initial) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it; error = null }, singleLine = true, label = { Text("Playlist name") },
                isError = error != null, supportingText = error?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isBlank()) error = "Playlist name cannot be empty" else onConfirm(text.trim()) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DetailsDialog(song: Song, onDismiss: () -> Unit) = SongDetailsSheet(song, onDismiss)

private data class AudioInfo(val sampleRate: Int, val bits: Int, val channels: Int)
private data class ArtInfo(val width: Int, val height: Int, val format: String, val bytes: Int)

/** Song details: header, format tiles, then FILE, ARTWORK and TAGS cards with monospaced values. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SongDetailsSheet(song: Song, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var audio by remember { mutableStateOf<AudioInfo?>(null) }
    var art by remember { mutableStateOf<ArtInfo?>(null) }
    LaunchedEffect(song.id) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            audio = runCatching {
                val mmr = android.media.MediaMetadataRetriever()
                var rate = 0; var bits = 0; var ch = 0
                try {
                    mmr.setDataSource(ctx, song.uri)
                    if (android.os.Build.VERSION.SDK_INT >= 31) {
                        rate = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)?.toIntOrNull() ?: 0
                        bits = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)?.toIntOrNull() ?: 0
                    }
                } finally { mmr.release() }
                val ex = android.media.MediaExtractor()
                try {
                    ex.setDataSource(ctx, song.uri, null)
                    (0 until ex.trackCount).map { ex.getTrackFormat(it) }.firstOrNull { it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true }?.let { f ->
                        if (rate == 0 && f.containsKey(android.media.MediaFormat.KEY_SAMPLE_RATE)) rate = f.getInteger(android.media.MediaFormat.KEY_SAMPLE_RATE)
                        if (f.containsKey(android.media.MediaFormat.KEY_CHANNEL_COUNT)) ch = f.getInteger(android.media.MediaFormat.KEY_CHANNEL_COUNT)
                        if (bits == 0 && f.containsKey("bits-per-sample")) bits = f.getInteger("bits-per-sample")
                    }
                } finally { ex.release() }
                AudioInfo(rate, bits, ch)
            }.getOrNull()
            art = runCatching {
                val bytes = ctx.contentResolver.openInputStream(song.artUri)!!.use { it.readBytes() }
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                val fmt = when { bytes.size > 3 && bytes[0] == 0x89.toByte() -> "PNG"; bytes.size > 3 && bytes[0] == 'R'.code.toByte() -> "WEBP"; else -> "JPEG" }
                if (o.outWidth > 0) ArtInfo(o.outWidth, o.outHeight, fmt, bytes.size) else null
            }.getOrNull()
        }
    }
    val dateFmt = remember { java.text.SimpleDateFormat("MMM d, yyyy, HH:mm", java.util.Locale.getDefault()) }
    fun size(b: Long) = if (b >= 1048576) "%.1f MB".format(b / 1048576.0) else "%.1f KB".format(b / 1024.0)
    val format = song.fileName.substringAfterLast('.', "").uppercase().ifBlank { song.mimeType.substringAfter('/').uppercase() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 19.dp).padding(bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.artUri, Modifier.size(72.dp), RoundedCornerShape(14.dp))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val a = audio
                InfoTile("Format", format, Modifier.weight(1f), highlight = true)
                InfoTile("Sample rate", if (a != null && a.sampleRate > 0) sampleRateLabel(a.sampleRate) else "—", Modifier.weight(1f))
                InfoTile("Depth", if (a != null && a.bits > 0) "${a.bits} bit" else "—", Modifier.weight(1f))
                InfoTile("Channels", when (a?.channels) { null, 0 -> "—"; 1 -> "1 ch\nMono"; 2 -> "2 ch\nStereo"; else -> "${a.channels} ch" }, Modifier.weight(1f))
            }
            DetailCard("FILE") {
                DetailField("File name", song.fileName)
                DetailField("File path", song.path)
                DetailPair("Size" to size(song.size), "Bitrate" to if (song.bitrate > 0) "${song.bitrate / 1000} kb/s" else "—")
                DetailPair("Length" to formatDuration(song.duration), "Sampling rate" to (audio?.sampleRate?.takeIf { it > 0 }?.let { "$it Hz" } ?: "—"))
                DetailPair("Date added" to dateFmt.format(Date(song.dateAdded)), "Last modified" to dateFmt.format(Date(song.dateModified)))
            }
            art?.let { a ->
                DetailCard("ARTWORK") {
                    Row(Modifier.fillMaxWidth()) {
                        Box(Modifier.weight(1f)) { DetailField("Dimensions", "${a.width} × ${a.height}") }
                        Box(Modifier.weight(1f)) { DetailField("Format", a.format) }
                        Box(Modifier.weight(1f)) { DetailField("Size", size(a.bytes.toLong())) }
                    }
                }
            }
            DetailCard("TAGS") {
                DetailPair("Album" to song.album, "Artist" to song.artist)
                DetailPair("Album artist" to song.albumArtist.ifBlank { "Unknown" }, "Genre" to song.genre.ifBlank { "Unknown Genre" })
                DetailPair("Composer" to song.composer.ifBlank { "Unknown Composer" }, "Year" to if (song.year > 0) "${song.year}" else "—")
                DetailPair("Track" to if (song.trackNumber > 0) "${song.trackNumber}" else "—", "Disc" to "${song.discNumber}")
            }
        }
    }
}

@Composable
private fun InfoTile(label: String, value: String, modifier: Modifier, highlight: Boolean = false) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 12.dp)) {
            Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, fontFamily = MonoFamily, style = MaterialTheme.typography.titleMedium, color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
private fun DetailCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, fontFamily = MonoFamily, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(top = 20.dp, bottom = 8.dp, start = 4.dp))
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = MonoFamily, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun DetailPair(a: Pair<String, String>, b: Pair<String, String>) {
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.weight(1f)) { DetailField(a.first, a.second) }
        Box(Modifier.weight(1f)) { DetailField(b.first, b.second) }
    }
}

@Suppress("unused")
private fun ColumnScope.unused() = Unit
