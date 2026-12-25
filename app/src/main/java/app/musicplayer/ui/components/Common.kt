@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.musicplayer.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.Album
import app.musicplayer.data.Artist
import app.musicplayer.data.CoverStore
import app.musicplayer.data.SongArt
import app.musicplayer.data.SortKey
import app.musicplayer.data.SortOrder
import app.musicplayer.data.decodePicked
import app.musicplayer.data.Song
import app.musicplayer.data.formatDuration
import app.musicplayer.playback.PlayerState
import app.musicplayer.ui.LocalActions
import coil3.compose.AsyncImage
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Album/artist artwork with a tinted placeholder underneath (visible when no art exists). */
@Composable
fun Artwork(
    model: Any?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(10.dp),
    icon: ImageVector = Icons.Default.MusicNote,
) {
    Box(
        modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), modifier = Modifier.fillMaxSize(0.4f))
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/** A song's or album's art address, looked up again when artwork is changed in the app. */
@Composable
fun rememberArt(owner: Any, uri: () -> Uri): Uri {
    val version by CoverStore.version.collectAsState()
    return remember(version, owner, SongArt.useMediaStore) { uri() }
}

/** Three animated bars shown on the now-playing row. */
@Composable
fun PlayingBars(playing: Boolean, color: Color = MaterialTheme.colorScheme.primary, modifier: Modifier = Modifier) {
    if (!playing) {
        Bars(color, modifier) { if (it == 0) 0.4f else if (it == 1) 0.7f else 0.55f }
        return
    }
    val t = rememberInfiniteTransition(label = "bars")
    val a = t.animateFloat(0.3f, 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "a")
    val b = t.animateFloat(1f, 0.35f, infiniteRepeatable(tween(530), RepeatMode.Reverse), label = "b")
    val c = t.animateFloat(0.5f, 0.9f, infiniteRepeatable(tween(370), RepeatMode.Reverse), label = "c")
    Bars(color, modifier) { if (it == 0) a.value else if (it == 1) b.value else c.value }
}

/** [height] is read while drawing, so the animation redraws without recomposing. */
@Composable
private fun Bars(color: Color, modifier: Modifier, height: (Int) -> Float) {
    Canvas(modifier.size(20.dp)) {
        val width = 4.dp.toPx()
        repeat(3) { i ->
            val h = size.height * height(i)
            drawRoundRect(color, Offset(i * (width + 2.dp.toPx()), size.height - h), Size(width, h), CornerRadius(2.dp.toPx()))
        }
    }
}

val GridTitle = androidx.compose.ui.text.TextStyle(fontSize = 15.sp, lineHeight = 18.sp)
val GridSubtitle = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, lineHeight = 15.sp)

