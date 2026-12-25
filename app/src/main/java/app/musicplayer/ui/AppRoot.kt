package app.musicplayer.ui

import app.musicplayer.ui.screens.QueueTabScreen
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.InterpreterMode
import androidx.compose.material.icons.filled.InterpreterMode
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.musicplayer.update.ChangelogSheet
import app.musicplayer.update.UpdateDialog
import app.musicplayer.update.Updater
import app.musicplayer.data.Song
import app.musicplayer.data.Insights
import app.musicplayer.App
import app.musicplayer.data.BottomTab
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.rememberArt
import app.musicplayer.ui.components.shareSongs
import app.musicplayer.ui.theme.darkBehindSystemBars
import app.musicplayer.ui.theme.darkStyle
import app.musicplayer.ui.player.NowPlayingScreen
import app.musicplayer.ui.player.PlayerSheets
import app.musicplayer.ui.screens.AlbumDetailScreen
import app.musicplayer.ui.screens.AlbumTagEditorScreen
import app.musicplayer.ui.screens.AlbumsScreen
import app.musicplayer.ui.screens.ArtistDetailScreen
import app.musicplayer.ui.screens.ArtistsScreen
import app.musicplayer.ui.screens.EqualizerScreen
import app.musicplayer.ui.screens.FolderScreen
import app.musicplayer.ui.screens.FoldersScreen
import app.musicplayer.ui.screens.GenreDetailScreen
import app.musicplayer.ui.screens.GenresScreen
import app.musicplayer.ui.screens.HomeScreen
import app.musicplayer.ui.screens.LibraryMenus
import app.musicplayer.ui.screens.LyricsEditorScreen
import app.musicplayer.ui.screens.PlaylistDetailScreen
import app.musicplayer.ui.screens.PlaylistsScreen
import app.musicplayer.ui.screens.SearchScreen
import app.musicplayer.ui.screens.SongListScreen
import app.musicplayer.ui.screens.SongsScreen
import app.musicplayer.ui.screens.StatsScreen
import app.musicplayer.ui.screens.TagEditorScreen
import app.musicplayer.ui.settings.AboutScreen
import app.musicplayer.ui.settings.SettingsPage
import app.musicplayer.ui.settings.SettingsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class TabSpec(val tab: BottomTab, val route: String, val icon: ImageVector, val selectedIcon: ImageVector)

val TAB_SPECS = listOf(
    TabSpec(BottomTab.HOME, Routes.HOME, Icons.Outlined.Home, Icons.Filled.Home),
    TabSpec(BottomTab.ALBUMS, Routes.ALBUMS, Icons.Outlined.Album, Icons.Filled.Album),
    TabSpec(BottomTab.SONGS, Routes.SONGS, Icons.Outlined.MusicNote, Icons.Filled.MusicNote),
    TabSpec(BottomTab.PLAYLISTS, Routes.PLAYLISTS, Icons.AutoMirrored.Filled.QueueMusic, Icons.AutoMirrored.Filled.QueueMusic),
    TabSpec(BottomTab.ARTISTS, Routes.ARTISTS, Icons.Outlined.InterpreterMode, Icons.Filled.InterpreterMode),
    TabSpec(BottomTab.GENRES, Routes.GENRES, Icons.Outlined.Category, Icons.Filled.Category),
    TabSpec(BottomTab.FOLDERS, Routes.FOLDERS, Icons.Outlined.Folder, Icons.Filled.Folder),
    TabSpec(BottomTab.QUEUE, "queue_tab", Icons.AutoMirrored.Filled.PlaylistPlay, Icons.AutoMirrored.Filled.PlaylistPlay),
)

/** The route of the first tab in [tabs]. */
fun firstRoute(tabs: List<BottomTab>): String = TAB_SPECS.firstOrNull { it.tab == tabs.firstOrNull() }?.route ?: Routes.HOME

