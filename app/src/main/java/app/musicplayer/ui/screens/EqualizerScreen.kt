package app.musicplayer.ui.screens

import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.App
import app.musicplayer.playback.EffectsParams
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.components.Eyebrow
import app.musicplayer.ui.settings.SavedSlider
import app.musicplayer.ui.theme.MonoFamily
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull

/** Presets for the 10-band layout (32 Hz … 16 kHz), resampled for 16/32 bands. */
val EQ_PRESETS: List<Pair<String, IntArray>> = listOf(
    "Flat" to intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0),
    "Acoustic" to intArrayOf(5, 5, 4, 1, 2, 2, 4, 4, 4, 2),
    "Bass Booster" to intArrayOf(6, 5, 4, 3, 1, 0, 0, 0, 0, 0),
    "Bass Reducer" to intArrayOf(-6, -5, -4, -3, -1, 0, 0, 0, 0, 0),
    "Classical" to intArrayOf(5, 4, 3, 2, -1, -1, 0, 2, 3, 4),
    "Dance" to intArrayOf(4, 6, 5, 0, 2, 3, 5, 4, 3, 0),
    "Deep" to intArrayOf(5, 4, 2, 1, 3, 2, 1, -2, -4, -5),
    "Electronic" to intArrayOf(4, 4, 1, 0, -2, 2, 1, 1, 4, 5),
    "Hip-Hop" to intArrayOf(5, 4, 1, 3, -1, -1, 1, -1, 2, 3),
    "Jazz" to intArrayOf(4, 3, 1, 2, -2, -2, 0, 1, 3, 4),
    "Latin" to intArrayOf(4, 3, 0, 0, -2, -2, -2, 0, 3, 5),
    "Loudness" to intArrayOf(6, 4, 0, 0, -2, 0, -1, -5, 5, 1),
    "Lounge" to intArrayOf(-3, -2, -1, 1, 4, 3, 0, -2, 2, 1),
    "Piano" to intArrayOf(3, 2, 0, 3, 3, 1, 4, 5, 3, 4),
    "Pop" to intArrayOf(-2, -1, 0, 2, 4, 4, 2, 0, -1, -2),
    "R&B" to intArrayOf(3, 7, 6, 1, -2, -2, 2, 3, 3, 4),
    "Rock" to intArrayOf(5, 4, 3, 1, -1, -1, 1, 3, 4, 5),
    "Small Speakers" to intArrayOf(5, 4, 4, 3, 2, 0, -2, -3, -4, -5),
    "Spoken Word" to intArrayOf(-4, -1, 0, 1, 4, 5, 5, 4, 2, 0),
    "Treble Booster" to intArrayOf(0, 0, 0, 0, 0, 1, 2, 4, 5, 6),
    "Treble Reducer" to intArrayOf(0, 0, 0, 0, 0, -1, -2, -4, -5, -6),
    "Vocal Booster" to intArrayOf(-2, -3, -3, 1, 4, 4, 3, 1, 0, -2),
)

internal fun eqFreqs(bands: Int): FloatArray = when (bands) { 16 -> EffectsParams.FREQS_16; 32 -> EffectsParams.FREQS_32; else -> EffectsParams.FREQS_10 }

/** The curve [gains] at the [from] frequencies, read at the [to] ones, interpolating over log frequency. */
internal fun resampleGains(gains: List<Int>, from: FloatArray, to: FloatArray): List<Int> = to.map { f ->
    val i = from.indexOfFirst { it >= f }
    when {
        i < 0 -> gains.last()
        i == 0 -> gains.first()
        else -> (gains[i - 1] + ln(f / from[i - 1]) / ln(from[i] / from[i - 1]) * (gains[i] - gains[i - 1])).roundToInt()
    }
}

/**
 * The curve to store after a change to [bands] bands. A preset is read from its own 10 bands again, so switching
 * back and forth doesn't wear it down; anything else is interpolated from the [stored] gains.
 */
internal fun eqGainsFor(bands: Int, stored: List<Int>, preset: String): List<Int> {
    EQ_PRESETS.firstOrNull { it.first == preset }?.let { return resampleGains(it.second.toList(), EffectsParams.FREQS_10, eqFreqs(bands)) }
    return if (stored.size in listOf(10, 16, 32)) resampleGains(stored, eqFreqs(stored.size), eqFreqs(bands)) else List(bands) { 0 }
}

private fun freqLabel(f: Float) = if (f >= 1000) (if (f % 1000 == 0f) "${(f / 1000).toInt()}k" else "%.1fk".format(f / 1000)) else "${f.roundToInt()}"

