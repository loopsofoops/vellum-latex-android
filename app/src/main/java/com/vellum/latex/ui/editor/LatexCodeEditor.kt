package com.vellum.latex.ui.editor

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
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

private class VellumFgSpan(color: Int) : ForegroundColorSpan(color)
private class VellumBgSpan(color: Int) : BackgroundColorSpan(color)
private class VellumStyleSpan(style: Int) : StyleSpan(style)
private class VellumSizeSpan(proportion: Float) : RelativeSizeSpan(proportion)
private class VellumDiagUnderlineSpan : UnderlineSpan()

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
        if (undoStack.size > 45) undoStack.removeFirst()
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
        et.lastSyncedText = newText
        et.setText(newText)
        et.setSelection(cursorPos.coerceIn(0, newText.length))
        et.suppressWatcher = false
        et.scheduleRestyle(immediate = true)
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

    fun jumpNextSlot() {
        val et = editText ?: return
        val text = et.text?.toString() ?: return
        val pos = et.selectionEnd.coerceIn(0, text.length)

        val nextDot = text.indexOf('•', pos)
        if (nextDot != -1 && nextDot - pos < 180) {
            et.text?.delete(nextDot, nextDot + 1)
            et.setSelection(nextDot.coerceIn(0, et.text?.length ?: 0))
            return
        }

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
    var lastSyncedText: String = ""
    var onTextAndCursorChanged: ((String, Int) -> Unit)? = null
    var onShortcutTriggered: ((String) -> Unit)? = null

    private val gutterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        textSize = 28f
    }
    private val activeLinePaint = Paint()
    private val lineRect = Rect()
    private val density = context.resources.displayMetrics.density
    private val restyleRunnable = Runnable { restyleAllSafe() }

    init {
        gravity = Gravity.TOP or Gravity.START
        background = null
        setLineSpacing(0f, 1.44f)
        textSize = 15.5f
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (suppressWatcher || s == null) return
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
                val currentStr = s.toString()
                lastSyncedText = currentStr
                scheduleRestyle(immediate = currentStr.length < 1800)
                onTextAndCursorChanged?.invoke(currentStr, selectionStart.coerceAtLeast(0))
            }
        })
    }

    /**
     * Always paste as plain text so external clipboard HTML/style spans never crash SpannableStringBuilder.
     */
    override fun onTextContextMenuItem(id: Int): Boolean {
        if (id == android.R.id.paste && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return try {
                super.onTextContextMenuItem(android.R.id.pasteAsPlainText)
            } catch (_: Exception) {
                super.onTextContextMenuItem(id)
            }
        }
        return super.onTextContextMenuItem(id)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(restyleRunnable)
        super.onDetachedFromWindow()
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        if (!suppressWatcher && text != null) {
            try {
                applyBraceHighlight()
            } catch (_: Exception) {
            }
            onTextAndCursorChanged?.invoke(lastSyncedText.ifEmpty { text.toString() }, selStart.coerceAtLeast(0))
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
        scheduleRestyle(immediate = true)
    }

    fun scheduleRestyle(immediate: Boolean = false) {
        removeCallbacks(restyleRunnable)
        if (immediate) restyleAllSafe() else postDelayed(restyleRunnable, 65L)
    }

    /**
     * Single-pass O(N) non-recursive syntax highlighter: zero regex backtracking, zero StackOverflowError,
     * safe on arbitrarily large pasted documents.
     */
    private fun restyleAllSafe() {
        try {
            val pal = palette ?: return
            val sp = text ?: return
            val str = sp.toString()
            val len = str.length
            if (len == 0) return

            sp.getSpans(0, len, VellumFgSpan::class.java).forEach { sp.removeSpan(it) }
            sp.getSpans(0, len, VellumBgSpan::class.java).forEach { sp.removeSpan(it) }
            sp.getSpans(0, len, VellumStyleSpan::class.java).forEach { sp.removeSpan(it) }
            sp.getSpans(0, len, VellumSizeSpan::class.java).forEach { sp.removeSpan(it) }
            sp.getSpans(0, len, VellumDiagUnderlineSpan::class.java).forEach { sp.removeSpan(it) }

            val flags = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            val mathWash = pal.syntaxMathTint.toArgb()
            val cmdColor = pal.syntaxCommand.toArgb()
            val delimColor = pal.syntaxDelimiter.toArgb()
            val comColor = pal.syntaxComment.toArgb()
            val warnColor = pal.warning.toArgb()
            val hasDoc = str.contains("\\begin{document}")

            // Cap highlighting span budget on gigantic files (>40 KB) to keep 120fps fluid
            val scanLimit = min(len, 40_000)
            var i = 0
            var atLineStart = true

            while (i < scanLimit) {
                val c = str[i]

                // Line comments (% ... EOL)
                if (c == '%' && (i == 0 || str[i - 1] != '\\')) {
                    var eol = str.indexOf('\n', i)
                    if (eol == -1 || eol > scanLimit) eol = scanLimit
                    sp.setSpan(VellumFgSpan(comColor), i, eol, flags)
                    sp.setSpan(VellumStyleSpan(Typeface.ITALIC), i, eol, flags)
                    i = eol
                    atLineStart = false
                    continue
                }

                // Markdown headings in zero-boilerplate mode
                if (atLineStart && !hasDoc && c == '#') {
                    var h = i
                    while (h < scanLimit && h - i < 3 && str[h] == '#') h++
                    if (h < scanLimit && str[h] == ' ') {
                        var eol = str.indexOf('\n', h)
                        if (eol == -1 || eol > scanLimit) eol = scanLimit
                        val scale = if (h - i == 1) 1.22f else 1.11f
                        sp.setSpan(VellumSizeSpan(scale), i, eol, flags)
                        sp.setSpan(VellumStyleSpan(Typeface.BOLD), i, eol, flags)
                        i = eol
                        atLineStart = false
                        continue
                    }
                }

                // Display math $$ ... $$
                if (c == '$' && i + 1 < scanLimit && str[i + 1] == '$' && (i == 0 || str[i - 1] != '\\')) {
                    val endDD = str.indexOf("$$", i + 2)
                    if (endDD != -1 && endDD + 2 <= scanLimit) {
                        sp.setSpan(VellumBgSpan(mathWash), i, endDD + 2, flags)
                        sp.setSpan(VellumFgSpan(delimColor), i, i + 2, flags)
                        sp.setSpan(VellumFgSpan(delimColor), endDD, endDD + 2, flags)
                        // Highlight commands inside math span linearly
                        styleCommandsInRange(sp, str, i + 2, endDD, cmdColor, flags)
                        i = endDD + 2
                        atLineStart = false
                        continue
                    }
                }

                // Inline math $ ... $
                if (c == '$' && (i == 0 || str[i - 1] != '\\')) {
                    var j = i + 1
                    var found = -1
                    val maxInline = min(scanLimit, i + 500)
                    while (j < maxInline) {
                        if (str[j] == '$' && str[j - 1] != '\\') { found = j; break }
                        if (str[j] == '\n' && j + 1 < maxInline && str[j + 1] == '\n') break
                        j++
                    }
                    if (found != -1) {
                        sp.setSpan(VellumBgSpan(mathWash), i, found + 1, flags)
                        sp.setSpan(VellumFgSpan(delimColor), i, i + 1, flags)
                        sp.setSpan(VellumFgSpan(delimColor), found, found + 1, flags)
                        styleCommandsInRange(sp, str, i + 1, found, cmdColor, flags)
                        i = found + 1
                        atLineStart = false
                        continue
                    }
                }

                // Display math \[ ... \]
                if (c == '\\' && i + 1 < scanLimit && str[i + 1] == '[') {
                    val endBr = str.indexOf("\\]", i + 2)
                    if (endBr != -1 && endBr + 2 <= scanLimit) {
                        sp.setSpan(VellumBgSpan(mathWash), i, endBr + 2, flags)
                        styleCommandsInRange(sp, str, i + 2, endBr, cmdColor, flags)
                        i = endBr + 2
                        atLineStart = false
                        continue
                    }
                }

                // LaTeX commands (\section, \textbf, etc.)
                if (c == '\\' && i + 1 < scanLimit && str[i + 1].isLetter()) {
                    var k = i + 2
                    while (k < scanLimit && str[k].isLetter()) k++
                    if (k < scanLimit && str[k] == '*') k++
                    sp.setSpan(VellumFgSpan(cmdColor), i, k, flags)

                    val cmdName = str.substring(i + 1, k).removeSuffix("*")
                    if ((cmdName == "chapter" || cmdName == "section" || cmdName == "subsection") && k < scanLimit && str[k] == '{') {
                        val closeIdx = findBraceCloseFast(str, k, scanLimit)
                        if (closeIdx > k + 1) {
                            val scale = when (cmdName) {
                                "chapter" -> 1.28f
                                "section" -> 1.19f
                                else -> 1.10f
                            }
                            sp.setSpan(VellumSizeSpan(scale), k + 1, closeIdx, flags)
                            sp.setSpan(VellumStyleSpan(Typeface.BOLD), k + 1, closeIdx, flags)
                        }
                    }
                    i = k
                    atLineStart = false
                    continue
                }

                if (c == '{' || c == '}') {
                    sp.setSpan(VellumFgSpan(delimColor), i, i + 1, flags)
                }

                atLineStart = (c == '\n')
                i++
            }

            diagnostics.forEach { d ->
                val s = d.startOffset.coerceIn(0, len)
                val e = d.endOffset.coerceIn(s, len)
                if (e > s) {
                    sp.setSpan(VellumDiagUnderlineSpan(), s, e, flags)
                    sp.setSpan(VellumFgSpan(warnColor), s, e, flags)
                }
            }

            applyBraceHighlight()
        } catch (_: Throwable) {
            // Never crash UI on pathological clipboard/span edge cases
        }
    }

    private fun styleCommandsInRange(sp: Editable, str: String, start: Int, end: Int, cmdColor: Int, flags: Int) {
        var i = start
        while (i < end) {
            if (str[i] == '\\' && i + 1 < end && str[i + 1].isLetter()) {
                var k = i + 2
                while (k < end && str[k].isLetter()) k++
                sp.setSpan(VellumFgSpan(cmdColor), i, k, flags)
                i = k
            } else {
                i++
            }
        }
    }

    private fun findBraceCloseFast(str: String, openIdx: Int, limit: Int): Int {
        var depth = 0
        var i = openIdx
        val cap = min(limit, openIdx + 240)
        while (i < cap) {
            if (str[i] == '\\' && i + 1 < cap) { i += 2; continue }
            if (str[i] == '{') depth++
            else if (str[i] == '}') {
                depth--
                if (depth == 0) return i
            }
            i++
        }
        return -1
    }

    private fun applyBraceHighlight() {
        val pal = palette ?: return
        val sp = text ?: return
        val str = sp.toString()
        val pair = LatexAnalyzer.findMatchingBrace(str, selectionStart.coerceAtLeast(0)) ?: return
        val bg = pal.syntaxBraceHighlight.toArgb()
        val f = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        if (pair.first in 0 until sp.length) sp.setSpan(VellumBgSpan(bg), pair.first, pair.first + 1, f)
        if (pair.second in 0 until sp.length) sp.setSpan(VellumBgSpan(bg), pair.second, pair.second + 1, f)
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
                lastSyncedText = text
                setText(text)
                suppressWatcher = false
                scheduleRestyle(immediate = true)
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
            if (view.lastSyncedText != text) {
                val keepPos = view.selectionStart.coerceIn(0, text.length)
                view.suppressWatcher = true
                view.lastSyncedText = text
                view.setText(text)
                view.setSelection(keepPos)
                view.suppressWatcher = false
                view.scheduleRestyle(immediate = true)
            }
        }
    )
}