@Composable
fun AppRoot(openPlayerRequest: Int, externalUri: Uri?, shortcut: Pair<String, Long>? = null) {
    val app = App.instance
    // The page the app opens on. Kept once chosen: a new start destination empties the back stack.
    var start by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        if (start != null) return@LaunchedEffect
        withTimeoutOrNull(2000) { app.settings.awaitLoaded() }
        start = firstRoute(app.settings.state.value.tabs)
    }
    val startRoute = start ?: return // the stored tabs aren't read yet
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Now playing and the queue stay open across a rotation
    val actions = rememberSaveable(saver = listSaver<UiActions, Boolean>(
        save = { listOf(it.playerExpanded, it.queueOpen) },
        restore = { saved -> UiActions(nav, snackbar, scope).apply { playerExpanded = saved[0]; queueOpen = saved[1] } },
    )) { UiActions(nav, snackbar, scope) }
    val settings by app.settings.state.collectAsState()
    val ps by app.player.state.collectAsState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val tabs = TAB_SPECS.filter { it.tab in settings.tabs }.sortedBy { settings.tabs.indexOf(it.tab) }
    val isTabRoot = tabs.any { it.route == route }
    // The lyrics editor has its own player controls and handles the bottom insets itself
    val ownBottomBar = route == "lyrics/{id}"

    // Move the start page only once it is no longer a tab, and not while a page is open above the tabs
    LaunchedEffect(route, settings.tabs) {
        val now = app.settings.awaitLoaded().tabs
        val shown = TAB_SPECS.filter { it.tab in now }.map { it.route }
        if (startRoute !in shown && (route == startRoute || route in shown)) start = firstRoute(now)
    }

    val playerDark = actions.playerExpanded && !actions.queueOpen && settings.nowPlayingTheme.darkStyle
    SideEffect { darkBehindSystemBars = playerDark }

    // From a widget or the notification; on a cold start the song isn't loaded yet
    LaunchedEffect(openPlayerRequest) {
        if (openPlayerRequest <= 0) return@LaunchedEffect
        if (withTimeoutOrNull(10_000) { app.player.state.first { it.current != null || it.externalItem != null } } != null) actions.playerExpanded = true
    }
    LaunchedEffect(externalUri) { externalUri?.let { app.player.playUri(it); actions.playerExpanded = true } }
    // launcher shortcuts: Shuffle / Most played / Favorites / Search
    LaunchedEffect(shortcut) {
        val kind = shortcut?.first ?: return@LaunchedEffect
        if (kind == "SEARCH") {
            nav.currentBackStackEntryFlow.first() // the NavHost may not have its pages yet
            actions.navigate(Routes.SEARCH)
            return@LaunchedEffect
        }
        val lib = app.repository.library.first { it.loaded }
        // Voice search ("play … on <app>"): matching songs, or everything shuffled for an empty query
        if (kind.startsWith("PLAY_SEARCH:")) {
            val q = kind.removePrefix("PLAY_SEARCH:").trim().lowercase()
            val hits = if (q.isEmpty()) lib.songs.shuffled() else lib.songs.filter { s ->
                listOf(s.title, s.artist, s.album).any { it.lowercase().contains(q) }
            }.sortedByDescending { it.title.lowercase() == q }
            if (hits.isEmpty()) actions.toast("Nothing matches \"$q\"") else app.player.play(hits, 0)
            return@LaunchedEffect
        }
        val songs: List<Song> = when (kind) {
            "SHUFFLE" -> lib.songs.shuffled()
            "MOST_PLAYED" -> Insights.mostPlayed(app.db.dao().eventsSince(0).first(), lib, 100)
            "FAVORITES" -> app.db.dao().favoriteIds().first().mapNotNull { lib.byId[it] }
            else -> emptyList()
        }
        if (songs.isEmpty()) actions.toast("No songs found") else { app.player.play(songs, 0); actions.playerExpanded = true }
    }
    LaunchedEffect(actions.drawerRequest) { if (actions.drawerRequest > 0) drawer.open() }

    // Updates: the changelog once after an update, then the automatic check
    val ctx0 = androidx.compose.ui.platform.LocalContext.current
    var whatsNew by rememberSaveable { mutableStateOf(Updater.takeWhatsNew(ctx0)) }
    var offerUpdate by rememberSaveable { mutableStateOf(false) }
    val updateState by Updater.state.collectAsState()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_START) Updater.checkOnStart(ctx0) { offerUpdate = true }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    whatsNew?.let { ChangelogSheet(it, onOpen = actions::navigate) { whatsNew = null } }
    if (offerUpdate && whatsNew == null) UpdateDialog(updateState) { Updater.dismiss(); offerUpdate = false }

    CompositionLocalProvider(LocalActions provides actions) {
        ModalNavigationDrawer(
            drawerState = drawer,
            gesturesEnabled = isTabRoot && !actions.playerExpanded,
            drawerContent = { AppDrawer(onClose = { scope.launch { drawer.close() } }) },
        ) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                // Over Now playing and the queue the snackbar is drawn after them, not by the Scaffold
                val covered = actions.playerExpanded || actions.queueOpen
                Scaffold(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0),
                    snackbarHost = { if (!covered) SnackbarHost(snackbar, if (ownBottomBar) Modifier.navigationBarsPadding().imePadding() else Modifier) },
                    topBar = { if (isTabRoot) SearchPill(onMenu = { actions.openDrawer() }) },
                    bottomBar = {
                        if (!ownBottomBar) Column {
                            if (ps.current != null || ps.externalItem != null) MiniPlayer()
                            if (isTabRoot) {
                                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                    tabs.forEach { t ->
                                        val selected = route == t.route
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                if (!selected) nav.navigate(t.route) {
                                                    popUpTo(nav.graph.startDestinationId) { saveState = true }
                                                    launchSingleTop = true; restoreState = true
                                                }
                                            },
                                            icon = { Icon(if (selected) t.selectedIcon else t.icon, t.tab.title) },
                                            label = { Text(t.tab.title, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) },
                                            alwaysShowLabel = false,
                                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer),
                                        )
                                    }
                                }
                            } else Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
                        }
                    },
                ) { pad ->
                    NavHost(nav, startDestination = startRoute, modifier = Modifier.padding(pad).consumeWindowInsets(pad),
                        // Fade through: the old page fades out quickly, then the new one fades in while growing slightly
                        enterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210, delayMillis = 90)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(210, delayMillis = 90), initialScale = 0.92f) },
                        exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)) },
                        popEnterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210, delayMillis = 90)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(210, delayMillis = 90), initialScale = 0.92f) },
                        popExitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)) },
                        // The back gesture scrubs the same fade through as the back button, instead of the library's default shrink
                        predictivePopEnterTransition = { _ -> androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(210, delayMillis = 90)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(210, delayMillis = 90), initialScale = 0.92f) },
                        predictivePopExitTransition = { _ -> androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90)) },
                    ) {
                        composable(Routes.HOME) { HomeScreen() }
                        composable(Routes.ALBUMS) { AlbumsScreen() }
                        composable(Routes.SONGS) { SongsScreen() }
                        composable(Routes.PLAYLISTS) { PlaylistsScreen() }
                        composable(Routes.ARTISTS) { ArtistsScreen() }
                        composable(Routes.GENRES) { GenresScreen() }
                        composable(Routes.FOLDERS) { FoldersScreen() }
                        composable("queue_tab") { QueueTabScreen() }
                        composable(Routes.SEARCH) { SearchScreen() }
                        composable(Routes.STATS) { StatsScreen() }
                        composable(Routes.EQUALIZER) { EqualizerScreen() }
                        composable(Routes.SETTINGS) { SettingsScreen() }
                        composable(Routes.ABOUT) { AboutScreen() }
                        composable("settings/{page}") { SettingsPage(it.arguments?.getString("page").orEmpty()) }
                        composable("album/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                            AlbumDetailScreen(it.arguments?.getLong("id") ?: 0)
                        }
                        composable("artist/{name}?aa={aa}", listOf(navArgument("aa") { type = NavType.BoolType; defaultValue = false })) {
                            ArtistDetailScreen(it.arguments?.getString("name").orEmpty(), it.arguments?.getBoolean("aa") == true)
                        }
                        composable("playlist/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                            PlaylistDetailScreen(it.arguments?.getLong("id") ?: 0)
                        }
                        composable("genre/{name}") { GenreDetailScreen(it.arguments?.getString("name").orEmpty()) }
                        composable("folder/{path}") { FolderScreen(it.arguments?.getString("path").orEmpty()) }
                        composable("list/{kind}") { SongListScreen(it.arguments?.getString("kind").orEmpty()) }
                        composable("tags/{id}", listOf(navArgument("id") { type = NavType.LongType })) { TagEditorScreen(it.arguments?.getLong("id") ?: 0) }
                        composable("albumtags/{id}", listOf(navArgument("id") { type = NavType.LongType })) { AlbumTagEditorScreen(it.arguments?.getLong("id") ?: 0) }
                        composable("lyrics/{id}", listOf(navArgument("id") { type = NavType.LongType })) { LyricsEditorScreen(it.arguments?.getLong("id") ?: 0) }
                    }
                }

                AnimatedVisibility(
                    visible = actions.playerExpanded,
                    enter = slideInVertically(tween(280)) { it } + fadeIn(),
                    exit = slideOutVertically(tween(240)) { it } + fadeOut(),
                ) {
                    // Again once the pages are there: open from the start (after a rotation), it would come after theirs
                    key(backStack != null) { BackHandler { actions.playerExpanded = false } }
                    NowPlayingScreen(onCollapse = { actions.playerExpanded = false })
                }

                if (actions.selection.isNotEmpty() && !actions.playerExpanded) SelectionBar()

                PlayerSheets(pagesReady = backStack != null)

                if (covered) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())

                // Added only while the drawer is open (or opening), so it comes before every other back handler
                if (drawer.targetValue == androidx.compose.material3.DrawerValue.Open) BackHandler { scope.launch { drawer.close() } }
                LibraryMenus()
            }
        }
    }
}

