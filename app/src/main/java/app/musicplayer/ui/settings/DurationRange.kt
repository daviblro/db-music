package app.musicplayer.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.ui.theme.MonoFamily
import kotlin.math.roundToInt

/**
 * Songs shorter or longer than a range are hidden. The slider runs OFF · 1m · 5m · 1h · ∞ with each
 * stretch spread evenly, so short and long limits are both easy to set. Durations are in seconds;
 * a maximum of 0 means no upper limit.
 */
object DurationScale {
    private val stops = intArrayOf(0, 60, 300, 3600, 3 * 3600)
    const val END = 4f

    fun toPos(sec: Int, isMax: Boolean): Float {
        if (isMax && sec <= 0) return END
        for (i in 0 until stops.size - 1) {
            if (sec <= stops[i + 1]) return i + (sec - stops[i]).toFloat() / (stops[i + 1] - stops[i])
        }
        return END
    }

    /** Seconds at [pos], rounded to a step that suits its size. The right end is "no limit" (0) for the maximum. */
    fun toSec(pos: Float, isMax: Boolean): Int {
        if (isMax && pos >= END - 0.02f) return 0
        val i = pos.toInt().coerceIn(0, stops.size - 2)
        val raw = stops[i] + (pos - i) * (stops[i + 1] - stops[i])
        val step = when { raw < 60 -> 5; raw < 300 -> 15; raw < 3600 -> 60; else -> 300 }
        return ((raw / step).roundToInt() * step)
    }

    fun format(sec: Int): String = when {
        sec < 60 -> "${sec}s"
        sec < 3600 -> if (sec % 60 == 0) "${sec / 60}m" else "${sec / 60}m${sec % 60}s"
        else -> if (sec % 3600 == 0) "${sec / 3600}h" else "${sec / 3600}h${(sec % 3600) / 60}m"
    }

    fun label(min: Int, max: Int): String = when {
        min <= 0 && max <= 0 -> "off"
        max <= 0 -> "≥${format(min)}"
        min <= 0 -> "≤${format(max)}"
        else -> "${format(min)}–${format(max)}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DurationRangeRow(minSec: Int, maxSec: Int, onChange: (Int, Int) -> Unit) {
    var range by remember(minSec, maxSec) {
        mutableStateOf(DurationScale.toPos(minSec, false)..DurationScale.toPos(maxSec, true))
    }
    val curMin = DurationScale.toSec(range.start, false)
    val curMax = DurationScale.toSec(range.endInclusive, true)
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 17.dp, bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Duration range", style = RowTitle, modifier = Modifier.weight(1f))
            Text(DurationScale.label(curMin, curMax), fontFamily = MonoFamily, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
        }
        Text(
            "Hide songs outside this duration. Drag either thumb; pull the right one to ∞ for no upper limit.",
            style = RowSummary, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp),
        )
        RangeSlider(
            value = range,
            onValueChange = { range = it },
            onValueChangeFinished = { onChange(DurationScale.toSec(range.start, false), DurationScale.toSec(range.endInclusive, true)) },
            valueRange = 0f..DurationScale.END,
            modifier = Modifier.padding(top = 6.dp),
        )
        Row(Modifier.fillMaxWidth()) {
            listOf("OFF", "1m", "5m", "1h", "∞").forEachIndexed { i, t ->
                Text(
                    t, fontFamily = MonoFamily, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = when (i) { 0 -> TextAlign.Start; 4 -> TextAlign.End; else -> TextAlign.Center },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
