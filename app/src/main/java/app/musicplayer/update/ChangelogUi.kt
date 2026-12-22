package app.musicplayer.update

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowOutward
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.musicplayer.BuildConfig
import app.musicplayer.ui.Routes
import app.musicplayer.ui.theme.MonoFamily
import app.musicplayer.ui.theme.SansFamily
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

const val PROJECT_URL = "https://github.com/daviblro/own-music"

/** The version card lists this many entries before "Show all". */
private const val HIGHLIGHTS = 6

/** Places named in bold in the changelog that can be opened from it. */
private val PLACES = mapOf(
    "Settings" to Routes.SETTINGS,
    "Settings › Themes & Colors" to Routes.settings("themes"),
    "Settings › Now playing" to Routes.settings("nowplaying"),
    "Settings › Customization" to Routes.settings("customization"),
    "Settings › Library" to Routes.settings("library"),
    "Settings › Playlists" to Routes.settings("playlists"),
    "Settings › Images" to Routes.settings("images"),
    "Settings › Audio" to Routes.settings("audio"),
    "Settings › Backup & restore" to Routes.settings("backup"),
    "Settings › About" to Routes.ABOUT,
    "Equalizer" to Routes.EQUALIZER,
    "Playlists" to Routes.PLAYLISTS,
    "Listening stats" to Routes.STATS,
)

/**
 * Everything that changed, laid out like Oto Music's changelog: the installed version in a big card, then the earlier
 * releases on a timeline. [onOpen] opens a screen named in an entry, after the sheet has closed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogSheet(updatedNotes: String? = null, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val releases = remember { Changelog.load(ctx, updatedNotes) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val open: (String) -> Unit = { route -> scope.launch { sheet.hide() }.invokeOnCompletion { onClose(); onOpen(route) } }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            item { SheetTitle(if (updatedNotes != null) "Updated" else "What's new", "Changelog") }
            releases.firstOrNull()?.let { r ->
                item { VersionCard(r, if (r.version == BuildConfig.VERSION_NAME) "Installed" else null, onOpen = open) }
            }
            timeline("Earlier releases", releases.drop(1), open)
            item {
                Box(Modifier.fillMaxWidth().padding(top = 20.dp), contentAlignment = Alignment.Center) {
                    OutlinedButton(
                        onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$PROJECT_URL/releases"))) } },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
                    ) {
                        Text("Full release notes on GitHub", color = MaterialTheme.colorScheme.onSurface)
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(start = 8.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
internal fun SheetTitle(eyebrow: String, title: String) {
    Column(Modifier.padding(start = 4.dp, end = 4.dp, bottom = 16.dp)) {
        SectionLabel(eyebrow, MaterialTheme.colorScheme.tertiary)
        Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 2.dp).semantics { heading() })
    }
}

@Composable
private fun SectionLabel(text: String, color: Color, modifier: Modifier = Modifier) =
    Text(text.uppercase(), fontFamily = SansFamily, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 1.8.sp, fontWeight = FontWeight.Medium, color = color, modifier = modifier)

/**
 * The version as a large headline with its counts, and its entries below. [badge] is the filled chip next to the
 * channel ("Installed"), [facts] a line under the counts. Without [onOpen], places named in the entries are plain bold.
 */
