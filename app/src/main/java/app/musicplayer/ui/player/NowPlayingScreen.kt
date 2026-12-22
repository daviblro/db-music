package app.musicplayer.ui.player

import androidx.compose.ui.MotionDurationScale
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.delay
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import app.musicplayer.data.TagWriter
import app.musicplayer.ui.theme.MonoFamily
import app.musicplayer.playback.decoder.NativeDecoder

import android.content.Context
import android.media.AudioManager
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import app.musicplayer.ui.theme.SansFamily
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Lyrics
import androidx.compose.material.icons.outlined.SpeakerNotesOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.palette.graphics.Palette
import app.musicplayer.App
import app.musicplayer.data.NowPlayingTheme
import app.musicplayer.data.Song
import app.musicplayer.data.formatDuration
import app.musicplayer.playback.SleepTimer
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.Artwork
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun NowPlayingScreen(onCollapse: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val ps by app.player.state.collectAsState()
    val pos by app.player.position.collectAsState()
    val settings by app.settings.state.collectAsState()
    val favs by app.player.favorites.collectAsState()
    val sleep by SleepTimer.state.collectAsState()
    val song = ps.current
    var showLyrics by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val accent = rememberArtColor(song)
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val theme = settings.nowPlayingTheme

    Surface(color = bg, contentColor = MaterialTheme.colorScheme.onSurface) { Box(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectVerticalDragGestures { _, dy -> if (dy > 25) onCollapse() } },
    ) {
        // background variants
        val art = song?.artUri ?: ps.externalItem?.artworkUri
        NowPlayingBackground(theme, art, accent, bg)
        val playColor by animateColorAsState(if ((theme == NowPlayingTheme.MATERIAL_YOU || theme == NowPlayingTheme.COLORED) && accent != null) accent.copy(alpha = 1f) else MaterialTheme.colorScheme.primary, label = "play")

        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            // Artwork (312dp square on a 360dp-wide screen), shrinks while paused.
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
                if (showLyrics && song != null) LyricsView(song, pos, ps.isPlaying) { actions.navigate(Routes.lyrics(song.id)) }
                else {
                    val scale by animateFloatAsState(if (ps.isPlaying) 1f else 0.846f, label = "artScale")
                    Box(
                        Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true).scale(scale)
                            .shadow(12.dp, RoundedCornerShape(28.dp))
                            .pointerInput(Unit) {
                                var total = 0f
                                detectHorizontalDragGestures(onDragEnd = {
                                    if (total < -120) app.player.next() else if (total > 120) app.player.previous(); total = 0f
                                }) { _, dx -> total += dx }
                            },
                    ) { Artwork(art, Modifier.fillMaxSize(), RoundedCornerShape(28.dp)) }
                }
            }
            Spacer(Modifier.height(7.dp))
            if (theme.editorial) {
                // Editorial: magazine layout, mono eyebrow over a large left-aligned headline.
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    Text((song?.artist ?: ps.externalItem?.artist?.toString() ?: "").uppercase(), fontFamily = MonoFamily, fontSize = 13.sp, letterSpacing = 2.sp,
                        color = accent?.copy(alpha = 1f) ?: MaterialTheme.colorScheme.primary, maxLines = 1,
                        modifier = Modifier.clickable(enabled = song != null) { song?.let { actions.openArtist(it.artist) } })
                    Text(song?.title ?: ps.externalItem?.title?.toString() ?: "", style = TextStyle(fontFamily = SansFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 38.sp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp).clickable(enabled = song != null) { song?.let { actions.openAlbum(it.albumId) } })
                    song?.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(top = 2.dp)) }
                }
            } else {
            Text(song?.title ?: ps.externalItem?.title?.toString() ?: "", style = TextStyle(fontFamily = SansFamily, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 28.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp).basicMarquee().clickable(enabled = song != null) { song?.let { actions.openAlbum(it.albumId) } })
            Spacer(Modifier.height(6.dp))
            Text(song?.artist ?: ps.externalItem?.artist?.toString() ?: "", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                modifier = Modifier.clickable(enabled = song != null) { song?.let { actions.openArtist(it.artist) } })
            }
            Spacer(Modifier.height(19.dp))

            // Transport: repeat · prev · play/pause · next · shuffle (60dp each)
            val dim = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            Row(Modifier.width(360.dp).height(60.dp).padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { app.player.cycleRepeat() }, modifier = Modifier.size(60.dp)) {
                    Icon(if (ps.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, "Cycle repeat mode",
                        tint = if (ps.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else dim, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(3.dp))
                IconButton(onClick = { app.player.previous() }, modifier = Modifier.size(60.dp)) { Icon(Icons.Default.SkipPrevious, "Previous", Modifier.size(28.dp)) }
                Spacer(Modifier.width(16.dp))
                Surface(onClick = { app.player.togglePlay() }, shape = CircleShape, color = playColor, shadowElevation = 4.dp, modifier = Modifier.size(60.dp)) {
                    Icon(if (ps.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause", tint = Color.White, modifier = Modifier.padding(15.dp))
                }
                Spacer(Modifier.width(16.dp))
                IconButton(onClick = { app.player.next() }, modifier = Modifier.size(60.dp)) { Icon(Icons.Default.SkipNext, "Next", Modifier.size(28.dp)) }
                Spacer(Modifier.width(2.dp))
                IconButton(onClick = { app.player.toggleShuffle() }, modifier = Modifier.size(60.dp)) {
                    Icon(Icons.Default.Shuffle, "Toggle shuffle mode", tint = if (ps.shuffle) MaterialTheme.colorScheme.primary else dim, modifier = Modifier.size(28.dp))
                }
            }
            Spacer(Modifier.height(20.dp))

            // Seek bar + times
            var dragging by remember { mutableStateOf<Float?>(null) }
            val dur = ps.duration.coerceAtLeast(1)
            ThinSeekBar(
                value = dragging ?: (pos.toFloat() / dur).coerceIn(0f, 1f),
                onChange = { dragging = it },
                onDone = { dragging?.let { app.player.seekTo((it * dur).toLong()) }; dragging = null },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 19.dp).height(24.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 27.dp).height(20.dp)) {
                val ts = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp, letterSpacing = 0.sp)
                Text(formatDuration(dragging?.let { (it * dur).toLong() } ?: pos), style = ts)
                Spacer(Modifier.weight(1f))
                Text(formatDuration(ps.duration), style = ts)
            }
            if (settings.showSongInfo && song != null) {
                Spacer(Modifier.height(19.dp))
                val info by produceState("", song.id) { value = withContext(Dispatchers.IO) { formatInfo(ctx, song) } }
                Text(info, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Spacer(Modifier.height(19.dp))
            if (settings.showVolumeSlider) VolumeRow()
            Spacer(Modifier.height(19.dp))

            // Bottom actions: lyrics · favourite · sleep timer · queue · more (48dp, 6dp apart)
            Row(Modifier.height(48.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val tint = MaterialTheme.colorScheme.onSurfaceVariant
                IconButton(onClick = { showLyrics = !showLyrics }, Modifier.size(48.dp)) {
                    Icon(if (showLyrics) Icons.Outlined.SpeakerNotesOff else Icons.Outlined.Lyrics, "Lyrics", tint = tint)
                }
                IconButton(onClick = { song?.let(app.player::toggleFavorite) }, Modifier.size(48.dp)) {
                    val fav = song != null && song.id in favs
                    Icon(if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder, "Toggle favorite", tint = if (fav) MaterialTheme.colorScheme.primary else tint)
                }
                IconButton(onClick = { actions.sleepTimerOpen = true }, Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Bedtime, "Sleep timer", tint = if (sleep.active) MaterialTheme.colorScheme.primary else tint)
                }
                IconButton(onClick = { actions.queueOpen = true }, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.PlaylistPlay, "Playing queue", tint = tint) }
                IconButton(onClick = { song?.let { actions.nowPlayingMore = it } }, Modifier.size(48.dp)) { Icon(Icons.Default.MoreHoriz, "More", tint = tint) }
            }
        }
    } }
}

