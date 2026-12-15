package com.vellum.latex.ui.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.Editable
import android.text.InputType
import android.text.Spannable
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.KeyEvent
import android.widget.EditText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.vellum.latex.data.DiagnosticItem
import com.vellum.latex.data.EditorFontChoice
import com.vellum.latex.engine.LatexAnalyzer
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumPalette
import kotlin.math.max
import kotlin.math.min

class LatexEditorController {
    var editText: VellumNativeEditText? = null
    private val undoStack = ArrayDeque<Pair<String, Int>>()
    private val redoStack = ArrayDeque<Pair<String, Int>>()
    private var lastSnapshotTime = 0L

    fun recordUndoState(text: String, cursor: Int, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && undoStack.isNotEmpty() && now - lastSnapshotTime < 650L) return
        if (undoStack.lastOrNull()?.first == text) return
        undoStack.addLast(text to cursor)
        if (undoStack.size > 120) undoStack.removeFirst()
        redoStack.clear()
        lastSnapshotTime = now
    }

    fun canUndo(): Boolean = undoStack.size > 1
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo(): Pair<String, Int>? {
        if (undoStack.size <= 1) return null
        val current = undoStack.removeLast()
        redoStack.addLast(current)
        val prev = undoStack.last()
        applyProgrammaticText(prev.first, prev.second)
        return prev
    }

    fun redo(): Pair<String, Int>? {
        if (redoStack.isEmpty()) return null
        val next = redoStack.removeLast()
        undoStack.addLast(next)
        applyProgrammaticText(next.first, next.second)
        return next
    }

    fun applyProgrammaticText(newText: String, cursorPos: Int) {
        val et = editText ?: return
        et.suppressWatcher = true
        et.setText(newText)
        et.setSelection(cursorPos.coerceIn(0, newText.length))
        et.suppressWatcher = false
        et.restyleAll()
    }

    fun insertSnippet(rawInsert: String, replaceBefore: Int = 0) {
        val et = editText ?: return
        val editable = et.text ?: return
        val selStart = min(et.selectionStart, et.selectionEnd).coerceAtLeast(0)
        val selEnd = max(et.selectionStart, et.selectionEnd).coerceAtLeast(selStart)
        val hasSelection = selEnd > selStart
        val selected = if (hasSelection) editable.substring(selStart, selEnd) else ""

        val replaceStart = (selStart - replaceBefore).coerceAtLeast(0)
        var textToInsert = rawInsert
        var caretOffset = textToInsert.length

        if (hasSelection && textToInsert.contains("•")) {
            val idx = textToInsert.indexOf("•")
            textToInsert = textToInsert.replaceFirst("•", selected)
            caretOffset = idx + selected.length
        } else if (textToInsert.contains("•")) {
            val firstMarker = textToInsert.indexOf("•")
            // Replace first placeholder immediately so user can type cleanly, keep remaining '•' as tab-stops!
            textToInsert = textToInsert.replaceFirst("•", "")
            caretOffset = firstMarker
        } else if (textToInsert.contains("|")) {
            val idx = textToInsert.indexOf("|")
            textToInsert = textToInsert.replaceFirst("|", selected)
            caretOffset = idx + selected.length
        }

        recordUndoState(editable.toString(), selStart, force = true)
        editable.replace(replaceStart, selEnd, textToInsert)
        val newCursor = (replaceStart + caretOffset).coerceIn(0, editable.length)
        et.setSelection(newCursor)
        et.requestFocus()
    }

    /**
     * Jumps cleanly to the next '•' tab-stop placeholder, or steps right outside the enclosing '}', ')', ']', or '$'.
     */
    fun jumpNextSlot() {
        val et = editText ?: return
        val text = et.text?.toString() ?: return
        val pos = et.selectionEnd.coerceIn(0, text.length)

        // 1. Search ahead for next placeholder '•'
        val nextDot = text.indexOf('•', pos)
        if (nextDot != -1 && nextDot - pos < 180) {
            et.text?.delete(nextDot, nextDot + 1)
            et.setSelection(nextDot.coerceIn(0, et.text?.length ?: 0))
            return
        }

        // 2. Otherwise step cleanly past the next closing delimiter
        val closers = charArrayOf('}', ')', ']', '$')
        for (i in pos until min(text.length, pos + 48)) {
            if (text[i] in closers) {
                et.setSelection((i + 1).coerceIn(0, text.length))
                return
            }
        }
        et.setSelection(min(text.length, pos + 1))
    }

    fun moveCursorByDelta(deltaChars: Int) {
        val et = editText ?: return
        val len = et.text?.length ?: 0
        val next = (et.selectionEnd + deltaChars).coerceIn(0, len)
        et.setSelection(next)
    }

    fun jumpToLine(lineNumber: Int) {
        val et = editText ?: return
        val text = et.text?.toString() ?: return
        var line = 1
        var idx = 0
        while (line < lineNumber && idx < text.length) {
            if (text[idx] == '\n') line++
            idx++
        }
        et.setSelection(idx.coerceIn(0, text.length))
        et.requestFocus()
    }

    fun selectRange(start: Int, end: Int) {
        val et = editText ?: return
        val len = et.text?.length ?: 0
        et.setSelection(start.coerceIn(0, len), end.coerceIn(0, len))
        et.requestFocus()
    }
}

