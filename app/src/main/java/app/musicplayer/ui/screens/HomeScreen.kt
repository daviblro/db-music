package app.musicplayer.ui.screens

import app.musicplayer.data.db.PlayEvent
import app.musicplayer.ui.theme.MonoFamily
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.Album
import app.musicplayer.data.Artist
import app.musicplayer.data.HomeRow
import app.musicplayer.data.Insights
import app.musicplayer.data.Library
import app.musicplayer.data.Mix
import app.musicplayer.data.Song
import app.musicplayer.ui.ListKind
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.AlbumGridItem
import app.musicplayer.ui.components.ArtistGridItem
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.EmptyState
import app.musicplayer.ui.components.SectionHeader
import app.musicplayer.ui.components.rememberArt
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Mixes generated for the current day, shared with the mix detail list. */
object MixHolder { var mixes: List<Mix> = emptyList() }

/** The rows of Home that take going through the library and the history. */
private class HomeData(
    val mixes: List<Mix> = emptyList(),
    val dailyMixes: List<Mix> = emptyList(),
    val hiddenGems: List<Song> = emptyList(),
    val onRepeat: List<Song> = emptyList(),
    val trending: List<Song> = emptyList(),
    val recentlyAdded: List<Song> = emptyList(),
    val recentAlbums: List<Album> = emptyList(),
    val recentArtists: List<Artist> = emptyList(),
    val topSongs: List<Song> = emptyList(),
    val topAlbums: List<Pair<Album, Int>> = emptyList(),
    val topArtists: List<Pair<Artist, Int>> = emptyList(),
    val forgotten: List<Song> = emptyList(),
    val stats: Insights.Stats? = null,
)

/** Only the rows that are shown are worked out. */
private fun homeData(lib: Library, events: List<PlayEvent>, rows: List<HomeRow>, addedDays: Int): HomeData {
    fun <T> row(row: HomeRow, make: () -> List<T>): List<T> = if (row in rows) make() else emptyList()
    return HomeData(
        mixes = row(HomeRow.MIXES) { Insights.mixes(events, lib) },
        dailyMixes = row(HomeRow.DAILY_MIXES) { Insights.dailyMixes(events, lib) },
        hiddenGems = row(HomeRow.HIDDEN_GEMS) { Insights.hiddenGems(events, lib) },
        onRepeat = row(HomeRow.ON_REPEAT) { Insights.onRepeat(events, lib) },
        trending = row(HomeRow.TRENDING) { Insights.trendingUp(events, lib) },
        recentlyAdded = row(HomeRow.RECENTLY_ADDED) {
            val cutoff = System.currentTimeMillis() - addedDays * 86_400_000L
            lib.songs.filter { it.dateAdded >= cutoff }.sortedByDescending { it.dateAdded }.ifEmpty { lib.songs.sortedByDescending { it.dateAdded } }.take(20)
        },
        recentAlbums = row(HomeRow.RECENT_ALBUMS) { Insights.recentAlbums(events, lib) },
        recentArtists = row(HomeRow.RECENT_ARTISTS) { Insights.recentArtists(events, lib) },
        topSongs = row(HomeRow.TOP_TRACKS) { Insights.mostPlayed(events, lib, 20) },
        topAlbums = row(HomeRow.TOP_ALBUMS) { Insights.topAlbums(events, lib) },
        topArtists = row(HomeRow.TOP_ARTISTS) { Insights.topArtists(events, lib) },
        forgotten = row(HomeRow.FORGOTTEN) { Insights.forgotten(events, lib, 20) },
        stats = if (HomeRow.STATS in rows && events.isNotEmpty()) Insights.stats(events, lib, 30) else null,
    )
}

// Kept for the next visit, so that Home comes back as it was left, at the same scroll position
private var lastHome = HomeData()

