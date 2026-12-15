package com.vellum.latex.data

enum class ViewMode {
    FOCUS,
    SPLIT,
    PROOF
}

enum class PaperTheme {
    WHITE,
    IVORY,
    DARK
}

enum class PaperSize(val label: String, val widthMils: Int, val heightMils: Int) {
    A4("A4", 8268, 11693),
    LETTER("US Letter", 8500, 11000),
    A5("A5", 5827, 8268),
    SLIDE_16_9("16:9 Slides", 13333, 7500)
}

enum class PrintFontFamily(val label: String) {
    LATIN_MODERN("Latin Modern"),
    STIX("STIX Two"),
    LIBERTINUS("Libertinus"),
    SANS("Clean Sans")
}

enum class EditorFontChoice(val label: String) {
    PROSE_SERIF("Editorial Serif"),
    HUMANIST_SANS("Humanist Sans"),
    CLEAN_MONO("Monospace")
}

enum class BibStyle(val label: String, val key: String) {
    IEEE("IEEE [1]", "ieee"),
    APA("APA (Author, Year)", "apa"),
    ALPHA("Alpha [Knu84]", "alpha")
}

enum class LibraryFilter(val label: String) {
    ALL("All"),
    PROJECTS("Projects"),
    PINNED("Pinned"),
    TRASH("Trash")
}

data class VellumDocument(
    val id: String,
    val title: String,
    val isProject: Boolean = false,
    val isPinned: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAt: Long = 0L,
    val tags: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val wordCount: Int = 0,
    val previewSnippet: String = "",
    val activeFileName: String = "main.tex"
)

data class DocumentSnapshot(
    val id: String,
    val label: String,
    val timestamp: Long,
    val fileName: String,
    val content: String
)

data class UserSnippet(
    val id: String,
    val trigger: String,
    val title: String,
    val body: String,
    val isMacro: Boolean = false,
    val macroExpansion: String = ""
)

data class ExportConfig(
    val paperSize: PaperSize = PaperSize.A4,
    val marginMm: Int = 22,
    val fontFamily: PrintFontFamily = PrintFontFamily.LATIN_MODERN,
    val fontSizePt: Int = 11,
    val columns: Int = 0, // 0 = auto from document, 1 = single, 2 = two-col
    val bibStyle: BibStyle = BibStyle.IEEE,
    val paperTheme: PaperTheme = PaperTheme.WHITE,
    val showPageNumbers: Boolean = true,
    val runningHeader: String = ""
)

data class DiagnosticItem(
    val line: Int,
    val startOffset: Int,
    val endOffset: Int,
    val message: String,
    val severity: String = "warning",
    val quickFixLabel: String? = null,
    val quickFixInsert: String? = null,
    val quickFixReplaceStart: Int = -1,
    val quickFixReplaceEnd: Int = -1
)

data class OutlineNode(
    val title: String,
    val level: Int,
    val line: Int,
    val offset: Int,
    val kind: String // "section", "figure", "table", "todo"
)

data class LabelRef(
    val key: String,
    val context: String,
    val line: Int
)

data class BibEntry(
    val key: String,
    val author: String,
    val title: String,
    val year: String
)

data class ActiveMathSpan(
    val rawMath: String,
    val displayMode: Boolean,
    val startOffset: Int,
    val endOffset: Int
)

data class DocumentMetrics(
    val proseWords: Int,
    val totalChars: Int,
    val equations: Int,
    val lines: Int,
    val readingMinutes: Int,
    val estimatedPages: Int
)

data class LatexTemplate(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: String,
    val isProject: Boolean,
    val mainTex: String,
    val bibTex: String = ""
)
