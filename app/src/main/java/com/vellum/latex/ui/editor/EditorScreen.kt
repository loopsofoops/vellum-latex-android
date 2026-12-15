package com.vellum.latex.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vellum.latex.data.*
import com.vellum.latex.engine.LatexAnalyzer
import com.vellum.latex.ui.builders.SymbolDictionarySheet
import com.vellum.latex.ui.builders.TableAndMatrixStudioSheet
import com.vellum.latex.ui.components.VIcon
import com.vellum.latex.ui.export.PdfExportStudioSheet
import com.vellum.latex.ui.preview.LatexPreviewPane
import com.vellum.latex.ui.preview.PreviewController
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    document: VellumDocument,
    repository: VellumRepository,
    onBack: () -> Unit,
    onRequestPickImage: (onPathSaved: (String) -> Unit) -> Unit,
    onSavePdfFile: (File, String) -> Unit,
    onShareFile: (File, String) -> Unit,
    onSaveTexFile: (String, String) -> Unit,
    onSaveZipFile: (File, String) -> Unit,
    onSaveEquationSvg: (String, String) -> Unit
) {
    val palette = LocalVellumPalette.current
    val context = LocalContext.current
    val view = LocalView.current

    var docMeta by remember(document.id) { mutableStateOf(document) }
    var activeFile by remember(document.id) { mutableStateOf(document.activeFileName.ifBlank { "main.tex" }) }
    var projectFilesList by remember(document.id) { mutableStateOf(repository.listProjectFiles(document.id)) }
    var content by remember(document.id, activeFile) { mutableStateOf(repository.readFile(document.id, activeFile)) }
    var cursorPos by remember { mutableIntStateOf(0) }

    var viewMode by remember { mutableStateOf(ViewMode.FOCUS) }
    var splitRatio by remember { mutableFloatStateOf(0.46f) }
    var isDraggingSplit by remember { mutableStateOf(false) }
    var containerHeightPx by remember { mutableFloatStateOf(1200f) }

    var exportConfig by remember {
        mutableStateOf(
            ExportConfig(
                paperTheme = if (palette.isDark) PaperTheme.DARK else PaperTheme.WHITE
            )
        )
    }

    var editorFont by remember { mutableStateOf(repository.getEditorFontPref()) }
    var showLineNumbers by remember { mutableStateOf(repository.getShowLineNumbersPref()) }
    var userSnippets by remember { mutableStateOf(repository.loadSnippets()) }
    val userMacroMap by remember(userSnippets) {
        derivedStateOf {
            userSnippets.filter { it.isMacro && it.trigger.startsWith("\\") && it.macroExpansion.isNotBlank() }
                .associate { it.trigger to it.macroExpansion }
        }
    }
    var docMacroMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val combinedLensMacros by remember(userMacroMap, docMacroMap) {
        derivedStateOf { userMacroMap + docMacroMap }
    }

    val editorController = remember(document.id, activeFile) { LatexEditorController() }
    val previewController = remember(document.id) { PreviewController() }

    var diagnostics by remember { mutableStateOf<List<DiagnosticItem>>(emptyList()) }
    var outline by remember { mutableStateOf<List<OutlineNode>>(emptyList()) }
    var labels by remember { mutableStateOf<List<LabelRef>>(emptyList()) }
    var bibEntries by remember { mutableStateOf<List<BibEntry>>(emptyList()) }
    var metrics by remember { mutableStateOf(DocumentMetrics(0, 0, 0, 0, 1, 1)) }
    var activeMath by remember { mutableStateOf<ActiveMathSpan?>(null) }

    var showFindBar by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var findRegex by remember { mutableStateOf(false) }

    var showOutlineSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }
    var showSymbolSheet by remember { mutableStateOf(false) }
    var showTableSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showSnippetsSheet by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var deleteFileConfirm by remember { mutableStateOf<String?>(null) }
    var selectedEquationAction by remember { mutableStateOf<String?>(null) }

    var compiledMainSource by remember(document.id) { mutableStateOf(repository.readFile(document.id, "main.tex")) }
    var bibContent by remember(document.id) { mutableStateOf(repository.readBibContent(document.id)) }
    var subTexMap by remember(document.id) { mutableStateOf(repository.readAllSubTexFiles(document.id)) }

    // Atomic debounced autosave (300ms) + background analysis
    LaunchedEffect(content, activeFile) {
        delay(300L)
        withContext(Dispatchers.IO) {
            repository.writeFile(docMeta.id, activeFile, content)
            compiledMainSource = if (activeFile == "main.tex") content else repository.readFile(docMeta.id, "main.tex")
            bibContent = repository.readBibContent(docMeta.id)
            subTexMap = repository.readAllSubTexFiles(docMeta.id)
        }
        val analyzed = withContext(Dispatchers.Default) {
            val diag = LatexAnalyzer.analyzeDiagnostics(content)
            val outl = LatexAnalyzer.parseOutline(content)
            val lbls = LatexAnalyzer.extractLabels(content)
            val bibs = LatexAnalyzer.parseBibEntries(bibContent)
            val met = LatexAnalyzer.computeMetrics(content)
            val mac = LatexAnalyzer.extractDocumentMacros(content)
            listOf(diag, outl, lbls, bibs, met, mac)
        }
        @Suppress("UNCHECKED_CAST")
        diagnostics = analyzed[0] as List<DiagnosticItem>
        @Suppress("UNCHECKED_CAST")
        outline = analyzed[1] as List<OutlineNode>
        @Suppress("UNCHECKED_CAST")
        labels = analyzed[2] as List<LabelRef>
        @Suppress("UNCHECKED_CAST")
        bibEntries = analyzed[3] as List<BibEntry>
        metrics = analyzed[4] as DocumentMetrics
        @Suppress("UNCHECKED_CAST")
        docMacroMap = analyzed[5] as Map<String, String>
    }

    DisposableEffect(docMeta.id, activeFile) {
        onDispose {
            repository.writeFile(docMeta.id, activeFile, content)
        }
    }

    LaunchedEffect(content, cursorPos, viewMode) {
        activeMath = if (viewMode == ViewMode.FOCUS && activeFile.endsWith(".tex")) {
            withContext(Dispatchers.Default) {
                LatexAnalyzer.extractActiveMathSpan(content, cursorPos)
            }
        } else {
            null
        }
        if (viewMode == ViewMode.SPLIT && activeFile == "main.tex") {
            val curLine = content.take(cursorPos.coerceIn(0, content.length)).count { it == '\n' } + 1
            previewController.syncToLine(curLine)
        }
    }

    val completions by remember(content, cursorPos, labels, bibEntries, userSnippets) {
        derivedStateOf {
            LatexAnalyzer.getContextualCompletions(content, cursorPos, labels, bibEntries, userSnippets)
        }
    }

    fun handleShortcut(cmd: String) {
        when (cmd) {
            "BOLD" -> editorController.insertSnippet("\\textbf{•}")
            "ITALIC" -> editorController.insertSnippet("\\textit{•}")
            "INLINE_MATH" -> editorController.insertSnippet("\$•\$")
            "DISPLAY_MATH" -> editorController.insertSnippet("\\[\n  •\n\\]")
            "FIND" -> showFindBar = !showFindBar
            "EXPORT" -> showExportSheet = true
            "UNDO" -> editorController.undo()?.let { content = it.first; cursorPos = it.second }
            "REDO" -> editorController.redo()?.let { content = it.first; cursorPos = it.second }
            "TOGGLE_SPLIT" -> viewMode = if (viewMode == ViewMode.SPLIT) ViewMode.FOCUS else ViewMode.SPLIT
            "NEXT_SLOT" -> editorController.jumpNextSlot()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(palette.surface)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                repository.writeFile(docMeta.id, activeFile, content)
                onBack()
            }) {
                VIcon("back", palette.inkPrimary, 20.dp)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { showOutlineSheet = true }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            ) {
                Text(
                    text = docMeta.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${metrics.proseWords} words · ${metrics.equations} eq",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkTertiary
                    )
                    if (diagnostics.isNotEmpty()) {
                        Text(
                            text = "${diagnostics.size} issue${if (diagnostics.size > 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.warning,
                            modifier = Modifier.clickable { showDiagnosticsSheet = true }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.recessed)
                    .padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    Triple(ViewMode.FOCUS, "edit", "Focus"),
                    Triple(ViewMode.SPLIT, "split", "Split"),
                    Triple(ViewMode.PROOF, "eye", "Proof")
                ).forEach { (mode, icon, _) ->
                    val active = viewMode == mode
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 30.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.surface else Color.Transparent)
                            .clickable {
                                VellumHaptics.tap(view)
                                viewMode = mode
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        VIcon(icon, if (active) palette.accent else palette.inkSecondary, 16.dp)
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            IconButton(onClick = { showExportSheet = true }) {
                VIcon("share", palette.accent, 19.dp)
            }

            IconButton(onClick = { showMoreSheet = true }) {
                VIcon("more", palette.inkPrimary, 19.dp)
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)

        // Project File Strip: every non-main file (including references.bib) has a clean delete '×' control
        if (docMeta.isProject || projectFilesList.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.surface)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                projectFilesList.forEach { fname ->
                    val selected = fname == activeFile
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) palette.accentSoft else palette.recessed)
                            .clickable {
                                if (fname != activeFile) {
                                    repository.writeFile(docMeta.id, activeFile, content)
                                    activeFile = fname
                                    content = repository.readFile(docMeta.id, fname)
                                }
                            }
                            .padding(start = 10.dp, end = if (fname == "main.tex") 10.dp else 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = fname,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            color = if (selected) palette.accent else palette.inkSecondary,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                        if (fname != "main.tex") {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable {
                                        VellumHaptics.tap(view)
                                        deleteFileConfirm = fname
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                VIcon("close", palette.inkTertiary, 11.dp)
                            }
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.recessed)
                        .clickable { showNewFileDialog = true }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    Text("+ File", style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary)
                }
            }
            HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
        }

        AnimatedVisibility(visible = showFindBar) {
            FindReplaceBar(
                query = findQuery,
                replaceText = replaceQuery,
                useRegex = findRegex,
                source = content,
                onQueryChange = { findQuery = it },
                onReplaceChange = { replaceQuery = it },
                onToggleRegex = { findRegex = !findRegex },
                onJumpMatch = { s, e -> editorController.selectRange(s, e) },
                onReplaceAll = {
                    if (findQuery.isNotEmpty()) {
                        editorController.recordUndoState(content, cursorPos, force = true)
                        content = if (findRegex) {
                            try { content.replace(Regex(findQuery), replaceQuery) } catch (_: Exception) { content }
                        } else {
                            content.replace(findQuery, replaceQuery)
                        }
                    }
                },
                onClose = { showFindBar = false }
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { containerHeightPx = it.height.toFloat().coerceAtLeast(300f) }
        ) {
            if (viewMode == ViewMode.FOCUS) {
                Box(Modifier.fillMaxSize()) {
                    LatexCodeEditorPane(
                        text = content,
                        controller = editorController,
                        fontChoice = editorFont,
                        showLineNumbers = showLineNumbers,
                        diagnostics = diagnostics,
                        onTextAndCursorChanged = { t, c ->
                            content = t
                            cursorPos = c
                        },
                        onShortcutTriggered = { handleShortcut(it) },
                        modifier = Modifier.fillMaxSize()
                    )

                    LiveMathLensOverlay(
                        activeMath = activeMath,
                        macros = combinedLensMacros,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(if (viewMode == ViewMode.PROOF) 1f else splitRatio.coerceIn(0.25f, 0.75f))
                    ) {
                        LatexPreviewPane(
                            controller = previewController,
                            source = compiledMainSource,
                            bibContent = bibContent,
                            projectFiles = subTexMap,
                            docId = docMeta.id,
                            userMacros = userMacroMap,
                            config = exportConfig,
                            modifier = Modifier.fillMaxSize(),
                            onTapLine = { line ->
                                VellumHaptics.tick(view)
                                if (viewMode == ViewMode.PROOF) viewMode = ViewMode.FOCUS
                                editorController.jumpToLine(line)
                            },
                            onEquationLongPress = { tex ->
                                VellumHaptics.confirm(view)
                                selectedEquationAction = tex
                            },
                            onEquationSvgReady = { svg, _ ->
                                onSaveEquationSvg(svg, "${docMeta.title}_equation.svg")
                            }
                        )

                        if (viewMode == ViewMode.PROOF) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 14.dp)
                                    .shadow(8.dp, RoundedCornerShape(24.dp), spotColor = palette.inkPrimary.copy(alpha = 0.16f))
                                    .clip(RoundedCornerShape(24.dp))
                                    .background(palette.surfaceTranslucent)
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(24.dp))
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(
                                    PaperTheme.WHITE to "White",
                                    PaperTheme.IVORY to "Ivory",
                                    PaperTheme.DARK to "Night"
                                ).forEach { (theme, lbl) ->
                                    val active = exportConfig.paperTheme == theme
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(20.dp))
                                            .background(if (active) palette.accent else Color.Transparent)
                                            .clickable {
                                                VellumHaptics.tap(view)
                                                exportConfig = exportConfig.copy(paperTheme = theme)
                                            }
                                            .padding(horizontal = 16.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            lbl,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (active) Color.White else palette.inkPrimary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (viewMode == ViewMode.SPLIT) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(24.dp)
                                .background(palette.surface)
                                .border(0.5.dp, palette.hairline)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = { isDraggingSplit = true },
                                        onDragCancel = { isDraggingSplit = false },
                                        onDragEnd = {
                                            isDraggingSplit = false
                                            val detents = listOf(0.35f, 0.50f, 0.65f)
                                            val nearest = detents.minByOrNull { abs(it - splitRatio) }
                                            if (nearest != null && abs(nearest - splitRatio) < 0.06f) {
                                                splitRatio = nearest
                                                VellumHaptics.tick(view)
                                            }
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            splitRatio = (splitRatio + dragAmount / containerHeightPx).coerceIn(0.25f, 0.75f)
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDraggingSplit) {
                                Text(
                                    text = "${(splitRatio * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.accent
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .width(40.dp)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(palette.inkTertiary.copy(alpha = 0.55f))
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight((1f - splitRatio).coerceIn(0.25f, 0.75f))
                        ) {
                            LatexCodeEditorPane(
                                text = content,
                                controller = editorController,
                                fontChoice = editorFont,
                                showLineNumbers = showLineNumbers,
                                diagnostics = diagnostics,
                                onTextAndCursorChanged = { t, c ->
                                    content = t
                                    cursorPos = c
                                },
                                onShortcutTriggered = { handleShortcut(it) },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        if (viewMode != ViewMode.PROOF) {
            ContextualSymbolRail(
                completions = completions,
                canUndo = editorController.canUndo(),
                canRedo = editorController.canRedo(),
                onInsert = { ins, rep -> editorController.insertSnippet(ins, rep) },
                onNextSlot = { editorController.jumpNextSlot() },
                onTrackpadDelta = { delta -> editorController.moveCursorByDelta(delta) },
                onUndo = { editorController.undo()?.let { content = it.first; cursorPos = it.second } },
                onRedo = { editorController.redo()?.let { content = it.first; cursorPos = it.second } },
                onOpenSymbols = { showSymbolSheet = true },
                onOpenTable = { showTableSheet = true }
            )
        }
    }

    if (showSymbolSheet) {
        SymbolDictionarySheet(
            onDismiss = { showSymbolSheet = false },
            onInsert = { cmd -> editorController.insertSnippet(cmd) }
        )
    }

    if (showTableSheet) {
        TableAndMatrixStudioSheet(
            onDismiss = { showTableSheet = false },
            onInsertLatex = { latex -> editorController.insertSnippet(latex) }
        )
    }

    if (showExportSheet) {
        PdfExportStudioSheet(
            docTitle = docMeta.title,
            docId = docMeta.id,
            source = compiledMainSource,
            bibContent = bibContent,
            projectFiles = subTexMap,
            userMacros = userMacroMap,
            initialConfig = exportConfig,
            onConfigChanged = { exportConfig = it },
            onPdfReadyToSave = { file -> onSavePdfFile(file, "${docMeta.title}.pdf") },
            onPdfReadyToShare = { file -> onShareFile(file, "application/pdf") },
            onExportTex = {
                val wrapped = repository.wrapStandaloneLatex(docMeta.title, compiledMainSource)
                onSaveTexFile(wrapped, "${docMeta.title}.tex")
            },
            onExportZip = {
                val zip = File(context.cacheDir, "${docMeta.title.replace(" ", "_")}.zip")
                repository.exportProjectZip(docMeta.id, zip)
                onSaveZipFile(zip, "${docMeta.title}.zip")
            },
            onDismiss = { showExportSheet = false }
        )
    }

    if (showOutlineSheet) {
        ModalBottomSheet(onDismissRequest = { showOutlineSheet = false }, containerColor = palette.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp).padding(bottom = 24.dp)) {
                Text("Document Outline", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
                Spacer(Modifier.height(10.dp))
                if (outline.isEmpty()) {
                    Text("No sections, figures, or TODO markers yet.", style = MaterialTheme.typography.bodyMedium, color = palette.inkSecondary)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(outline) { node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        showOutlineSheet = false
                                        viewMode = if (viewMode == ViewMode.PROOF) ViewMode.FOCUS else viewMode
                                        editorController.jumpToLine(node.line)
                                    }
                                    .padding(start = (node.level * 14).dp, top = 9.dp, bottom = 9.dp, end = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = node.title,
                                    style = if (node.level <= 1) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                                    color = if (node.kind == "todo") palette.warning else palette.inkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("L${node.line}", style = MaterialTheme.typography.labelSmall, color = palette.inkTertiary)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDiagnosticsSheet) {
        ModalBottomSheet(onDismissRequest = { showDiagnosticsSheet = false }, containerColor = palette.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
                Text("Diagnostics & Quick Fixes", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
                Spacer(Modifier.height(10.dp))
                if (diagnostics.isEmpty()) {
                    Text("All delimiters and environments are cleanly balanced.", style = MaterialTheme.typography.bodyMedium, color = palette.success)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 360.dp)) {
                        items(diagnostics) { d ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(palette.canvas)
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
                                    .clickable {
                                        showDiagnosticsSheet = false
                                        editorController.jumpToLine(d.line)
                                    }
                                    .padding(12.dp)
                            ) {
                                Text("Line ${d.line}", style = MaterialTheme.typography.labelSmall, color = palette.warning)
                                Spacer(Modifier.height(2.dp))
                                Text(d.message, style = MaterialTheme.typography.bodyMedium, color = palette.inkPrimary)
                                if (d.quickFixLabel != null && d.quickFixInsert != null && d.quickFixReplaceStart >= 0) {
                                    Spacer(Modifier.height(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(palette.accentSoft)
                                            .clickable {
                                                val s = d.quickFixReplaceStart.coerceIn(0, content.length)
                                                val e = d.quickFixReplaceEnd.coerceIn(s, content.length)
                                                val fixed = content.substring(0, s) + d.quickFixInsert + content.substring(e)
                                                editorController.recordUndoState(content, cursorPos, force = true)
                                                content = fixed
                                                showDiagnosticsSheet = false
                                            }
                                            .padding(horizontal = 10.dp, vertical = 5.dp)
                                    ) {
                                        Text("Quick Fix: ${d.quickFixLabel}", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        VersionHistorySheet(
            docId = docMeta.id,
            activeFile = activeFile,
            currentContent = content,
            repository = repository,
            onRestore = { restored ->
                editorController.recordUndoState(content, cursorPos, force = true)
                content = restored
                showHistorySheet = false
            },
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showSnippetsSheet) {
        SnippetsManagerSheet(
            snippets = userSnippets,
            onSave = { updated ->
                userSnippets = updated
                repository.saveSnippets(updated)
            },
            onInsert = { body ->
                editorController.insertSnippet(body)
                showSnippetsSheet = false
            },
            onDismiss = { showSnippetsSheet = false }
        )
    }

    if (showMoreSheet) {
        ModalBottomSheet(onDismissRequest = { showMoreSheet = false }, containerColor = palette.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
                Text("Document Tools", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.recessed)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceAround
                ) {
                    MetricPill("${metrics.proseWords}", "Words")
                    MetricPill("${metrics.equations}", "Equations")
                    MetricPill("~${metrics.readingMinutes}m", "Read Time")
                    MetricPill("~${metrics.estimatedPages}", "Pages")
                }

                Spacer(Modifier.height(14.dp))

                ToolRow("Find & Replace", "Search text or regex") { showMoreSheet = false; showFindBar = true }
                ToolRow("Insert Image / Figure", "Copy local image into project figures/") {
                    showMoreSheet = false
                    onRequestPickImage { relPath ->
                        val snippet = "\n\\begin{figure}[htbp]\n  \\centering\n  \\includegraphics[width=0.8\\linewidth]{$relPath}\n  \\caption{•}\n  \\label{fig:•}\n\\end{figure}\n"
                        editorController.insertSnippet(snippet)
                    }
                }
                ToolRow("Version Timeline & Diff", "Save checkpoints and compare changes") { showMoreSheet = false; showHistorySheet = true }
                ToolRow("Custom Macros & Snippets", "Manage personal shortcuts like \\R, \\pd") { showMoreSheet = false; showSnippetsSheet = true }
                ToolRow("Add Project File", "Create chapter .tex or references.bib") { showMoreSheet = false; showNewFileDialog = true }

                Spacer(Modifier.height(12.dp))
                Text("Editor Typography", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EditorFontChoice.entries.forEach { fc ->
                        val active = editorFont == fc
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.accent else palette.recessed)
                                .clickable {
                                    editorFont = fc
                                    repository.setEditorFontPref(fc)
                                }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(fc.label, style = MaterialTheme.typography.labelMedium, color = if (active) Color.White else palette.inkPrimary)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Show Line Numbers", style = MaterialTheme.typography.bodyMedium, color = palette.inkPrimary)
                    Switch(checked = showLineNumbers, onCheckedChange = {
                        showLineNumbers = it
                        repository.setShowLineNumbersPref(it)
                    })
                }
            }
        }
    }

    if (showNewFileDialog) {
        var newName by remember { mutableStateOf("references.bib") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            containerColor = palette.surface,
            title = { Text("Add Project File", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Filename (.tex, .bib, .sty)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = newName.trim()
                    if (clean.isNotEmpty()) {
                        val initial = if (clean.endsWith(".bib")) repository.defaultBibTemplate() else ""
                        repository.createProjectSubFile(docMeta.id, clean, initial)
                        projectFilesList = repository.listProjectFiles(docMeta.id)
                        docMeta = docMeta.copy(isProject = true)
                        activeFile = clean
                        content = repository.readFile(docMeta.id, clean)
                        bibContent = repository.readBibContent(docMeta.id)
                    }
                    showNewFileDialog = false
                }) { Text("Create", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel", color = palette.inkSecondary) }
            }
        )
    }

    deleteFileConfirm?.let { fname ->
        AlertDialog(
            onDismissRequest = { deleteFileConfirm = null },
            containerColor = palette.surface,
            title = { Text("Delete $fname?", color = palette.inkPrimary) },
            text = { Text("This file will be permanently removed from this project.", color = palette.inkSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    repository.deleteProjectSubFile(docMeta.id, fname)
                    projectFilesList = repository.listProjectFiles(docMeta.id)
                    if (activeFile == fname) {
                        activeFile = "main.tex"
                        content = repository.readFile(docMeta.id, "main.tex")
                    }
                    bibContent = repository.readBibContent(docMeta.id)
                    subTexMap = repository.readAllSubTexFiles(docMeta.id)
                    deleteFileConfirm = null
                }) { Text("Delete", color = palette.danger) }
            },
            dismissButton = {
                TextButton(onClick = { deleteFileConfirm = null }) { Text("Cancel", color = palette.inkSecondary) }
            }
        )
    }

    selectedEquationAction?.let { eqLatex ->
        ModalBottomSheet(onDismissRequest = { selectedEquationAction = null }, containerColor = palette.surface) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
                Text("Equation Actions", style = MaterialTheme.typography.titleMedium, color = palette.inkPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    eqLatex.trim().take(120),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = palette.inkSecondary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.recessed)
                        .padding(10.dp)
                )
                Spacer(Modifier.height(12.dp))
                ToolRow("Copy LaTeX Source", "Copy raw equation to clipboard") {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("LaTeX", eqLatex))
                    Toast.makeText(context, "LaTeX copied", Toast.LENGTH_SHORT).show()
                    selectedEquationAction = null
                }
                ToolRow("Export Vector SVG Sticker", "Save crisp scalable equation SVG") {
                    previewController.requestEquationSvg(eqLatex)
                    selectedEquationAction = null
                }
            }
        }
    }
}

@Composable
private fun MetricPill(value: String, label: String) {
    val palette = LocalVellumPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleMedium, color = palette.inkPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary)
    }
}

@Composable
private fun ToolRow(title: String, subtitle: String, onClick: () -> Unit) {
    val palette = LocalVellumPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = palette.inkPrimary)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary)
    }
}

@Composable
private fun FindReplaceBar(
    query: String,
    replaceText: String,
    useRegex: Boolean,
    source: String,
    onQueryChange: (String) -> Unit,
    onReplaceChange: (String) -> Unit,
    onToggleRegex: () -> Unit,
    onJumpMatch: (Int, Int) -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit
) {
    val palette = LocalVellumPalette.current
    var matchIndex by remember { mutableIntStateOf(0) }
    val matches = remember(query, useRegex, source) {
        if (query.isEmpty()) emptyList()
        else try {
            val re = if (useRegex) Regex(query) else Regex(Regex.escape(query), RegexOption.IGNORE_CASE)
            re.findAll(source).map { it.range.first to (it.range.last + 1) }.toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(palette.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.recessed)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) Text("Find...", style = MaterialTheme.typography.bodySmall, color = palette.inkTertiary)
                BasicTextField(
                    value = query,
                    onValueChange = { onQueryChange(it); matchIndex = 0 },
                    singleLine = true,
                    textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text("${matches.size}", style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (useRegex) palette.accent else palette.recessed)
                    .clickable(onClick = onToggleRegex)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(".*", fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = if (useRegex) Color.White else palette.inkPrimary)
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.recessed)
                    .clickable(enabled = matches.isNotEmpty()) {
                        val m = matches[matchIndex % matches.size]
                        onJumpMatch(m.first, m.second)
                        matchIndex++
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("Next", style = MaterialTheme.typography.labelSmall, color = palette.inkPrimary)
            }
            IconButton(onClick = onClose, modifier = Modifier.size(30.dp)) {
                VIcon("close", palette.inkSecondary, 16.dp)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(palette.recessed)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (replaceText.isEmpty()) Text("Replace with...", style = MaterialTheme.typography.bodySmall, color = palette.inkTertiary)
                BasicTextField(
                    value = replaceText,
                    onValueChange = onReplaceChange,
                    singleLine = true,
                    textStyle = TextStyle(color = palette.inkPrimary, fontSize = 13.sp),
                    cursorBrush = SolidColor(palette.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(palette.accentSoft)
                    .clickable(onClick = onReplaceAll)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text("Replace All", style = MaterialTheme.typography.labelSmall, color = palette.accent)
            }
        }
    }
    HorizontalDivider(thickness = 0.5.dp, color = palette.hairline)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VersionHistorySheet(
    docId: String,
    activeFile: String,
    currentContent: String,
    repository: VellumRepository,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVellumPalette.current
    var snapshots by remember { mutableStateOf(repository.loadSnapshots(docId)) }
    var newLabel by remember { mutableStateOf("") }
    var diffTarget by remember { mutableStateOf<DocumentSnapshot?>(null) }
    val fmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
            Text("Version Timeline", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
            Spacer(Modifier.height(10.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = newLabel,
                    onValueChange = { newLabel = it },
                    placeholder = { Text("Checkpoint label") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        repository.saveSnapshot(docId, newLabel.ifBlank { "Manual Checkpoint" }, activeFile, currentContent)
                        snapshots = repository.loadSnapshots(docId)
                        newLabel = ""
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Save", color = Color.White)
                }
            }

            Spacer(Modifier.height(12.dp))

            if (diffTarget != null) {
                val target = diffTarget!!
                val diff = remember(target, currentContent) {
                    LatexAnalyzer.computeLineDiff(target.content, currentContent)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Diff vs '${target.label}'", style = MaterialTheme.typography.titleSmall, color = palette.inkPrimary)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Back", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary, modifier = Modifier.clickable { diffTarget = null })
                        Text("Restore", style = MaterialTheme.typography.labelMedium, color = palette.accent, modifier = Modifier.clickable { onRestore(target.content) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.canvas)
                        .padding(8.dp)
                ) {
                    items(diff) { line ->
                        val bg = when (line.type) {
                            '+' -> palette.success.copy(alpha = 0.14f)
                            '-' -> palette.danger.copy(alpha = 0.14f)
                            else -> Color.Transparent
                        }
                        Text(
                            text = "${line.type} ${line.text}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = palette.inkPrimary,
                            modifier = Modifier.fillMaxWidth().background(bg).padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.heightIn(max = 320.dp)) {
                    items(snapshots) { snap ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.canvas)
                                .border(0.5.dp, palette.hairline, RoundedCornerShape(10.dp))
                                .clickable { diffTarget = snap }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(snap.label, style = MaterialTheme.typography.titleSmall, color = palette.inkPrimary)
                                Text("${fmt.format(Date(snap.timestamp))} · ${snap.fileName}", style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary)
                            }
                            Text("Diff", style = MaterialTheme.typography.labelMedium, color = palette.accent)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SnippetsManagerSheet(
    snippets: List<UserSnippet>,
    onSave: (List<UserSnippet>) -> Unit,
    onInsert: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVellumPalette.current
    var trigger by remember { mutableStateOf("\\") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var isMacro by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = palette.surface) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 24.dp)) {
            Text("Macros & Snippets", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
            Spacer(Modifier.height(10.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = trigger, onValueChange = { trigger = it }, label = { Text("Trigger") }, singleLine = true, modifier = Modifier.weight(0.4f))
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.weight(0.6f))
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Expansion (use • for tab stops)") }, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isMacro, onCheckedChange = { isMacro = it })
                    Text("Register as KaTeX Math Macro", style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary)
                }
                TextButton(onClick = {
                    if (trigger.length > 1 && body.isNotBlank()) {
                        val item = UserSnippet(
                            id = UUID.randomUUID().toString().take(8),
                            trigger = trigger.trim(),
                            title = title.ifBlank { trigger.trim() },
                            body = body,
                            isMacro = isMacro,
                            macroExpansion = if (isMacro) body else ""
                        )
                        onSave(listOf(item) + snippets)
                        trigger = "\\"; title = ""; body = ""
                    }
                }) { Text("Add", color = palette.accent, fontWeight = FontWeight.SemiBold) }
            }

            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.heightIn(max = 260.dp)) {
                items(snippets) { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.canvas)
                            .clickable { onInsert(s.body) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${s.trigger}  —  ${s.title}", fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = palette.accent)
                            Text(s.body.replace("\n", " "), style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            "Delete",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.danger,
                            modifier = Modifier.clickable { onSave(snippets.filterNot { it.id == s.id }) }.padding(start = 10.dp)
                        )
                    }
                }
            }
        }
    }
}
