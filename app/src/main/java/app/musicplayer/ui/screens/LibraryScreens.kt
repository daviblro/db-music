package app.musicplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddBox
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.Redo
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Home
import app.musicplayer.data.db.PinnedEntity
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import app.musicplayer.data.db.BlacklistEntity
import app.musicplayer.App
import app.musicplayer.data.Insights
import app.musicplayer.data.SortKey
import app.musicplayer.data.Song
import app.musicplayer.data.sortedAlbums
import app.musicplayer.data.sortedArtists
import app.musicplayer.data.sortedSongs
import app.musicplayer.ui.ListKind
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.AlbumGridItem
import app.musicplayer.ui.components.AlbumListItem
import app.musicplayer.ui.components.ArtistGridItem
import app.musicplayer.ui.components.ArtistListItem
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.EmptyState
import app.musicplayer.ui.components.RoundIconButton
import app.musicplayer.ui.components.SongRow
import app.musicplayer.ui.components.SortBar
import kotlinx.coroutines.launch

@Composable
fun AlbumsScreen() {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val albums = remember(lib, s.albumSort) { lib.albums.sortedAlbums(s.albumSort) }
    if (lib.loaded && albums.isEmpty()) { EmptyState(Icons.Default.Album, "No albums found"); return }
    LazyVerticalGrid(GridCells.Fixed(if (s.albumsGrid) 2 else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SortBar(s.albumSort, listOf(SortKey.NAME, SortKey.ARTIST, SortKey.YEAR, SortKey.SONG_COUNT, SortKey.DATE_ADDED, SortKey.DURATION), app.settings::setAlbumSort,
                onShuffle = { app.player.shuffle(albums.flatMap { it.songs }) }, grid = s.albumsGrid, onGrid = app.settings::setAlbumsGrid, bottomPadding = 0.dp)
        }
        items(albums, key = { it.id }) { if (s.albumsGrid) AlbumGridItem(it) else AlbumListItem(it) }
    }
}

@Composable
fun SongsScreen() {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val songs = remember(lib, s.songSort) { lib.songs.sortedSongs(s.songSort) }
    if (lib.loaded && songs.isEmpty()) { EmptyState(Icons.Default.MusicNote, "No songs present"); return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 13.dp)) {
        item {
            SortBar(s.songSort, listOf(SortKey.NAME, SortKey.ARTIST, SortKey.ALBUM, SortKey.YEAR, SortKey.DURATION, SortKey.DATE_ADDED, SortKey.DATE_MODIFIED), app.settings::setSongSort,
                onShuffle = { app.player.shuffle(songs) })
        }
        itemsIndexed(songs, key = { _, it -> it.id }) { i, song -> SongRow(song, onClick = { app.player.play(songs, i) }) }
    }
}

@Composable
fun ArtistsScreen() {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val artists = remember(lib, s.artistSort, s.showAlbumArtist) { (if (s.showAlbumArtist) lib.albumArtists else lib.artists).sortedArtists(s.artistSort) }
    if (lib.loaded && artists.isEmpty()) { EmptyState(Icons.Default.Groups, "No artists found"); return }
    LazyVerticalGrid(GridCells.Fixed(if (s.artistsGrid) 2 else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SortBar(s.artistSort, listOf(SortKey.NAME, SortKey.SONG_COUNT, SortKey.ALBUM_COUNT), app.settings::setArtistSort, grid = s.artistsGrid, onGrid = app.settings::setArtistsGrid, bottomPadding = 0.dp)
        }
        items(artists, key = { it.name }) { if (s.artistsGrid) ArtistGridItem(it) else ArtistListItem(it) }
    }
}