class VellumNativeEditText(context: Context) : EditText(context) {
    var palette: VellumPalette? = null
    var showLineNumbers: Boolean = false
    var diagnostics: List<DiagnosticItem> = emptyList()
    var suppressWatcher: Boolean = false
    var onTextAndCursorChanged: ((String, Int) -> Unit)? = null
    var onShortcutTriggered: ((String) -> Unit)? = null

    private val gutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 28f
    }
    private val activeLinePaint = Paint()
    private val lineRect = Rect()
    private val density = context.resources.displayMetrics.density

    init {
        gravity = Gravity.TOP or Gravity.START
        background = null
        setLineSpacing(0f, 1.42f)
        textSize = 15.5f
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (suppressWatcher || s == null) return
                // Smart auto-close '{' on single character insertion
                if (count == 1 && before == 0 && start < s.length) {
                    val inserted = s[start]
                    if (inserted == '{' && (start == 0 || s[start - 1] != '\\')) {
                        val nextCh = if (start + 1 < s.length) s[start + 1] else ' '
                        if (nextCh != '}') {
                            suppressWatcher = true
                            text?.insert(start + 1, "}")
                            setSelection(start + 1)
                            suppressWatcher = false
                        }
                    }
                }
            }

            override fun afterTextChanged(s: Editable?) {
                if (suppressWatcher || s == null) return
                restyleAll()
                onTextAndCursorChanged?.invoke(s.toString(), selectionStart.coerceAtLeast(0))
            }
        })
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (!suppressWatcher && text != null) {
            applyBraceHighlight()
            onTextAndCursorChanged?.invoke(text.toString(), selStart.coerceAtLeast(0))
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event != null && (event.isCtrlPressed || event.isMetaPressed)) {
            when (keyCode) {
                KeyEvent.KEYCODE_B -> { onShortcutTriggered?.invoke("BOLD"); return true }
                KeyEvent.KEYCODE_I -> { onShortcutTriggered?.invoke("ITALIC"); return true }
                KeyEvent.KEYCODE_M -> {
                    onShortcutTriggered?.invoke(if (event.isShiftPressed) "DISPLAY_MATH" else "INLINE_MATH")
                    return true
                }
                KeyEvent.KEYCODE_F -> { onShortcutTriggered?.invoke("FIND"); return true }
                KeyEvent.KEYCODE_P -> { onShortcutTriggered?.invoke("EXPORT"); return true }
                KeyEvent.KEYCODE_Z -> { onShortcutTriggered?.invoke(if (event.isShiftPressed) "REDO" else "UNDO"); return true }
                KeyEvent.KEYCODE_Y -> { onShortcutTriggered?.invoke("REDO"); return true }
                KeyEvent.KEYCODE_BACKSLASH -> { onShortcutTriggered?.invoke("TOGGLE_SPLIT"); return true }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_TAB) {
            onShortcutTriggered?.invoke("NEXT_SLOT")
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    fun applyAppearance(pal: VellumPalette, fontChoice: EditorFontChoice, lineNumbers: Boolean) {
        palette = pal
        showLineNumbers = lineNumbers
        setTextColor(pal.inkPrimary.toArgb())
        setHintTextColor(pal.inkTertiary.toArgb())
        highlightColor = pal.accentSoft.toArgb()
        typeface = when (fontChoice) {
            EditorFontChoice.PROSE_SERIF -> Typeface.SERIF
            EditorFontChoice.HUMANIST_SANS -> Typeface.SANS_SERIF
            EditorFontChoice.CLEAN_MONO -> Typeface.MONOSPACE
        }
        val leftPad = if (lineNumbers) (46 * density).toInt() else (20 * density).toInt()
        setPadding(leftPad, (16 * density).toInt(), (20 * density).toInt(), (180 * density).toInt())
        gutterPaint.color = pal.inkTertiary.toArgb()
        gutterPaint.textSize = 11f * density
        activeLinePaint.color = pal.accent.copy(alpha = if (pal.isDark) 0.08f else 0.05f).toArgb()
        restyleAll()
    }

    fun restyleAll() {
        val pal = palette ?: return
        val sp = text ?: return
        val str = sp.toString()
        if (str.isEmpty()) return

        // Clear previous syntax spans
        sp.getSpans(0, sp.length, ForegroundColorSpan::class.java).forEach { sp.removeSpan(it) }
        sp.getSpans(0, sp.length, BackgroundColorSpan::class.java).forEach { sp.removeSpan(it) }
        sp.getSpans(0, sp.length, StyleSpan::class.java).forEach { sp.removeSpan(it) }
        sp.getSpans(0, sp.length, RelativeSizeSpan::class.java).forEach { sp.removeSpan(it) }
        sp.getSpans(0, sp.length, UnderlineSpan::class.java).forEach { sp.removeSpan(it) }

        val flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE

        // 1. Soft math span washes ($...$, $$...$$, \[...\])
        val mathWash = pal.syntaxMathTint.toArgb()
        Regex("""(\$\$[\s\S]*?\$\$|\\\[[\s\S]*?\\\]|\$[^$\n]+\$)""").findAll(str).forEach { m ->
            sp.setSpan(BackgroundColorSpan(mathWash), m.range.first, m.range.last + 1, flags)
        }

        // 2. LaTeX commands in calm slate-indigo
        val cmdColor = pal.syntaxCommand.toArgb()
        Regex("""\\[a-zA-Z]+\*?""").findAll(str).forEach { m ->
            sp.setSpan(ForegroundColorSpan(cmdColor), m.range.first, m.range.last + 1, flags)
        }

        // 3. Structural delimiters subtly dimmed
        val delimColor = pal.syntaxDelimiter.toArgb()
        for (i in str.indices) {
            val c = str[i]
            if (c == '{' || c == '}' || c == '$' || c == '&') {
                sp.setSpan(ForegroundColorSpan(delimColor), i, i + 1, flags)
            }
        }

        // 4. Typographic scaling of Section Headings in raw source
        Regex("""\\(chapter|section|subsection)\*?\{([^}]+)\}""").findAll(str).forEach { m ->
            val scale = when (m.groupValues[1]) {
                "chapter" -> 1.32f
                "section" -> 1.22f
                else -> 1.11f
            }
            val titleGroup = m.groups[2]
            if (titleGroup != null) {
                sp.setSpan(RelativeSizeSpan(scale), titleGroup.range.first, titleGroup.range.last + 1, flags)
                sp.setSpan(StyleSpan(Typeface.BOLD), titleGroup.range.first, titleGroup.range.last + 1, flags)
            }
        }

        // Markdown headings in zero-boilerplate mode
        if (!str.contains("\\begin{document}")) {
            Regex("""^(#{1,3})\s+(.+)$""", RegexOption.MULTILINE).findAll(str).forEach { m ->
                val scale = if (m.groupValues[1].length == 1) 1.24f else 1.12f
                sp.setSpan(RelativeSizeSpan(scale), m.range.first, m.range.last + 1, flags)
                sp.setSpan(StyleSpan(Typeface.BOLD), m.range.first, m.range.last + 1, flags)
            }
        }

        // 5. Comments in calm italic gray
        val comColor = pal.syntaxComment.toArgb()
        Regex("""(?<!\\)%.*$""", RegexOption.MULTILINE).findAll(str).forEach { m ->
            sp.setSpan(ForegroundColorSpan(comColor), m.range.first, m.range.last + 1, flags)
            sp.setSpan(StyleSpan(Typeface.ITALIC), m.range.first, m.range.last + 1, flags)
        }

        // 6. Diagnostic underlines
        val warnColor = pal.warning.toArgb()
        diagnostics.forEach { d ->
            val s = d.startOffset.coerceIn(0, sp.length)
            val e = d.endOffset.coerceIn(s, sp.length)
            if (e > s) {
                sp.setSpan(UnderlineSpan(), s, e, flags)
                sp.setSpan(ForegroundColorSpan(warnColor), s, e, flags)
            }
        }

        applyBraceHighlight()
    }

    private fun applyBraceHighlight() {
        val pal = palette ?: return
        val sp = text ?: return
        val pair = LatexAnalyzer.findMatchingBrace(sp.toString(), selectionStart.coerceAtLeast(0)) ?: return
        val bg = pal.syntaxBraceHighlight.toArgb()
        val f = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        if (pair.first in 0 until sp.length) sp.setSpan(BackgroundColorSpan(bg), pair.first, pair.first + 1, f)
        if (pair.second in 0 until sp.length) sp.setSpan(BackgroundColorSpan(bg), pair.second, pair.second + 1, f)
    }

    override fun onDraw(canvas: Canvas) {
        val lyt = layout
        if (lyt != null) {
            val curPos = selectionStart.coerceAtLeast(0)
            val curLine = lyt.getLineForOffset(curPos.coerceIn(0, text?.length ?: 0))
            getLineBounds(curLine, lineRect)
            canvas.drawRect(0f, lineRect.top.toFloat(), width.toFloat(), lineRect.bottom.toFloat(), activeLinePaint)

            if (showLineNumbers) {
                val firstVisible = max(0, lyt.getLineForVertical(scrollY))
                val lastVisible = min(lineCount - 1, lyt.getLineForVertical(scrollY + height))
                val gutterRight = 36f * density
                for (ln in firstVisible..lastVisible) {
                    val baseline = getLineBounds(ln, lineRect)
                    canvas.drawText("${ln + 1}", gutterRight, baseline.toFloat(), gutterPaint)
                }
            }
        }
        super.onDraw(canvas)
    }
}

@Composable
fun LatexCodeEditorPane(
    text: String,
    controller: LatexEditorController,
    fontChoice: EditorFontChoice,
    showLineNumbers: Boolean,
    diagnostics: List<DiagnosticItem>,
    onTextAndCursorChanged: (String, Int) -> Unit,
    onShortcutTriggered: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVellumPalette.current

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            VellumNativeEditText(ctx).apply {
                hint = "Begin writing prose or \$math\$..."
                applyAppearance(palette, fontChoice, showLineNumbers)
                suppressWatcher = true
                setText(text)
                suppressWatcher = false
                restyleAll()
                this.onTextAndCursorChanged = { t, c ->
                    controller.recordUndoState(t, c)
                    onTextAndCursorChanged(t, c)
                }
                this.onShortcutTriggered = onShortcutTriggered
                controller.editText = this
                controller.recordUndoState(text, 0, force = true)
            }
        },
        update = { view ->
            view.diagnostics = diagnostics
            view.onShortcutTriggered = onShortcutTriggered
            if (view.palette != palette || view.showLineNumbers != showLineNumbers) {
                view.applyAppearance(palette, fontChoice, showLineNumbers)
            }
            if (view.text.toString() != text) {
                val keepPos = view.selectionStart.coerceIn(0, text.length)
                view.suppressWatcher = true
                view.setText(text)
                view.setSelection(keepPos)
                view.suppressWatcher = false
                view.restyleAll()
            }
        }
    )
}
