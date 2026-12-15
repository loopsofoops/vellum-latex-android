package com.vellum.latex.ui.builders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vellum.latex.engine.SymbolCatalog
import com.vellum.latex.ui.components.VIcon
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumHaptics

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SymbolDictionarySheet(
    onDismiss: () -> Unit,
    onInsert: (String) -> Unit
) {
    val palette = LocalVellumPalette.current
    val view = LocalView.current
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val filtered = remember(query, selectedCategory) {
        SymbolCatalog.search(query, selectedCategory)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.hairline) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .padding(horizontal = 16.dp)
        ) {
            Text("Symbol Dictionary", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
            Spacer(Modifier.height(10.dp))

            // Natural-language offline search field
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.recessed)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VIcon("search", palette.inkTertiary, 17.dp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text("Search by name or concept (e.g. approximately, gradient)", style = MaterialTheme.typography.bodyMedium, color = palette.inkTertiary)
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + SymbolCatalog.categories).forEach { cat ->
                    val active = cat == selectedCategory
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (active) palette.accent else palette.recessed)
                            .clickable {
                                VellumHaptics.tap(view)
                                selectedCategory = cat
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = cat,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) Color.White else palette.inkSecondary
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 82.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 28.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered) { sym ->
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.canvas)
                            .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
                            .clickable {
                                VellumHaptics.tap(view)
                                onInsert(sym.command)
                                onDismiss()
                            }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(sym.glyph, fontSize = 20.sp, color = palette.inkPrimary, maxLines = 1)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            sym.command.replace("•", ""),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            color = palette.inkSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableAndMatrixStudioSheet(
    onDismiss: () -> Unit,
    onInsertLatex: (String) -> Unit
) {
    val palette = LocalVellumPalette.current
    val view = LocalView.current
    var mode by remember { mutableStateOf("TABLE") } // "TABLE" or "MATRIX"

    // Table state
    var rows by remember { mutableIntStateOf(3) }
    var cols by remember { mutableIntStateOf(3) }
    var useBooktabs by remember { mutableStateOf(true) }
    var caption by remember { mutableStateOf("") }
    var colAligns by remember { mutableStateOf(listOf("l", "c", "c", "c", "c", "c")) }
    val cells = remember {
        mutableStateMapOf<Pair<Int, Int>, String>().apply {
            put(0 to 0, "Parameter")
            put(0 to 1, "Value")
            put(0 to 2, "Unit")
        }
    }

    // Matrix state
    var matEnv by remember { mutableStateOf("bmatrix") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.hairline) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 4.dp)
                .padding(bottom = 32.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (mode == "TABLE") "Table Studio" else "Matrix Studio",
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.inkPrimary
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.recessed)
                        .padding(3.dp)
                ) {
                    listOf("TABLE" to "Table", "MATRIX" to "Matrix").forEach { (id, lbl) ->
                        val active = mode == id
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) palette.surface else Color.Transparent)
                                .clickable { VellumHaptics.tap(view); mode = id }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(lbl, style = MaterialTheme.typography.labelMedium, color = if (active) palette.inkPrimary else palette.inkSecondary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Dimension controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DimensionStepper("Rows", rows, 1..8) { rows = it }
                DimensionStepper("Cols", cols, 1..6) { cols = it }
            }

            Spacer(Modifier.height(12.dp))

            if (mode == "TABLE") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Publication booktabs rules", style = MaterialTheme.typography.bodyMedium, color = palette.inkPrimary)
                    Switch(checked = useBooktabs, onCheckedChange = { useBooktabs = it })
                }

                // Alignment per column
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    for (c in 0 until cols) {
                        val cur = colAligns.getOrElse(c) { "c" }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.recessed)
                                .clickable {
                                    val next = when (cur) { "l" -> "c"; "c" -> "r"; else -> "l" }
                                    colAligns = colAligns.toMutableList().also { if (c < it.size) it[c] = next }
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("Col ${c + 1}: ${cur.uppercase()}", style = MaterialTheme.typography.labelSmall, color = palette.inkSecondary)
                        }
                    }
                }
            } else {
                // Bracket environment picker
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "bmatrix" to "[ ]",
                        "pmatrix" to "( )",
                        "vmatrix" to "| |",
                        "Bmatrix" to "{ }",
                        "cases" to "{ cases"
                    ).forEach { (env, label) ->
                        val active = matEnv == env
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.accent else palette.recessed)
                                .clickable { VellumHaptics.tap(view); matEnv = env }
                                .padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Text(label, fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = if (active) Color.White else palette.inkPrimary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Interactive editable grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
                    .background(palette.canvas)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (r in 0 until rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (c in 0 until cols) {
                            val key = r to c
                            val valStr = cells[key] ?: ""
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (mode == "TABLE" && r == 0) palette.accentSoft else palette.surface)
                                    .border(0.5.dp, palette.hairline, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                BasicTextField(
                                    value = valStr,
                                    onValueChange = { cells[key] = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = palette.inkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (mode == "TABLE" && r == 0) FontWeight.SemiBold else FontWeight.Normal,
                                        textAlign = TextAlign.Center
                                    ),
                                    cursorBrush = SolidColor(palette.accent),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            if (mode == "TABLE") {
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = caption,
                    onValueChange = { caption = it },
                    label = { Text("Table Caption (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = {
                    VellumHaptics.confirm(view)
                    val latex = if (mode == "TABLE") {
                        buildString {
                            val spec = (0 until cols).joinToString("") { colAligns.getOrElse(it) { "c" } }
                            if (caption.isNotBlank()) {
                                append("\\begin{table}[htbp]\n\\centering\n")
                            }
                            append("\\begin{tabular}{$spec}\n")
                            append(if (useBooktabs) "\\toprule\n" else "\\hline\n")
                            for (r in 0 until rows) {
                                val rowCells = (0 until cols).joinToString(" & ") { c -> cells[r to c].orEmpty().ifBlank { "•" } }
                                append("  $rowCells \\\\\n")
                                if (r == 0 && rows > 1) {
                                    append(if (useBooktabs) "\\midrule\n" else "\\hline\n")
                                }
                            }
                            append(if (useBooktabs) "\\bottomrule\n" else "\\hline\n")
                            append("\\end{tabular}")
                            if (caption.isNotBlank()) {
                                append("\n\\caption{$caption}\n\\label{tab:table1}\n\\end{table}")
                            }
                        }
                    } else {
                        buildString {
                            append("\\[\n\\begin{$matEnv}\n")
                            for (r in 0 until rows) {
                                val rowCells = (0 until cols).joinToString(" & ") { c -> cells[r to c].orEmpty().ifBlank { "•" } }
                                append("  $rowCells")
                                if (r < rows - 1) append(" \\\\")
                                append("\n")
                            }
                            append("\\end{$matEnv}\n\\]")
                        }
                    }
                    onInsertLatex(latex)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
            ) {
                Text(if (mode == "TABLE") "Insert LaTeX Table" else "Insert LaTeX Matrix", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun RowScope.DimensionStepper(label: String, value: Int, range: IntRange, onChange: (Int) -> Unit) {
    val palette = LocalVellumPalette.current
    Row(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.recessed)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "−",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (value > range.first) palette.accent else palette.inkTertiary,
                modifier = Modifier.clickable(enabled = value > range.first) { onChange(value - 1) }.padding(horizontal = 4.dp)
            )
            Text("$value", style = MaterialTheme.typography.titleSmall, color = palette.inkPrimary)
            Text(
                "+",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = if (value < range.last) palette.accent else palette.inkTertiary,
                modifier = Modifier.clickable(enabled = value < range.last) { onChange(value + 1) }.padding(horizontal = 4.dp)
            )
        }
    }
}
