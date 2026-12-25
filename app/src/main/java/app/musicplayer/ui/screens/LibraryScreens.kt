package app.musicplayer.ui.screens

import app.musicplayer.ui.player.QueueList
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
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
import app.musicplayer.data.PlaylistRepository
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
import app.musicplayer.ui.settings.SwitchRow
import kotlinx.coroutines.launch

@Composable
fun AlbumsScreen() {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val albums = remember(lib, s.albumSort, s.includeSingles) {
        (if (s.includeSingles) lib.albums else lib.albums.filter { it.songs.size > 1 }).sortedAlbums(s.albumSort)
    }
    if (lib.loaded && lib.albums.isEmpty()) { EmptyState(Icons.Default.Album, "No albums found"); return }
    LazyVerticalGrid(GridCells.Fixed(if (s.albumsGrid) gridColumns() else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SortBar(s.albumSort, listOf(SortKey.NAME, SortKey.ARTIST, SortKey.YEAR, SortKey.SONG_COUNT, SortKey.DATE_ADDED), app.settings::setAlbumSort,
                onShuffle = { app.player.shuffle(albums.flatMap { it.songs }) }, grid = s.albumsGrid, onGrid = app.settings::setAlbumsGrid, bottomPadding = 0.dp,
                eyebrow = "Albums", sheetHeader = {
                    SwitchRow("Include Singles", "Show one-off tracks alongside album songs", s.includeSingles, onChange = app.settings::setIncludeSingles)
                })
        }
        items(albums, key = { it.id }) { if (s.albumsGrid) AlbumGridItem(it) else AlbumListItem(it) }
        // Every album is a single and they are hidden: the sort bar stays so the switch can be turned back on
        if (lib.loaded && albums.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("No albums with more than one song", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
        }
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
            SortBar(s.songSort, listOf(SortKey.NAME, SortKey.ALBUM, SortKey.ARTIST, SortKey.ALBUM_ARTIST, SortKey.GENRE, SortKey.TRACK, SortKey.DURATION, SortKey.YEAR, SortKey.COMPOSER, SortKey.DATE_MODIFIED, SortKey.DATE_ADDED), app.settings::setSongSort,
                onShuffle = { app.player.shuffle(songs) }, eyebrow = "Songs")
        }
        itemsIndexed(songs, key = { _, it -> it.id }) { i, song -> SongRow(song, pool = songs, onClick = { app.player.play(songs, i) }) }
    }
}

@Composable
fun ArtistsScreen() {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val s by app.settings.state.collectAsState()
    val artists = remember(lib, s.artistSort, s.showAlbumArtist) { (if (s.showAlbumArtist) lib.albumArtists else lib.artists).sortedArtists(s.artistSort) }
    if (lib.loaded && artists.isEmpty()) { EmptyState(Icons.Default.Groups, "No artists found"); return }
    LazyVerticalGrid(GridCells.Fixed(if (s.artistsGrid) gridColumns() else 1), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            SortBar(s.artistSort, listOf(SortKey.NAME, SortKey.SONG_COUNT, SortKey.ALBUM_COUNT), app.settings::setArtistSort, grid = s.artistsGrid, onGrid = app.settings::setArtistsGrid, bottomPadding = 0.dp,
                eyebrow = "Artists", sheetHeader = {
                    SwitchRow("Show Album-Artist", "Group by album-artist tag instead of track artist", s.showAlbumArtist, onChange = app.settings::setShowAlbumArtist)
                })
        }
        items(artists, key = { it.name }) { if (s.artistsGrid) ArtistGridItem(it) else ArtistListItem(it) }
    }
}

/** Two columns on a phone, more when the screen is wider (landscape, tablets). */
@Composable
private fun gridColumns(): Int = maxOf(2, LocalConfiguration.current.screenWidthDp / 180)

