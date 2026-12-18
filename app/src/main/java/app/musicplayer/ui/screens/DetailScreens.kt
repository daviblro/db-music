package app.musicplayer.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.Song
import app.musicplayer.data.db.PinnedEntity
import app.musicplayer.data.formatShortDuration
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.AlbumGridItem
import app.musicplayer.ui.components.ArtistImage
import app.musicplayer.ui.components.ArtistImages
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.EmptyState
import app.musicplayer.ui.components.RoundIconButton
import app.musicplayer.ui.components.SongRow
import app.musicplayer.ui.theme.MonoFamily
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
private fun CollapsingBar(visible: Boolean, title: String, art: Any?, onMenu: () -> Unit, menu: @Composable () -> Unit = {}) {
    val actions = LocalActions.current
    Box(Modifier.fillMaxWidth()) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).statusBarsPadding().height(64.dp))
        }
        Row(Modifier.statusBarsPadding().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up", tint = if (visible) MaterialTheme.colorScheme.onSurface else Color.White) }
            if (visible) {
                if (art != null) Artwork(art, Modifier.size(33.dp), RoundedCornerShape(7.dp))
                Spacer(Modifier.width(10.dp))
                Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            } else Spacer(Modifier.weight(1f))
            Box {
                IconButton(onClick = onMenu) { Icon(Icons.Default.MoreVert, "More options", tint = if (visible) MaterialTheme.colorScheme.onSurface else Color.White) }
                menu()
            }
        }
    }
}

@Composable
fun AlbumDetailScreen(id: Long) {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val album = lib.album(id)
    if (album == null) { if (lib.loaded) EmptyState(Icons.Default.Album, "No albums found"); return }
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val artist = lib.artist(album.artist)
    val songs = album.songs
    val multiDisc = songs.map { it.discNumber }.distinct().size > 1
    val more = remember(lib, album) { lib.albums.filter { it.artist == album.artist && it.id != album.id } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Box(Modifier.fillMaxWidth()) {
                    if (Build.VERSION.SDK_INT >= 31) {
                        AsyncImage(album.artUri, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(33.dp))
                    }
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(0.25f), MaterialTheme.colorScheme.background))))
                    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Artwork(album.artUri, Modifier.size(200.dp), RoundedCornerShape(20.dp), Icons.Default.Album)
                        Spacer(Modifier.height(8.dp))
                        Text(album.title, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (album.year > 0) {
                                Text("${album.year}", fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                                Text(" · ", fontFamily = MonoFamily, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${songs.size} ${if (songs.size == 1) "Song" else "Songs"} · ${formatShortDuration(album.duration)}", fontFamily = MonoFamily, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (artist != null) item {
                Surface(
                    onClick = { actions.openAlbumArtist(album.artist) }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().padding(start = 19.dp, end = 19.dp, top = 12.dp, bottom = 8.dp),
                ) {
                    Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        ArtistImage(artist, Modifier.size(48.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("ARTIST", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, letterSpacing = 0.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(artist.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold))
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                    }
                }
            }
            item { PlayShuffleRow(songs) }
            item { Text("Songs", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 12.dp, bottom = 10.dp)) }
            var lastDisc = -1
            songs.forEachIndexed { i, s ->
                if (multiDisc && s.discNumber != lastDisc) {
                    lastDisc = s.discNumber
                    item(key = "disc${s.discNumber}") { Text("disc ${s.discNumber}".uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 10.dp)) }
                }
                item(key = s.id) {
                    SongRow(s, onClick = { app.player.play(songs, i) }, leading = {
                        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                            Text(if (s.trackNumber > 0) "${s.trackNumber}" else "${i + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    })
                }
            }
            if (more.isNotEmpty()) item {
                Text("More from ${album.artist}", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 20.dp, bottom = 10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) { items(more, key = { it.id }) { AlbumGridItem(it, Modifier.width(142.dp)) } }
            }
        }
        CollapsingBar(collapsed, album.title, album.artUri, onMenu = { actions.albumMenu = album })
    }
}

@Composable
fun ArtistDetailScreen(name: String, albumArtist: Boolean) {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val settings by app.settings.state.collectAsState()
    val pinned by app.db.dao().pinned().collectAsState(initial = emptyList())
    val artist = (if (albumArtist) lib.albumArtists else lib.artists).firstOrNull { it.name.equals(name, true) } ?: lib.artist(name)
    if (artist == null) { if (lib.loaded) EmptyState(Icons.Default.Album, "No artists found"); return }
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    var bio by remember { mutableStateOf<String?>(null) }
    var bioExpanded by remember { mutableStateOf(false) }
    var showAllSongs by remember { mutableStateOf(false) }
    LaunchedEffect(artist.name) { bio = ArtistImages.fetchBio(artist.name) }
    val isPinned = pinned.any { it.type == "artist" && it.key == artist.name }
    val ownAlbums = artist.albums.filter { it.artist.equals(artist.name, true) }
    val appearsOn = artist.albums - ownAlbums.toSet()
    val songs = artist.songs.sortedBy { it.title.lowercase() }
    val visibleAlbums = if (settings.includeSingles) ownAlbums else ownAlbums.filter { it.songs.size > 1 }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Box(Modifier.fillMaxWidth().height(340.dp)) {
                    ArtistImage(artist, Modifier.fillMaxSize(), RoundedCornerShape(0.dp))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to MaterialTheme.colorScheme.background)))
                    Text(artist.name, style = MaterialTheme.typography.displayMedium.copy(fontSize = 52.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 19.dp, end = 16.dp, bottom = 2.dp))
                }
            }
            item {
                Row(Modifier.padding(start = 19.dp, end = 19.dp, top = 6.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chip = AssistChipDefaults.assistChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                    AssistChip(onClick = {}, label = { Text("${artist.albums.size} ${if (artist.albums.size == 1) "Album" else "Albums"}") }, colors = chip, border = null, shape = RoundedCornerShape(10.dp))
                    AssistChip(onClick = {}, label = { Text("${songs.size} ${if (songs.size == 1) "Song" else "Songs"}") }, colors = chip, border = null, shape = RoundedCornerShape(10.dp))
                    artist.genres.firstOrNull()?.let { g -> AssistChip(onClick = { actions.navigate(Routes.genre(g)) }, label = { Text(g) }, colors = chip, border = null, shape = RoundedCornerShape(10.dp)) }
                }
            }
            item {
                PlayShuffleRow(songs) {
                    Surface(
                        onClick = {
                            app.scope.launch {
                                if (isPinned) { app.db.dao().unpin("artist", artist.name); actions.toast("Removed from home") }
                                else { app.db.dao().pin(PinnedEntity("artist", artist.name)); actions.toast("Pinned to home") }
                            }
                        },
                        shape = CircleShape, color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(58.dp),
                    ) { Icon(if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin, "Pin to home", Modifier.padding(14.dp)) }
                }
            }
            item { Text("Songs", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 12.dp, bottom = 10.dp)) }
            itemsIndexed(songs.take(if (settings.showSeeAll && !showAllSongs) 5 else songs.size), key = { _, s -> s.id }) { i, s -> SongRow(s, onClick = { app.player.play(songs, i) }) }
            if (settings.showSeeAll && !showAllSongs && songs.size > 5) item {
                Text("See all", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth().clickable { showAllSongs = true }.padding(horizontal = 20.dp, vertical = 10.dp))
            }
            if (visibleAlbums.isNotEmpty()) item {
                Text("Albums", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 20.dp, bottom = 10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) { items(visibleAlbums, key = { it.id }) { AlbumGridItem(it, Modifier.width(150.dp)) } }
            }
            if (appearsOn.isNotEmpty()) item {
                Text("Appears on", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 20.dp, bottom = 10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) { items(appearsOn, key = { it.id }) { AlbumGridItem(it, Modifier.width(150.dp)) } }
            }
            bio?.let { b ->
                item {
                    Text("Biography", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(start = 19.dp, top = 20.dp, bottom = 10.dp))
                    Text(b, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = if (bioExpanded) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable { bioExpanded = !bioExpanded }.padding(horizontal = 20.dp))
                }
            }
        }
        CollapsingBar(collapsed, artist.name, null, onMenu = { actions.artistMenu = artist })
    }
}