/** Seek bar in the classic Material style: 4dp track, 16dp round thumb. */
@Composable
fun ThinSeekBar(value: Float, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val thumb = MaterialTheme.colorScheme.secondary
    Canvas(
        modifier
            .pointerInput(Unit) {
                detectTapGestures { o -> onChange((o.x / size.width).coerceIn(0f, 1f)); onDone() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> onChange((o.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = onDone, onDragCancel = onDone,
                ) { ch, _ -> ch.consume(); onChange((ch.position.x / size.width).coerceIn(0f, 1f)) }
            },
    ) {
        val r = 8.dp.toPx(); val y = size.height / 2; val w = size.width - 2 * r
        val x = r + w * value
        drawLine(inactive, Offset(r, y), Offset(size.width - r, y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(active, Offset(r, y), Offset(x, y), 4.dp.toPx(), StrokeCap.Round)
        drawCircle(thumb, r, Offset(x, y))
    }
}

@Composable
private fun VolumeRow() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
    var v by remember { mutableFloatStateOf(am.getStreamVolume(AudioManager.STREAM_MUSIC) / max) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(v, { v = it; am.setStreamVolume(AudioManager.STREAM_MUSIC, (it * max).toInt(), 0) }, Modifier.weight(1f).padding(horizontal = 7.dp))
        Icon(Icons.AutoMirrored.Filled.VolumeUp, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** "MP3 · 128 kb/s · 44.1 kHz" */
private fun formatInfo(ctx: Context, song: Song): String {
    var sampleRate = 0
    var bitrate = song.bitrate
    if (song.fileName.substringAfterLast('.').lowercase() in NativeDecoder.EXTENSIONS) {
        NativeDecoder.open(ctx, song.uri)?.use { sampleRate = it.sampleRate }
    } else runCatching {
        val ex = MediaExtractor()
        ex.setDataSource(ctx, song.uri, null)
        for (i in 0 until ex.trackCount) {
            val f = ex.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                sampleRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                if (bitrate <= 0 && f.containsKey(MediaFormat.KEY_BIT_RATE)) bitrate = f.getInteger(MediaFormat.KEY_BIT_RATE)
            }
        }
        ex.release()
    }
    if (bitrate <= 0 && song.duration > 0) bitrate = (song.size * 8 * 1000 / song.duration).toInt()
    val fmt = song.fileName.substringAfterLast('.', song.mimeType.substringAfter('/')).uppercase()
    val parts = mutableListOf(fmt)
    if (bitrate > 0) parts += "${bitrate / 1000} kb/s"
    if (sampleRate > 0) parts += "%s kHz".format(if (sampleRate % 1000 == 0) "${sampleRate / 1000}" else "%.1f".format(sampleRate / 1000f))
    val lossless = fmt in setOf("FLAC", "ALAC", "WAV", "AIFF", "AIF", "APE", "WV", "DSF", "DFF")
    if (lossless && sampleRate > 48_000) parts += "Hi-Res Lossless"
    return parts.joinToString("  ·  ")
}

@Composable
private fun rememberArtColor(song: Song?): Color? {
    val ctx = LocalContext.current
    val c by produceState<Color?>(null, song?.albumId) {
        value = song?.let {
            withContext(Dispatchers.IO) {
                val r = ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(it.artUri).allowHardware(false).size(128).build())
                (r as? SuccessResult)?.image?.toBitmap()?.let { bmp ->
                    val p = Palette.from(bmp).generate()
                    (p.vibrantSwatch ?: p.dominantSwatch)?.rgb?.let(::Color)
                }
            }
        }
    }
    return c
}

@Composable
private fun LyricsView(song: Song, position: Long, playing: Boolean, onEdit: () -> Unit) {
    val app = App.instance
    val stored by app.db.dao().lyrics(song.id).collectAsState(initial = null)
    val ctx = LocalContext.current
    // first = loaded; second = lyrics from the file's tags or a sidecar .lrc
    val fileLyrics by produceState<Pair<Boolean, String?>>(false to null, song.id) {
        val embedded = TagWriter.readLyrics(ctx, song)
        value = true to withContext(Dispatchers.IO) { Lyrics.best(embedded, Lyrics.sidecar(song)) }
    }
    val text = remember(stored, fileLyrics) { Lyrics.choose(stored, fileLyrics.second) }
    if (text.isNullOrBlank()) {
        if (!fileLyrics.first) return
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No embedded lyrics found", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp))
            Spacer(Modifier.height(7.dp))
            Text("Tap to edit", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline, modifier = Modifier.clickable(onClick = onEdit))
        }
        return
    }
    val lyrics = remember(text) { Lyrics.parse(text) }
    val state = rememberLazyListState()
    // Words need the position on every frame; for whole lines the player's four updates a second are enough
    val live = remember { mutableLongStateOf(position) }
    if (lyrics.wordSynced) LaunchedEffect(playing) {
        while (true) {
            live.longValue = app.player.livePosition()
            if (playing) withFrameNanos {} else delay(200)
        }
    }
    val liveLine by remember(lyrics) { derivedStateOf { lyrics.lineAt(live.longValue + 200) } }
    val current = if (lyrics.wordSynced) liveLine else lyrics.lineAt(position + 200)
    val dragged by state.interactionSource.collectIsDraggedAsState()
    var lastDrag by remember { mutableLongStateOf(0L) }
    LaunchedEffect(dragged) { if (dragged) lastDrag = Long.MAX_VALUE else if (lastDrag != 0L) lastDrag = System.currentTimeMillis() }
    var placed by remember(text) { mutableStateOf(false) }
    // Keeps the current line in the middle: a jump when the view opens, then a slow eased glide per line.
    LaunchedEffect(current, text) {
        if (current < 0 || System.currentTimeMillis() - lastDrag < 3000) return@LaunchedEffect
        fun delta(): Float? {
            val info = state.layoutInfo
            val item = info.visibleItemsInfo.firstOrNull { it.index == current } ?: return null
            return (item.offset + item.size / 2 - (info.viewportStartOffset + info.viewportEndOffset) / 2).toFloat()
        }
        if (!placed || delta() == null) {
            state.scrollToItem(current)
            delta()?.let { state.scrollBy(it) }
            placed = true
        } else delta()?.let { withContext(FullMotion) { state.animateScrollBy(it, tween(1600, easing = FastOutSlowInEasing)) } }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val half = maxHeight / 2
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    // Lines fade out towards the top and bottom edges.
                    val top = 48.dp.toPx() / size.height; val bottom = 64.dp.toPx() / size.height
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, top to Color.Black, 1f - bottom to Color.Black, 1f to Color.Transparent),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(vertical = if (lyrics.synced) half else 48.dp),
        ) {
            itemsIndexed(lyrics.lines) { i, l ->
                val style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 37.sp)
                val tap = Modifier.fillMaxWidth().clickable(enabled = lyrics.synced, indication = null, interactionSource = null) { app.player.seekTo(l.timeMs) }
                if (l.words.isNotEmpty()) { WordLine(l, i == current, live, style, tap.padding(horizontal = 8.dp, vertical = 25.dp)); return@itemsIndexed }
                // The current line brightens slowly to full white; the others settle at 28%.
                val target = if (!lyrics.synced || i == current) 1f else DIM
                val alpha = remember { Animatable(target) }
                LaunchedEffect(target) { withContext(FullMotion) { alpha.animateTo(target, tween(1600, easing = LinearOutSlowInEasing)) } }
                Text(
                    l.text, textAlign = TextAlign.Center,
                    style = style, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.graphicsLayer { this.alpha = alpha.value }.then(tap).padding(horizontal = 8.dp, vertical = 25.dp),
                )
            }
        }
    }
}

