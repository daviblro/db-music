package app.musicplayer.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.ui.LocalActions
import app.musicplayer.ui.components.Eyebrow
import app.musicplayer.ui.theme.MonoFamily
import kotlin.math.roundToInt

/** Large-title settings page: back arrow, big headline, description, then grouped cards. */
@Composable
fun SettingsPageScaffold(title: String, description: String? = null, content: LazyListScope.() -> Unit) {
    val actions = LocalActions.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 27.dp)) {
        item {
            Row(Modifier.statusBarsPadding().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { actions.nav.popBackStack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate up") }
            }
            Text(title, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 52.sp), modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 8.dp))
            if (description != null) Text(description, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 18.dp))
            Spacer(Modifier.height(16.dp))
        }
        content()
    }
}

fun LazyListScope.group(title: String?, content: @Composable ColumnScope.() -> Unit) {
    item {
        if (title != null) Text(title.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.padding(start = 22.dp, top = 24.dp, bottom = 14.dp))
        else Spacer(Modifier.height(16.dp))
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Column(content = content)
        }
    }
}

@Composable
fun Divider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), modifier = Modifier.padding(horizontal = 18.dp))

@Composable
fun NavRow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 14.dp, top = 15.dp, bottom = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = Modifier.size(44.dp)) {
            Icon(icon, null, Modifier.padding(11.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp))
            Text(summary, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 17.sp, letterSpacing = 0.sp), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SwitchRow(title: String, summary: String?, checked: Boolean, badge: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).padding(horizontal = 16.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = RowTitle)
                if (badge != null) Badge(badge)
            }
            if (summary != null) Text(summary, style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked, null, enabled = enabled)
    }
}

@Composable
fun Badge(text: String) {
    Surface(shape = RoundedCornerShape(7.dp), color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.padding(start = 8.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
    }
}

@Composable
fun ClickRow(title: String, summary: String? = null, value: String? = null, dropdown: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = RowTitle)
            if (summary != null) Text(summary, style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
        if (value != null) Text(value, fontFamily = MonoFamily, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 10.dp))
        Icon(if (dropdown) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 6.dp).size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Row whose value is picked from a bottom sheet of option cards. */
@Composable
fun <T> ChoiceRow(title: String, summary: String?, options: List<Pair<T, String>>, selected: T, descriptions: Map<T, String> = emptyMap(), onSelect: (T) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    ClickRow(title, summary, options.firstOrNull { it.first == selected }?.second, dropdown = true) { open = true }
    if (open) OptionSheet(title, null, options, selected, descriptions, onDismiss = { open = false }) { onSelect(it); open = false }
}

/** Bottom sheet: optional eyebrow, big title, extra header content, then full-width option cards (selected one filled). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun <T> OptionSheet(
    title: String,
    eyebrow: String?,
    options: List<Pair<T, String>>,
    selected: T?,
    descriptions: Map<T, String> = emptyMap(),
    onDismiss: () -> Unit,
    header: @Composable ColumnScope.() -> Unit = {},
    onSelect: (T) -> Unit,
) {
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).androidx_verticalScroll()) {
            if (eyebrow != null) Text(eyebrow.uppercase(), fontFamily = MonoFamily, fontSize = 13.sp, letterSpacing = 2.sp, color = MaterialTheme.colorScheme.tertiary)
            Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
            header()
            options.forEach { (v, l) ->
                val sel = v == selected
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(20.dp)).selectable(selected = sel, role = Role.RadioButton) { onSelect(v) },
                ) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l, style = RowTitle, color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface)
                            descriptions[v]?.let { Text(it, style = RowSummary, color = if (sel) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp)) }
                        }
                        if (sel) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.androidx_verticalScroll(): Modifier = this.then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))

@Composable
fun <T> SegmentRow(title: String, summary: String?, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 17.dp)) {
        Text(title, style = RowTitle)
        if (summary != null) Text(summary, style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        Spacer(Modifier.height(10.dp))
        PillSegments(options.map { it.second }, options.indexOfFirst { it.first == selected }) { onSelect(options[it].first) }
    }
}

/** Stepped slider with labelled stops ("OFF 250 500 750 1000"). */
@Composable
fun StepSliderRow(title: String, summary: String, steps: List<Int>, labels: List<String>, value: Int, badge: String? = null, onChange: (Int) -> Unit) {
    val idx = steps.indexOf(value).coerceAtLeast(0)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 17.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = RowTitle)
            if (badge != null) Badge(badge)
            Spacer(Modifier.weight(1f))
            Text(if (idx == 0) "off" else labels[idx], fontFamily = MonoFamily, color = MaterialTheme.colorScheme.primary)
        }
        Text(summary, style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        StepTrack(title, if (idx == 0) "off" else labels[idx], idx, steps.size) { onChange(steps[it]) }
        Row(Modifier.fillMaxWidth()) {
            labels.forEachIndexed { i, l ->
                Text(l, fontFamily = MonoFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f),
                    textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; labels.lastIndex -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center })
            }
        }
    }
}

