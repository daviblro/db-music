package app.musicplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.musicplayer.ui.theme.MonoFamily
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.musicplayer.App
import app.musicplayer.playback.AutoEq
import app.musicplayer.ui.LocalActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val GRAPH_FREQS = DoubleArray(96) { 20.0 * Math.pow(1000.0, it / 95.0) }

/** Equalizer card for AutoEq headphone correction. */
@Composable
fun HeadphonesCard() {
    val app = App.instance
    val s by app.settings.state.collectAsState()
    var picking by rememberSaveable { mutableStateOf(false) }
    val set = s.autoEqName.isNotBlank()
    val profile = remember(s.autoEqProfile, s.autoEqTarget) {
        AutoEq.Profile.decode(s.autoEqProfile)?.let { AutoEq.withTarget(it, runCatching { AutoEq.Target.valueOf(s.autoEqTarget) }.getOrDefault(AutoEq.Target.NEUTRAL)) }
    }
    val parts = s.autoEqName.split(" · ")
    val name = parts.first()
    val source = parts.getOrElse(1) { "" }
    val form = parts.getOrNull(2)
    Surface(shape = RoundedCornerShape(30.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text(
                buildString {
                    append("AUTO EQ")
                    if (set && profile != null) append(" · ${source.uppercase()} · ${"%.1f".format(profile.preampDb).replace("-", "−")} DB PREAMP")
                },
                fontFamily = MonoFamily, letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary,
            )
            Spacer(Modifier.height(14.dp))
            if (!set) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(52.dp).drawBehind {
                        drawRoundRect(color = Color.Gray, cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx()),
                            style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
                    }, contentAlignment = Alignment.Center) { Icon(Icons.Outlined.Headphones, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("No headphones selected", style = MaterialTheme.typography.titleMedium)
                        Text("Pick your model for a tuned correction curve", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { picking = true }, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 8.dp)) { Text("Select"); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(onClick = { picking = true }, shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.weight(1f)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = RoundedCornerShape(14.dp), color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.size(48.dp)) {
                                Icon(Icons.Outlined.Headphones, null, Modifier.padding(12.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOfNotNull(name.substringBefore(' '), form).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(s.autoEqEnabled, app.settings::setAutoEqEnabled, Modifier.semantics { contentDescription = "Headphone correction" })
                }
                if (s.engine == "system") Text("Needs the Enhanced playback engine", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            }
            ResponseGraph(if (set && s.autoEqEnabled) profile else null)
            if (set) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AutoEq.Target.entries.forEach { t ->
                    FilterChip(selected = s.autoEqTarget == t.name, onClick = { app.settings.setAutoEqTarget(t.name) }, label = { Text(t.title) }, shape = RoundedCornerShape(50))
                }
            }
        }
    }
    if (picking) HeadphonePicker(onClose = { picking = false })
}

/** Correction curve from 20 Hz to 20 kHz, ±10 dB. */
@Composable
private fun ResponseGraph(profile: AutoEq.Profile?) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val db = remember(profile) { profile?.let { AutoEq.responseDb(it, GRAPH_FREQS) } }
    Column(Modifier.padding(vertical = 12.dp)) {
        Box(Modifier.fillMaxWidth().height(70.dp)) {
            Canvas(Modifier.fillMaxSize().padding(horizontal = 40.dp)) {
                val mid = size.height / 2
                drawLine(grid, Offset(0f, mid), Offset(size.width, mid), 1.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
                if (db != null) {
                    val path = Path()
                    db.forEachIndexed { i, v ->
                        val x = size.width * i / (db.size - 1); val y = mid - (v.coerceIn(-10.0, 10.0) / 10.0 * mid).toFloat()
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path, line, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Text("+10", fontFamily = MonoFamily, fontSize = 11.sp, modifier = Modifier.align(Alignment.TopStart))
            Text("−10", fontFamily = MonoFamily, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomStart))
            if (db == null) Text("NO CORRECTION APPLIED", fontFamily = MonoFamily, fontSize = 12.sp, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 40.dp)) {
            Text("20 HZ", fontFamily = MonoFamily, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("1 KHZ", fontFamily = MonoFamily, fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
            Text("20 KHZ", fontFamily = MonoFamily, fontSize = 11.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HeadphonePicker(onClose: () -> Unit) {
    val app = App.instance
    val ctx = LocalContext.current
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    val s by app.settings.state.collectAsState()
    var all by remember { mutableStateOf<List<AutoEq.Headphone>?>(null) }
    var error by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf("All") }
    var applying by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        runCatching { AutoEq.index(ctx) }.onSuccess { all = it }.onFailure { error = true }
    }
    val shown = remember(all, query, form) {
        val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        all.orEmpty().filter { h -> (form == "All" || h.form == form.replace("IEM", "In-ear")) && words.all { h.label.lowercase().contains(it) } }
            .sortedBy { it.name.lowercase() }.take(400)
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("AUTO EQ · ${all?.size ?: "…"} PROFILES · ${if (s.autoEqName.isBlank()) "NOT SET" else s.autoEqName.substringBefore(" · ").uppercase()}",
                fontFamily = MonoFamily, letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Select\nheadphones", style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(vertical = 10.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true, placeholder = { Text("Search brand or model") },
                leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(50), modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Over-ear", "IEM", "Earbud").forEach { f -> FilterChip(selected = form == f, onClick = { form = f }, label = { Text(f) }, shape = RoundedCornerShape(50)) }
            }
            Box(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 160.dp, max = 520.dp), contentAlignment = Alignment.Center) {
                when {
                    error -> Text("Couldn't reach AutoEq. Check your connection and try again.", textAlign = TextAlign.Center)
                    all == null -> CircularProgressIndicator()
                    shown.isEmpty() -> Text("No matches", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyColumn {
                        var lastBrand = ""
                        shown.forEach { h ->
                            if (h.brand != lastBrand) {
                                lastBrand = h.brand
                                item(key = "b:" + h.brand + h.path) { Text(h.brand, fontFamily = MonoFamily, letterSpacing = 2.sp, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) }
                            }
                            item(key = h.path) {
                                val selected = s.autoEqName.startsWith(h.label + " · ") || s.autoEqName == h.label
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = applying == null) {
                                        applying = h.path
                                        scope.launch {
                                            runCatching { AutoEq.profile(h) }
                                                .onSuccess { p -> app.settings.setAutoEq("${h.label} · ${h.form}", p.encode()); app.settings.setAutoEqEnabled(true); actions.toast("${h.name} correction applied"); onClose() }
                                                // Closing the sheet cancels the download; that is not a failure
                                                .onFailure { if (it is CancellationException) throw it; actions.toast("Couldn't reach AutoEq. Check your connection and try again.") }
                                            applying = null
                                        }
                                    }.padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(shape = RoundedCornerShape(14.dp), color = Color.Transparent, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.size(52.dp)) {
                                        Icon(if (h.form == "Over-ear") Icons.Outlined.Headphones else Icons.Outlined.Hearing, null, Modifier.padding(13.dp))
                                    }
                                    Spacer(Modifier.width(14.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(h.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(h.form, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                        Text(h.source.uppercase(), fontFamily = MonoFamily, fontSize = 11.sp, letterSpacing = 1.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp).widthIn(max = 110.dp), overflow = TextOverflow.Ellipsis)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (applying == h.path) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                    else RadioButton(selected = selected, onClick = null)
                                }
                            }
                        }
                    }
                }
            }
            if (s.autoEqName.isNotBlank()) TextButton(onClick = { app.settings.setAutoEq("", ""); onClose() }, modifier = Modifier.fillMaxWidth()) { Text("Clear profile") }
            Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(56.dp)) { Text("Cancel") }
        }
    }
}