/** How visible the lines around the current one are, and the words of the current one that are still to come. */
private const val DIM = 0.28f
private const val UPCOMING = 0.5f

/** A line with a time per word: while it is the [current] one, each word brightens as it is sung. */
@Composable
private fun WordLine(line: LyricLine, current: Boolean, position: LongState, style: TextStyle, modifier: Modifier = Modifier) {
    val focus = remember { Animatable(if (current) 1f else 0f) }
    LaunchedEffect(current) {
        withContext(FullMotion) { focus.animateTo(if (current) 1f else 0f, tween(if (current) 300 else 1600, easing = LinearOutSlowInEasing)) }
    }
    val color = MaterialTheme.colorScheme.onSurface
    // The laid out text with the area of each word in it
    var laidOut by remember { mutableStateOf<Pair<TextLayoutResult, List<Path>>?>(null) }
    Text(
        line.text, textAlign = TextAlign.Center, style = style,
        onTextLayout = { layout ->
            var at = 0
            laidOut = layout to line.words.map { w -> layout.getPathForRange(at, at + w.text.length).also { at += w.text.length } }
        },
        modifier = modifier.drawWithContent {
            val (layout, areas) = laidOut ?: return@drawWithContent
            if (focus.value == 0f) { drawText(layout, color, alpha = DIM); return@drawWithContent }
            val now = position.longValue
            line.words.forEachIndexed { i, w ->
                if (w.text.isEmpty()) return@forEachIndexed
                val lasts = (line.words.getOrNull(i + 1)?.timeMs ?: Long.MAX_VALUE) - w.timeMs
                val sung = ((now - w.timeMs).toFloat() / lasts.coerceIn(80, 350)).coerceIn(0f, 1f)
                clipPath(areas[i]) { drawText(layout, color, alpha = lerp(DIM, lerp(UPCOMING, 1f, sung), focus.value)) }
            }
        },
    )
}