@Composable
fun SearchPill(onMenu: () -> Unit) {
    val actions = LocalActions.current
    val ctx = LocalContext.current
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.statusBarsPadding().padding(horizontal = 17.dp, vertical = 7.dp).fillMaxWidth().height(48.dp)
            .clickable { actions.navigate(Routes.SEARCH) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onMenu, modifier = Modifier.padding(start = 3.dp)) { Icon(Icons.Default.Menu, "Open navigation drawer") }
            Text("Search your music", style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f).padding(start = 3.dp))
            var showCast by remember { mutableStateOf(false) }
            if (showCast) CastSheet { showCast = false }
            IconButton(onClick = { showCast = true }, modifier = Modifier.padding(end = 3.dp)) {
                Icon(Icons.Default.Cast, "Play on…", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "Move playback to another speaker": the system media output switcher. */
fun openOutputSwitcher(ctx: android.content.Context) {
    val i = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG")
        .setPackage("com.android.systemui")
        .putExtra("package_name", ctx.packageName)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (Build.VERSION.SDK_INT >= 30 && runCatching { ctx.sendBroadcast(i) }.isSuccess) return
    runCatching { ctx.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
fun MiniPlayer() {
    val app = App.instance
    val actions = LocalActions.current
    val ps by app.player.state.collectAsState()
    val position = app.player.position.collectAsState()
    val settings by app.settings.state.collectAsState()
    val song = ps.current
    val scope = rememberCoroutineScope()
    // Drag down: follows the finger; let go past half its height and playback stops and the queue clears.
    val dragY = remember { androidx.compose.animation.core.Animatable(0f) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth()
            .offset { androidx.compose.ui.unit.IntOffset(0, dragY.value.toInt()) }
            .graphicsLayer { alpha = 1f - (dragY.value / size.height.coerceAtLeast(1f)).coerceIn(0f, 0.7f) }
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        val h = size.height.toFloat()
                        scope.launch {
                            if (dragY.value > h * 0.5f) {
                                dragY.animateTo(h * 1.5f, androidx.compose.animation.core.tween(160))
                                app.player.dismiss()
                            } else dragY.animateTo(0f)
                        }
                    },
                    onDragCancel = { scope.launch { dragY.animateTo(0f) } },
                ) { change, dy ->
                    total += dy
                    if (dragY.value == 0f && total < -12) { actions.playerExpanded = true; return@detectVerticalDragGestures }
                    change.consume()
                    scope.launch { dragY.snapTo((dragY.value + dy).coerceAtLeast(0f)) }
                }
            }
            .clickable(onClickLabel = "Open Now playing") { actions.playerExpanded = true },
    ) {
        Column {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song?.let { rememberArt(it) { it.artUri } } ?: ps.externalItem?.artworkUri, Modifier.size(43.dp), RoundedCornerShape(8.dp))
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text(song?.title ?: ps.externalItem?.title?.toString() ?: "", style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song?.artist ?: ps.externalItem?.artist?.toString() ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (settings.extraControls) IconButton(onClick = { app.player.previous() }) { Icon(Icons.Default.SkipPrevious, "Previous") }
                IconButton(onClick = { app.player.togglePlay() }) {
                    Icon(if (ps.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (ps.isPlaying) "Pause" else "Play", Modifier.size(27.dp))
                }
                if (settings.extraControls) IconButton(onClick = { app.player.next() }) { Icon(Icons.Default.SkipNext, "Next") }
            }
            // The position is read while drawing: it changes four times a second
            val color = MaterialTheme.colorScheme.primary
            val duration = ps.duration
            Box(Modifier.fillMaxWidth().height(2.dp).drawBehind {
                val width = if (duration > 0) size.width * (position.value.toFloat() / duration).coerceIn(0f, 1f) else 0f
                drawRect(color, Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f, 0f), Size(width, size.height))
            })
        }
    }
}