@Composable
fun PlaylistsScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val playlists by app.playlists.playlists.collectAsState()
    val lib by app.repository.library.collectAsState()
    val scope = rememberCoroutineScope()
    var fabMenu by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            actions.toast("Importing songs...")
            val r = app.playlists.importM3u(uri, lib)
            actions.toast(if (r == null) "Error: invalid" else if (r.second > 0) "Missing songs: ${r.second}" else "Songs added successfully")
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (playlists.isEmpty()) {
            EmptyState(Icons.AutoMirrored.Filled.PlaylistAdd, "No playlists found", "You can either create a new playlist or import a playlist by clicking on the '+' button")
        } else LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
            items(playlists, key = { it.id }) { pl ->
                PlaylistTile(pl.name, pl.songs.firstOrNull()?.artUri, subtitle = "${pl.songs.size} ${if (pl.songs.size == 1) "Song" else "Songs"}") { actions.navigate(Routes.playlist(pl.id)) }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(20.dp)) {
            FloatingActionButton(onClick = { fabMenu = true }, containerColor = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(15.dp), modifier = Modifier.size(60.dp)) {
                Icon(Icons.Default.Add, "Create playlist", Modifier.size(27.dp))
            }
            DropdownMenu(fabMenu, { fabMenu = false }) {
                DropdownMenuItem(text = { Text("Create new playlist") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, null) }, onClick = { fabMenu = false; actions.createPlaylistWith = emptyList() })
                DropdownMenuItem(text = { Text("Import playlist(.m3u file)") }, leadingIcon = { Icon(Icons.Outlined.FileOpen, null) }, onClick = { fabMenu = false; importer.launch(arrayOf("audio/x-mpegurl", "audio/mpegurl", "application/vnd.apple.mpegurl", "*/*")) })
            }
        }
    }
}

@Composable
fun GenresScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    if (lib.loaded && lib.genres.isEmpty()) { EmptyState(Icons.Default.Category, "No genres found"); return }
    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
        items(lib.genres, key = { it.name }) { g ->
            PlaylistTile(g.name, g.songs.firstOrNull()?.artUri, subtitle = "${g.songs.size} Songs") { actions.navigate(Routes.genre(g.name)) }
        }
    }
}

@Composable
fun FoldersScreen() = FileExplorer(null)

@Composable
fun FolderScreen(path: String) = FileExplorer(path)