@Composable
fun EqualizerScreen() {
    val app = App.instance
    val actions = LocalActions.current
    val ctx = LocalContext.current
    val s by app.settings.state.collectAsState()
    val stored = s.eqBands.split(',').mapNotNull { it.toIntOrNull() }
    val bandCount = if (stored.size in listOf(10, 16, 32)) stored.size else 10
    val freqs = eqFreqs(bandCount)
    val saved = if (stored.size == bandCount) stored else List(bandCount) { 0 }
    // The curve as it is being dragged, until the stored one catches up
    var draft by remember { mutableStateOf<List<Int>?>(null) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(s.eqBands) { if (!dragging) draft = null }
    val gains = draft?.takeIf { it.size == bandCount } ?: saved
    fun save(curve: List<Int>) {
        app.settings.setEqBands(curve); app.settings.setEqPreset("Custom")
        if (!app.settings.state.value.eqEnabled) app.settings.setEqEnabled(true)
    }
    // Heard while dragging, without a write for every pointer event
    LaunchedEffect(Unit) { snapshotFlow { draft.takeIf { dragging } }.filterNotNull().collect { save(it); delay(100) } }
    fun setGain(i: Int, v: Int) {
        dragging = true
        // Read afresh: the graph can hold on to an earlier setGain, whose `saved` is the curve from back then
        val now = app.settings.state.value.eqBands.split(',').mapNotNull { it.toIntOrNull() }
        draft = (draft ?: now).let { if (it.size == bandCount) it else saved }.toMutableList().also { it[i] = v }
    }
    fun release() { dragging = false; draft?.let(::save) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = {
                    val i = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).putExtra(AudioEffect.EXTRA_PACKAGE_NAME, ctx.packageName)
                        .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                    if (s.eqEnabled) actions.toast("Turn off the equalizer to use the system equalizer")
                    else runCatching { ctx.startActivity(i) }.onFailure { actions.toast("No inbuilt equalizer found") }
                }) { Icon(Icons.Default.GraphicEq, "System equalizer") }
                Switch(s.eqEnabled, { app.settings.setEqEnabled(it) }, Modifier.padding(end = 10.dp).semantics { contentDescription = "Equalizer" })
            }
            Eyebrow("$bandCount bands · ±${if (s.engine == "system") 12 else 15} dB", Modifier.padding(start = 20.dp, top = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Equalizer", style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp, lineHeight = 70.sp, fontWeight = FontWeight.Bold), modifier = Modifier.padding(start = 20.dp, bottom = 12.dp))
        }
        item {
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(384.dp)) {
                EqGraph(freqs, gains, s.eqEnabled, Modifier.horizontalScroll(rememberScrollState()), if (s.engine == "system") 12 else 15, ::setGain, ::release)
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EQ_PRESETS) { (name, curve) ->
                    FilterChip(
                        selected = s.eqPreset == name,
                        onClick = {
                            dragging = false; draft = null
                            app.settings.setEqBands(resampleGains(curve.toList(), EffectsParams.FREQS_10, freqs)); app.settings.setEqPreset(name)
                            if (!s.eqEnabled) app.settings.setEqEnabled(true)
                        },
                        label = { Text(name, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 7.dp, vertical = 8.dp)) },
                        shape = RoundedCornerShape(50),
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary),
                    )
                }
            }
        }
        item { HeadphonesCard() }
        item {
            Surface(shape = RoundedCornerShape(23.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 6.dp)) {
                Column {
                    EffectRow("Bass boost", "Lifts the bottom two octaves without touching the rest of the curve.", s.bassBoost, app.settings::setBassBoost)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    EffectRow("Surround sound", "Widens the stereo image to simulate spatial depth.", s.virtualizer, app.settings::setVirtualizer)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    EffectRow("Volume boost", "Amplifies playback past unity. A look-ahead limiter prevents hard clipping; very high values may still distort.", s.loudness, app.settings::setLoudness)
                }
            }
        }
    }
}