/** Selection mode bar: "N selected", Play next, Add to queue, and a menu with Add to playlist, Share, Select all, Delete. */
@Composable
private fun SelectionBar() {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val entry = actions.nav.currentBackStackEntryAsState().value?.id
    LaunchedEffect(entry) { if (entry != null && entry != actions.selectionRoute) actions.selection.clear() }
    BackHandler { actions.selection.clear() }
    var menu by remember { mutableStateOf(false) }
    fun done(msg: String? = null) { msg?.let { actions.toast(it) }; actions.selection.clear() }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.statusBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { actions.selection.clear() }) { Icon(Icons.Default.Close, "Clear selection", tint = MaterialTheme.colorScheme.primary) }
            Text("${actions.selection.size} selected", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f).padding(start = 8.dp))
            IconButton(onClick = { app.player.playNext(actions.selection.toList()); done("Playing next") }) { Icon(Icons.AutoMirrored.Filled.Redo, "Play next", tint = MaterialTheme.colorScheme.primary) }
            IconButton(onClick = { app.player.addToQueue(actions.selection.toList()); done("Added to queue") }) { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, "Add to queue", tint = MaterialTheme.colorScheme.primary) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More options") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Add to playlist") }, onClick = { menu = false; actions.addToPlaylist = actions.selection.toList(); actions.selection.clear() })
                    DropdownMenuItem(text = { Text("Share") }, onClick = { menu = false; shareSongs(ctx, actions.selection.toList()); actions.selection.clear() })
                    DropdownMenuItem(text = { Text("Select all") }, onClick = {
                        menu = false
                        val have = actions.selection.map { it.id }.toSet()
                        actions.selection.addAll(actions.selectionPool.filter { it.id !in have })
                    })
                    DropdownMenuItem(text = { Text("Delete from device") }, onClick = { menu = false; actions.deleteSongs = actions.selection.toList(); actions.selection.clear() })
                }
            }
        }
    }
}