@Composable
fun HomeScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val events by app.events.collectAsState()
    val settings by app.settings.state.collectAsState()
    val playlists by app.playlists.playlists.collectAsState()
    val pinned by remember { app.db.dao().pinned() }.collectAsState(initial = emptyList())

    if (lib.loaded && lib.songs.isEmpty()) {
        EmptyState(Icons.Default.LibraryMusic, "No songs present", "Add music to your device and use Scan media from the menu.")
        return
    }

    val data by produceState(lastHome, lib, events, settings.homeRows, settings.lastAddedIntervalDays) {
        value = withContext(Dispatchers.Default) { homeData(lib, events, settings.homeRows, settings.lastAddedIntervalDays) }
        lastHome = value
        MixHolder.mixes = value.mixes + value.dailyMixes
    }
    val favIds by remember { app.db.dao().favoriteIds() }.collectAsState(initial = emptyList())
    val favSet by app.player.favorites.collectAsState()
    // Newest first, as the ids come
    val favorites = remember(lib, favIds, favSet) { favIds.filter { it in favSet }.mapNotNull { lib.byId[it] }.take(20) }

    val mixes = data.mixes
    val dailyMixes = data.dailyMixes
    val hiddenGems = data.hiddenGems
    val onRepeat = data.onRepeat
    val trending = data.trending
    val recentlyAdded = data.recentlyAdded
    val recentAlbums = data.recentAlbums
    val recentArtists = data.recentArtists
    val topSongs = data.topSongs
    val topAlbums = data.topAlbums
    val topArtists = data.topArtists
    val forgotten = data.forgotten
    val stats = data.stats

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        settings.homeRows.forEach { row ->
            when (row) {
                HomeRow.SHORTCUTS -> item(key = "shortcuts") { Shortcuts() }
                HomeRow.MIXES -> if (mixes.isNotEmpty()) item(key = "mixes") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)) {
                        items(mixes, key = { it.id }) { m -> MixCard(m) { actions.navigate(Routes.list("mix:${m.id}")) } }
                    }
                }
                HomeRow.DAILY_MIXES -> if (dailyMixes.isNotEmpty()) item(key = "daily_mixes") {
                    SectionHeader("Daily mixes")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                        items(dailyMixes, key = { it.id }) { m -> MixCard(m) { actions.navigate(Routes.list("mix:${m.id}")) } }
                    }
                }
                HomeRow.HIDDEN_GEMS -> if (hiddenGems.isNotEmpty()) item(key = "hidden_gems") {
                    SectionHeader("Hidden gems")
                    SongChipGrid(hiddenGems)
                }
                HomeRow.ON_REPEAT -> if (onRepeat.isNotEmpty()) item(key = "on_repeat") {
                    SectionHeader("On repeat")
                    SongChipGrid(onRepeat)
                }
                HomeRow.TRENDING -> if (trending.isNotEmpty()) item(key = "trending") {
                    SectionHeader("Trending up")
                    SongChipGrid(trending)
                }
                HomeRow.FAVORITES -> if (favorites.isNotEmpty()) item(key = "favorites") {
                    SectionHeader("Favorites", onSeeAll = { actions.navigate(Routes.list(ListKind.FAVORITES)) })
                    SongChipGrid(favorites)
                }
                HomeRow.STATS -> if (stats != null) item(key = "stats") { StatsCard(stats) { actions.navigate(Routes.STATS) } }
                HomeRow.PINNED -> if (pinned.isNotEmpty()) item(key = "pinned") {
                    SectionHeader("Pinned")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(pinned, key = { it.type + it.key }) { p ->
                            when (p.type) {
                                "album" -> p.key.toLongOrNull()?.let(lib::album)?.let { AlbumGridItem(it, Modifier.width(142.dp)) }
                                "artist" -> lib.artist(p.key)?.let { ArtistGridItem(it, Modifier.width(125.dp)) }
                                "playlist" -> playlists.firstOrNull { it.id == p.key.toLongOrNull() }?.let { pl ->
                                    PlaylistTile(pl.name, pl.artUri, Modifier.width(142.dp)) { actions.navigate(Routes.playlist(pl.id)) }
                                }
                                "folder" -> lib.folders.filter { it.path.trimEnd('/') == p.key || it.path.startsWith(p.key + "/") }.flatMap { it.songs }.takeIf { it.isNotEmpty() }?.let { fs ->
                                    PlaylistTile(p.key.substringAfterLast('/'), rememberArt(fs.first()) { fs.first().artUri }, Modifier.width(142.dp), "${fs.size} ${if (fs.size == 1) "Song" else "Songs"}") { actions.navigate(Routes.folder(p.key)) }
                                }
                                "song" -> p.key.toLongOrNull()?.let { lib.byId[it] }?.let { s ->
                                    PlaylistTile(s.title, rememberArt(s) { s.artUri }, Modifier.width(142.dp), s.artist) { app.player.play(listOf(s)) }
                                }
                            }
                        }
                    }
                }
                HomeRow.RECENTLY_ADDED -> if (recentlyAdded.isNotEmpty()) item(key = "recent_added") {
                    SectionHeader("Recently added songs", onSeeAll = { actions.navigate(Routes.list(ListKind.RECENTLY_ADDED)) }, modifier = Modifier.padding(top = 10.dp))
                    SongChipGrid(recentlyAdded)
                }
                HomeRow.RECENT_ALBUMS -> if (recentAlbums.isNotEmpty()) item(key = "recent_albums") {
                    SectionHeader("Recently played albums")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { items(recentAlbums, key = { it.id }) { AlbumGridItem(it, Modifier.width(150.dp)) } }
                }
                HomeRow.RECENT_ARTISTS -> if (recentArtists.isNotEmpty()) item(key = "recent_artists") {
                    SectionHeader("Recent Artists")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { items(recentArtists, key = { it.name }) { ArtistGridItem(it, Modifier.width(125.dp)) } }
                }
                HomeRow.TOP_TRACKS -> if (topSongs.isNotEmpty()) item(key = "top_tracks") {
                    SectionHeader("Top tracks", onSeeAll = { actions.navigate(Routes.list(ListKind.MOST_PLAYED)) })
                    SongChipGrid(topSongs)
                }
                HomeRow.TOP_ALBUMS -> if (topAlbums.isNotEmpty()) item(key = "top_albums") {
                    SectionHeader("Top albums")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { items(topAlbums, key = { it.first.id }) { AlbumGridItem(it.first, Modifier.width(150.dp)) } }
                }
                HomeRow.TOP_ARTISTS -> if (topArtists.isNotEmpty()) item(key = "top_artists") {
                    SectionHeader("Top artists")
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) { items(topArtists, key = { it.first.name }) { ArtistGridItem(it.first, Modifier.width(125.dp)) } }
                }
                HomeRow.FORGOTTEN -> if (forgotten.isNotEmpty()) item(key = "forgotten") {
                    SectionHeader("Forgotten")
                    SongChipGrid(forgotten)
                }
                HomeRow.PLAYLISTS -> if (playlists.isNotEmpty()) item(key = "playlists") {
                    SectionHeader("Your playlists", onSeeAll = { actions.navigate(Routes.PLAYLISTS) })
                    LazyRow(contentPadding = PaddingValues(horizontal = 19.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(playlists, key = { it.id }) { pl ->
                            PlaylistTile(pl.name, pl.artUri, Modifier.width(142.dp), "${pl.songs.size} Songs") { actions.navigate(Routes.playlist(pl.id)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Shortcuts() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)) {
        Shortcut(Icons.Default.History, "History", Color(0xFF1D3D5E), Color(0xFFB7D4F7)) { actions.navigate(Routes.list(ListKind.HISTORY)) }
        Shortcut(Icons.Default.FavoriteBorder, "Favorites", Color(0xFF5A2A45), Color(0xFFF6C1DD)) { actions.navigate(Routes.list(ListKind.FAVORITES)) }
        Shortcut(Icons.AutoMirrored.Filled.TrendingUp, "Most played", Color(0xFF5A3E00), Color(0xFFFFD48A)) { actions.navigate(Routes.list(ListKind.MOST_PLAYED)) }
        Shortcut(Icons.Default.Shuffle, "Shuffle", Color(0xFF0F4A2E), Color(0xFF9FF0C2)) { app.player.shuffle(lib.songs) }
    }
}

@Composable
private fun Shortcut(icon: ImageVector, label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(80.dp).clickable(onClick = onClick)) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) { Icon(icon, label, tint = fg, modifier = Modifier.size(25.dp)) }
        Spacer(Modifier.height(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@Composable
private fun MixCard(mix: Mix, onClick: () -> Unit) {
    val accent = Color(mix.accent)
    Box(
        Modifier.width(180.dp).height(240.dp).clip(RoundedCornerShape(23.dp))
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = 0.55f), Color(0xFF1A1C22))))
            .clickable(onClick = onClick),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.72f, size.height * 0.45f)
            when (mix.kind) {
                Mix.Kind.NOW -> {
                    for (i in 1..5) drawCircle(Color.White.copy(alpha = 0.10f), radius = size.width * 0.12f * i, center = c, style = Stroke(1.5f))
                    drawCircle(Brush.radialGradient(listOf(Color(0xFFD9E8FF), Color(0xFF7FA6E8)), center = c - Offset(20f, 20f), radius = size.width * 0.3f), radius = size.width * 0.22f, center = c)
                    drawCircle(Color.White.copy(alpha = 0.5f), radius = size.width * 0.05f, center = c - Offset(size.width * 0.07f, size.width * 0.07f))
                }
                Mix.Kind.CLOCK -> {
                    val r = size.width * 0.34f
                    val cc = Offset(size.width * 0.78f, size.height * 0.3f)
                    drawCircle(Color(0xFFF3D6D6), radius = r, center = cc)
                    val cal = Calendar.getInstance()
                    val h = cal.get(Calendar.HOUR) + cal.get(Calendar.MINUTE) / 60f
                    val m = cal.get(Calendar.MINUTE).toFloat()
                    fun hand(angleDeg: Float, len: Float, w: Float) {
                        val a = Math.toRadians(angleDeg - 90.0)
                        drawLine(Color(0xFF3A2222), cc, cc + Offset((cos(a) * len).toFloat(), (sin(a) * len).toFloat()), w, StrokeCap.Round)
                    }
                    for (i in 0 until 12) {
                        val a = Math.toRadians(i * 30.0)
                        drawCircle(Color(0xFFB98A8A), 4f, cc + Offset((cos(a) * r * 0.82f).toFloat(), (sin(a) * r * 0.82f).toFloat()))
                    }
                    hand(h * 30f, r * 0.5f, 9f); hand(m * 6f, r * 0.78f, 6f)
                }
                Mix.Kind.REDISCOVER -> {
                    // a vinyl record
                    val vc = Offset(size.width * 0.66f, size.height * 0.34f); val r = size.width * 0.36f
                    drawCircle(Color(0xFF15151A), r, vc)
                    for (i in 1..6) drawCircle(Color.White.copy(alpha = 0.07f), r * (0.45f + i * 0.08f), vc, style = Stroke(1.2f))
                    drawCircle(Color(0xFFE0B36A), r * 0.32f, vc)
                    drawCircle(Color(0xFF15151A), r * 0.05f, vc)
                }
                Mix.Kind.DAILY -> {
                    for (i in 0..3) drawCircle(accent.copy(alpha = 0.35f + i * 0.12f), radius = size.width * (0.3f - i * 0.06f), center = Offset(size.width * (0.6f + i * 0.05f), size.height * (0.32f + i * 0.04f)))
                }
            }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)))
                Spacer(Modifier.width(7.dp))
                Text(mix.eyebrow.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Normal), color = Color.White.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(5.dp))
            Text(mix.title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 25.sp, lineHeight = 28.5.sp, fontWeight = FontWeight.Normal), color = Color.White)
        }
    }
}

