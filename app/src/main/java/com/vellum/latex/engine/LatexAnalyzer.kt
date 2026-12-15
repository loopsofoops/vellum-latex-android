package com.vellum.latex.engine

import com.vellum.latex.data.*
import kotlin.math.max
import kotlin.math.min

data class CompletionSuggestion(
    val display: String,
    val insertText: String,
    val detail: String,
    val replaceLength: Int
)

data class DiffLine(
    val type: Char,
    val text: String
)

object LatexAnalyzer {

    private val commonCommands = listOf(
        Triple("\\frac{•}{•}", "\\frac", "Fraction"),
        Triple("\\sqrt{•}", "\\sqrt", "Square root"),
        Triple("\\sum_{•}^{•}", "\\sum", "Summation"),
        Triple("\\int_{•}^{•}", "\\int", "Integral"),
        Triple("\\prod_{•}^{•}", "\\prod", "Product"),
        Triple("\\lim_{• \\to •}", "\\lim", "Limit"),
        Triple("\\begin{align}\n  • &= • \\\\\n  &= •\n\\end{align}", "\\begin{align}", "Align environment"),
        Triple("\\begin{equation}\n  •\n\\end{equation}", "\\begin{equation}", "Numbered equation"),
        Triple("\\begin{itemize}\n  \\item •\n\\end{itemize}", "\\begin{itemize}", "Bullet list"),
        Triple("\\begin{enumerate}\n  \\item •\n\\end{enumerate}", "\\begin{enumerate}", "Numbered list"),
        Triple("\\begin{theorem}[•]\n  •\n\\end{theorem}", "\\begin{theorem}", "Theorem block"),
        Triple("\\begin{tcolorbox}[title=•]\n  •\n\\end{tcolorbox}", "\\begin{tcolorbox}", "Callout box"),
        Triple("\\begin{proof}\n  •\n\\end{proof}", "\\begin{proof}", "Proof with QED"),
        Triple("\\begin{figure}[htbp]\n  \\centering\n  \\includegraphics[width=0.8\\linewidth]{•}\n  \\caption{•}\n  \\label{fig:•}\n\\end{figure}", "\\begin{figure}", "Figure float"),
        Triple("\\begin{bmatrix}\n  • & • \\\\\n  • & •\n\\end{bmatrix}", "\\begin{bmatrix}", "Bracket matrix"),
        Triple("\\begin{cases}\n  • & • \\\\\n  • & •\n\\end{cases}", "\\begin{cases}", "Piecewise cases"),
        Triple("\\section{•}", "\\section", "Section heading"),
        Triple("\\subsection{•}", "\\subsection", "Subsection heading"),
        Triple("\\subsubsection{•}", "\\subsubsection", "Subsubsection"),
        Triple("\\textbf{•}", "\\textbf", "Bold text"),
        Triple("\\textit{•}", "\\textit", "Italic text"),
        Triple("\\emph{•}", "\\emph", "Emphasized text"),
        Triple("\\texttt{•}", "\\texttt", "Monospace code"),
        Triple("\\text{•}", "\\text", "Text in math"),
        Triple("\\mathbb{•}", "\\mathbb", "Blackboard bold"),
        Triple("\\mathcal{•}", "\\mathcal", "Calligraphic"),
        Triple("\\mathrm{•}", "\\mathrm", "Roman upright"),
        Triple("\\operatorname{•}", "\\operatorname", "Math operator"),
        Triple("\\left( • \\right)", "\\left(", "Auto parentheses"),
        Triple("\\left[ • \\right]", "\\left[", "Auto brackets"),
        Triple("\\left\\{ • \\right\\}", "\\left\\{", "Auto braces"),
        Triple("\\ket{•}", "\\ket", "Dirac ket"),
        Triple("\\bra{•}", "\\bra", "Dirac bra"),
        Triple("\\label{•}", "\\label", "Reference label"),
        Triple("\\ref{•}", "\\ref", "Cross-reference"),
        Triple("\\eqref{•}", "\\eqref", "Equation reference"),
        Triple("\\cite{•}", "\\cite", "Bibliography citation"),
        Triple("\\footnote{•}", "\\footnote", "Footnote"),
        Triple("\\ce{•}", "\\ce", "Chemical equation"),
        Triple("\\alpha", "\\alpha", "α"),
        Triple("\\beta", "\\beta", "β"),
        Triple("\\gamma", "\\gamma", "γ"),
        Triple("\\delta", "\\delta", "δ"),
        Triple("\\varepsilon", "\\varepsilon", "ε"),
        Triple("\\theta", "\\theta", "θ"),
        Triple("\\lambda", "\\lambda", "λ"),
        Triple("\\mu", "\\mu", "μ"),
        Triple("\\pi", "\\pi", "π"),
        Triple("\\sigma", "\\sigma", "σ"),
        Triple("\\tau", "\\tau", "τ"),
        Triple("\\varphi", "\\varphi", "φ"),
        Triple("\\omega", "\\omega", "ω"),
        Triple("\\Delta", "\\Delta", "Δ"),
        Triple("\\Sigma", "\\Sigma", "Σ"),
        Triple("\\Omega", "\\Omega", "Ω"),
        Triple("\\infty", "\\infty", "∞"),
        Triple("\\partial", "\\partial", "∂"),
        Triple("\\nabla", "\\nabla", "∇"),
        Triple("\\approx", "\\approx", "≈"),
        Triple("\\equiv", "\\equiv", "≡"),
        Triple("\\le", "\\le", "≤"),
        Triple("\\ge", "\\ge", "≥"),
        Triple("\\neq", "\\neq", "≠"),
        Triple("\\to", "\\to", "→"),
        Triple("\\implies", "\\implies", "⇒"),
        Triple("\\iff", "\\iff", "⇔"),
        Triple("\\in", "\\in", "∈"),
        Triple("\\subset", "\\subset", "⊂"),
        Triple("\\forall", "\\forall", "∀"),
        Triple("\\exists", "\\exists", "∃"),
        Triple("\\cdot", "\\cdot", "·"),
        Triple("\\times", "\\times", "×"),
        Triple("\\pm", "\\pm", "±"),
        Triple("\\nonumber", "\\nonumber", "Suppress eq #"),
        Triple("\\hline", "\\hline", "Table rule"),
        Triple("\\toprule", "\\toprule", "Booktabs top"),
        Triple("\\midrule", "\\midrule", "Booktabs mid"),
        Triple("\\bottomrule", "\\bottomrule", "Booktabs bottom"),
        Triple("\\item ", "\\item", "List item")
    )