/** Lyrics keep their glide and fade even when system animations are off, as in the original player. */
internal object FullMotion : MotionDurationScale { override val scaleFactor = 1f }

@Suppress("unused")
private val unusedWidth = Modifier.width(0.dp)


/** Background for each now-playing theme. Also drawn, scaled down, in the theme picker previews. */
@Composable
fun NowPlayingBackground(theme: NowPlayingTheme, art: Any?, accent: Color?, bg: Color, modifier: Modifier = Modifier.fillMaxSize()) {
    val c by animateColorAsState(accent?.copy(alpha = 1f) ?: bg, label = "npAccent")
    Box(modifier) {
        if (theme.blurred) {
            if (Build.VERSION.SDK_INT >= 31) AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(50.dp))
            else Box(Modifier.matchParentSize().background(c.copy(alpha = 0.6f)))
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.45f)))
        }
        when (theme) {
            NowPlayingTheme.GRADIENT, NowPlayingTheme.GRADIENT_BLUR ->
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(c.copy(alpha = 0.8f), if (theme.blurred) Color.Transparent else bg))))
            NowPlayingTheme.COLORED ->
                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.lerp(c, Color.Black, 0.45f)))
            NowPlayingTheme.MATERIAL_YOU ->
                Box(Modifier.matchParentSize().background(androidx.compose.ui.graphics.lerp(bg, c, 0.22f)))
            NowPlayingTheme.GLOW -> {
                val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "glow")
                val pulse by t.animateFloat(0.75f, 1.1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(3200), androidx.compose.animation.core.RepeatMode.Reverse), label = "pulse")
                Box(Modifier.matchParentSize().background(Color(0xFF0B0C10)))
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    val center = androidx.compose.ui.geometry.Offset(size.width / 2, size.height * 0.33f)
                    drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.75f), c.copy(alpha = 0.18f), Color.Transparent), center, size.width * 0.75f * pulse), size.width * 0.75f * pulse, center)
                }
            }
            NowPlayingTheme.SHIMMER -> {
                val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "shimmer")
                val shift by t.animateFloat(0f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(6000, easing = androidx.compose.animation.core.LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "shift")
                val second = androidx.compose.ui.graphics.lerp(c, Color(0xFFFFFFFF), 0.25f)
                androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
                    drawRect(bg)
                    val w = size.width; val h = size.height
                    drawRect(Brush.linearGradient(
                        listOf(c.copy(alpha = 0.55f), Color.Transparent, second.copy(alpha = 0.35f), Color.Transparent, c.copy(alpha = 0.45f)),
                        start = androidx.compose.ui.geometry.Offset(-w + 2 * w * shift, 0f), end = androidx.compose.ui.geometry.Offset(w * shift + w, h),
                    ))
                }
            }
            else -> Unit
        }
    }
}