/** Folder browser: starts at the home directory (or the deepest folder shared by the whole library) and walks the tree. */
@Composable
private fun FileExplorer(start: String?) {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val lib by app.repository.library.collectAsState()
    val prefs = remember { ctx.getSharedPreferences("folders", android.content.Context.MODE_PRIVATE) }
    val paths = lib.folders.map { it.path.trimEnd('/') }
    val commonRoot = remember(paths) {
        if (paths.isEmpty()) "" else paths.map { it.split('/') }.reduce { a, b -> a.zip(b).takeWhile { (x, y) -> x == y }.map { it.first } }.joinToString("/")
    }
    val home = prefs.getString("home", null)?.takeIf { h -> paths.any { it == h || it.startsWith("$h/") } }
    // Open at the home directory, but keep the whole tree reachable through the breadcrumb.
    val root = if (start == null || start.startsWith(commonRoot)) commonRoot else start
    val initial = start ?: home ?: commonRoot
    var current by rememberSaveable(initial) { mutableStateOf(initial) }
    fun under(dir: String) = lib.folders.filter { it.path.trimEnd('/') == dir || it.path.startsWith("$dir/") }
    val children = remember(lib, current) {
        paths.filter { it.startsWith("$current/") }
            .map { "$current/" + it.removePrefix("$current/").substringBefore('/') }
            .distinct().sortedBy { it.substringAfterLast('/').lowercase() }
    }
    val songs = lib.folders.firstOrNull { it.path.trimEnd('/') == current }?.songs.orEmpty()
    val total = under(current).sumOf { it.songs.size }
    val canGoUp = current != root && current.startsWith(root)
    androidx.activity.compose.BackHandler(enabled = canGoUp && current != initial) { current = current.substringBeforeLast('/') }
    var menu by remember { mutableStateOf(false) }
    var folderMenu by remember { mutableStateOf<String?>(null) }
    val all = under(current).flatMap { it.songs }
    fun songsIn(dir: String) = under(dir).flatMap { it.songs }
    fun blacklist(dir: String) { app.scope.launch { app.db.dao().addBlacklist(BlacklistEntity(dir)) } }
    val subtitle = when {
        songs.isNotEmpty() -> "${songs.size} ${if (songs.size == 1) "Song" else "Songs"}"
        children.isNotEmpty() -> "${children.size} ${if (children.size == 1) "folder" else "folders"}"
        else -> "Empty"
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        SimpleTopBar("Files", subtitle, actionsContent = {
            IconButton(onClick = { prefs.edit().putString("home", current).apply(); actions.toast("Home directory set") }) { FolderHomeIcon() }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Play next") }, onClick = { menu = false; app.player.playNext(all); actions.toast("Added ${all.size} songs to the playing queue.") })
                    DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; app.player.addToQueue(all); actions.toast("Added ${all.size} songs to the playing queue.") })
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; actions.addToPlaylist = all })
                    DropdownMenuItem(text = { Text("Blacklist") }, onClick = {
                        menu = false
                        blacklist(current)
                        if (canGoUp) current = current.substringBeforeLast('/')
                    })
                }
            }
        })
        // breadcrumb, aligned with the title
        val crumbs = buildList {
            add(root)
            if (canGoUp) {
                var p = root
                current.removePrefix("$root/").split('/').forEach { seg -> p = "$p/$seg"; add(p) }
            }
        }
        Row(
            Modifier.fillMaxWidth().height(48.dp).horizontalScroll(rememberScrollState()).padding(start = 72.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { i, c ->
                if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(horizontal = 12.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    c.substringAfterLast('/').ifEmpty { "/" }.uppercase(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
                    color = if (c == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { current = c },
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)) {
            items(children, key = { "d:$it" }) { dir ->
                val n = under(dir).sumOf { it.songs.size }
                Row(Modifier.fillMaxWidth().height(76.dp).clickable { current = dir }.padding(start = 19.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dir.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$n ${if (n == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { folderMenu = dir }) { Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            itemsIndexed(songs, key = { _, it -> it.id }) { i, s -> SongRow(s, onClick = { app.player.play(songs, i) }) }
            if (children.isEmpty() && songs.isEmpty()) item { EmptyState(Icons.Default.Folder, "No content here") }
        }
    }
        if (all.isNotEmpty()) FloatingActionButton(
            onClick = { app.player.play(all) },
            containerColor = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).size(64.dp),
        ) { Icon(Icons.Default.PlayArrow, "Play", Modifier.size(30.dp)) }
    }
    folderMenu?.let { dir ->
        val list = songsIn(dir)
        MenuSheet(
            onDismiss = { folderMenu = null },
            header = {
                Row(Modifier.padding(horizontal = 23.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f))
                    Spacer(Modifier.width(18.dp))
                    Text(dir.substringAfterLast('/'), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(17.dp))
            },
            groups = listOf(
                listOf(
                    MenuItem(Icons.Default.PlayArrow, "Play") { app.player.play(list) },
                    MenuItem(Icons.Outlined.Redo, "Play next") { app.player.playNext(list); actions.toast("Added ${list.size} songs to the playing queue.") },
                    MenuItem(Icons.Outlined.AddBox, "Add to queue") { app.player.addToQueue(list); actions.toast("Added ${list.size} songs to the playing queue.") },
                    MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { actions.addToPlaylist = list },
                    MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("folder", dir)) }; actions.toast("Pinned to home") },
                ),
                listOf(MenuItem(Icons.Outlined.FolderOff, "Blacklist") { blacklist(dir) }),
            ),
        )
    }
}

/** "Set home directory": a folder with a house on it. */
@Composable
private fun FolderHomeIcon() {
    Box(contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Folder, "Set home directory", Modifier.size(30.dp))
        Icon(Icons.Default.Home, null, Modifier.padding(top = 4.dp).size(14.dp), tint = MaterialTheme.colorScheme.surface)
    }
}

@Composable
fun GenreDetailScreen(name: String) {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val songs = lib.genres.firstOrNull { it.name == name }?.songs.orEmpty()
    SongListBody(name, "${songs.size} Songs", songs)
}

/** History, Favorites, Most played, Recently added, generated mixes. */
@Composable
fun SongListScreen(kind: String) {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val events by app.events.collectAsState()
    val favs by app.player.favorites.collectAsState()
    val favOrder by app.db.dao().favoriteIds().collectAsState(initial = emptyList())
    val s by app.settings.state.collectAsState()
    val (title, songs) = when {
        kind == ListKind.HISTORY -> "History" to Insights.recentlyPlayed(events.filter { it.timestamp >= System.currentTimeMillis() - s.recentlyPlayedIntervalDays * 86_400_000L }, lib, 500)
        kind == ListKind.FAVORITES -> "Favorites" to favOrder.filter { it in favs }.mapNotNull { lib.byId[it] }
        kind == ListKind.MOST_PLAYED -> "Most played" to Insights.mostPlayed(events, lib, 100)
        kind == ListKind.RECENTLY_ADDED -> "Last added" to lib.songs.filter { it.dateAdded >= System.currentTimeMillis() - s.lastAddedIntervalDays * 86_400_000L }.sortedByDescending { it.dateAdded }
        kind.startsWith("mix:") -> MixHolder.mixes.firstOrNull { it.id == kind.removePrefix("mix:") }.let { (it?.title?.replace('\n', ' ') ?: "Mix") to it?.songs.orEmpty() }
        else -> "" to emptyList()
    }
    SongListBody(title, "${songs.size} ${if (songs.size == 1) "Song" else "Songs"}", songs, emptyText = when (kind) {
        ListKind.HISTORY, ListKind.MOST_PLAYED -> "Looks like you haven't played any songs yet"
        ListKind.FAVORITES -> "No content here"
        else -> "No songs present"
    })
}

@Composable
fun SongListBody(title: String, subtitle: String, songs: List<Song>, emptyText: String = "No songs present") {
    val app = App.instance
    Column(Modifier.fillMaxSize()) {
        SimpleTopBar(title, subtitle)
        if (songs.isEmpty()) { EmptyState(Icons.AutoMirrored.Filled.QueueMusic, emptyText); return@Column }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 13.dp)) {
            item { PlayShuffleRow(songs) }
            itemsIndexed(songs, key = { i, it -> "$i-${it.id}" }) { i, s -> SongRow(s, onClick = { app.player.play(songs, i) }) }
        }
    }
}

