package app.musicplayer.ui.screens

import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.DayPart
import app.musicplayer.data.Insights
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.Eyebrow
import app.musicplayer.ui.theme.MonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Kept for the next visit, so the screen comes back filled in and at the same scroll position
private var lastStats: Pair<Int, Insights.Stats>? = null

@Composable
fun StatsScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val events by app.events.collectAsState()
    var range by rememberSaveable { mutableIntStateOf(1) }
    val days = when (range) { 0 -> 7; 1 -> 30; else -> null }
    val rangeLabel = listOf("This week", "This month", "All time")[range]
    // Goes through the whole history: not on the main thread. Null until the first one is ready.
    val computed by produceState(lastStats?.takeIf { it.first == range }?.second, events, lib, range) {
        value = withContext(Dispatchers.Default) { Insights.stats(events, lib, days) }.also { lastStats = range to it }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp)) {
        item {
            Row(Modifier.statusBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") }
            }
            Text("Listening stats", style = MaterialTheme.typography.headlineLarge.copy(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(8.dp))
            Text(computed?.let { "$rangeLabel · ${it.tracks} Tracks · ${it.artists} ${if (it.artists == 1) "Artist" else "Artists"} · ${it.albums} ${if (it.albums == 1) "Album" else "Albums"}" } ?: rangeLabel,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(4.dp).heightIn(min = 36.dp).height(IntrinsicSize.Min)) {
                    listOf("Week", "Month", "All time").forEachIndexed { i, l ->
                        val sel = range == i
                        Box(
                            Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                .background(if (sel) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { range = i },
                            contentAlignment = Alignment.Center,
                        ) { Text(l, style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium), color = if (sel) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        val st = computed ?: return@LazyColumn
        if (st.totalMs == 0L) item {
            Column(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No listening yet", style = MaterialTheme.typography.titleLarge)
                Text("Play some music and your stats will show up here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Eyebrow("Total listening · $rangeLabel", color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    val mins = st.totalMs / 60000
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(if (mins >= 60) "${mins / 60}" else "$mins", style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold, fontSize = 60.sp))
                        Text(if (mins >= 60) " hr" else " min", fontFamily = MonoFamily, modifier = Modifier.padding(bottom = 12.dp))
                    }
                    val diff = st.totalMs - st.previousTotalMs
                    Text(
                        if (days != null && st.previousTotalMs > 0) "${if (diff >= 0) "+" else "−"}${kotlin.math.abs(diff) / 60000}m ${if (days == 7) "vs last week" else "vs last month"}" else if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // Both tiles as tall as the taller one, and taller than usual with large text
            Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.weight(1f).heightIn(min = 150.dp).fillMaxHeight()) {
                    Column(Modifier.padding(17.dp)) {
                        Icon(Icons.Outlined.LocalFireDepartment, null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.weight(1f))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${st.streak}", style = MaterialTheme.typography.displayMedium.copy(fontWeight = FontWeight.Bold))
                            Text(" days", fontFamily = MonoFamily, modifier = Modifier.padding(bottom = 7.dp))
                        }
                        Text("DAYS IN A ROW", fontFamily = MonoFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("longest streak ${st.longestStreak}", fontFamily = MonoFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val top = st.topArtists.firstOrNull()
                val topArtist = top?.let { lib.artist(it.first) }
                Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.weight(1f).heightIn(min = 150.dp).fillMaxHeight(),
                    onClick = { top?.let { actions.openArtist(it.first) } }) {
                    Column(Modifier.padding(17.dp)) {
                        Artwork(topArtist?.artUri, Modifier.size(47.dp), RoundedCornerShape(10.dp))
                        Spacer(Modifier.weight(1f))
                        Text("TOP ARTIST", fontFamily = MonoFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(top?.first ?: "—", style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${top?.second ?: 0} plays", fontFamily = MonoFamily, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SessionsCard(st)
            Spacer(Modifier.height(10.dp))
            HeatCard(st.heat, rangeLabel)
        }
        if (st.topSongs.isNotEmpty()) item {
            RankCard("Top songs", st.topSongs.map { Triple(it.first.artUri as Any?, it.first.title, it.first.artist) to it.second }) { i -> app.player.play(st.topSongs.map { it.first }, i) }
        }
        if (st.topAlbums.isNotEmpty()) item {
            Spacer(Modifier.height(10.dp))
            Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(vertical = 17.dp)) {
                    Text("Top albums", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 17.dp))
                    Spacer(Modifier.height(13.dp))
                    androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 17.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(st.topAlbums.size) { i ->
                            val (al, plays) = st.topAlbums[i]
                            Column(Modifier.width(150.dp).clickable { actions.openAlbum(al.id) }) {
                                Box {
                                    Artwork(al.artUri, Modifier.size(150.dp), RoundedCornerShape(22.dp))
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).size(40.dp),
                                        onClick = { app.player.play(al.songs) }) { Icon(Icons.Default.PlayArrow, "Play", Modifier.padding(8.dp)) }
                                }
                                Text(al.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                                Text("$plays ${if (plays == 1) "play" else "plays"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
        if (st.genres.isNotEmpty()) item { GenresCard(st.genres) }
        if (st.topArtists.isNotEmpty()) item {
            RankCard("Top artists", st.topArtists.map { Triple(lib.artist(it.first)?.artUri as Any?, it.first, "") to it.second }) { i -> actions.openArtist(st.topArtists[i].first) }
        }
    }
}

@Composable
private fun HeatCard(heat: Array<IntArray>, rangeLabel: String) {
    val max = heat.maxOf { it.maxOrNull() ?: 0 }.coerceAtLeast(1)
    Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(17.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("When you listen", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Eyebrow(rangeLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(13.dp))
            Row {
                Spacer(Modifier.width(23.dp))
                DayPart.entries.forEach { p -> Text(p.short, fontSize = 9.sp, fontFamily = MonoFamily, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
            }
            listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { d, label ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Text(label, fontSize = 9.sp, fontFamily = MonoFamily, modifier = Modifier.width(23.dp))
                    heat[d].forEach { v ->
                        val a = if (v == 0) 0f else 0.3f + 0.7f * v / max
                        Box(
                            Modifier.weight(1f).padding(2.dp).aspectRatio(1.1f).clip(RoundedCornerShape(8.dp))
                                .background(if (v == 0) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.tertiary.copy(alpha = a)),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankCard(title: String, rows: List<Pair<Triple<Any?, String, String>, Int>>, onClick: (Int) -> Unit) {
    Spacer(Modifier.height(10.dp))
    Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 13.dp)) {
            Row(Modifier.padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Eyebrow("Plays", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(7.dp))
            rows.forEachIndexed { i, (t, plays) ->
                Surface(onClick = { onClick(i) }, color = androidx.compose.ui.graphics.Color.Transparent) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}", fontFamily = MonoFamily, modifier = Modifier.width(23.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Artwork(t.first, Modifier.size(40.dp), RoundedCornerShape(8.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.second, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.third.isNotEmpty()) Text(t.third, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        Text("$plays", fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}


private fun shortDuration(ms: Long): String { val m = ms / 60_000; return if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m" }

@Composable
private fun SessionsCard(st: Insights.Stats) {
    Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text("Sessions", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
                listOf("${st.sessions}" to "total", shortDuration(st.avgSessionMs) to "avg length", shortDuration(st.longestSessionMs) to "longest").forEachIndexed { i, (v, l) ->
                    if (i > 0) Box(Modifier.padding(horizontal = 12.dp).width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant))
                    Column(Modifier.weight(1f)) {
                        Text(v, style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold))
                        Text(l, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun GenresCard(genres: List<Pair<String, Int>>) {
    val colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.inversePrimary)
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Spacer(Modifier.height(10.dp))
    Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 20.dp)) {
            Text("Genres", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(16.dp))
            androidx.compose.foundation.lazy.LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                items(genres.size) { i ->
                    val (name, pct) = genres[i]
                    val c = colors[i % colors.size]
                    Column(Modifier.width(80.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                                val w = 9.dp.toPx()
                                drawArc(track, 0f, 360f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
                                drawArc(c, -90f, 360f * pct / 100f, false, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
                            }
                            Text("$pct", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        }
                        Text(name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