@Composable
private fun EffectRow(title: String, desc: String, value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 18.dp, vertical = 17.dp)) {
        SavedSlider(title, value.toFloat(), 0f..1000f, shown = { v -> v.roundToInt().let { if (it == 0) "off" else "${it / 10}%" } }, onSave = { onChange(it.roundToInt()) }) { text ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(text, fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(5.dp))
            Text(desc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The whole band graph in one canvas: dB grid, sliders, the response curve and the frequency labels. */
@Composable
private fun EqGraph(freqs: FloatArray, gains: List<Int>, enabled: Boolean, modifier: Modifier, maxDb: Int, onChange: (Int, Int) -> Unit, onRelease: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val thumbOff = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val ring = MaterialTheme.colorScheme.surfaceContainer
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val small = androidx.compose.ui.text.TextStyle(fontFamily = MonoFamily, fontSize = 9.sp, color = dim)
    val freqStyle = androidx.compose.ui.text.TextStyle(fontFamily = MonoFamily, fontSize = 11.sp, color = onSurface)
    val firstX = 60.dp; val step = 48.dp
    val width = firstX + step * (freqs.size - 1) + 40.dp
    val latest = androidx.compose.runtime.rememberUpdatedState(gains)
    // The gesture blocks outlive a recomposition: calling the first onChange would put the other bands back as they were
    val change = androidx.compose.runtime.rememberUpdatedState(onChange)
    val released = androidx.compose.runtime.rememberUpdatedState(onRelease)
    Box(modifier.width(width).fillMaxHeight()) {
        Canvas(
            Modifier.fillMaxSize().pointerInput(freqs.size) {
                val top = 17.dp.toPx(); val bottom = top + 328.dp.toPx(); val mid = (top + bottom) / 2
                fun band(x: Float) = ((x - firstX.toPx()) / step.toPx()).roundToInt().coerceIn(0, freqs.lastIndex)
                fun value(y: Float) = ((mid - y) / (mid - top) * maxDb).roundToInt().coerceIn(-maxDb, maxDb)
                var active = 0
                detectDragGestures(
                    onDragStart = { active = band(it.x); change.value(active, value(it.y)) },
                    onDragEnd = { released.value() }, onDragCancel = { released.value() },
                ) { ch, _ ->
                    ch.consume(); val v = value(ch.position.y); if (v != latest.value.getOrNull(active)) change.value(active, v)
                }
            }.pointerInput(freqs.size) {
                val top = 17.dp.toPx(); val bottom = top + 328.dp.toPx(); val mid = (top + bottom) / 2
                detectTapGestures { o ->
                    val i = ((o.x - firstX.toPx()) / step.toPx()).roundToInt().coerceIn(0, freqs.lastIndex)
                    change.value(i, ((mid - o.y) / (mid - top) * maxDb).roundToInt().coerceIn(-maxDb, maxDb))
                    released.value()
                }
            },
        ) {
            val top = 17.dp.toPx(); val bottom = top + 328.dp.toPx(); val mid = (top + bottom) / 2
            fun y(v: Int) = mid - v / maxDb.toFloat() * (mid - top)
            val half = maxDb / 2
            listOf(maxDb to "+$maxDb", half to "+$half", 0 to "0", -half to "-$half", -maxDb to "-$maxDb").forEach { (v, l) ->
                val yy = y(v)
                drawLine(grid.copy(alpha = 0.6f), Offset(36.dp.toPx(), yy), Offset(size.width, yy), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
                val t = measurer.measure(l, small)
                drawText(t, topLeft = Offset(12.dp.toPx(), yy - t.size.height / 2f))
            }
            val xs = freqs.indices.map { firstX.toPx() + it * step.toPx() }
            // response curve + soft fill
            val curve = androidx.compose.ui.graphics.Path().apply {
                moveTo(36.dp.toPx(), y(gains.firstOrNull() ?: 0))
                xs.forEachIndexed { i, x -> lineTo(x, y(gains[i])) }
                lineTo(size.width, y(gains.lastOrNull() ?: 0))
            }
            val fill = androidx.compose.ui.graphics.Path().apply { addPath(curve); lineTo(size.width, bottom); lineTo(36.dp.toPx(), bottom); close() }
            drawPath(fill, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(primary.copy(alpha = if (enabled) 0.10f else 0.05f), androidx.compose.ui.graphics.Color.Transparent), startY = top, endY = bottom))
            xs.forEachIndexed { i, x ->
                drawLine(grid, Offset(x, top + 15.dp.toPx()), Offset(x, bottom - 15.dp.toPx()), 1.5.dp.toPx())
            }
            drawPath(curve, if (enabled) primary.copy(alpha = 0.7f) else dim.copy(alpha = 0.5f), style = Stroke(1.5.dp.toPx()))
            val w = 18.dp.toPx(); val h = 32.dp.toPx()
            xs.forEachIndexed { i, x ->
                val yy = y(gains[i])
                drawRoundRect(ring, Offset(x - w / 2 - 3.dp.toPx(), yy - h / 2 - 3.dp.toPx()), Size(w + 6.dp.toPx(), h + 6.dp.toPx()), CornerRadius(w))
                drawRoundRect(if (enabled) primary else thumbOff, Offset(x - w / 2, yy - h / 2), Size(w, h), CornerRadius(w / 2))
                val fl = measurer.measure(freqLabel(freqs[i]), freqStyle)
                drawText(fl, topLeft = Offset(x - fl.size.width / 2f, bottom + 8.dp.toPx()))
                val gl = measurer.measure("${gains[i]}", small)
                drawText(gl, topLeft = Offset(x - gl.size.width / 2f, bottom + 8.dp.toPx() + fl.size.height))
            }
        }
        // One adjustable item per band for screen readers. They take no pointer input, so touches reach the canvas
        freqs.forEachIndexed { i, f ->
            val gain = gains[i].coerceIn(-maxDb, maxDb)
            Box(Modifier.offset(x = firstX + step * i - step / 2).width(step).fillMaxHeight().semantics {
                contentDescription = "${freqLabel(f)} hertz"
                stateDescription = "$gain decibels"
                progressBarRangeInfo = ProgressBarRangeInfo(gain.toFloat(), -maxDb.toFloat()..maxDb.toFloat(), 2 * maxDb - 1)
                setProgress { v ->
                    val g = v.roundToInt().coerceIn(-maxDb, maxDb)
                    if (g != gain) { change.value(i, g); released.value() }
                    g != gain
                }
            })
        }
    }
}

@Suppress("unused")
private val unusedAlign = TextAlign.Center