@Composable
internal fun VersionCard(notes: ReleaseNotes, badge: String?, facts: String? = null, onOpen: ((String) -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    var all by rememberSaveable(notes.version) { mutableStateOf(false) }
    val long = notes.changes.size > HIGHLIGHTS
    Surface(shape = RoundedCornerShape(28.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(8.dp).animateContentSize()) {
            Surface(shape = RoundedCornerShape(22.dp), color = c.primaryContainer, contentColor = c.onPrimaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("v${notes.number}", fontFamily = SansFamily, fontSize = 42.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1.5).sp,
                            maxLines = 1, modifier = Modifier.weight(1f).semantics { heading() })
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (badge != null) Chip(badge.uppercase(), c.primaryContainer, c.onPrimaryContainer)
                            Chip(notes.channel.uppercase(), c.onPrimaryContainer, Color.Transparent, c.onPrimaryContainer.copy(alpha = 0.5f))
                        }
                    }
                    if (notes.counts.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        notes.counts.forEach { (kind, n) -> Chip(kind.count(n), c.onPrimaryContainer, c.onPrimaryContainer.copy(alpha = 0.13f)) }
                    }
                    if (facts != null) Text(facts, style = MaterialTheme.typography.bodyMedium, color = c.onPrimaryContainer.copy(alpha = 0.85f), modifier = Modifier.padding(top = 10.dp))
                }
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
                when {
                    notes.changes.isEmpty() -> Text(notes.note.ifBlank { "No release notes." }, style = EntryStyle, color = c.onSurfaceVariant)
                    long && all -> GroupedChanges(notes, onOpen)
                    else -> {
                        SectionLabel(if (long) "Highlights" else "Changes", c.onSurfaceVariant, Modifier.padding(bottom = 14.dp))
                        highlights(notes.changes).forEach { ch ->
                            Row(Modifier.padding(bottom = 14.dp)) {
                                Box(Modifier.padding(end = 10.dp).widthIn(min = 52.dp)) { KindTag(ch.kind, ch.kind.tag) }
                                EntryText(ch.text, onOpen, Modifier.weight(1f))
                            }
                        }
                    }
                }
                if (long) OutlinedButton(onClick = { all = !all }, border = BorderStroke(1.dp, c.outlineVariant), modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp)) {
                    Text(if (all) "Show less" else "Show all ${notes.changes.size} changes", color = c.onSurface)
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 8.dp).size(18.dp).rotate(if (all) 180f else 0f), tint = c.onSurface)
                }
            }
        }
    }
}

/** At most [HIGHLIGHTS] entries: the first of each category, then the rest in order, so a fix is not hidden by many additions. */
internal fun highlights(changes: List<Change>): List<Change> {
    if (changes.size <= HIGHLIGHTS) return changes
    val first = changes.distinctBy { it.kind }.take(HIGHLIGHTS)
    val rest = changes.filter { c -> first.none { it === c } }.take(HIGHLIGHTS - first.size)
    return changes.filter { c -> first.any { it === c } || rest.any { it === c } }
}

/** A heading and one expandable card per release, joined by a line. */
internal fun LazyListScope.timeline(title: String, releases: List<ReleaseNotes>, onOpen: ((String) -> Unit)?) {
    if (releases.isEmpty()) return
    item { SectionLabel(title, MaterialTheme.colorScheme.tertiary, Modifier.padding(start = 4.dp, top = 26.dp, bottom = 12.dp).semantics { heading() }) }
    itemsIndexed(releases, key = { _, r -> r.version }) { i, r -> TimelineRelease(r, last = i == releases.lastIndex, onOpen) }
}

@Composable
private fun TimelineRelease(notes: ReleaseNotes, last: Boolean, onOpen: ((String) -> Unit)?) {
    val c = MaterialTheme.colorScheme
    var open by rememberSaveable(notes.version) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    Box(
        Modifier.fillMaxWidth().drawBehind {
            // Filled dot for a stable release, ring for a pre-release
            val x = 5.dp.toPx(); val y = 28.dp.toPx(); val r = 4.5.dp.toPx()
            if (!last) drawLine(c.outlineVariant, Offset(x, y + r), Offset(x, size.height + y - r), 1.5.dp.toPx())
            if (notes.stable) drawCircle(c.tertiary, r, Offset(x, y)) else drawCircle(c.onSurfaceVariant, r - 1.dp.toPx(), Offset(x, y), style = Stroke(1.5.dp.toPx()))
        }.padding(start = 18.dp, bottom = 8.dp),
    ) {
        Surface(shape = RoundedCornerShape(22.dp), color = c.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(
                    Modifier.fillMaxWidth().clickable(onClickLabel = if (open) "Collapse" else "Expand") { open = !open }
                        .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
                        .heightIn(min = 56.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text("v${notes.number}", fontFamily = SansFamily, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
                        Chip(notes.channel.uppercase(), if (notes.stable) c.tertiary else c.onSurfaceVariant, Color.Transparent, c.outlineVariant)
                    }
                    notes.date?.let { Text(remember(it) { it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)) }, fontFamily = MonoFamily, fontSize = 11.sp, color = c.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp)) }
                    Icon(Icons.Default.KeyboardArrowDown, null, Modifier.padding(start = 6.dp).size(20.dp).rotate(turn), tint = c.onSurfaceVariant)
                }
                AnimatedVisibility(open) {
                    Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
                        HorizontalDivider(color = c.outlineVariant.copy(alpha = 0.6f), modifier = Modifier.padding(bottom = 16.dp))
                        if (notes.changes.isEmpty()) Text(notes.note.ifBlank { "No release notes." }, style = EntryStyle, color = c.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                        else GroupedChanges(notes, onOpen)
                    }
                }
            }
        }
    }
}

