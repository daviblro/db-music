package app.musicplayer.ui.screens

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import app.musicplayer.ui.player.EditLine
import app.musicplayer.ui.player.LyricsDoc

/** What is being edited in **Edit lyrics**. [raw] and [doc] are two views of the same lyrics and always change together. */
class LyricsEditorState : ViewModel() {
    private class Step(val text: String, val doc: LyricsDoc)

    var loaded by mutableStateOf(false)
        private set
    var raw by mutableStateOf(TextFieldValue())
        private set
    var doc by mutableStateOf(LyricsDoc())
        private set
    var rawMode by mutableStateOf(false)
        private set
    /** The line picked for timing, and whether its tools are open below it. */
    var selected by mutableStateOf<Long?>(null)
        private set
    var trayOpen by mutableStateOf(false)
        private set
    /** Tapping along to time plain lyrics. */
    var syncing by mutableStateOf(false)
        private set
    /** Lyrics in the audio file's own tag, once read. */
    var embedded by mutableStateOf<String?>(null)
    /** Where playback starts when the edited song isn't the one loaded in the player. */
    var idlePosition by mutableLongStateOf(0L)

    private var saved by mutableStateOf("")
    private var undoSteps by mutableStateOf(listOf<Step>())
    private var redoSteps by mutableStateOf(listOf<Step>())
    private var lastKey: String? = null
    private var lastEditAt = 0L

    val text: String get() = raw.text
    val dirty by derivedStateOf { doc.toLrc().trimEnd() != saved }
    val canUndo: Boolean get() = undoSteps.isNotEmpty()
    val canRedo: Boolean get() = redoSteps.isNotEmpty()
    val showTimes: Boolean get() = syncing || doc.synced
    /** The line the Stamp button would time: the picked one, else the first without a time. */
    val stampTarget by derivedStateOf {
        val d = doc
        d.lines.firstOrNull { it.id == selected } ?: d.lines.firstOrNull { it.timeMs == null && it.text.isNotBlank() }
    }

    fun load(text: String) {
        doc = LyricsDoc.parse(text); raw = TextFieldValue(text)
        markSaved(); loaded = true
    }

    fun markSaved() { saved = doc.toLrc().trimEnd() }

    /** Edits with the same [key] in quick succession (typing, holding a button) undo as one. */
    private fun remember(key: String) {
        val now = System.currentTimeMillis()
        if (key != lastKey || now - lastEditAt > 1000) undoSteps = (undoSteps + Step(text, doc)).takeLast(30)
        lastKey = key; lastEditAt = now; redoSteps = emptyList()
    }

    private fun show(s: Step) {
        raw = TextFieldValue(s.text); doc = s.doc; lastKey = null
        if (doc.lines.none { it.id == selected }) deselect()
    }

    fun undo() {
        val s = undoSteps.lastOrNull() ?: return
        redoSteps = redoSteps + Step(text, doc); undoSteps = undoSteps.dropLast(1); show(s)
    }

    fun redo() {
        val s = redoSteps.lastOrNull() ?: return
        undoSteps = undoSteps + Step(text, doc); redoSteps = redoSteps.dropLast(1); show(s)
    }

    private fun edit(key: String, new: LyricsDoc) {
        if (new == doc) return
        remember(key); doc = new; raw = TextFieldValue(new.toLrc())
    }

    fun type(v: TextFieldValue) {
        if (v.text != text) { remember("raw"); doc = LyricsDoc.parse(v.text); syncing = false; deselect() }
        raw = v
    }

    /** Replaces everything (paste, file, search). Lyrics with times open in the timing view. */
    fun replace(new: String) {
        remember("replace ${System.nanoTime()}")
        doc = LyricsDoc.parse(new); raw = TextFieldValue(new)
        deselect(); syncing = false; rawMode = !doc.synced
    }

    fun openRaw(raw: Boolean) {
        if (raw == rawMode) return
        rawMode = raw; deselect()
        // Lines back in time order
        if (raw) doc = LyricsDoc.parse(text)
    }

    fun select(id: Long) { selected = id; trayOpen = true }
    fun deselect() { selected = null; trayOpen = false }

    fun startSyncing() {
        rawMode = false; syncing = true; trayOpen = false
        selected = doc.lines.firstOrNull { it.text.isNotBlank() }?.id
    }

    fun setTime(id: Long, positionMs: Long) = edit("stamp $id", doc.update(id) { it.copy(timeMs = doc.stampFor(positionMs)) })

    /** Times the target line and moves on to the next one with words. */
    fun stamp(positionMs: Long) {
        val line = stampTarget ?: return
        setTime(line.id, positionMs)
        trayOpen = false
        selected = doc.nextTextLine(line.id)?.id
        if (selected == null) syncing = false
    }

    fun nudge(id: Long, by: Long) = edit("nudge $id", doc.update(id) { l -> l.copy(timeMs = l.timeMs?.let { (it + by).coerceAtLeast(0) }) })
    fun clearTime(id: Long) = edit("clear $id", doc.update(id) { it.copy(timeMs = null) })
    fun setText(id: Long, text: String) = edit("text $id", doc.update(id) { it.copy(text = text.trim()) })
    fun insertBelow(id: Long, text: String) = edit("insert $id ${doc.lines.size}", doc.insertAfter(id, text.trim()))
    fun delete(line: EditLine) { edit("delete ${line.id}", doc.copy(lines = doc.lines - line)); deselect() }
    fun setOffset(ms: Long) = edit("offset", doc.copy(offsetMs = ms.coerceIn(-MAX_OFFSET, MAX_OFFSET)))

    /** Puts the time at the start of the line the cursor is on, replacing the one it has. */
    fun insertTime(positionMs: Long) {
        val at = raw.selection.start
        val start = text.lastIndexOf('\n', at - 1) + 1
        val end = text.indexOf('\n', start).let { if (it < 0) text.length else it }
        val old = LyricsDoc.leadingTags.find(text.substring(start, end))?.value?.length ?: 0
        val tag = LyricsDoc.formatTag(doc.stampFor(positionMs)) + " "
        val cursor = (at - old).coerceAtLeast(start) + tag.length
        type(TextFieldValue(text.replaceRange(start, start + old, tag), TextRange(cursor)))
    }

    companion object { const val MAX_OFFSET = 30_000L }
}