@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    highlightQuery: String? = null,
    pool: List<Song>? = null,
) {
    val actions = LocalActions.current
    // Derived, so a row is only recomposed when the answer for this song changes
    val player = App.instance.player.state.collectAsState()
    val isCurrent by remember(song.id) { derivedStateOf { player.value.current?.id == song.id } }
    val selecting by remember(actions) { derivedStateOf { actions.selection.isNotEmpty() } }
    val isSelected by remember(actions, song.id) { derivedStateOf { actions.selection.any { it.id == song.id } } }
    Row(
        modifier
            .fillMaxWidth()
            .background(when { isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f); isCurrent -> MaterialTheme.colorScheme.surfaceContainerHigh; else -> Color.Transparent })
            .combinedClickable(
                onClick = { if (selecting) actions.toggleSelect(song, pool ?: listOf(song)) else onClick() },
                onLongClickLabel = "Select",
                onLongClick = { actions.toggleSelect(song, pool ?: listOf(song)) },
            )
            .semantics {
                if (selecting) selected = isSelected
                if (isCurrent) stateDescription = "Now playing"
            }
            .heightIn(min = 76.dp)
            .padding(start = 19.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else Artwork(rememberArt(song) { song.artUri }, Modifier.size(46.dp), RoundedCornerShape(12.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                highlight(song.title, highlightQuery),
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${song.artist}  ·  ${formatDuration(song.duration)}",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailing != null) trailing()
        else if (isCurrent) Box(Modifier.size(53.dp, 46.dp), contentAlignment = Alignment.Center) { CurrentBars(player) }
        else IconButton(onClick = { onMenu?.invoke() ?: actions.openSongMenu(song) }, modifier = Modifier.size(53.dp, 46.dp)) {
            Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Reads play/pause here, so it does not recompose the row. */
@Composable
private fun CurrentBars(player: State<PlayerState>) {
    PlayingBars(player.value.isPlaying)
}

@Composable
fun highlight(text: String, query: String?): androidx.compose.ui.text.AnnotatedString {
    val primary = MaterialTheme.colorScheme.primary
    return androidx.compose.ui.text.buildAnnotatedString {
        append(text)
        if (!query.isNullOrBlank()) {
            val i = text.indexOf(query, ignoreCase = true)
            if (i >= 0) addStyle(androidx.compose.ui.text.SpanStyle(color = primary), i, i + query.length)
        }
    }
}

@Composable
fun AlbumGridItem(album: Album, modifier: Modifier = Modifier) {
    val actions = LocalActions.current
    val player = App.instance.player
    Column(modifier.clickable { actions.openAlbum(album.id) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            Artwork(rememberArt(album) { album.artUri }, Modifier.fillMaxSize(), RoundedCornerShape(16.dp), Icons.Default.Album)
            IconButton(onClick = { actions.albumMenu = album }, modifier = Modifier.align(Alignment.TopEnd).size(44.dp)) {
                // The dot keeps the white icon visible on light covers and on the placeholder
                Icon(Icons.Default.MoreVert, "More options", tint = Color.White, modifier = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape).padding(3.dp).size(20.dp))
            }
            Surface(
                onClick = { player.play(album.songs) },
                shape = CircleShape, color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).size(32.dp),
            ) { Icon(Icons.Default.PlayArrow, "Play", tint = Color.White, modifier = Modifier.padding(6.dp)) }
        }
        Spacer(Modifier.height(4.dp))
        Text(album.title, style = GridTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(album.artist, style = GridSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AlbumListItem(album: Album) {
    val actions = LocalActions.current
    Row(
        Modifier.fillMaxWidth().clickable { actions.openAlbum(album.id) }.heightIn(min = 76.dp).padding(start = 19.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(rememberArt(album) { album.artUri }, Modifier.size(56.dp), RoundedCornerShape(12.dp), icon = Icons.Default.Album)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(album.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${album.artist}  ·  ${album.songs.size} ${if (album.songs.size == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { actions.albumMenu = album }) { Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun ArtistGridItem(artist: Artist, modifier: Modifier = Modifier) {
    val actions = LocalActions.current
    Column(
        modifier.combinedClickable(onClick = { actions.openArtist(artist.name) }, onLongClick = { actions.artistMenu = artist }).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ArtistImage(artist, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(4.dp))
        Text(artist.name, style = GridTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}

@Composable
fun ArtistImage(artist: Artist, modifier: Modifier = Modifier, shape: Shape = CircleShape) {
    val remote by ArtistImages.image(artist.name)
    val v by CoverStore.version.collectAsState()
    val custom = remember(v, artist.name) { CoverStore.customUri("artist:${artist.name}") }
    Artwork(custom ?: remote ?: artist.artUri, modifier, shape, Icons.Default.Person)
}

@Composable
fun ArtistListItem(artist: Artist) {
    val actions = LocalActions.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { actions.openArtist(artist.name) }, onLongClick = { actions.artistMenu = artist })
            .heightIn(min = 76.dp).padding(start = 19.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtistImage(artist, Modifier.size(56.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(artist.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${artist.albums.size} ${if (artist.albums.size == 1) "Album" else "Albums"}  ·  ${artist.songs.size} ${if (artist.songs.size == 1) "Song" else "Songs"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = { actions.artistMenu = artist }) { Icon(Icons.Default.MoreVert, "More options", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** "NAME ↑" pill + optional shuffle + list/grid segmented toggle, as on the library tabs. */
@Composable
fun SortBar(
    sort: SortOrder,
    keys: List<SortKey>,
    onSort: (SortOrder) -> Unit,
    onShuffle: (() -> Unit)? = null,
    grid: Boolean? = null,
    onGrid: (Boolean) -> Unit = {},
    /** Grid column count; when set, tapping the selected grid button offers 2-5 columns. */
    columns: Int? = null,
    onColumns: (Int) -> Unit = {},
    bottomPadding: Dp = 12.dp,
    eyebrow: String? = null,
    sheetHeader: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 14.dp, top = 12.dp, bottom = bottomPadding).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            Surface(onClick = { open = true }, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.height(40.dp)) {
                Row(Modifier.padding(start = 16.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(sort.key.label, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp))
                    Spacer(Modifier.width(4.dp))
                    Icon(if (sort.ascending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, null, Modifier.size(14.dp))
                }
            }
            if (open) SortSheet(eyebrow, sort, keys, onSort, { open = false }, sheetHeader)
        }
        Spacer(Modifier.weight(1f))
        if (onShuffle != null) {
            Surface(onClick = onShuffle, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Default.Shuffle, "Shuffle", Modifier.padding(10.dp))
            }
        }
        if (grid != null) {
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.padding(start = 3.dp, end = 3.dp, top = 3.dp, bottom = 3.dp)) {
                    SegIcon(Icons.AutoMirrored.Filled.List, "List view", !grid) { onGrid(false) }
                    Box {
                        var colMenu by remember { mutableStateOf(false) }
                        if (columns != null && grid) {
                            Surface(
                                onClick = { colMenu = true }, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.height(34.dp).semantics { selected = true },
                            ) {
                                Row(Modifier.padding(start = 11.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.GridView, "Grid view, $columns columns", Modifier.size(18.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("$columns", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        } else SegIcon(Icons.Default.GridView, "Grid view", grid) { onGrid(true) }
                        androidx.compose.material3.DropdownMenu(colMenu, { colMenu = false }) {
                            (2..5).forEach { n ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text("$n columns", fontWeight = if (n == columns) FontWeight.Bold else null) },
                                    trailingIcon = { if (n == columns) Icon(Icons.Default.Check, null) },
                                    onClick = { colMenu = false; onColumns(n) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SegIcon(icon: ImageVector, desc: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        selected = selected, onClick = onClick, shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        modifier = Modifier.size(width = 40.dp, height = 34.dp),
    ) { Icon(icon, desc, Modifier.padding(horizontal = 11.dp, vertical = 8.dp)) }
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().then(if (onSeeAll != null) Modifier.clickable(onClick = onSeeAll) else Modifier)
            .padding(start = 19.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
        val showSeeAll = App.instance.settings.state.collectAsState().value.showSeeAll
        if (onSeeAll != null && showSeeAll) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, "See all", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(7.dp))
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(horizontal = 45.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(112.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp), textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(8.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Text(text.uppercase(), style = app.musicplayer.ui.theme.EyebrowStyle, color = color, modifier = modifier)
}

@Composable
fun RoundIconButton(icon: ImageVector, desc: String, size: Dp = 40.dp, container: Color = MaterialTheme.colorScheme.surfaceContainerHigh, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = container, modifier = Modifier.size(size)) {
        Icon(icon, desc, Modifier.padding(size / 4))
    }
}


/** Sort sheet: eyebrow, "Sort by", ascending / descending toggle, optional switches, then option cards. */
@Composable
fun SortSheet(
    eyebrow: String?, sort: SortOrder, keys: List<SortKey>, onSort: (SortOrder) -> Unit, onDismiss: () -> Unit,
    header: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    app.musicplayer.ui.settings.OptionSheet("Sort by", eyebrow, keys.map { it to it.title }, sort.key, onDismiss = onDismiss, header = {
        app.musicplayer.ui.settings.PillSegments(listOf("↑  Ascending", "↓  Descending"), if (sort.ascending) 0 else 1) { onSort(sort.copy(ascending = it == 0)) }
        Spacer(Modifier.height(10.dp))
        header()
        Spacer(Modifier.height(6.dp))
    }) { k -> onSort(sort.copy(key = k)); onDismiss() }
}


/** Android refuses an intent with too many addresses in it. */
private const val SHARE_LIMIT = 500

/** Shares the songs' audio files, at most [SHARE_LIMIT] at once. */
fun shareSongs(ctx: Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    val shared = songs.take(SHARE_LIMIT)
    if (shared.size < songs.size) Toast.makeText(ctx, "Sharing the first $SHARE_LIMIT songs", Toast.LENGTH_LONG).show()
    val i = if (shared.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, shared[0].uri)
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(shared.map { it.uri }))
    i.setType("audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(i, "Share"))
}

/** Opens the photo picker and hands back the picked image, re-encoded as a JPEG of at most 1200 px. */
@Composable
fun rememberArtworkPicker(onPicked: (ByteArray) -> Unit): () -> Unit {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val jpeg = decodePicked(ctx, uri, 1200)?.let { picture ->
                withContext(Dispatchers.Default) { ByteArrayOutputStream().also { picture.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray() }
            }
            // onPicked writes the file, which a full disk can fail
            if (jpeg == null || runCatching { onPicked(jpeg) }.isFailure) actions.toast("Couldn't use that picture")
        }
    }
    return { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}
