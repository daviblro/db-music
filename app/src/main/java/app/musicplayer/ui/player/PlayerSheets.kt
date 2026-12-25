package app.musicplayer.ui.player

import android.os.SystemClock
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.zIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.data.formatDuration
import app.musicplayer.playback.SleepTimer
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.Routes
import app.musicplayer.ui.components.Artwork
import app.musicplayer.ui.components.Eyebrow
import app.musicplayer.ui.screens.MenuItem
import app.musicplayer.ui.screens.MenuSheet
import app.musicplayer.ui.screens.songMenuGroups
import app.musicplayer.ui.theme.MonoFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** [pagesReady]: the app's pages are on screen, with their back handlers. */
@Composable
fun PlayerSheets(pagesReady: Boolean) {
    val actions = LocalActions.current
    if (actions.queueOpen) QueueSheet(pagesReady) { actions.queueOpen = false }
    if (actions.sleepTimerOpen) SleepTimerSheet { actions.sleepTimerOpen = false }
    if (actions.speedOpen) SpeedPitchSheet { actions.speedOpen = false }
    actions.nowPlayingMore?.let { song ->
        val app = App.instance
        val groups = songMenuGroups(song, compact = true)
        MenuSheet(
            onDismiss = { actions.nowPlayingMore = null },
            header = {},
            groups = listOf(
                listOf(
                    MenuItem(Icons.Outlined.Equalizer, "Equalizer") { actions.navigate(Routes.EQUALIZER) },
                    MenuItem(Icons.Outlined.Speed, "Speed & Pitch") { actions.speedOpen = true },
                    MenuItem(Icons.Outlined.Save, "Save playing queue") { actions.createPlaylistWith = app.player.state.value.queue },
                    MenuItem(Icons.Outlined.ClearAll, "Clear playing queue") { app.player.clearQueue(); actions.playerExpanded = false },
                ),
                groups[1], groups[0], groups[2], groups[3],
            ),
        )
    }
}