@Composable
fun PlayShuffleRow(songs: List<Song>, extra: (@Composable () -> Unit)? = null) {
    val app = App.instance
    val h = if (extra == null) 56.dp else 58.dp
    val label = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
    Row(Modifier.fillMaxWidth().padding(start = 19.dp, end = 19.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Button(
            onClick = { app.player.play(songs) }, modifier = Modifier.weight(1f).height(h), shape = RoundedCornerShape(20.dp),
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary),
        ) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Play all", style = label) }
        Spacer(Modifier.width(12.dp))
        if (extra == null) {
            androidx.compose.material3.FilledTonalButton(
                onClick = { app.player.shuffle(songs) }, modifier = Modifier.weight(1f).height(h), shape = RoundedCornerShape(20.dp),
                colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface),
            ) { Icon(Icons.Default.Shuffle, null); Spacer(Modifier.width(8.dp)); Text("Shuffle", style = label) }
        } else {
            RoundIconButton(Icons.Default.Shuffle, "Shuffle", h) { app.player.shuffle(songs) }
            Spacer(Modifier.width(12.dp))
            extra()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleTopBar(title: String, subtitle: String? = null, actionsContent: @Composable () -> Unit = {}) {
    val actions = LocalActions.current
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        navigationIcon = { IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") } },
        actions = { actionsContent() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.statusBarsPadding().padding(top = 0.dp),
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    )
}
