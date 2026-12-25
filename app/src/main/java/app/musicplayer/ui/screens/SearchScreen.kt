package app.musicplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.Album
import app.musicplayer.data.Artist
import app.musicplayer.data.Insights
import app.musicplayer.data.db.SearchHistoryEntity
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.AlbumListItem
import app.musicplayer.ui.components.ArtistListItem
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.Eyebrow
import app.musicplayer.ui.components.SongRow
import java.text.Normalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val FILTERS = listOf("All", "Songs", "Albums", "Artists", "Playlists", "Genres")

private val accentMarks = Regex("\\p{Mn}+")

/** The text without its accents, so that "beyonce" finds "Beyoncé". */
internal fun String.withoutAccents(): String =
    if (all { it.code < 128 }) this else Normalizer.normalize(this, Normalizer.Form.NFD).replace(accentMarks, "")

@Composable
fun SearchScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val events by app.events.collectAsState()
    val playlists by app.playlists.playlists.collectAsState()
    val history by remember { app.db.dao().searchHistory() }.collectAsState(initial = emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    val q = query.trim()
    val needle = q.withoutAccents()
    fun matches(text: String) = text.withoutAccents().contains(needle, true)
    val songs = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.songs.filter { matches(it.title) || matches(it.artist) || matches(it.album) }.sortedBy { !it.title.withoutAccents().startsWith(needle, true) } }
    val albums = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.albums.filter { matches(it.title) || matches(it.artist) } }
    val artists = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.artists.filter { matches(it.name) } }
    val pls = remember(q, playlists) { if (q.isEmpty()) emptyList() else playlists.filter { matches(it.name) } }
    val genres = remember(q, lib) { if (q.isEmpty()) emptyList() else lib.genres.filter { matches(it.name) } }
    // Goes through the whole history, so not on the main thread
    val recent by produceState(emptyList<Artist>() to emptyList<Album>(), events, lib) {
        value = withContext(Dispatchers.Default) { Insights.recentArtists(events, lib, 3) to Insights.recentAlbums(events, lib, 5) }
    }
    fun saveQuery() { if (q.isNotEmpty()) app.scope.launch { app.db.dao().addSearch(SearchHistoryEntity(q)) } }

    // The keyboard is up most of the time here: the results end above it
    Column(Modifier.fillMaxSize().imePadding()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Spacer(Modifier.width(7.dp))
                BasicTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface, fontSize = 17.5.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { saveQuery() }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search your music", style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.5.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        inner()
                    },
                )
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear search") }
            }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 17.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(FILTERS) { f ->
                FilterChip(
                    selected = filter == f, onClick = { filter = f }, label = { Text(f, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 5.dp, vertical = 7.dp)) },
                    shape = RoundedCornerShape(50),
                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
                )
            }
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            if (q.isEmpty()) {
                if (history.isNotEmpty()) {
                    item { Eyebrow("Recent searches", Modifier.padding(start = 20.dp, top = 7.dp, bottom = 7.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(history) { h ->
                        Row(Modifier.fillMaxWidth().clickable { query = h }.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(17.dp))
                            Text(h, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    item { Text("Clear all", color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { app.scope.launch { app.db.dao().clearSearches() } }.padding(20.dp, 7.dp)) }
                    item { HorizontalDivider(Modifier.padding(vertical = 7.dp)) }
                }
                val (recentArtists, recentAlbums) = recent
                if (recentArtists.isNotEmpty() || recentAlbums.isNotEmpty()) {
                    item { Eyebrow("Recently played", Modifier.padding(start = 20.dp, top = 7.dp, bottom = 7.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                    items(recentArtists, key = { "ra" + it.name }) { ArtistListItem(it) }
                    items(recentAlbums, key = { "rl" + it.id }) { AlbumListItem(it) }
                }
                return@LazyColumn
            }
            val nothing = songs.isEmpty() && albums.isEmpty() && artists.isEmpty() && pls.isEmpty() && genres.isEmpty()
            if (nothing) item {
                Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No results for “$q”", style = MaterialTheme.typography.titleLarge)
                    // Compares against every name: off the main thread, and once typing pauses
                    val suggestion by produceState<String?>(null, q, lib) {
                        value = null
                        delay(250)
                        value = withContext(Dispatchers.Default) { didYouMean(q, lib) }
                    }
                    val close = suggestion
                    if (close != null) {
                        Spacer(Modifier.height(12.dp))
                        Text("Did you mean?", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        androidx.compose.material3.AssistChip(onClick = { query = close }, label = { Text(close) }, modifier = Modifier.padding(top = 6.dp))
                    } else Text("Try a different term", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if ((filter == "All" || filter == "Songs") && songs.isNotEmpty()) {
                item { Eyebrow("${songs.size} ${if (songs.size == 1) "song" else "songs"}", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                itemsIndexed(if (filter == "All") songs.take(20) else songs, key = { _, s -> "s" + s.id }) { i, s ->
                    SongRow(s, pool = songs, onClick = { saveQuery(); app.player.play(songs, i) }, highlightQuery = q)
                }
            }
            if ((filter == "All" || filter == "Albums") && albums.isNotEmpty()) {
                item { Eyebrow("${albums.size} ${if (albums.size == 1) "album" else "albums"}", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                items(albums, key = { "a" + it.id }) { AlbumListItem(it) }
            }
            if ((filter == "All" || filter == "Artists") && artists.isNotEmpty()) {
                item { Eyebrow("${artists.size} ${if (artists.size == 1) "artist" else "artists"}", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                items(artists, key = { "r" + it.name }) { ArtistListItem(it) }
            }
            if ((filter == "All" || filter == "Playlists") && pls.isNotEmpty()) {
                item { Eyebrow("${pls.size} ${if (pls.size == 1) "playlist" else "playlists"}", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                items(pls, key = { "p" + it.id }) { pl ->
                    Row(Modifier.fillMaxWidth().clickable { actions.navigate(Routes.playlist(pl.id)) }.padding(horizontal = 17.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(pl.artUri, Modifier.size(47.dp), icon = Icons.AutoMirrored.Filled.QueueMusic)
                        Spacer(Modifier.width(15.dp))
                        Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if ((filter == "All" || filter == "Genres") && genres.isNotEmpty()) {
                item { Eyebrow("${genres.size} ${if (genres.size == 1) "genre" else "genres"}", Modifier.padding(start = 20.dp, top = 10.dp, bottom = 3.dp), MaterialTheme.colorScheme.onSurfaceVariant) }
                items(genres, key = { "g" + it.name }) { g ->
                    Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth().clickable { actions.navigate(Routes.genre(g.name)) }.padding(horizontal = 20.dp, vertical = 13.dp))
                }
            }
        }
    }
}


/** Closest title, artist or album name to [q] by edit distance, when it is close enough to be a typo. */
internal fun didYouMean(q: String, lib: app.musicplayer.data.Library): String? {
    val needle = q.withoutAccents().lowercase()
    if (needle.length < 3) return null
    fun dist(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }; val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
    val names = (lib.artists.map { it.name } + lib.albums.map { it.title } + lib.songs.map { it.title }).distinct()
    return names.asSequence().flatMap { n -> sequenceOf(n) + n.split(' ').filter { it.length >= 3 }.asSequence() }
        .map { n -> val l = n.withoutAccents().lowercase(); n to (needle.length - 1..needle.length + 1).minOf { dist(needle, l.take(it)) } }
        .filter { it.second <= maxOf(1, (needle.length + 1) / 3) }
        .minByOrNull { it.second }?.first
}
