package com.vellum.latex.ui.export

import android.content.Context
import android.print.PdfPrint
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vellum.latex.data.*
import com.vellum.latex.ui.preview.LatexPreviewPane
import com.vellum.latex.ui.preview.PreviewController
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumHaptics
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfExportStudioSheet(
    docTitle: String,
    docId: String,
    source: String,
    bibContent: String,
    projectFiles: Map<String, String>,
    userMacros: Map<String, String>,
    initialConfig: ExportConfig,
    onConfigChanged: (ExportConfig) -> Unit,
    onPdfReadyToSave: (File) -> Unit,
    onPdfReadyToShare: (File) -> Unit,
    onExportTex: () -> Unit,
    onExportZip: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVellumPalette.current
    val context = LocalContext.current
    val view = LocalView.current
    var config by remember { mutableStateOf(initialConfig.copy(paperTheme = PaperTheme.WHITE)) }
    val printPreviewController = remember { PreviewController() }
    var isExporting by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    fun generateVectorPdf(onSuccess: (File) -> Unit) {
        val wv = printPreviewController.webView
        if (wv == null || !printPreviewController.isPageReady) {
            statusMsg = "Preview is still formatting, try again in a moment."
            return
        }
        isExporting = true
        statusMsg = "Compiling publication vector PDF..."

        val mediaSize = PrintAttributes.MediaSize(
            "VELLUM_${config.paperSize.name}",
            config.paperSize.label,
            config.paperSize.widthMils,
            config.paperSize.heightMils
        )
        val attrs = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setResolution(PrintAttributes.Resolution("pdf", "pdf", 600, 600))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()

        val safeName = docTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "Vellum_Document" }
        val outFile = File(context.cacheDir, "${safeName}.pdf")
        val adapter = wv.createPrintDocumentAdapter(safeName)

        PdfPrint(attrs).print(adapter, outFile, object : PdfPrint.CallbackPrint {
            override fun onSuccess(file: File) {
                isExporting = false
                statusMsg = "Vector PDF ready (${file.length() / 1024} KB)"
                VellumHaptics.confirm(view)
                onSuccess(file)
            }

            override fun onFailure(reason: String) {
                isExporting = false
                statusMsg = "Silent PDF fallback: opening system print..."
                launchSystemPrint(context, wv, safeName, attrs)
            }
        })
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = palette.hairline) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 32.dp)
        ) {
            Text("Export Studio", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
            Text("True vector PDF with selectable text and embedded math fonts.", style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary)

            Spacer(Modifier.height(12.dp))

            // Live Print-Formatted Miniature Preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(0.5.dp, palette.hairline, RoundedCornerShape(12.dp))
            ) {
                LatexPreviewPane(
                    controller = printPreviewController,
                    source = source,
                    bibContent = bibContent,
                    projectFiles = projectFiles,
                    docId = docId,
                    userMacros = userMacros,
                    config = config,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(14.dp))

            // Paper Size Selector
            Text("Paper Format", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PaperSize.entries.forEach { sz ->
                    StudioChip(sz.label, config.paperSize == sz) {
                        config = config.copy(paperSize = sz)
                        onConfigChanged(config)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Font Family Selector
            Text("Typography", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrintFontFamily.entries.forEach { ff ->
                    StudioChip(ff.label, config.fontFamily == ff) {
                        config = config.copy(fontFamily = ff)
                        onConfigChanged(config)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Font Size & Margins
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Base Size: ${config.fontSizePt}pt", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
                    Slider(
                        value = config.fontSizePt.toFloat(),
                        onValueChange = { config = config.copy(fontSizePt = it.toInt()); onConfigChanged(config) },
                        valueRange = 9f..14f,
                        steps = 4
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("Margins: ${config.marginMm}mm", style = MaterialTheme.typography.labelMedium, color = palette.inkSecondary)
                    Slider(
                        value = config.marginMm.toFloat(),
                        onValueChange = { config = config.copy(marginMm = it.toInt()); onConfigChanged(config) },
                        valueRange = 12f..32f,
                        steps = 9
                    )
                }
            }

            // Columns & Citations
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StudioChip("Auto Col", config.columns == 0) { config = config.copy(columns = 0); onConfigChanged(config) }
                StudioChip("1-Column", config.columns == 1) { config = config.copy(columns = 1); onConfigChanged(config) }
                StudioChip("2-Column", config.columns == 2) { config = config.copy(columns = 2); onConfigChanged(config) }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BibStyle.entries.forEach { bs ->
                    StudioChip("Cite: ${bs.label}", config.bibStyle == bs) {
                        config = config.copy(bibStyle = bs)
                        onConfigChanged(config)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = config.runningHeader,
                onValueChange = { config = config.copy(runningHeader = it); onConfigChanged(config) },
                label = { Text("Running Header (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            statusMsg?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = palette.accent)
            }

            Spacer(Modifier.height(14.dp))

            // Primary PDF Actions
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { generateVectorPdf(onPdfReadyToSave) },
                    enabled = !isExporting,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent)
                ) {
                    Text(if (isExporting) "Rendering..." else "Save PDF", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { generateVectorPdf(onPdfReadyToShare) },
                    enabled = !isExporting,
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Share PDF", color = palette.inkPrimary, fontWeight = FontWeight.Medium)
                }
            }

            Spacer(Modifier.height(10.dp))

            // Secondary Formats (System Print, .tex, .zip)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryExportButton("System Print", Modifier.weight(1f)) {
                    val wv = printPreviewController.webView ?: return@SecondaryExportButton
                    val safeName = docTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "Vellum" }
                    val attrs = PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .build()
                    launchSystemPrint(context, wv, safeName, attrs)
                }
                SecondaryExportButton("Export .tex", Modifier.weight(1f), onExportTex)
                SecondaryExportButton("Project .zip", Modifier.weight(1f), onExportZip)
            }
        }
    }
}

@Composable
private fun StudioChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalVellumPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) palette.accent else palette.recessed)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) Color.White else palette.inkPrimary
        )
    }
}

@Composable
private fun SecondaryExportButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalVellumPalette.current
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.recessed)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = palette.inkPrimary)
    }
}

private fun launchSystemPrint(context: Context, webView: WebView, jobName: String, attrs: PrintAttributes) {
    try {
        val pm = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        pm.print(jobName, webView.createPrintDocumentAdapter(jobName), attrs)
    } catch (_: Exception) {
    }
}