/** Every entry as a bullet under its category. */
@Composable
private fun GroupedChanges(notes: ReleaseNotes, onOpen: ((String) -> Unit)?) {
    val c = MaterialTheme.colorScheme
    notes.changes.groupBy { it.kind }.entries.forEachIndexed { i, (kind, changes) ->
        KindTag(kind, kind.group, Modifier.padding(top = if (i == 0) 0.dp else 10.dp, bottom = 10.dp))
        changes.forEach { ch ->
            Row(Modifier.padding(bottom = 10.dp)) {
                Box(Modifier.padding(top = 9.dp, end = 10.dp).size(4.dp).clip(CircleShape).background(c.onSurfaceVariant.copy(alpha = 0.7f)))
                EntryText(ch.text, onOpen, Modifier.weight(1f))
            }
        }
    }
}

private val EntryStyle = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, letterSpacing = 0.sp)

/** One entry: **bold** text, and a tappable pill where the bold text is a screen that can be opened. */
@Composable
private fun EntryText(text: String, onOpen: ((String) -> Unit)?, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val pillStyle = EntryStyle.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    BoxWithConstraints(modifier) {
        val pills = mutableMapOf<String, InlineTextContent>()
        val body = buildAnnotatedString {
            text.split("**").forEachIndexed { i, part ->
                val place = part.removeSuffix(":")
                val route = PLACES[place]
                when {
                    i % 2 == 0 -> append(part)
                    route == null || onOpen == null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(part) }
                    else -> {
                        val width = with(density) { minOf(measurer.measure(place, pillStyle, maxLines = 1).size.width.toDp() + PILL_EXTRA, maxWidth) }
                        appendInlineContent(place, place)
                        append(part.removePrefix(place))
                        pills[place] = with(density) {
                            InlineTextContent(Placeholder(width.toSp(), 22.sp, PlaceholderVerticalAlign.TextCenter)) { PlacePill(place, pillStyle) { onOpen(route) } }
                        }
                    }
                }
            }
        }
        Text(body, style = EntryStyle, color = c.onSurface, inlineContent = pills)
    }
}

/** Padding, arrow and rounding room of [PlacePill] around its text. */
private val PILL_EXTRA: Dp = 36.dp

@Composable
private fun PlacePill(place: String, style: TextStyle, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxSize().padding(vertical = 1.dp).clip(CircleShape).background(c.primary).clickable(onClickLabel = "Open", onClick = onClick).padding(start = 9.dp, end = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(place, style = style, color = c.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(3.dp))
        Icon(Icons.Default.ArrowOutward, null, Modifier.size(13.dp), tint = c.onPrimary)
    }
}

@Composable
private fun KindTag(kind: ChangeKind, label: String, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val strong = kind == ChangeKind.ADDED || kind == ChangeKind.SECURITY
    Surface(shape = RoundedCornerShape(5.dp), color = if (strong) c.tertiaryContainer else c.surfaceContainerHighest, contentColor = if (strong) c.onTertiaryContainer else c.onSurfaceVariant, modifier = modifier) {
        Text(label.uppercase(), fontFamily = SansFamily, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
    }
}

@Composable
private fun Chip(text: String, content: Color, container: Color, border: Color? = null) {
    Surface(shape = CircleShape, color = container, contentColor = content, border = border?.let { BorderStroke(1.dp, it) }) {
        Text(text, fontFamily = MonoFamily, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp))
    }
}