@Composable
fun GenresScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    if (lib.loaded && lib.genres.isEmpty()) { EmptyState(Icons.Default.Category, "No genres found"); return }
    LazyVerticalGrid(GridCells.Fixed(gridColumns()), Modifier.fillMaxSize(), contentPadding = PaddingValues(8.dp)) {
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
@OptIn(ExperimentalFoundationApi::class)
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
    val scrolls = rememberSaveableStateHolder()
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
    // Long-pressing a folder starts selecting; opening another folder ends it.
    var picked by rememberSaveable(current) { mutableStateOf(emptyList<String>()) }
    val selected = picked.filter { it in children }
    val selecting = selected.isNotEmpty()
    fun toggle(dir: String) { actions.selection.clear(); picked = if (dir in selected) selected - dir else selected + dir }
    LaunchedEffect(actions.selection.isNotEmpty()) { if (actions.selection.isNotEmpty()) picked = emptyList() }
    androidx.activity.compose.BackHandler(enabled = selecting) { picked = emptyList() }
    var confirmTurn by remember { mutableStateOf<List<String>?>(null) }
    fun turn(dirs: List<String>) {
        picked = emptyList()
        app.scope.launch { actions.toast(turnedMessage(app.playlists.turnIntoPlaylists(dirs, lib))) }
    }
    fun losing(dirs: List<String>) = app.playlists.playlists.value.let { all -> PlaylistRepository.losingSongs(PlaylistRepository.planFolders(dirs, all, lib), all) }
    fun askTurn(dirs: List<String>) { if (losing(dirs).isEmpty()) turn(dirs) else confirmTurn = dirs }
    val subtitle = when {
        songs.isNotEmpty() -> "${songs.size} ${if (songs.size == 1) "Song" else "Songs"}"
        children.isNotEmpty() -> "${children.size} ${if (children.size == 1) "folder" else "folders"}"
        else -> "Empty"
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        if (selecting) FolderSelectionBar(selected.size, onClear = { picked = emptyList() }, onSelectAll = { picked = children }, items = listOf(
            "Play next" to { val list = selected.flatMap(::songsIn); app.player.playNext(list); actions.toast("Added ${list.size} songs to the playing queue."); picked = emptyList() },
            "Add to queue" to { val list = selected.flatMap(::songsIn); app.player.addToQueue(list); actions.toast("Added ${list.size} songs to the playing queue."); picked = emptyList() },
            "Add to playlist" to { actions.addToPlaylist = selected.flatMap(::songsIn); picked = emptyList() },
            "Blacklist" to { selected.forEach(::blacklist); picked = emptyList() },
        )) else SimpleTopBar("Files", subtitle, actionsContent = {
            IconButton(onClick = { prefs.edit().putString("home", current).apply(); actions.toast("Home directory set") }) { FolderHomeIcon() }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("Play next") }, onClick = { menu = false; app.player.playNext(all); actions.toast("Added ${all.size} songs to the playing queue.") })
                    DropdownMenuItem(text = { Text("Add to queue") }, onClick = { menu = false; app.player.addToQueue(all); actions.toast("Added ${all.size} songs to the playing queue.") })
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; actions.addToPlaylist = all })
                    if (all.isNotEmpty()) DropdownMenuItem(text = { Text("Turn into playlist") }, onClick = { menu = false; askTurn(listOf(current)) })
                    if (children.isNotEmpty()) DropdownMenuItem(text = { Text("Select all folders") }, onClick = { menu = false; actions.selection.clear(); picked = children })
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
        // Keep the current folder, at the end of the path, in view
        val crumbScroll = rememberScrollState()
        LaunchedEffect(current, crumbScroll.maxValue) { crumbScroll.scrollTo(crumbScroll.maxValue) }
        Row(
            Modifier.fillMaxWidth().height(48.dp).horizontalScroll(crumbScroll).padding(start = 72.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { i, c ->
                if (i > 0) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(horizontal = 12.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    PlaylistRepository.folderName(c).ifEmpty { "/" }.uppercase(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
                    color = if (c == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.clickable { current = c },
                )
            }
        }
        // Each folder keeps its own scroll position
        scrolls.SaveableStateProvider(current) {
        LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp)) {
            items(children, key = { "d:$it" }) { dir ->
                val n = under(dir).sumOf { it.songs.size }
                val on = dir in selected
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (on) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
                        .combinedClickable(onClick = { if (selecting) toggle(dir) else current = dir }, onLongClick = { toggle(dir) })
                        .height(76.dp).padding(start = 19.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                        if (on) Icon(Icons.Default.CheckCircle, "Selected", Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
                        else Icon(Icons.Default.Folder, null, Modifier.size(46.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f))
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(dir.substringAfterLast('/'), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("$n ${if (n == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (!selecting) IconButton(onClick = { folderMenu = dir }) { Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            itemsIndexed(songs, key = { _, it -> it.id }) { i, s -> SongRow(s, pool = songs, onClick = { app.player.play(songs, i) }) }
            if (children.isEmpty() && songs.isEmpty()) item { EmptyState(Icons.Default.Folder, "No content here") }
        }
        }
    }
        val turnLabel = if (selected.size == 1) "Turn into playlist" else "Turn into ${selected.size} playlists"
        if (selecting) ExtendedFloatingActionButton(
            onClick = { askTurn(selected) },
            icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, turnLabel) }, // the button hides its text from screen readers
            text = { Text(turnLabel) },
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) else if (all.isNotEmpty()) FloatingActionButton(
            onClick = { app.player.play(all) },
            containerColor = MaterialTheme.colorScheme.primaryContainer, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp).size(64.dp),
        ) { Icon(Icons.Default.PlayArrow, "Play", Modifier.size(30.dp)) }
    }
    confirmTurn?.let { dirs ->
        val names = losing(dirs).map { it.name }
        AlertDialog(
            onDismissRequest = { confirmTurn = null },
            title = { Text(if (names.size == 1) "Update ${names[0]}?" else "Update ${names.size} playlists?") },
            text = {
                Text((if (names.size == 1) "This playlist has songs that aren't in the folder." else "These playlists have songs that aren't in their folders: ${names.joinToString()}.") +
                    " They will be removed from the playlist, and it will follow the folder from now on. No files are deleted.")
            },
            confirmButton = { TextButton(onClick = { confirmTurn = null; turn(dirs) }) { Text("Update") } },
            dismissButton = { TextButton(onClick = { confirmTurn = null }) { Text("Cancel") } },
        )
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
                    MenuItem(Icons.AutoMirrored.Filled.QueueMusic, "Turn into playlist") { askTurn(listOf(dir)) },
                    MenuItem(Icons.Default.PushPin, "Pin to home") { app.scope.launch { app.db.dao().pin(PinnedEntity("folder", dir)) }; actions.toast("Pinned to home") },
                ),
                listOf(MenuItem(Icons.Outlined.FolderOff, "Blacklist") { blacklist(dir) }),
            ),
        )
    }
}