    private val mathEnvs = listOf("equation", "equation*", "align", "align*", "gather", "gather*", "multline", "multline*")

    fun extractDocumentMacros(text: String): Map<String, String> {
        val macros = mutableMapOf<String, String>()
        val preamble = if (text.contains("\\begin{document}")) text.substringBefore("\\begin{document}") else text.take(2500)
        val ncRe = Regex("""\\(?:re|provide)?newcommand\*?\s*\{?(\\[a-zA-Z]+)\}?\s*(?:\[\s*\d+\s*\])?\s*\{""")
        for (m in ncRe.findAll(preamble)) {
            val bal = extractBalancedBraces(preamble, m.range.last)
            if (bal != null) macros[m.groupValues[1]] = bal
        }
        val dmoRe = Regex("""\\DeclareMathOperator(\*?)\s*\{(\\[a-zA-Z]+)\}\s*\{([^}]+)\}""")
        for (m in dmoRe.findAll(preamble)) {
            val op = if (m.groupValues[1] == "*") "\\operatorname*" else "\\operatorname"
            macros[m.groupValues[2]] = "$op{${m.groupValues[3]}}"
        }
        return macros
    }

    private fun extractBalancedBraces(s: String, startIdx: Int): String? {
        if (startIdx < 0 || startIdx >= s.length || s[startIdx] != '{') return null
        var depth = 0
        var i = startIdx
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) { i += 2; continue }
            if (s[i] == '{') depth++
            else if (s[i] == '}') {
                depth--
                if (depth == 0) return s.substring(startIdx + 1, i)
            }
            i++
        }
        return null
    }

    /**
     * 100% linear non-recursive O(N) math span extractor (zero regex recursion / zero StackOverflowError).
     */
    fun extractActiveMathSpan(text: String, cursor: Int): ActiveMathSpan? {
        if (text.isEmpty() || cursor < 0 || cursor > text.length) return null

        // 1. Check display environments near cursor
        for (env in mathEnvs) {
            val openTag = "\\begin{$env}"
            val closeTag = "\\end{$env}"
            var searchPos = 0
            while (searchPos < text.length) {
                val start = text.indexOf(openTag, searchPos)
                if (start == -1 || start > cursor) break
                val end = text.indexOf(closeTag, start + openTag.length)
                if (end == -1) break
                val fullEnd = end + closeTag.length
                if (cursor in start..fullEnd) {
                    val inner = text.substring(start + openTag.length, end)
                        .replace(Regex("""\\label\{[^}]*\}"""), "")
                        .replace(Regex("""\\(?:nonumber|notag)\b"""), "")
                    val base = env.removeSuffix("*")
                    val expr = if (base == "equation") inner else "\\begin{${base}*}\n$inner\n\\end{${base}*}"
                    return ActiveMathSpan(expr, true, start, fullEnd)
                }
                searchPos = fullEnd
            }
        }

        // 2. Check \[ ... \]
        run {
            var pos = 0
            while (pos < text.length) {
                val s = text.indexOf("\\[", pos)
                if (s == -1 || s > cursor) break
                val e = text.indexOf("\\]", s + 2)
                if (e == -1) break
                if (cursor in s..(e + 2)) {
                    return ActiveMathSpan(text.substring(s + 2, e), true, s, e + 2)
                }
                pos = e + 2
            }
        }

        // 3. Check $$ ... $$
        run {
            var pos = 0
            while (pos < text.length) {
                val s = text.indexOf("$$", pos)
                if (s == -1 || s > cursor) break
                val e = text.indexOf("$$", s + 2)
                if (e == -1) break
                if (cursor in s..(e + 2)) {
                    return ActiveMathSpan(text.substring(s + 2, e), true, s, e + 2)
                }
                pos = e + 2
            }
        }

        // 4. Check inline $ ... $
        var i = 0
        val len = text.length
        while (i < len && i <= cursor) {
            if (text[i] == '$' && (i == 0 || text[i - 1] != '\\')) {
                if (i + 1 < len && text[i + 1] == '$') {
                    val end = text.indexOf("$$", i + 2)
                    i = if (end == -1) len else end + 2
                    continue
                }
                var j = i + 1
                while (j < len) {
                    if (text[j] == '$' && text[j - 1] != '\\') break
                    if (text[j] == '\n' && j + 1 < len && text[j + 1] == '\n') {
                        j = -1
                        break
                    }
                    j++
                }
                if (j > i && j < len) {
                    if (cursor in i..(j + 1)) {
                        return ActiveMathSpan(text.substring(i + 1, j), false, i, j + 1)
                    }
                    i = j + 1
                    continue
                }
            }
            i++
        }
        return null
    }

    fun findMatchingBrace(text: String, cursor: Int): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        val safeCursor = cursor.coerceIn(0, text.length)
        val checkIdx = when {
            safeCursor > 0 && (text[safeCursor - 1] == '{' || text[safeCursor - 1] == '}') -> safeCursor - 1
            safeCursor < text.length && (text[safeCursor] == '{' || text[safeCursor] == '}') -> safeCursor
            else -> {
                var depth = 0
                var openPos = -1
                val limitBack = max(0, safeCursor - 4000)
                for (i in min(safeCursor - 1, text.length - 1) downTo limitBack) {
                    if (i > 0 && text[i - 1] == '\\') continue
                    if (text[i] == '}') depth++
                    else if (text[i] == '{') {
                        if (depth == 0) { openPos = i; break }
                        depth--
                    }
                }
                if (openPos == -1) return null
                var d2 = 0
                val limitFwd = min(text.length, openPos + 4000)
                for (j in openPos until limitFwd) {
                    if (j > 0 && text[j - 1] == '\\') continue
                    if (text[j] == '{') d2++
                    else if (text[j] == '}') {
                        d2--
                        if (d2 == 0) return openPos to j
                    }
                }
                return null
            }
        }
        if (text[checkIdx] == '{') {
            var depth = 0
            val limitFwd = min(text.length, checkIdx + 4000)
            for (j in checkIdx until limitFwd) {
                if (j > 0 && text[j - 1] == '\\') continue
                if (text[j] == '{') depth++
                else if (text[j] == '}') {
                    depth--
                    if (depth == 0) return checkIdx to j
                }
            }
        } else if (text[checkIdx] == '}') {
            var depth = 0
            val limitBack = max(0, checkIdx - 4000)
            for (j in checkIdx downTo limitBack) {
                if (j > 0 && text[j - 1] == '\\') continue
                if (text[j] == '}') depth++
                else if (text[j] == '{') {
                    depth--
                    if (depth == 0) return j to checkIdx
                }
            }
        }
        return null
    }

    fun parseOutline(text: String): List<OutlineNode> {
        val nodes = mutableListOf<OutlineNode>()
        val lines = text.split("\n")
        var offset = 0
        val secRe = Regex("""\\(part|chapter|section|subsection|subsubsection)\*?\{""")
        val mdRe = Regex("""^(#{1,3})\s+(.+)$""")
        val figRe = Regex("""\\caption\{([^}]+)\}""")
        val todoRe = Regex("""%\s*TODO:?\s*(.+)""", RegexOption.IGNORE_CASE)
        val hasDoc = text.contains("\\begin{document}")

        for ((idx, line) in lines.withIndex()) {
            val lineNum = idx + 1
            secRe.find(line)?.let { m ->
                val title = extractBalancedBraces(line, m.range.last)?.trim() ?: ""
                if (title.isNotEmpty()) {
                    val lvl = when (m.groupValues[1]) {
                        "part", "chapter" -> 0
                        "section" -> 1
                        "subsection" -> 2
                        else -> 3
                    }
                    nodes.add(OutlineNode(title, lvl, lineNum, offset, "section"))
                }
            }
            if (!hasDoc) {
                mdRe.find(line)?.let { m ->
                    nodes.add(OutlineNode(m.groupValues[2].trim(), m.groupValues[1].length, lineNum, offset, "section"))
                }
            }
            figRe.find(line)?.let { m ->
                nodes.add(OutlineNode(m.groupValues[1].trim(), 2, lineNum, offset, "figure"))
            }
            todoRe.find(line)?.let { m ->
                nodes.add(OutlineNode("TODO: ${m.groupValues[1].trim()}", 2, lineNum, offset, "todo"))
            }
            offset += line.length + 1
        }
        return nodes
    }

    fun extractLabels(text: String): List<LabelRef> {
        val list = mutableListOf<LabelRef>()
        val lines = text.split("\n")
        val re = Regex("""\\label\{([^}]+)\}""")
        for ((idx, line) in lines.withIndex()) {
            for (m in re.findAll(line)) {
                val prev = if (idx > 0) lines[idx - 1].trim().take(48) else line.trim().take(48)
                list.add(LabelRef(m.groupValues[1].trim(), prev, idx + 1))
            }
        }
        return list
    }

    fun parseBibEntries(bibText: String): List<BibEntry> {
        if (bibText.isBlank()) return emptyList()
        val res = mutableListOf<BibEntry>()
        val headRe = Regex("""@\w+\s*\{\s*([^,\s]+)\s*,""")
        var search = 0
        while (search < bibText.length) {
            val m = headRe.find(bibText, search) ?: break
            val key = m.groupValues[1].trim()
            val openBrace = bibText.indexOf('{', m.range.first)
            val block = extractBalancedBraces(bibText, openBrace)
            if (block != null) {
                fun field(name: String): String {
                    val fr = Regex("""$name\s*=\s*(?:\{([^}]*)\}|"([^"]*)"|(\d+))""", RegexOption.IGNORE_CASE)
                    val fm = fr.find(block) ?: return ""
                    return (fm.groupValues[1].ifEmpty { fm.groupValues[2].ifEmpty { fm.groupValues[3] } }).trim()
                }
                res.add(BibEntry(key, field("author"), field("title"), field("year")))
                search = openBrace + block.length + 2
            } else {
                search = m.range.last + 1
            }
        }
        return res
    }

    fun analyzeDiagnostics(text: String): List<DiagnosticItem> {
        val issues = mutableListOf<DiagnosticItem>()
        val lineStarts = mutableListOf(0)
        for (i in text.indices) if (text[i] == '\n') lineStarts.add(i + 1)

        fun lineOf(offset: Int): Int {
            var lo = 0
            var hi = lineStarts.lastIndex
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (lineStarts[mid] <= offset) lo = mid + 1 else hi = mid - 1
            }
            return max(1, hi + 1)
        }

        val braceStack = ArrayDeque<Int>()
        var inComment = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\n') { inComment = false; i++; continue }
            if (inComment) { i++; continue }
            if (c == '\\' && i + 1 < text.length) { i += 2; continue }
            if (c == '%') { inComment = true; i++; continue }
            if (c == '{') braceStack.addLast(i)
            else if (c == '}') {
                if (braceStack.isEmpty()) {
                    issues.add(
                        DiagnosticItem(
                            line = lineOf(i),
                            startOffset = i,
                            endOffset = i + 1,
                            message = "Stray closing brace '}' with no matching '{'.",
                            quickFixLabel = "Remove '}'",
                            quickFixInsert = "",
                            quickFixReplaceStart = i,
                            quickFixReplaceEnd = i + 1
                        )
                    )
                } else {
                    braceStack.removeLast()
                }
            }
            i++
        }
        while (braceStack.isNotEmpty() && issues.size < 25) {
            val pos = braceStack.removeLast()
            issues.add(
                DiagnosticItem(
                    line = lineOf(pos),
                    startOffset = pos,
                    endOffset = pos + 1,
                    message = "Unclosed '{' opened on line ${lineOf(pos)}.",
                    quickFixLabel = "Close '}'",
                    quickFixInsert = "}",
                    quickFixReplaceStart = text.length,
                    quickFixReplaceEnd = text.length
                )
            )
        }

        val envStack = ArrayDeque<Triple<String, Int, Int>>()
        val envTokenRe = Regex("""\\(begin|end)\{([^}]+)\}""")
        for (m in envTokenRe.findAll(text)) {
            if (issues.size >= 25) break
            val kind = m.groupValues[1]
            val name = m.groupValues[2]
            if (kind == "begin") {
                envStack.addLast(Triple(name, m.range.first, m.range.last + 1))
            } else {
                if (envStack.isEmpty()) {
                    issues.add(
                        DiagnosticItem(
                            line = lineOf(m.range.first),
                            startOffset = m.range.first,
                            endOffset = m.range.last + 1,
                            message = "Unexpected \\end{$name} without matching \\begin{$name}."
                        )
                    )
                } else {
                    val top = envStack.removeLast()
                    if (top.first != name) {
                        issues.add(
                            DiagnosticItem(
                                line = lineOf(m.range.first),
                                startOffset = m.range.first,
                                endOffset = m.range.last + 1,
                                message = "Expected \\end{${top.first}} to close line ${lineOf(top.second)}, found \\end{$name}.",
                                quickFixLabel = "Fix to \\end{${top.first}}",
                                quickFixInsert = "\\end{${top.first}}",
                                quickFixReplaceStart = m.range.first,
                                quickFixReplaceEnd = m.range.last + 1
                            )
                        )
                    }
                }
            }
        }
        while (envStack.isNotEmpty() && issues.size < 25) {
            val top = envStack.removeLast()
            issues.add(
                DiagnosticItem(
                    line = lineOf(top.second),
                    startOffset = top.second,
                    endOffset = top.third,
                    message = "Unclosed \\begin{${top.first}} opened on line ${lineOf(top.second)}.",
                    quickFixLabel = "Insert \\end{${top.first}}",
                    quickFixInsert = "\n\\end{${top.first}}",
                    quickFixReplaceStart = text.length,
                    quickFixReplaceEnd = text.length
                )
            )
        }

        var dollarCount = 0
        var lastDollarPos = 0
        var idx = 0
        var cmt = false
        while (idx < text.length) {
            val ch = text[idx]
            if (ch == '\n') { cmt = false; idx++; continue }
            if (cmt) { idx++; continue }
            if (ch == '\\' && idx + 1 < text.length) { idx += 2; continue }
            if (ch == '%') { cmt = true; idx++; continue }
            if (ch == '$') {
                if (idx + 1 < text.length && text[idx + 1] == '$') { idx += 2; continue }
                dollarCount++
                lastDollarPos = idx
            }
            idx++
        }
        if (dollarCount % 2 != 0 && issues.size < 25) {
            issues.add(
                DiagnosticItem(
                    line = lineOf(lastDollarPos),
                    startOffset = lastDollarPos,
                    endOffset = lastDollarPos + 1,
                    message = "Unclosed inline math delimiter '$' on line ${lineOf(lastDollarPos)}.",
                    quickFixLabel = "Close '$'",
                    quickFixInsert = "$",
                    quickFixReplaceStart = min(text.length, lastDollarPos + 1),
                    quickFixReplaceEnd = min(text.length, lastDollarPos + 1)
                )
            )
        }

        return issues.take(25)
    }

    fun getContextualCompletions(
        text: String,
        cursor: Int,
        labels: List<LabelRef>,
        bibEntries: List<BibEntry>,
        userSnippets: List<UserSnippet>
    ): List<CompletionSuggestion> {
        if (cursor <= 0 || cursor > text.length) return emptyList()
        val before = text.substring(max(0, cursor - 40), cursor)

        val refMatch = Regex("""\\(?:eq)?ref\{([^}]*)$""").find(before)
        if (refMatch != null) {
            val prefix = refMatch.groupValues[1].lowercase()
            return labels.filter { it.key.lowercase().contains(prefix) }.take(12).map { lbl ->
                CompletionSuggestion(
                    display = lbl.key,
                    insertText = lbl.key + "}",
                    detail = "L${lbl.line}: ${lbl.context.take(24)}",
                    replaceLength = prefix.length
                )
            }
        }

        val citeMatch = Regex("""\\cite[pt]?\{([^}]*)$""").find(before)
        if (citeMatch != null) {
            val prefix = citeMatch.groupValues[1].substringAfterLast(",").trim().lowercase()
            return bibEntries.filter {
                it.key.lowercase().contains(prefix) ||
                    it.author.lowercase().contains(prefix) ||
                    it.title.lowercase().contains(prefix)
            }.take(12).map { b ->
                CompletionSuggestion(
                    display = b.key,
                    insertText = b.key + "}",
                    detail = "${b.author.take(18)} (${b.year})",
                    replaceLength = prefix.length
                )
            }
        }

        val cmdMatch = Regex("""(\\[a-zA-Z]*)$""").find(before)
        if (cmdMatch != null) {
            val typed = cmdMatch.groupValues[1]
            if (typed.length == 1) {
                val window = text.substring(max(0, cursor - 400), cursor)
                val inTabular = window.lastIndexOf("\\begin{tabular}") > window.lastIndexOf("\\end{tabular}")
                val inList = max(window.lastIndexOf("\\begin{itemize}"), window.lastIndexOf("\\begin{enumerate}")) >
                    max(window.lastIndexOf("\\end{itemize}"), window.lastIndexOf("\\end{enumerate}"))
                val priority = when {
                    inTabular -> listOf("\\hline", "\\toprule", "\\midrule", "\\bottomrule", "\\textbf", "\\frac")
                    inList -> listOf("\\item", "\\textbf", "\\textit", "\\emph", "\\frac", "\\begin{align}")
                    else -> listOf("\\frac", "\\sum", "\\int", "\\sqrt", "\\alpha", "\\beta", "\\begin{align}", "\\left(", "\\text", "\\section")
                }
                val ranked = commonCommands.sortedBy { c ->
                    val idx = priority.indexOf(c.second)
                    if (idx == -1) 999 else idx
                }
                return ranked.take(14).map { c ->
                    CompletionSuggestion(c.second, c.first, c.third, typed.length)
                }
            }

            val lower = typed.lowercase()
            val results = mutableListOf<CompletionSuggestion>()
            userSnippets.filter { it.trigger.lowercase().startsWith(lower) }.forEach { s ->
                results.add(CompletionSuggestion(s.trigger, s.body, s.title, typed.length))
            }
            commonCommands.filter { it.second.lowercase().startsWith(lower) || it.second.lowercase().contains(lower.drop(1)) }
                .sortedBy { if (it.second.lowercase().startsWith(lower)) 0 else 1 }
                .forEach { c ->
                    if (results.none { it.display == c.second }) {
                        results.add(CompletionSuggestion(c.second, c.first, c.third, typed.length))
                    }
                }
            return results.take(14)
        }

        return emptyList()
    }

    fun computeMetrics(text: String): DocumentMetrics {
        val lines = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
        // Non-recursive linear equation count
        var equations = 0
        var i = 0
        val len = text.length
        while (i < len) {
            if (text[i] == '\\' && i + 1 < len) {
                if (text[i + 1] == '[') {
                    val e = text.indexOf("\\]", i + 2)
                    if (e != -1) { equations++; i = e + 2; continue }
                } else if (text.startsWith("\\begin{equation", i) || text.startsWith("\\begin{align", i) || text.startsWith("\\begin{gather", i)) {
                    equations++
                }
                i += 2
                continue
            }
            if (text[i] == '$') {
                if (i + 1 < len && text[i + 1] == '$') {
                    val e = text.indexOf("$$", i + 2)
                    if (e != -1) { equations++; i = e + 2; continue }
                } else {
                    val e = text.indexOf('$', i + 1)
                    if (e != -1 && e - i < 400) { equations++; i = e + 1; continue }
                }
            }
            i++
        }
        val prose = text
            .replace(Regex("%.*"), "")
            .replace(Regex("""\\begin\{[^}]+\}|\\end\{[^}]+\}"""), " ")
            .replace(Regex("""\\[a-zA-Z]+\*?"""), " ")
            .replace(Regex("""[{}\[\]$\\^_&]"""), " ")
            .trim()
        val words = if (prose.isEmpty()) 0 else prose.split(Regex("\\s+")).count { it.any { ch -> ch.isLetter() } }
        val readMin = max(1, (words + 180) / 200)
        val estPages = max(1, (words + equations * 25 + 320) / 420)
        return DocumentMetrics(words, text.length, equations, lines, readMin, estPages)
    }

    fun computeLineDiff(oldText: String, newText: String): List<DiffLine> {
        val a = oldText.split("\n")
        val b = newText.split("\n")
        val n = min(a.size, 300)
        val m = min(b.size, 300)
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else max(dp[i + 1][j], dp[i][j + 1])
            }
        }
        val out = mutableListOf<DiffLine>()
        var i = 0
        var j = 0
        while (i < n && j < m) {
            when {
                a[i] == b[j] -> { out.add(DiffLine(' ', a[i])); i++; j++ }
                dp[i + 1][j] >= dp[i][j + 1] -> { out.add(DiffLine('-', a[i])); i++ }
                else -> { out.add(DiffLine('+', b[j])); j++ }
            }
        }
        while (i < n) { out.add(DiffLine('-', a[i])); i++ }
        while (j < m) { out.add(DiffLine('+', b[j])); j++ }
        return out
    }
}
