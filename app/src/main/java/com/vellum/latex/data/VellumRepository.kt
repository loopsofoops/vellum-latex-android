package com.vellum.latex.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class VellumRepository(private val context: Context) {

    private val rootDir = File(context.filesDir, "vellum_workspace").apply { mkdirs() }
    private val docsDir = File(rootDir, "docs").apply { mkdirs() }
    private val indexFile = File(rootDir, "index.json")
    private val snippetsFile = File(rootDir, "snippets.json")
    private val prefs = context.getSharedPreferences("vellum_prefs", Context.MODE_PRIVATE)

    init {
        ensureSeeded()
        purgeExpiredTrash()
    }

    private fun tex(raw: String): String = raw.trimIndent().replace('§', '$')

    fun getDarkModePref(): Int = prefs.getInt("theme_mode", 0)
    fun setDarkModePref(mode: Int) = prefs.edit().putInt("theme_mode", mode).apply()

    fun getEditorFontPref(): EditorFontChoice {
        val name = prefs.getString("editor_font", EditorFontChoice.PROSE_SERIF.name)
        return EditorFontChoice.entries.firstOrNull { it.name == name } ?: EditorFontChoice.PROSE_SERIF
    }

    fun setEditorFontPref(choice: EditorFontChoice) = prefs.edit().putString("editor_font", choice.name).apply()

    fun getShowLineNumbersPref(): Boolean = prefs.getBoolean("show_line_numbers", false)
    fun setShowLineNumbersPref(show: Boolean) = prefs.edit().putBoolean("show_line_numbers", show).apply()

    fun getHapticsEnabledPref(): Boolean = prefs.getBoolean("haptics_enabled", true)
    fun setHapticsEnabledPref(enabled: Boolean) = prefs.edit().putBoolean("haptics_enabled", enabled).apply()

    fun getDocDir(docId: String): File = File(docsDir, docId).apply { mkdirs() }
    fun getFiguresDir(docId: String): File = File(getDocDir(docId), "figures").apply { mkdirs() }
    fun getSnapshotsDir(docId: String): File = File(getDocDir(docId), ".snapshots").apply { mkdirs() }

    private fun atomicWrite(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, target.name + ".tmp")
        FileOutputStream(tmp).use { fos ->
            fos.write(text.toByteArray(Charsets.UTF_8))
            fos.fd.sync()
        }
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    private fun ensureSeeded() {
        val templates = builtInTemplates()
        if (!indexFile.exists()) {
            val stress = templates.first { it.id == "stress_test" }
            val quick = templates.first { it.id == "quick_note" }
            val paper = templates.first { it.id == "academic_paper" }

            val dStress = createDocument(stress.name, stress.mainTex, isProject = true, bibContent = stress.bibTex, tags = listOf("Stress Test"))
            val dQuick = createDocument("Spectral Calculus Notes", quick.mainTex, isProject = false, tags = listOf("Notes"))
            val dPaper = createDocument("Variational Methods Paper", paper.mainTex, isProject = true, bibContent = paper.bibTex, tags = listOf("Paper"))

            updateDocumentMeta(dStress.copy(isPinned = true))
            updateDocumentMeta(dQuick.copy(isPinned = true))
            updateDocumentMeta(dPaper)
            prefs.edit().putBoolean("v2_stress_seeded", true).apply()
        } else if (!prefs.getBoolean("v2_stress_seeded", false)) {
            val stress = templates.first { it.id == "stress_test" }
            val dStress = createDocument(stress.name, stress.mainTex, isProject = true, bibContent = stress.bibTex, tags = listOf("Stress Test"))
            updateDocumentMeta(dStress.copy(isPinned = true))
            prefs.edit().putBoolean("v2_stress_seeded", true).apply()
        }

        if (!snippetsFile.exists()) {
            val defaults = listOf(
                UserSnippet("s1", "\\R", "Real Numbers", "\\mathbb{R}", isMacro = true, macroExpansion = "\\mathbb{R}"),
                UserSnippet("s2", "\\E", "Expectation", "\\mathbb{E}", isMacro = true, macroExpansion = "\\mathbb{E}"),
                UserSnippet("s3", "\\pd", "Partial Derivative", "\\frac{\\partial •}{\\partial •}", isMacro = false),
                UserSnippet("s4", "\\align", "Align Environment", "\\begin{align}\n  • &= • \\\\\n  &= •\n\\end{align}", isMacro = false),
                UserSnippet("s5", "\\thm", "Theorem Block", "\\begin{theorem}[•]\n  •\n\\end{theorem}", isMacro = false),
                UserSnippet("s6", "\\cases", "Piecewise Function", "\\begin{cases}\n  • & \\text{if } • \\\\\n  • & \\text{otherwise}\n\\end{cases}", isMacro = false),
                UserSnippet("s7", "\\box", "Callout Box", "\\begin{tcolorbox}[title=•]\n  •\n\\end{tcolorbox}", isMacro = false)
            )
            saveSnippets(defaults)
        }
    }

    private fun purgeExpiredTrash() {
        val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L
        val now = System.currentTimeMillis()
        val all = loadAllDocuments()
        var changed = false
        val kept = mutableListOf<VellumDocument>()
        for (doc in all) {
            if (doc.isTrashed && doc.trashedAt > 0 && (now - doc.trashedAt) > thirtyDaysMs) {
                getDocDir(doc.id).deleteRecursively()
                changed = true
            } else {
                kept.add(doc)
            }
        }
        if (changed) saveIndex(kept)
    }

    fun loadAllDocuments(): List<VellumDocument> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            val list = mutableListOf<VellumDocument>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val tagsArr = o.optJSONArray("tags") ?: JSONArray()
                val tags = (0 until tagsArr.length()).map { tagsArr.getString(it) }
                list.add(
                    VellumDocument(
                        id = o.getString("id"),
                        title = o.optString("title", "Untitled"),
                        isProject = o.optBoolean("isProject", false),
                        isPinned = o.optBoolean("isPinned", false),
                        isTrashed = o.optBoolean("isTrashed", false),
                        trashedAt = o.optLong("trashedAt", 0L),
                        tags = tags,
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
                        wordCount = o.optInt("wordCount", 0),
                        previewSnippet = o.optString("previewSnippet", ""),
                        activeFileName = o.optString("activeFileName", "main.tex")
                    )
                )
            }
            list.sortedWith(compareByDescending<VellumDocument> { it.isPinned }.thenByDescending { it.updatedAt })
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun saveIndex(docs: List<VellumDocument>) {
        val arr = JSONArray()
        docs.forEach { d ->
            val o = JSONObject()
            o.put("id", d.id)
            o.put("title", d.title)
            o.put("isProject", d.isProject)
            o.put("isPinned", d.isPinned)
            o.put("isTrashed", d.isTrashed)
            o.put("trashedAt", d.trashedAt)
            o.put("tags", JSONArray(d.tags))
            o.put("createdAt", d.createdAt)
            o.put("updatedAt", d.updatedAt)
            o.put("wordCount", d.wordCount)
            o.put("previewSnippet", d.previewSnippet)
            o.put("activeFileName", d.activeFileName)
            arr.put(o)
        }
        atomicWrite(indexFile, arr.toString(2))
    }

    fun createDocument(
        title: String,
        initialContent: String,
        isProject: Boolean = false,
        bibContent: String = "",
        tags: List<String> = emptyList()
    ): VellumDocument {
        val id = UUID.randomUUID().toString().take(12)
        val now = System.currentTimeMillis()
        val docDir = getDocDir(id)
        atomicWrite(File(docDir, "main.tex"), initialContent)
        // Only create references.bib if explicitly provided (never forced on Blank Projects!)
        if (bibContent.isNotBlank()) {
            atomicWrite(File(docDir, "references.bib"), bibContent)
        }
        val doc = VellumDocument(
            id = id,
            title = title.ifBlank { "Untitled Document" },
            isProject = isProject,
            tags = tags,
            createdAt = now,
            updatedAt = now,
            wordCount = countRoughWords(initialContent),
            previewSnippet = buildSnippet(initialContent),
            activeFileName = "main.tex"
        )
        val all = loadAllDocuments().toMutableList()
        all.add(0, doc)
        saveIndex(all)
        if (initialContent.isNotBlank()) {
            saveSnapshot(id, "Initial Version", "main.tex", initialContent)
        }
        return doc
    }

    fun updateDocumentMeta(updated: VellumDocument) {
        val all = loadAllDocuments().map { if (it.id == updated.id) updated else it }
        saveIndex(all)
    }

    fun moveToTrash(docId: String) {
        val all = loadAllDocuments().map {
            if (it.id == docId) it.copy(isTrashed = true, isPinned = false, trashedAt = System.currentTimeMillis()) else it
        }
        saveIndex(all)
    }

    fun restoreFromTrash(docId: String) {
        val all = loadAllDocuments().map {
            if (it.id == docId) it.copy(isTrashed = false, trashedAt = 0L) else it
        }
        saveIndex(all)
    }

    fun deletePermanently(docId: String) {
        getDocDir(docId).deleteRecursively()
        val all = loadAllDocuments().filterNot { it.id == docId }
        saveIndex(all)
    }

    fun listProjectFiles(docId: String): List<String> {
        val dir = getDocDir(docId)
        val files = dir.listFiles()?.filter { it.isFile && !it.name.startsWith(".") && !it.name.endsWith(".tmp") }
            ?.map { it.name }
            ?.sortedWith(compareBy<String> { it != "main.tex" }.thenBy { it })
            ?: listOf("main.tex")
        return files.ifEmpty { listOf("main.tex") }
    }

    fun readFile(docId: String, fileName: String = "main.tex"): String {
        val f = File(getDocDir(docId), fileName)
        return if (f.exists()) f.readText(Charsets.UTF_8) else ""
    }

    fun writeFile(docId: String, fileName: String, content: String) {
        atomicWrite(File(getDocDir(docId), fileName), content)
        val all = loadAllDocuments().map { d ->
            if (d.id == docId) {
                d.copy(
                    updatedAt = System.currentTimeMillis(),
                    wordCount = if (fileName == "main.tex") countRoughWords(content) else d.wordCount,
                    previewSnippet = if (fileName == "main.tex") buildSnippet(content) else d.previewSnippet,
                    activeFileName = fileName
                )
            } else d
        }
        saveIndex(all)
    }

    fun createProjectSubFile(docId: String, fileName: String, initialContent: String = ""): Boolean {
        val safe = fileName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (safe.isBlank()) return false
        val target = File(getDocDir(docId), safe)
        if (!target.exists()) {
            atomicWrite(target, initialContent)
        }
        val all = loadAllDocuments().map {
            if (it.id == docId) it.copy(isProject = true, updatedAt = System.currentTimeMillis()) else it
        }
        saveIndex(all)
        return true
    }

    fun deleteProjectSubFile(docId: String, fileName: String): Boolean {
        if (fileName == "main.tex") return false
        val target = File(getDocDir(docId), fileName)
        val deleted = target.exists() && target.delete()
        if (deleted) {
            val all = loadAllDocuments().map {
                if (it.id == docId) it.copy(activeFileName = "main.tex", updatedAt = System.currentTimeMillis()) else it
            }
            saveIndex(all)
        }
        return deleted
    }

    fun readAllSubTexFiles(docId: String): Map<String, String> {
        val dir = getDocDir(docId)
        val map = mutableMapOf<String, String>()
        dir.listFiles()?.forEach { f ->
            if (f.isFile && (f.name.endsWith(".tex") || f.name.endsWith(".sty")) && f.name != "main.tex") {
                map[f.name] = f.readText(Charsets.UTF_8)
            }
        }
        return map
    }

    fun readBibContent(docId: String): String {
        val f = File(getDocDir(docId), "references.bib")
        return if (f.exists()) f.readText(Charsets.UTF_8) else ""
    }

    fun saveImportedImage(docId: String, inputStream: InputStream, suggestedName: String): String {
        val cleanName = suggestedName.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "fig_${System.currentTimeMillis()}.png" }
        val target = File(getFiguresDir(docId), cleanName)
        FileOutputStream(target).use { out -> inputStream.copyTo(out) }
        return "figures/$cleanName"
    }

    fun listFigures(docId: String): List<String> {
        return getFiguresDir(docId).listFiles()?.filter { it.isFile }?.map { "figures/${it.name}" } ?: emptyList()
    }

    fun searchDocuments(query: String, filter: LibraryFilter): List<VellumDocument> {
        val q = query.trim().lowercase()
        val base = loadAllDocuments().filter { doc ->
            when (filter) {
                LibraryFilter.ALL -> !doc.isTrashed
                LibraryFilter.PROJECTS -> !doc.isTrashed && doc.isProject
                LibraryFilter.PINNED -> !doc.isTrashed && doc.isPinned
                LibraryFilter.TRASH -> doc.isTrashed
            }
        }
        if (q.isEmpty()) return base
        return base.filter { doc ->
            try {
                doc.title.lowercase().contains(q) ||
                    doc.tags.any { it.lowercase().contains(q) } ||
                    doc.previewSnippet.lowercase().contains(q) ||
                    readFile(doc.id, "main.tex").lowercase().contains(q)
            } catch (_: Exception) {
                false
            }
        }
    }

    fun saveSnapshot(docId: String, label: String, fileName: String, content: String): DocumentSnapshot {
        val snapId = UUID.randomUUID().toString().take(8)
        val ts = System.currentTimeMillis()
        val obj = JSONObject().apply {
            put("id", snapId)
            put("label", label)
            put("timestamp", ts)
            put("fileName", fileName)
            put("content", content)
        }
        atomicWrite(File(getSnapshotsDir(docId), "${ts}_$snapId.json"), obj.toString())
        val allSnaps = getSnapshotsDir(docId).listFiles()?.sortedByDescending { it.name } ?: emptyList()
        if (allSnaps.size > 30) {
            allSnaps.drop(30).forEach { it.delete() }
        }
        return DocumentSnapshot(snapId, label, ts, fileName, content)
    }

    fun loadSnapshots(docId: String): List<DocumentSnapshot> {
        return getSnapshotsDir(docId).listFiles()?.sortedByDescending { it.name }?.mapNotNull { f ->
            try {
                val o = JSONObject(f.readText(Charsets.UTF_8))
                DocumentSnapshot(
                    id = o.getString("id"),
                    label = o.optString("label", "Snapshot"),
                    timestamp = o.optLong("timestamp", 0L),
                    fileName = o.optString("fileName", "main.tex"),
                    content = o.optString("content", "")
                )
            } catch (e: Exception) {
                null
            }
        } ?: emptyList()
    }

    fun loadSnippets(): List<UserSnippet> {
        if (!snippetsFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(snippetsFile.readText(Charsets.UTF_8))
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                UserSnippet(
                    id = o.getString("id"),
                    trigger = o.getString("trigger"),
                    title = o.getString("title"),
                    body = o.getString("body"),
                    isMacro = o.optBoolean("isMacro", false),
                    macroExpansion = o.optString("macroExpansion", "")
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveSnippets(list: List<UserSnippet>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("trigger", s.trigger)
                put("title", s.title)
                put("body", s.body)
                put("isMacro", s.isMacro)
                put("macroExpansion", s.macroExpansion)
            })
        }
        atomicWrite(snippetsFile, arr.toString(2))
    }

    fun getUserMacroMap(): Map<String, String> {
        val map = mutableMapOf<String, String>()
        loadSnippets().filter { it.isMacro && it.trigger.startsWith("\\") && it.macroExpansion.isNotBlank() }
            .forEach { map[it.trigger] = it.macroExpansion }
        return map
    }

    fun exportProjectZip(docId: String, outputFile: File): File {
        val dir = getDocDir(docId)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            fun addRec(file: File, basePath: String) {
                if (file.name.startsWith(".") || file.name.endsWith(".tmp")) return
                val entryName = if (basePath.isEmpty()) file.name else "$basePath/${file.name}"
                if (file.isDirectory) {
                    file.listFiles()?.forEach { child -> addRec(child, entryName) }
                } else {
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(file).use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            dir.listFiles()?.forEach { addRec(it, "") }
        }
        return outputFile
    }

    fun importZipProject(title: String, inputStream: InputStream): VellumDocument {
        val doc = createDocument(title = title.removeSuffix(".zip"), initialContent = "", isProject = true)
        val targetDir = getDocDir(doc.id)
        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val safeName = entry.name.replace("..", "").trimStart('/')
                if (!entry.isDirectory && safeName.isNotBlank()) {
                    val out = File(targetDir, safeName)
                    out.parentFile?.mkdirs()
                    FileOutputStream(out).use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        val mainFile = File(targetDir, "main.tex")
        if (!mainFile.exists()) {
            val firstTex = targetDir.listFiles()?.firstOrNull { it.extension == "tex" }
            if (firstTex != null) firstTex.copyTo(mainFile, overwrite = true)
        }
        val mainText = if (mainFile.exists()) mainFile.readText(Charsets.UTF_8) else ""
        updateDocumentMeta(doc.copy(wordCount = countRoughWords(mainText), previewSnippet = buildSnippet(mainText)))
        return doc
    }

    fun wrapStandaloneLatex(title: String, body: String): String {
        if (body.contains("\\begin{document}")) return body
        return """
\documentclass[11pt,a4paper]{article}
\usepackage[margin=1in]{geometry}
\usepackage{amsmath,amssymb,amsthm,booktabs,graphicx,hyperref}
\title{$title}
\date{\today}

\begin{document}
\maketitle

$body

\end{document}
""".trimIndent()
    }

    private fun countRoughWords(tex: String): Int {
        val stripped = tex.replace(Regex("%.*"), "")
            .replace(Regex("\\\\[a-zA-Z]+\\*?"), " ")
            .replace(Regex("[{}\\[\\]$\\\\]"), " ")
        return stripped.trim().split(Regex("\\s+")).count { it.length > 1 }
    }

    private fun buildSnippet(tex: String): String {
        val cleaned = tex
            .replace(Regex("\\\\documentclass.*"), "")
            .replace(Regex("\\\\usepackage.*"), "")
            .replace(Regex("\\\\newcommand.*"), "")
            .replace(Regex("\\\\DeclareMathOperator.*"), "")
            .replace(Regex("\\\\begin\\{document\\}"), "")
            .replace(Regex("%.*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.take(140)
    }

    fun defaultBibTemplate(): String = """
@article{knuth1984,
  author = {Donald E. Knuth},
  title = {Literate Programming},
  journal = {The Computer Journal},
  year = {1984}
}

@book{rudin1976,
  author = {Walter Rudin},
  title = {Principles of Mathematical Analysis},
  journal = {McGraw-Hill},
  year = {1976}
}

@article{erdos1959,
  author = {Paul Erd\H{o}s and Alfr\'ed R\'enyi},
  title = {On Random Graphs I},
  journal = {Publicationes Mathematicae Debrecen},
  year = {1959}
}

@article{vaswani2017,
  author = {Ashish Vaswani and Noam Shazeer and Niki Parmar},
  title = {Attention Is All You Need},
  booktitle = {Advances in Neural Information Processing Systems (NeurIPS)},
  year = {2017}
}

@book{dirac1930,
  author = {Paul A. M. Dirac},
  title = {The Principles of Quantum Mechanics},
  journal = {Oxford University Press},
  year = {1930}
}
""".trimIndent()

    fun blankStarters(): List<LatexTemplate> = listOf(
        LatexTemplate(
            id = "blank_note",
            name = "Blank Note",
            subtitle = "Completely empty — paste LaTeX or type Stack Exchange math immediately",
            category = "Blank",
            isProject = false,
            mainTex = ""
        ),
        LatexTemplate(
            id = "blank_latex",
            name = "Blank LaTeX Document",
            subtitle = "Minimal empty document skeleton with zero filler text",
            category = "Blank",
            isProject = false,
            mainTex = """
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,amssymb,amsthm}
\title{Untitled}
\date{\today}

\begin{document}
\maketitle



\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "blank_project",
            name = "Blank Project",
            subtitle = "Empty multi-file folder — add sub-files or references.bib only if needed",
            category = "Blank",
            isProject = true,
            mainTex = "",
            bibTex = ""
        )
    )

    fun builtInTemplates(): List<LatexTemplate> = listOf(
        LatexTemplate(
            id = "stress_test",
            name = "Vellum Stress Test & Showcase",
            subtitle = "Full engine benchmark: nested proofs, macros, TikZ, chem, matrices, tables & BibTeX",
            category = "Stress Test",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = tex("""
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,amssymb,amsthm,booktabs,tikz,mhchem,tcolorbox}

\newcommand{\Hilb}{\mathcal{H}}
\newcommand{\ip}[2]{\left\langle #1, #2 \right\rangle}
\DeclareMathOperator{\Spec}{Spec}
\DeclareMathOperator*{\esssup}{ess\,sup}

\title{Vellum Full-Stack Engine Stress Test: Analysis, Geometry, Physics \& Computation}
\author{Vellum Verification Suite \quad --- \quad Erd\H{o}s, Schr\"odinger \& Poincar\'e Benchmark}
\date{\today}

\begin{document}
\maketitle

\begin{abstract}
This comprehensive benchmark verifies every offline subsystem simultaneously: custom preamble macros (\texttt{\Hilb}, \texttt{\ip}, \texttt{\Spec}), per-line \texttt{align} numbering with \texttt{\nonumber}, nested environments inside proofs, \texttt{tcolorbox} callouts, multi-column \texttt{booktabs} tables, Bezier \& math-labeled TikZ vector graphics, \texttt{mhchem} chemistry, syntax-highlighted algorithms, footnotes, and multi-entry BibTeX citations \cite{knuth1984,erdos1959,vaswani2017}.
\end{abstract}

\tableofcontents

\section{Functional Analysis \& Numbered Alignments}
\label{sec:analysis}
Let §T : \Hilb \to \Hilb§ be a bounded self-adjoint linear operator on a separable Hilbert space §\Hilb§.\footnote{All rendering, macro expansion, cross-referencing, and vector PDF compilation run 100\% offline on-device.} Its resolvent and spectral radius satisfy:
\begin{align}
  R_\lambda(T) &= (T - \lambda I)^{-1}, \qquad \lambda \in \C \setminus \Spec(T) \label{eq:resolvent} \\
  \ip{T x}{y} &= \ip{x}{T y}, \qquad \forall x, y \in \Hilb \nonumber \\
  r(T) &= \lim_{n \to \infty} \|T^n\|^{1/n} = \sup_{\lambda \in \Spec(T)} |\lambda|. \label{eq:spectral}
\end{align}

Cross-reference verification: Equation \eqref{eq:resolvent} defines the resolvent, while \eqref{eq:spectral} gives Gelfand's spectral radius formula.

\begin{tcolorbox}[title=Key Design Invariant]
Display math blocks never clip tall integrals or stacked limits vertically, and scroll horizontally when ultra-wide:
\[
  \esssup_{x \in \Omega} \left| \int_{-\infty}^{\infty} \frac{e^{-i\omega x} \, \widehat{f}(\omega)}{\sqrt{2\pi}\,(1 + \omega^2)^{s/2}} \dd \omega \right| \le C_s \left( \sum_{k=0}^{\infty} \frac{\|D^k f\|_{L^2(\Omega)}^2}{(k!)^2} \right)^{1/2}.
\]
\end{tcolorbox}

\section{Nested Theorems, Proofs, Lists \& Block Matrices}
\begin{theorem}[Schur Complement Determinant Identity]
\label{thm:schur}
For any partitioned block matrix with invertible §A \in \C^{m \times m}§,
\[
  \det \begin{pmatrix} A & B \\ C & D \end{pmatrix} = \det(A)\,\det\bigl(D - C A^{-1} B\bigr).
\]
\end{theorem}

\begin{proof}
Consider the block lower-upper factorization in two explicit steps:
\begin{itemize}
  \item First, factor out the leading principal block §A§:
  \begin{enumerate}
    \item Left factor: §L = \begin{bmatrix} I_m & 0 \\ C A^{-1} & I_n \end{bmatrix}§ with §\det(L) = 1§.
    \item Right factor: §U = \begin{bmatrix} A & B \\ 0 & D - C A^{-1} B \end{bmatrix}§.
  \end{enumerate}
  \item Taking determinants yields the multiplicative identity:
  \begin{align*}
    \det(M) &= \det(L)\det(U) = 1 \cdot \det(A)\det(D - CA^{-1}B).
  \end{align*}
\end{itemize}
This completes the verification of Theorem \ref{thm:schur}.
\end{proof}

\section{TikZ Vector Geometry with Bezier Curves \& Math Labels}
\begin{figure}[h]
\centering
\begin{tikzpicture}
  \draw (0,0) grid (5,3);
  \draw[->] (-0.2,0) -- (5.4,0);
  \draw[->] (0,-0.2) -- (0,3.4);
  \filldraw[blue, fill=blue!18, thick] (1.6,1.5) ellipse (1.1 and 0.75);
  \draw[red, very thick, ->] (0.5,0.4) .. controls (2.0,3.0) and (3.5,0.2) .. (4.8,2.6);
  \node[draw] at (1.6,1.5) {§\Omega§};
  \node[above] at (4.8,2.6) {§\gamma(t)§};
  \node[right] at (5.4,0) {§x§};
  \node[above] at (0,3.4) {§y§};
\end{tikzpicture}
\caption{Offline TikZ-to-SVG compilation with grid, shaded ellipse, cubic Bezier arrow, and KaTeX math nodes.}
\label{fig:tikz}
\end{figure}

\section{Chemistry, Tables \& Algorithms}
Chemical equilibrium via \texttt{mhchem}:
\[
  \ce{2MnO4- + 5H2O2 + 6H+ -> 2Mn^{2+} + 5O2 ^ + 8H2O}
\]
Acid dissociation equilibrium: §\ce{CH3COOH + H2O <=> CH3COO- + H3O+}§ with §\text{p}K_a \approx 4.76§.

\begin{table}[h]
\centering
\begin{tabular}{l|ccc}
\toprule
\multicolumn{4}{c}{\textbf{Offline Solver Benchmark Summary}} \\
\midrule
Algorithm & Complexity & Precision & Reference \\
\midrule
Conjugate Gradient & §\mathcal{O}(k\, \text{nnz})§ & §10^{-12}§ & \cite{rudin1976} \\
Scaled Attention & §\mathcal{O}(n^2 d)§ & FP16 / BF16 & \cite{vaswani2017} \\
Erd\H{o}s--R\'enyi Sim & §\mathcal{O}(n + m)§ & Exact & \cite{erdos1959} \\
\bottomrule
\end{tabular}
\caption{Multi-column \texttt{booktabs} table with vertical rule, math spans, and citations.}
\label{tab:bench}
\end{table}

\begin{lstlisting}
def lanczos_step(A, v_prev, v_curr, beta_prev):
    # Symmetric tridiagonal Krylov iteration
    w = A @ v_curr - beta_prev * v_prev
    alpha = float(v_curr.T @ w)
    w = w - alpha * v_curr
    beta = float((w.T @ w) ** 0.5)
    return alpha, beta, (w / beta if beta > 1e-12 else w)
\end{lstlisting}

As shown in Figure \ref{fig:tikz} and Table \ref{tab:bench}, every subsystem compiles cleanly in milliseconds \cite{dirac1930}.

\end{document}
""")
        ),
        LatexTemplate(
            id = "quick_note",
            name = "Quick Math Note",
            subtitle = "Zero-boilerplate Stack Exchange example",
            category = "Notes",
            isProject = false,
            mainTex = tex("""
# Spectral Decomposition & Gaussian Integrals

Start typing prose and math immediately without preamble boilerplate. Tap inside any equation to summon the live floating Math Lens.

The classical Gaussian integral evaluates via polar coordinates:
§§
\int_{-\infty}^{\infty} e^{-x^2} \dd x = \sqrt{\pi}
§§

For a real symmetric operator §A \in \R^{n \times n}§, there exists an orthogonal matrix §Q§ such that §A = Q \Lambda Q^\top§, yielding the trace identity:
\begin{align}
  \operatorname{tr}(e^{-tA}) &= \sum_{k=1}^{n} e^{-t \lambda_k} \\
  \det(A) &= \prod_{k=1}^{n} \lambda_k
\end{align}

\begin{theorem}[Rayleigh Quotient]
For any nonzero vector §x \in \R^n§, the smallest and largest eigenvalues bound the quadratic form:
\[
  \lambda_{\min} \le \frac{x^\top A x}{x^\top x} \le \lambda_{\max}.
\]
\end{theorem}

\begin{proof}
Expand §x = \sum_{i=1}^n c_i q_i§ in the orthonormal eigenbasis of §A§. Then §x^\top A x = \sum_i \lambda_i c_i^2§, which lies cleanly between §\lambda_{\min} \sum_i c_i^2§ and §\lambda_{\max} \sum_i c_i^2§.
\end{proof}
""")
        ),
        LatexTemplate(
            id = "academic_paper",
            name = "Academic Article",
            subtitle = "Title, Abstract, Theorems, Tables & Citations",
            category = "Academic",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = tex("""
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,amssymb,amsthm,booktabs}

\title{Variational Formulations of Continuous-Time Flows}
\author{A. Researcher}
\date{\today}

\begin{document}
\maketitle

\begin{abstract}
We present a concise exposition of Euler--Lagrange optimality conditions and illustrate high-precision offline mathematical typesetting with cross-references, booktabs tables, vector TikZ diagrams, and BibTeX citations \cite{knuth1984}.
\end{abstract}

\section{Introduction}
\label{sec:intro}
Consider a smooth Lagrangian §L(t, q, \dot{q})§ governing the action functional
\begin{equation}
  \label{eq:action}
  \mathcal{S}[q] = \int_{t_0}^{t_1} L\bigl(t, q(t), \dot{q}(t)\bigr) \dd t.
\end{equation}
Stationarity of \eqref{eq:action} under fixed boundary conditions yields the fundamental field equation discussed in \cite{rudin1976}.

\section{Main Result}
\begin{theorem}[Euler--Lagrange Equation]
\label{thm:el}
If §q \in C^2([t_0, t_1])§ extremizes §\mathcal{S}[q]§, then for all §t \in (t_0, t_1)§:
\[
  \frac{\partial L}{\partial q} - \frac{\mathrm{d}}{\mathrm{d}t}\left(\frac{\partial L}{\partial \dot{q}}\right) = 0.
\]
\end{theorem}

\begin{table}[h]
\centering
\begin{tabular}{lcc}
\toprule
Method & Order & Stability \\
\midrule
Forward Euler & §\mathcal{O}(h)§ & Conditional \\
RK4 & §\mathcal{O}(h^4)§ & Conditional \\
Symplectic Leapfrog & §\mathcal{O}(h^2)§ & Energy Preserving \\
\bottomrule
\end{tabular}
\caption{Comparison of numerical integrators for Hamiltonian systems.}
\label{tab:integrators}
\end{table}

\section{Phase Space Geometry}
\begin{tikzpicture}
  \draw[->] (0,0) -- (4.5,0);
  \draw[->] (0,0) -- (0,3.2);
  \draw[blue, thick] (2.2,1.5) circle (1.0);
  \node[right] at (4.5,0) {§q§};
  \node[above] at (0,3.2) {§p§};
  \node at (2.2,1.5) {§H = E§};
\end{tikzpicture}

As summarized in Table \ref{tab:integrators} and Theorem \ref{thm:el}, symplectic discretization preserves phase volume over long horizons.

\end{document}
""")
        ),
        LatexTemplate(
            id = "quantum_mech",
            name = "Quantum Mechanics & Dirac Notes",
            subtitle = "Bra-ket notation, Pauli matrices, commutators & perturbation theory",
            category = "Physics",
            isProject = false,
            mainTex = tex("""
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,amssymb,amsthm}
\title{Dirac Formalism \& Spin-1/2 Dynamics}
\author{Theoretical Physics Notes}
\date{\today}

\begin{document}
\maketitle

\section{Time-Dependent Schr\"odinger Equation}
A pure quantum state §\ket{\psi(t)} \in \H§ evolves unitarily under the self-adjoint Hamiltonian §\hat{H}§:
\begin{equation}
  \label{eq:schrodinger}
  i\hbar \frac{\partial}{\partial t}\ket{\psi(t)} = \hat{H}\ket{\psi(t)}, \qquad \braket{\psi(t)}{\psi(t)} = 1.
\end{equation}

\section{Pauli Algebra \& Commutation Relations}
The spin-§\tfrac{1}{2}§ generators §\hat{S}_k = \frac{\hbar}{2}\sigma_k§ use the Hermitian, traceless, involutory Pauli matrices:
\[
  \sigma_x = \begin{pmatrix} 0 & 1 \\ 1 & 0 \end{pmatrix}, \quad
  \sigma_y = \begin{pmatrix} 0 & -i \\ i & 0 \end{pmatrix}, \quad
  \sigma_z = \begin{pmatrix} 1 & 0 \\ 0 & -1 \end{pmatrix}.
\]
They satisfy the Lie algebra §[\sigma_a, \sigma_b] = 2i\varepsilon_{abc}\sigma_c§ and anti-commutator §\{\sigma_a, \sigma_b\} = 2\delta_{ab} I§.

\begin{theorem}[Robertson--Schr\"odinger Uncertainty Relation]
For any two Hermitian observables §\hat{A}, \hat{B}§ and normalized state §\ket{\psi}§:
\[
  \sigma_A^2 \sigma_B^2 \ge \left|\frac{1}{2i}\langle [\hat{A}, \hat{B}] \rangle\right|^2 + \left|\frac{1}{2}\langle \{\Delta\hat{A}, \Delta\hat{B}\} \rangle\right|^2.
\]
\end{theorem}

\section{Second-Order Perturbation Theory}
Under §\hat{H} = \hat{H}_0 + \lambda \hat{V}§, the non-degenerate energy shift of eigenstate §\ket{n^{(0)}}§ expands as:
\begin{align}
  E_n^{(1)} &= \bra{n^{(0)}} \hat{V} \ket{n^{(0)}} \\
  E_n^{(2)} &= \sum_{m \ne n} \frac{\left|\bra{m^{(0)}} \hat{V} \ket{n^{(0)}}\right|^2}{E_n^{(0)} - E_m^{(0)}}.
\end{align}
\end{document}
""")
        ),
        LatexTemplate(
            id = "chemistry_lab",
            name = "Chemistry & Thermodynamics Lab",
            subtitle = "mhchem reactions, Gibbs free energy, kinetics & data table",
            category = "Chemistry",
            isProject = false,
            mainTex = tex("""
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,booktabs,mhchem}
\title{Thermodynamics \& Kinetics of Catalytic Equilibria}
\author{Physical Chemistry Laboratory}
\date{\today}

\begin{document}
\maketitle

\section{Reaction Equilibria}
Consider the industrial ammonia synthesis and aqueous carbonate buffer system:
\begin{align}
  \ce{N2(g) + 3H2(g) &<=>[\text{Fe cat.}][450^\circ\text{C}] 2NH3(g)} & \Delta H^\circ &= -92.4\ \text{kJ mol}^{-1} \\
  \ce{CO2(aq) + H2O(l) &<=> H2CO3(aq) <=> H+(aq) + HCO3-(aq)} \nonumber
\end{align}

\section{Gibbs Free Energy \& van 't Hoff Relation}
The temperature dependence of the equilibrium constant §K_{\text{eq}}§ follows from §\Delta G^\circ = -RT\ln K_{\text{eq}} = \Delta H^\circ - T\Delta S^\circ§:
\[
  \frac{\mathrm{d}\ln K_{\text{eq}}}{\mathrm{d}T} = \frac{\Delta H^\circ}{R T^2}.
\]

\begin{table}[h]
\centering
\begin{tabular}{lccc}
\toprule
Species & §\Delta_f H^\circ§ (kJ/mol) & §\Delta_f G^\circ§ (kJ/mol) & §S^\circ§ (J/mol·K) \\
\midrule
§\ce{H2O(l)}§ & §-285.8§ & §-237.1§ & §69.9§ \\
§\ce{CO2(g)}§ & §-393.5§ & §-394.4§ & §213.8§ \\
§\ce{NH3(g)}§ & §-45.9§ & §-16.4§ & §192.8§ \\
\bottomrule
\end{tabular}
\caption{Standard thermodynamic properties at §298.15\ \text{K}§.}
\end{table}
\end{document}
""")
        ),
        LatexTemplate(
            id = "ml_transformers",
            name = "Machine Learning & Attention Notes",
            subtitle = "Transformers, KL divergence, ELBO derivation & pseudocode",
            category = "Computer Science",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = tex("""
\documentclass[11pt,a4paper]{article}
\usepackage{amsmath,amssymb,tcolorbox}
\title{Scaled Dot-Product Attention \& Variational Inference}
\author{ML Research Notebook}
\date{\today}

\begin{document}
\maketitle

\section{Multi-Head Self-Attention}
Given queries §Q \in \R^{n \times d_k}§, keys §K \in \R^{n \times d_k}§, and values §V \in \R^{n \times d_v}§ \cite{vaswani2017}:
\begin{equation}
  \label{eq:attn}
  \operatorname{Attention}(Q, K, V) = \operatorname{softmax}\!\left(\frac{Q K^\top}{\sqrt{d_k}}\right) V.
\end{equation}

\begin{tcolorbox}[title=Evidence Lower Bound (ELBO)]
For any variational posterior §q_\phi(z \mid x)§, Jensen's inequality yields:
\[
  \log p_\theta(x) \ge \E_{q_\phi(z \mid x)}\bigl[\log p_\theta(x \mid z)\bigr] - D_{\mathrm{KL}}\bigl(q_\phi(z \mid x) \,\|\, p(z)\bigr).
\]
\end{tcolorbox}

\section{Numerically Stable Softmax}
\begin{lstlisting}
def stable_softmax(logits):
    shifted = logits - logits.max(axis=-1, keepdims=True)
    exps = np.exp(shifted)
    return exps / exps.sum(axis=-1, keepdims=True)
\end{lstlisting}
\end{document}
""")
        ),
        LatexTemplate(
            id = "ieee_two_col",
            name = "Two-Column IEEE Paper",
            subtitle = "Compact dual-column conference manuscript",
            category = "Academic",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = tex("""
\documentclass[10pt,twocolumn]{article}
\title{Low-Latency Offline Rendering for Mobile Scientific Publishing}
\author{Vellum Systems Group}
\date{\today}

\begin{document}
\maketitle

\begin{abstract}
Dual-column technical publications demand precise equation scaling, dense typographic rhythm, and clean algorithmic listings without network round-trips.
\end{abstract}

\section{Problem Formulation}
Given a tokenized document buffer §D = (t_1, \dots, t_m)§, incremental diffing updates the rendered AST in §\mathcal{O}(\Delta)§ time rather than §\mathcal{O}(m)§.

\begin{equation}
  \mathcal{L}(\theta) = \frac{1}{N} \sum_{i=1}^{N} \ell\bigl(f_\theta(x_i), y_i\bigr) + \frac{\lambda}{2}\|\theta\|_2^2
\end{equation}

\section{Implementation}
\begin{lstlisting}
def step_grad(theta, grad, lr=1e-3):
    return theta - lr * grad
\end{lstlisting}

\section{Conclusion}
Fully local compilation eliminates cloud latency while preserving publication aesthetics \cite{knuth1984}.
\end{document}
""")
        ),
        LatexTemplate(
            id = "homework",
            name = "Problem Set & Proofs",
            subtitle = "Structured exercises, theorems & nested proofs",
            category = "Study",
            isProject = false,
            mainTex = tex("""
\documentclass[11pt]{article}
\title{Real Analysis --- Problem Set 4}
\author{Student Name}
\date{\today}

\begin{document}
\maketitle

\begin{problem}[Cauchy-Schwarz Inequality]
Prove that for all vectors §u, v \in \R^n§,
\[
  |\langle u, v \rangle|^2 \le \|u\|^2 \|v\|^2.
\]
\end{problem}

\begin{proof}
For every scalar §t \in \R§, non-negativity of the norm implies
\begin{align*}
  0 \le \|u - t v\|^2 &= \|u\|^2 - 2t \langle u, v \rangle + t^2 \|v\|^2.
\end{align*}
Viewing the right-hand side as a non-negative quadratic in §t§, its discriminant must satisfy §\Delta = 4\langle u, v \rangle^2 - 4\|u\|^2 \|v\|^2 \le 0§.
\end{proof}
\end{document}
""")
        ),
        LatexTemplate(
            id = "slides",
            name = "Presentation Slides (16:9)",
            subtitle = "Beamer frames exported directly as slide PDF",
            category = "Presentation",
            isProject = false,
            mainTex = tex("""
\documentclass{beamer}
\title{Information Geometry}
\author{Speaker Name}
\date{\today}

\begin{document}

\begin{frame}
\frametitle{Fisher Information Metric}
On a parametric statistical manifold §\mathcal{M} = \{p_\theta : \theta \in \Theta\}§, the Fisher matrix defines a Riemannian metric:
\[
  g_{ij}(\theta) = \E_{p_\theta}\!\left[\frac{\partial \log p_\theta}{\partial \theta_i}\frac{\partial \log p_\theta}{\partial \theta_j}\right].
\]
\end{frame}

\begin{frame}
\frametitle{Natural Gradient Descent}
\begin{itemize}
  \item Steepest descent with respect to KL divergence rather than Euclidean norm.
  \item Invariant under smooth reparameterizations of §\theta§.
  \item Update rule: §\theta_{k+1} = \theta_k - \eta \, g(\theta_k)^{-1} \nabla \mathcal{L}(\theta_k)§.
\end{itemize}
\end{frame}

\end{document}
""")
        ),
        LatexTemplate(
            id = "cv_minimal",
            name = "Minimalist CV / Resume",
            subtitle = "Crisp editorial typography for applications",
            category = "Personal",
            isProject = false,
            mainTex = tex("""
\documentclass[11pt]{article}
\title{Jordan Mercer}
\author{Applied Mathematician \& Systems Engineer --- San Francisco, CA}
\date{jordan@example.org \quad §\cdot§ \quad github.com/jmercer}

\begin{document}
\maketitle

\section*{Experience}
\begin{description}
  \item[Senior Research Engineer, Meridian Labs (2023--Present)] Designed low-latency numerical solvers achieving §3.4\times§ speedup on ARM64 edge hardware.
  \item[Quantitative Researcher, Apex Quantitative (2020--2023)] Built stochastic volatility models and real-time risk engines in C++ and Python.
\end{description}

\section*{Selected Skills}
\texttt{LaTeX}, \texttt{Kotlin}, \texttt{C++20}, \texttt{Python}, \texttt{Convex Optimization}.
\end{document}
""")
        ),
        LatexTemplate(
            id = "cheatsheet",
            name = "Formula Cheat Sheet",
            subtitle = "Compact two-column reference layout",
            category = "Study",
            isProject = false,
            mainTex = tex("""
\documentclass[9pt,twocolumn]{article}
\title{Calculus \& Linear Algebra Quick Reference}
\date{}

\begin{document}
\maketitle

\section*{Derivatives}
\begin{itemize}
  \item §\dv{f(g(x))}{x} = f'(g(x)) g'(x)§
  \item §\dv{}{x}\ln|x| = \frac{1}{x}, \quad \dv{}{x}\arctan x = \frac{1}{1+x^2}§
\end{itemize}

\section*{Matrix Identities}
\begin{itemize}
  \item §(AB)^\top = B^\top A^\top, \quad (AB)^{-1} = B^{-1}A^{-1}§
  \item §\det(e^A) = e^{\operatorname{tr}(A)}§
\end{itemize}
\end{document}
""")
        )
    )
}