@Composable
fun ColorDot(color: androidx.compose.ui.graphics.Color, selected: Boolean, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick).padding(5.dp)) {
        Surface(shape = CircleShape, color = color, modifier = Modifier.size(47.dp), border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else null) {}
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 3.dp))
    }
}


val RowTitle = androidx.compose.ui.text.TextStyle(fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)
val RowSummary = androidx.compose.ui.text.TextStyle(fontSize = 13.sp, lineHeight = 18.sp, letterSpacing = 0.sp)

/** Pill-shaped single choice: tonal track with the selected option raised. */
@Composable
fun PillSegments(labels: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerLowest, modifier = modifier.fillMaxWidth().height(48.dp)) {
        Row(Modifier.padding(4.dp).selectableGroup()) {
            labels.forEachIndexed { i, l ->
                val sel = i == selected
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(50))
                        .background(if (sel) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                        .selectable(selected = sel, role = Role.Tab) { onSelect(i) },
                    contentAlignment = Alignment.Center,
                ) { Text(l, fontSize = 14.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium, color = if (sel) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

/** Thin stepped track: vertical bar thumb, dots on the stops, tap or drag to pick a stop. */
@Composable
private fun StepTrack(title: String, state: String, index: Int, count: Int, onPick: (Int) -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.surfaceContainerHighest
    val dot = MaterialTheme.colorScheme.onSurfaceVariant
    androidx.compose.foundation.Canvas(
        Modifier.fillMaxWidth().height(36.dp).semantics {
            contentDescription = title
            stateDescription = state
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..(count - 1).toFloat(), count - 2)
            setProgress { v -> val i = v.roundToInt().coerceIn(0, count - 1); if (i != index) onPick(i); i != index }
        }.pointerInput(count) {
            fun pick(x: Float) = ((x / size.width) * (count - 1)).roundToInt().coerceIn(0, count - 1)
            detectTapGestures { onPick(pick(it.x)) }
        }.pointerInput(count) {
            fun pick(x: Float) = ((x / size.width) * (count - 1)).roundToInt().coerceIn(0, count - 1)
            detectHorizontalDragGestures { ch, _ -> ch.consume(); onPick(pick(ch.position.x)) }
        },
    ) {
        val pad = 2.dp.toPx(); val w = size.width - pad * 2; val cy = size.height / 2
        val tx = pad + w * index / (count - 1)
        val gap = 6.dp.toPx(); val th = 4.dp.toPx()
        if (tx - gap > pad) drawLine(primary, Offset(pad, cy), Offset(tx - gap, cy), th, StrokeCap.Round)
        if (tx + gap < pad + w) drawLine(inactive, Offset(tx + gap, cy), Offset(pad + w, cy), th, StrokeCap.Round)
        for (i in 0 until count) {
            val x = pad + w * i / (count - 1)
            if (i > index) drawCircle(dot, 1.5.dp.toPx(), Offset(x, cy))
        }
        drawLine(primary, Offset(tx, cy - 11.dp.toPx()), Offset(tx, cy + 11.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
    }
}

/**
 * A slider that follows the finger and is saved on release. With [live] it is also saved while dragging, at
 * most about ten times a second, so the change is heard. [header] gets the text for the position shown.
 */
@Composable
fun SavedSlider(
    title: String,
    stored: Float,
    range: ClosedFloatingPointRange<Float>,
    shown: (Float) -> String,
    onSave: (Float) -> Unit,
    steps: Int = 0,
    live: Boolean = false,
    header: @Composable (String) -> Unit,
) {
    var value by remember { mutableFloatStateOf(stored) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(stored) { if (!dragging) value = stored }
    val save by rememberUpdatedState(onSave)
    if (live) LaunchedEffect(Unit) {
        snapshotFlow { value.takeIf { dragging } }.filterNotNull().collect { save(it); delay(100) }
    }
    val text = shown(value)
    header(text)
    Slider(
        value, { dragging = true; value = it }, valueRange = range, steps = steps,
        onValueChangeFinished = { dragging = false; save(value) },
        modifier = Modifier.semantics { contentDescription = title; stateDescription = text },
    )
}