/** Full-screen "Up next" panel: the current song stays pinned on top, the queue slides up below it. */
@Composable
private fun QueueSheet(pagesReady: Boolean, onDismiss: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val ps by app.player.state.collectAsState()
    // Again once the pages are there, so that it comes before theirs
    androidx.compose.runtime.key(pagesReady) { androidx.activity.compose.BackHandler(onBack = onDismiss) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, contentColor = MaterialTheme.colorScheme.onSurface, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.statusBarsPadding().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
            // pinned current song
            val cur = ps.current
            Row(
                Modifier.fillMaxWidth().height(72.dp).pointerInput(Unit) { detectTapGestures { onDismiss() } }.padding(start = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(cur?.artUri, Modifier.size(44.dp), RoundedCornerShape(10.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(cur?.title.orEmpty(), style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(cur?.artist.orEmpty(), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = { app.player.togglePlay() }) {
                    Icon(if (ps.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/Pause", Modifier.size(28.dp))
                }
            }
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxSize().padding(top = 10.dp),
            ) {
                Column {
                    Box(
                        Modifier.fillMaxWidth().height(22.dp).pointerInput(Unit) {
                            var total = 0f
                            detectDragGestures(onDragEnd = { if (total > 80) onDismiss(); total = 0f }) { ch, d -> ch.consume(); total += d.y }
                        },
                        contentAlignment = Alignment.Center,
                    ) { Box(Modifier.size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))) }
                    Text("Up next", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium, fontSize = 24.sp),
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp, bottom = 12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                    QueueList(Modifier.fillMaxSize())
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheet(onDismiss: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val timer by SleepTimer.state.collectAsState()
    var minutes by remember { mutableIntStateOf(30) }
    var finishSong by remember { mutableStateOf(timer.finishSong) }
    var fadeOut by remember { mutableStateOf(timer.fadeOut) }
    val presets = listOf(5 to "5m", 10 to "10m", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "1h", 90 to "1h 30m")
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLow, dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 14.dp).size(32.dp, 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))) }) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Eyebrow("Playback", color = MaterialTheme.colorScheme.tertiary)
                    Text("Sleep timer", style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp))
                }
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(47.dp)) {
                    Icon(Icons.Outlined.Bedtime, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(13.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Dial(minutes, { minutes = it }, Modifier.align(Alignment.CenterHorizontally).size(228.dp))
            Spacer(Modifier.height(8.dp))
            val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
            val clock = SimpleDateFormat("HH:mm", locale)
            val stops = clock.format(Date(System.currentTimeMillis() + minutes * 60_000L))
            Row(Modifier.align(Alignment.CenterHorizontally)) {
                // With a timer running, this is what Start would replace it with
                Text(if (timer.active) "NEW TIMER STOPS AT  " else "STOPS AT  ", fontFamily = MonoFamily, style = MaterialTheme.typography.labelLarge)
                Text(stops, fontFamily = MonoFamily, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                presets.forEach { (m, l) ->
                    FilterChip(
                        selected = minutes == m, onClick = { minutes = m }, label = { Text(l, fontFamily = MonoFamily) },
                        shape = RoundedCornerShape(50), border = null,
                        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.toggleable(finishSong, role = Role.Switch) { finishSong = it }.padding(horizontal = 15.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(37.dp)) {
                        Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(9.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Finish current song", style = MaterialTheme.typography.titleMedium)
                        Text("Don't cut off mid-track", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(finishSong, onCheckedChange = null)
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.toggleable(fadeOut, role = Role.Switch) { fadeOut = it }.padding(horizontal = 15.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = Modifier.size(37.dp)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeDown, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(9.dp))
                    }
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Fade out", style = MaterialTheme.typography.titleMedium)
                        Text("Last 10 sec", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(fadeOut, onCheckedChange = null)
                }
            }
            if (timer.active) {
                Spacer(Modifier.height(10.dp))
                Text(
                    when {
                        timer.waitingForSongEnd -> "Timer running: stops when this song ends"
                        timer.finishSong -> "Timer running: stops after the song playing at ${clock.format(Date(timer.endAt))}"
                        else -> "Timer running: stops at ${clock.format(Date(timer.endAt))}"
                    },
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    TextButton(onClick = { SleepTimer.extend(-5) }) { Text("−5 min") }
                    TextButton(onClick = { SleepTimer.extend(5) }) { Text("+5 min") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { SleepTimer.cancel(); actions.toast("Stop timer"); onDismiss() }) { Text("Stop timer") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onDismiss, modifier = Modifier.weight(1f).height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest, contentColor = MaterialTheme.colorScheme.primary)) {
                    Text("Cancel", style = MaterialTheme.typography.titleMedium)
                }
                Button(onClick = { app.player.startSleepTimer(minutes, finishSong, fadeOut); actions.toast("Stops at $stops"); onDismiss() }, modifier = Modifier.weight(1f).height(50.dp)) {
                    Text("Start", style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

/** Circular minutes dial, 0..120 min around the ring, with quarter-hour labels. */
@Composable
private fun Dial(minutes: Int, onChange: (Int) -> Unit, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.surfaceContainerLowest
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val labelStyle = androidx.compose.ui.text.TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, color = tick)
    val maxMin = 120f
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.fillMaxWidth().fillMaxHeight().semantics {
                contentDescription = "Sleep timer length"
                stateDescription = "$minutes minutes"
                progressBarRangeInfo = ProgressBarRangeInfo(minutes.toFloat(), 5f..maxMin, maxMin.toInt() / 5 - 2)
                setProgress { onChange((it / 5).roundToInt().times(5).coerceIn(5, maxMin.toInt())); true }
            }.pointerInput(Unit) {
                fun update(o: Offset) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    var a = Math.toDegrees(atan2((o.y - c.y).toDouble(), (o.x - c.x).toDouble())) + 90
                    if (a < 0) a += 360
                    onChange(((a / 360 * maxMin) / 5).roundToInt().times(5).coerceIn(5, maxMin.toInt()))
                }
                detectDragGestures(onDragStart = { update(it) }) { ch, _ -> update(ch.position) }
            },
        ) {
            val ringW = 30.dp.toPx()
            val r = size.minDimension / 2 - ringW / 2 - 4.dp.toPx()
            val c = Offset(size.width / 2, size.height / 2)
            drawCircle(ring, r, c, style = Stroke(ringW))
            for (i in 0 until 24) {
                val a = Math.toRadians(i * 15.0 - 90)
                val major = i % 3 == 0
                val len = if (major) 9.dp.toPx() else 5.dp.toPx()
                val p1 = c + Offset((cos(a) * (r - len / 2)).toFloat(), (sin(a) * (r - len / 2)).toFloat())
                val p2 = c + Offset((cos(a) * (r + len / 2)).toFloat(), (sin(a) * (r + len / 2)).toFloat())
                drawLine(tick.copy(alpha = if (major) 0.7f else 0.4f), p1, p2, 2.dp.toPx(), StrokeCap.Round)
            }
            listOf(5 to "5", 15 to "15", 30 to "30", 45 to "45", 60 to "1h", 90 to "1h30", 115 to "2h").forEach { (m, l) ->
                val a = Math.toRadians(m / maxMin * 360.0 - 90)
                val lr = r - ringW / 2 - 16.dp.toPx()
                val layout = measurer.measure(l, labelStyle)
                val p = c + Offset((cos(a) * lr).toFloat(), (sin(a) * lr).toFloat())
                drawText(layout, topLeft = p - Offset(layout.size.width / 2f, layout.size.height / 2f))
            }
            val sweep = minutes / maxMin * 360f
            drawArc(primary, -90f, sweep, false, topLeft = c - Offset(r, r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round))
            val ta = Math.toRadians(sweep - 90.0)
            val thumb = c + Offset((cos(ta) * r).toFloat(), (sin(ta) * r).toFloat())
            drawCircle(primary, 15.dp.toPx(), thumb)
            drawCircle(onPrimary, 4.dp.toPx(), thumb)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$minutes", style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold, fontSize = 64.sp))
            Text("min", fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeedPitchSheet(onDismiss: () -> Unit) {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Eyebrow("Playback", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Speed & Pitch", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(17.dp))
            ValueSlider("Speed", s.speed, 0.25f..3f) { app.player.setSpeedPitch(it, if (s.lockPitch) it else s.pitch) }
            ValueSlider("Pitch", if (s.lockPitch) s.speed else s.pitch, 0.5f..2f, enabled = !s.lockPitch) { app.player.setSpeedPitch(s.speed, it) }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.toggleable(s.lockPitch, role = Role.Switch) { app.settings.setLockPitch(it) }.padding(vertical = 7.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Lock pitch to speed", style = MaterialTheme.typography.titleMedium)
                    Text("Vinyl-style: speed changes pitch in lock step.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.lockPitch, onCheckedChange = null)
            }
            TextButton(onClick = { app.player.setSpeedPitch(1f, 1f) }, modifier = Modifier.align(Alignment.End)) { Text("Reset") }
        }
    }
}

@Composable
private fun ValueSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, enabled: Boolean = true, onChange: (Float) -> Unit) {
    // The thumb follows the finger on its own; the setting is written only a few times a second and on release
    var local by remember { mutableStateOf<Float?>(null) }
    var dragging by remember { mutableStateOf(false) }
    var sentAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(value) { if (!dragging) local = null }
    val shown = local ?: value
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text("%.2fx".format(shown), fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary)
    }
    Slider(
        value = shown,
        onValueChange = {
            val v = (it * 20).roundToInt() / 20f
            dragging = true; local = v
            val now = SystemClock.uptimeMillis()
            if (now - sentAt >= 100) { sentAt = now; onChange(v) }
        },
        onValueChangeFinished = { local?.let(onChange); dragging = false },
        valueRange = range, enabled = enabled,
        modifier = Modifier.semantics { contentDescription = label; stateDescription = "%.2f times".format(shown) },
    )
    Spacer(Modifier.height(7.dp))
}

@Suppress("unused")
private val unusedIcon = Icons.AutoMirrored.Outlined.Notes


/** The playing queue: tap to jump, drag the handle to reorder. Used by the queue sheet and the Queue tab. */
@Composable
fun QueueList(modifier: Modifier = Modifier) {
    val app = App.instance
    val actions = LocalActions.current
    // Only the queue and the current row matter here, not play, pause or seek
    val state = app.player.state.collectAsState()
    val queue by remember { derivedStateOf { state.value.queue } }
    val index by remember { derivedStateOf { state.value.index } }
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { list.scrollToItem((index - 2).coerceAtLeast(0)) }
    var dragFrom by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) { 76.dp.toPx() }
    LazyColumn(state = list, modifier = modifier, contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(queue, key = { i, s -> "$i-${s.id}" }) { i, s ->
            val isCurrent = i == index
            val dragging = i == dragFrom
            Row(
                Modifier.fillMaxWidth().height(76.dp)
                    // Above its neighbours, or it disappears under the rows below while dragged down
                    .zIndex(if (dragging) 1f else 0f)
                    .then(if (dragging) Modifier.offset { IntOffset(0, dragOffset.roundToInt()) } else Modifier)
                    .background(if (isCurrent || dragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerLow)
                    .clickable(onClickLabel = "Play") { app.player.skipTo(i) }
                    .padding(start = 19.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Artwork(remember(s) { s.artUri }, Modifier.size(46.dp), RoundedCornerShape(12.dp))
                    Box(Modifier.align(Alignment.BottomCenter).offset(y = 6.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, letterSpacing = 0.sp, fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${s.artist}  ·  ${formatDuration(s.duration)}", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = { actions.openSongMenu(s, queueIndex = i) }) { Icon(Icons.Default.MoreVert, "More options") }
                Icon(
                    Icons.Default.DragHandle, "Drag handle",
                    modifier = Modifier.padding(end = 14.dp, start = 4.dp).size(26.dp).pointerInput(i) {
                        detectDragGestures(
                            onDragStart = { dragFrom = i; dragOffset = 0f },
                            onDragEnd = {
                                // The queue as it is now: this block can be older than the last change to it
                                val to = (dragFrom + (dragOffset / rowHeightPx).roundToInt()).coerceIn(0, app.player.state.value.queue.lastIndex.coerceAtLeast(0))
                                if (to != dragFrom) app.player.move(dragFrom, to)
                                dragFrom = -1; dragOffset = 0f
                            },
                            onDragCancel = { dragFrom = -1; dragOffset = 0f },
                        ) { change, d -> change.consume(); dragOffset += d.y }
                    },
                )
            }
        }
    }
}
