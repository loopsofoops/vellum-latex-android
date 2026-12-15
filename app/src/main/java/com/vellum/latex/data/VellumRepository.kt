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
import kotlin.math.max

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

    fun getDarkModePref(): Int = prefs.getInt("theme_mode", 0) // 0=system, 1=light, 2=dark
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
        if (!indexFile.exists()) {
            val welcome = createDocument(
                title = "Spectral Calculus Notes",
                initialContent = builtInTemplates()[0].mainTex,
                isProject = false,
                tags = listOf("Mathematics", "Quick Note")
            )
            val paper = createDocument(
                title = "Variational Methods Paper",
                initialContent = builtInTemplates()[1].mainTex,
                isProject = true,
                bibContent = builtInTemplates()[1].bibTex,
                tags = listOf("Paper", "Physics")
            )
            updateDocumentMeta(welcome.copy(isPinned = true))
            updateDocumentMeta(paper)
        }
        if (!snippetsFile.exists()) {
            val defaults = listOf(
                UserSnippet("s1", "\\R", "Real Numbers", "\\mathbb{R}", isMacro = true, macroExpansion = "\\mathbb{R}"),
                UserSnippet("s2", "\\E", "Expectation", "\\mathbb{E}", isMacro = true, macroExpansion = "\\mathbb{E}"),
                UserSnippet("s3", "\\pd", "Partial Derivative", "\\frac{\\partial •}{\\partial •}", isMacro = false),
                UserSnippet("s4", "\\align", "Align Environment", "\\begin{align}\n  • &= • \\\\\n  &= •\n\\end{align}", isMacro = false),
                UserSnippet("s5", "\\thm", "Theorem Block", "\\begin{theorem}[•]\n  •\n\\end{theorem}", isMacro = false),
                UserSnippet("s6", "\\cases", "Piecewise Function", "\\begin{cases}\n  • & \\text{if } • \\\\\n  • & \\text{otherwise}\n\\end{cases}", isMacro = false)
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
        if (isProject || bibContent.isNotBlank()) {
            atomicWrite(File(docDir, "references.bib"), bibContent.ifBlank { defaultBibTemplate() })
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
        saveSnapshot(id, "Initial Version", "main.tex", initialContent)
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
            doc.title.lowercase().contains(q) ||
                doc.tags.any { it.lowercase().contains(q) } ||
                doc.previewSnippet.lowercase().contains(q) ||
                readFile(doc.id, "main.tex").lowercase().contains(q)
        }
    }

    // Version Snapshots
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
        // Retain latest 30 snapshots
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

    // Custom Snippets & Macros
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

    // Export / Import Project ZIP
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
            .replace(Regex("\\\\begin\\{document\\}"), "")
            .replace(Regex("%.*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
        return cleaned.take(140)
    }

    private fun defaultBibTemplate(): String = """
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
""".trimIndent()

    fun builtInTemplates(): List<LatexTemplate> = listOf(
        LatexTemplate(
            id = "quick_note",
            name = "Quick Math Note",
            subtitle = "Zero-boilerplate Stack Exchange mode",
            category = "Notes",
            isProject = false,
            mainTex = """
# Spectral Decomposition & Gaussian Integrals

Start typing prose and math immediately without preamble boilerplate. Tap inside any equation to summon the live floating Math Lens.

The classical Gaussian integral evaluates via polar coordinates:
$$
\int_{-\infty}^{\infty} e^{-x^2} \dd x = \sqrt{\pi}
$$

For a real symmetric operator $A \in \R^{n \times n}$, there exists an orthogonal matrix $Q$ such that $A = Q \Lambda Q^\top$, yielding the trace identity:
\begin{align}
  \operatorname{tr}(e^{-tA}) &= \sum_{k=1}^{n} e^{-t \lambda_k} \\
  \det(A) &= \prod_{k=1}^{n} \lambda_k
\end{align}

\begin{theorem}[Rayleigh Quotient]
For any nonzero vector $x \in \R^n$, the smallest and largest eigenvalues bound the quadratic form:
\[
  \lambda_{\min} \le \frac{x^\top A x}{x^\top x} \le \lambda_{\max}.
\]
\end{theorem}

\begin{proof}
Expand $x = \sum_{i=1}^n c_i q_i$ in the orthonormal eigenbasis of $A$. Then $x^\top A x = \sum_i \lambda_i c_i^2$, which lies cleanly between $\lambda_{\min} \sum_i c_i^2$ and $\lambda_{\max} \sum_i c_i^2$.
\end{proof}
""".trimIndent()
        ),
        LatexTemplate(
            id = "academic_paper",
            name = "Academic Article",
            subtitle = "Title, Abstract, Theorems, Tables & Citations",
            category = "Academic",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = """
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
Consider a smooth Lagrangian $L(t, q, \dot{q})$ governing the action functional
\begin{equation}
  \label{eq:action}
  \mathcal{S}[q] = \int_{t_0}^{t_1} L\bigl(t, q(t), \dot{q}(t)\bigr) \dd t.
\end{equation}
Stationarity of \eqref{eq:action} under fixed boundary conditions yields the fundamental field equation discussed in \cite{rudin1976}.

\section{Main Result}
\begin{theorem}[Euler--Lagrange Equation]
\label{thm:el}
If $q \in C^2([t_0, t_1])$ extremizes $\mathcal{S}[q]$, then for all $t \in (t_0, t_1)$:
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
Forward Euler & $\mathcal{O}(h)$ & Conditional \\
RK4 & $\mathcal{O}(h^4)$ & Conditional \\
Symplectic Leapfrog & $\mathcal{O}(h^2)$ & Energy Preserving \\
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
  \node[right] at (4.5,0) {q};
  \node[above] at (0,3.2) {p};
  \node at (2.2,1.5) {H = E};
\end{tikzpicture}

As summarized in Table \ref{tab:integrators} and Theorem \ref{thm:el}, symplectic discretization preserves phase volume over long horizons.

\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "ieee_two_col",
            name = "Two-Column IEEE Paper",
            subtitle = "Compact dual-column conference manuscript",
            category = "Academic",
            isProject = true,
            bibTex = defaultBibTemplate(),
            mainTex = """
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
Given a tokenized document buffer $D = (t_1, \dots, t_m)$, incremental diffing updates the rendered AST in $\mathcal{O}(\Delta)$ time rather than $\mathcal{O}(m)$.

\begin{equation}
  \mathcal{L}(\theta) = \frac{1}{N} \sum_{i=1}^{N} \ell\bigl(f_\theta(x_i), y_i\bigr) + \frac{\lambda}{2}\|\theta\|_2^2
\end{equation}

\section{Implementation}
\begin{lstlisting}
def step_grad(theta, grad, lr=1e-3):
    # Momentum-free descent update
    return theta - lr * grad
\end{lstlisting}

\section{Conclusion}
Fully local compilation eliminates cloud latency while preserving publication aesthetics \cite{knuth1984}.
\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "homework",
            name = "Problem Set & Proofs",
            subtitle = "Structured exercises, theorems & solutions",
            category = "Study",
            isProject = false,
            mainTex = """
\documentclass[11pt]{article}
\title{Real Analysis --- Problem Set 4}
\author{Student Name}
\date{\today}

\begin{document}
\maketitle

\begin{problem}[Cauchy-Schwarz Inequality]
Prove that for all vectors $u, v \in \R^n$,
\[
  |\langle u, v \rangle|^2 \le \|u\|^2 \|v\|^2.
\]
\end{problem}

\begin{proof}
For every scalar $t \in \R$, non-negativity of the norm implies
\begin{align*}
  0 \le \|u - t v\|^2 &= \|u\|^2 - 2t \langle u, v \rangle + t^2 \|v\|^2.
\end{align*}
Viewing the right-hand side as a non-negative quadratic in $t$, its discriminant must satisfy $\Delta = 4\langle u, v \rangle^2 - 4\|u\|^2 \|v\|^2 \le 0$.
\end{proof}

\begin{problem}[Chemical Equilibrium]
Write the balanced Haber-Bosch synthesis reaction: $\ce{N2(g) + 3H2(g) <=> 2NH3(g)}$.
\end{problem}
\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "slides",
            name = "Presentation Slides (16:9)",
            subtitle = "Beamer frames exported directly as slide PDF",
            category = "Presentation",
            isProject = false,
            mainTex = """
\documentclass{beamer}
\title{Information Geometry}
\author{Speaker Name}
\date{\today}

\begin{document}

\begin{frame}
\frametitle{Fisher Information Metric}
On a parametric statistical manifold $\mathcal{M} = \{p_\theta : \theta \in \Theta\}$, the Fisher matrix defines a Riemannian metric:
\[
  g_{ij}(\theta) = \E_{p_\theta}\!\left[\frac{\partial \log p_\theta}{\partial \theta_i}\frac{\partial \log p_\theta}{\partial \theta_j}\right].
\]
\end{frame}

\begin{frame}
\frametitle{Natural Gradient Descent}
\begin{itemize}
  \item Steepest descent with respect to KL divergence rather than Euclidean norm.
  \item Invariant under smooth reparameterizations of $\theta$.
  \item Update rule: $\theta_{k+1} = \theta_k - \eta \, g(\theta_k)^{-1} \nabla \mathcal{L}(\theta_k)$.
\end{itemize}
\end{frame}

\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "cv_minimal",
            name = "Minimalist CV / Resume",
            subtitle = "Crisp editorial typography for applications",
            category = "Personal",
            isProject = false,
            mainTex = """
\documentclass[11pt]{article}
\title{Jordan Mercer}
\author{Applied Mathematician \& Systems Engineer --- San Francisco, CA}
\date{jordan@example.org \quad $\cdot$ \quad github.com/jmercer}

\begin{document}
\maketitle

\section*{Experience}
\begin{description}
  \item[Senior Research Engineer, Meridian Labs (2023--Present)] Designed low-latency numerical solvers achieving $3.4\times$ speedup on ARM64 edge hardware.
  \item[Quantitative Researcher, Apex Quantitative (2020--2023)] Built stochastic volatility models and real-time risk engines in C++ and Python.
\end{description}

\section*{Education}
\begin{itemize}
  \item \textbf{M.S. in Applied Mathematics}, Stanford University (GPA: 3.96)
  \item \textbf{B.S. in Computer Science}, University of California, Berkeley
\end{itemize}

\section*{Selected Skills}
\texttt{LaTeX}, \texttt{Kotlin}, \texttt{C++20}, \texttt{Python}, \texttt{Convex Optimization}, \texttt{Numerical PDEs}.
\end{document}
""".trimIndent()
        ),
        LatexTemplate(
            id = "cheatsheet",
            name = "Formula Cheat Sheet",
            subtitle = "Compact two-column reference layout",
            category = "Study",
            isProject = false,
            mainTex = """
\documentclass[9pt,twocolumn]{article}
\title{Calculus \& Linear Algebra Quick Reference}
\date{}

\begin{document}
\maketitle

\section*{Derivatives}
\begin{itemize}
  \item $\dv{f(g(x))}{x} = f'(g(x)) g'(x)$
  \item $\dv{}{x}\ln|x| = \frac{1}{x}, \quad \dv{}{x}\arctan x = \frac{1}{1+x^2}$
\end{itemize}

\section*{Integrals}
\begin{itemize}
  \item $\int u \dd v = uv - \int v \dd u$
  \item $\int \frac{\dd x}{x^2 + a^2} = \frac{1}{a}\arctan\!\left(\frac{x}{a}\right) + C$
\end{itemize}

\section*{Matrix Identities}
\begin{itemize}
  \item $(AB)^\top = B^\top A^\top, \quad (AB)^{-1} = B^{-1}A^{-1}$
  \item $\det(e^A) = e^{\operatorname{tr}(A)}$
  \item Sherman--Morrison: $(A + uv^\top)^{-1} = A^{-1} - \frac{A^{-1}uv^\top A^{-1}}{1 + v^\top A^{-1} u}$
\end{itemize}
\end{document}
""".trimIndent()
        )
    )
}