/** Two-row horizontal grid of compact song cards ("Recently added songs"). */
@Composable
fun SongChipGrid(songs: List<Song>) {
    val app = App.instance
    val actions = LocalActions.current
    // Room for the two lines of text, which grow with the system's font size
    val cell = maxOf(64.dp, (16 + 44 * LocalDensity.current.fontScale).dp)
    LazyHorizontalGrid(
        rows = GridCells.Fixed(2), modifier = Modifier.height(cell * 2 + 32.dp),
        contentPadding = PaddingValues(start = 19.dp, end = 19.dp, top = 8.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(songs, key = { it.id }) { s ->
            Surface(
                shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.width(198.dp).height(cell),
                onClick = { app.player.play(songs, songs.indexOf(s)) },
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(rememberArt(s) { s.artUri }, Modifier.size(48.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(s.artist, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    @Suppress("UNUSED_EXPRESSION") actions
}

@Composable
fun PlaylistTile(title: String, art: Any?, modifier: Modifier = Modifier, subtitle: String? = null, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick).padding(7.dp)) {
        Artwork(art, Modifier.fillMaxWidth().height(128.dp), RoundedCornerShape(13.dp), Icons.AutoMirrored.Filled.QueueMusic)
        Spacer(Modifier.height(7.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}


/** Home "Listening stats" row: this month's plays, listening time, tracks explored and top track. */
@Composable
private fun StatsCard(stats: Insights.Stats, onClick: () -> Unit) {
    val top = stats.topSongs.firstOrNull()?.first
    Surface(onClick = onClick, shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp, vertical = 10.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text("YOUR LIBRARY", fontFamily = MonoFamily, letterSpacing = 2.sp, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            Text("Listening stats", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            Row {
                val m = stats.totalMs / 60_000
                listOf("${stats.plays}" to "PLAYS", (if (m >= 60) "${m / 60}h" else "${m}m") to "LISTENED", "${stats.tracks}" to "EXPLORED").forEach { (v, k) ->
                    Column(Modifier.weight(1f)) {
                        Text(v, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                        Text(k, fontFamily = MonoFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (top != null) Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(rememberArt(top) { top.artUri }, Modifier.size(44.dp), RoundedCornerShape(10.dp))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("TOP TRACK", fontFamily = MonoFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(top.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