@Composable
fun PlaylistDetailScreen(id: Long) {
    val app = App.instance
    val actions = LocalActions.current
    val playlists by app.playlists.playlists.collectAsState()
    val pl = playlists.firstOrNull { it.id == id }
    var menu by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null && pl != null) app.scope.launch { app.playlists.exportM3u(pl, uri); actions.toast("Saved at location ${uri.lastPathSegment}") }
    }
    if (pl == null) return
    Column(Modifier.fillMaxSize()) {
        SimpleTopBar(pl.name, "${pl.songs.size} ${if (pl.songs.size == 1) "Song" else "Songs"}") {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; app.player.addToQueue(pl.songs) })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; actions.playlistMenu = pl })
                    DropdownMenuItem(text = { Text("Save as file") }, onClick = {
                        menu = false
                        val ctx = app as android.content.Context
                        val tree = ctx.getSharedPreferences("playlists", 0).getString("export", null)?.let { android.net.Uri.parse(it) }
                        val target = tree?.let { androidx.documentfile.provider.DocumentFile.fromTreeUri(ctx, it) }?.takeIf { it.canWrite() }
                        if (target == null) exporter.launch("${pl.name}.m3u")
                        else app.scope.launch {
                            target.findFile("${pl.name}.m3u")?.delete()
                            val f = target.createFile("audio/x-mpegurl", "${pl.name}.m3u")
                            if (f != null) { app.playlists.exportM3u(pl, f.uri); actions.toast("Saved at location ${target.name}/${pl.name}.m3u") }
                            else exporter.launch("${pl.name}.m3u")
                        }
                    })
                    DropdownMenuItem(text = { Text("Remove duplicates") }, onClick = { menu = false; app.scope.launch { app.playlists.removeDuplicates(pl.id) } })
                    DropdownMenuItem(text = { Text("Pin to home") }, onClick = { menu = false; app.scope.launch { app.db.dao().pin(PinnedEntity("playlist", "${pl.id}")) }; actions.toast("Pinned to home") })
                    DropdownMenuItem(text = { Text("Delete playlist") }, onClick = {
                        menu = false; app.scope.launch { app.playlists.delete(pl.id) }; actions.nav.popBackStack(); actions.toast("Deleted playlists successfully")
                    })
                }
            }
        }
        if (pl.songs.isEmpty()) { EmptyState(Icons.AutoMirrored.Filled.QueueMusic, "Playlist is empty", "You can add a song to a playlist by clicking on the option button next to the song and selecting the 'Add to playlist' option."); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 13.dp)) {
            item { PlayShuffleRow(pl.songs) }
            itemsIndexed(pl.songs, key = { i, s -> "$i-${s.id}" }) { i, s ->
                SongRow(s, onClick = { app.player.play(pl.songs, i) }, onMenu = { actions.openSongMenu(s, playlistId = pl.id) })
            }
        }
    }
}

@Suppress("unused")
private fun List<Song>.totalDuration() = sumOf { it.duration }