/** "Playlist created", or "3 playlists created, 1 updated, 2 already up to date". */
private fun turnedMessage(r: PlaylistRepository.FolderResult): String {
    val total = r.created + r.updated + r.unchanged
    if (total == 1) return when { r.created == 1 -> "Playlist created"; r.updated == 1 -> "Playlist updated"; else -> "Playlist already up to date" }
    val parts = listOf(r.created to "created", r.updated to "updated", r.unchanged to "already up to date").filter { it.first > 0 }
    return parts.mapIndexed { i, (n, what) -> if (i == 0) "$n ${if (n == 1) "playlist" else "playlists"} $what" else "$n $what" }.joinToString()
}

/** Replaces the top bar while folders are selected. */
@Composable
private fun FolderSelectionBar(count: Int, onClear: () -> Unit, onSelectAll: () -> Unit, items: List<Pair<String, () -> Unit>>) {
    var menu by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.statusBarsPadding().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClear) { Icon(Icons.Default.Close, "Clear selection", tint = MaterialTheme.colorScheme.primary) }
            Text("$count selected", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = onSelectAll) { Icon(Icons.Default.SelectAll, "Select all", tint = MaterialTheme.colorScheme.primary) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(menu, { menu = false }) {
                    items.forEach { (label, onClick) -> DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; onClick() }) }
                }
            }
        }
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
    val songs = lib.genres.firstOrNull { it.name.equals(name, true) }?.songs.orEmpty()
    SongListBody(name, "${songs.size} Songs", songs)
}

/** History, Favorites, Most played, Recently added, generated mixes. */
@Composable
fun SongListScreen(kind: String) {
    val app = App.instance
    val lib by app.repository.library.collectAsState()
    val events by app.events.collectAsState()
    val favs by app.player.favorites.collectAsState()
    val favOrder by remember { app.db.dao().favoriteIds() }.collectAsState(initial = emptyList())
    val s by app.settings.state.collectAsState()
    val (title, songs) = remember(kind, lib, events, favs, favOrder, s.recentlyPlayedIntervalDays, s.lastAddedIntervalDays) {
        when {
            kind == ListKind.HISTORY -> "History" to Insights.recentlyPlayed(events.filter { it.timestamp >= System.currentTimeMillis() - s.recentlyPlayedIntervalDays * 86_400_000L }, lib, 500)
            kind == ListKind.FAVORITES -> "Favorites" to favOrder.filter { it in favs }.mapNotNull { lib.byId[it] }
            kind == ListKind.MOST_PLAYED -> "Most played" to Insights.mostPlayed(events, lib, 100)
            kind == ListKind.RECENTLY_ADDED -> "Last added" to lib.songs.filter { it.dateAdded >= System.currentTimeMillis() - s.lastAddedIntervalDays * 86_400_000L }.sortedByDescending { it.dateAdded }
            kind.startsWith("mix:") -> MixHolder.mixes.firstOrNull { it.id == kind.removePrefix("mix:") }.let { (it?.title?.replace('\n', ' ') ?: "Mix") to it?.songs.orEmpty() }
            else -> "" to emptyList()
        }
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
            itemsIndexed(songs, key = { i, it -> "$i-${it.id}" }) { i, s -> SongRow(s, pool = songs, onClick = { app.player.play(songs, i) }) }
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
fun SimpleTopBar(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actionsContent: @Composable () -> Unit = {}) {
    val actions = LocalActions.current
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        navigationIcon = { IconButton(onClick = { if (onBack != null) onBack() else actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") } },
        actions = { actionsContent() },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        modifier = Modifier.statusBarsPadding().padding(top = 0.dp),
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
    )
}

/** "Queue" bottom tab: the playing queue as a full page. */
@Composable
fun QueueTabScreen() {
    val app = App.instance
    val ps by app.player.state.collectAsState()
    if (ps.queue.isEmpty()) { EmptyState(Icons.AutoMirrored.Filled.QueueMusic, "Nothing in the queue", "Play something and the queue shows up here."); return }
    Column(Modifier.fillMaxSize()) {
        Text("Up next", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 19.dp, top = 12.dp, bottom = 8.dp))
        QueueList(Modifier.fillMaxSize())
    }
}
