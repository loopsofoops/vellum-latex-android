package com.vellum.latex

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import androidx.core.content.FileProvider
import com.vellum.latex.data.VellumDocument
import com.vellum.latex.data.VellumRepository
import com.vellum.latex.ui.editor.EditorScreen
import com.vellum.latex.ui.library.LibraryScreen
import com.vellum.latex.ui.theme.VellumHaptics
import com.vellum.latex.ui.theme.VellumTheme
import java.io.File
import java.io.FileInputStream

class MainActivity : ComponentActivity() {

    private lateinit var repository: VellumRepository
    private var activeDocState = mutableStateOf<VellumDocument?>(null)

    private var pendingImageCallback: ((String) -> Unit)? = null
    private var pendingBinaryFileToSave: File? = null
    private var pendingTextToSave: String? = null

    private val importDocLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) handleExternalUriImport(uri)
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val doc = activeDocState.value ?: return@registerForActivityResult
        if (uri != null) {
            try {
                val name = queryDisplayName(uri) ?: "figure_${System.currentTimeMillis()}.png"
                contentResolver.openInputStream(uri)?.use { stream ->
                    val relPath = repository.saveImportedImage(doc.id, stream, name)
                    pendingImageCallback?.invoke(relPath)
                    Toast.makeText(this, "Saved to $relPath", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Image import failed", Toast.LENGTH_SHORT).show()
            }
        }
        pendingImageCallback = null
    }

    private val saveBinaryLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val src = pendingBinaryFileToSave
        if (uri != null && src != null && src.exists()) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(src).use { it.copyTo(out) }
                }
                Toast.makeText(this, "Export saved successfully", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to save file", Toast.LENGTH_SHORT).show()
            }
        }
        pendingBinaryFileToSave = null
    }

    private val saveTextLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val payload = pendingTextToSave
        if (uri != null && payload != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "File exported cleanly", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "Failed to save file", Toast.LENGTH_SHORT).show()
            }
        }
        pendingTextToSave = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        repository = VellumRepository(applicationContext)
        VellumHaptics.enabled = repository.getHapticsEnabledPref()

        // Handle incoming "Open With Vellum" .tex files
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            handleExternalUriImport(intent.data!!)
        }

        setContent {
            var themeMode by remember { mutableIntStateOf(repository.getDarkModePref()) }
            val activeDoc by activeDocState

            VellumTheme(themeMode = themeMode) {
                Crossfade(targetState = activeDoc, label = "screen") { doc ->
                    if (doc == null) {
                        LibraryScreen(
                            repository = repository,
                            themeMode = themeMode,
                            onCycleTheme = {
                                themeMode = (themeMode + 1) % 3
                                repository.setDarkModePref(themeMode)
                            },
                            onOpenDocument = { activeDocState.value = it },
                            onImportExternalFile = {
                                importDocLauncher.launch(arrayOf("text/*", "application/zip", "application/x-tex", "*/*"))
                            }
                        )
                    } else {
                        EditorScreen(
                            document = doc,
                            repository = repository,
                            onBack = { activeDocState.value = null },
                            onRequestPickImage = { cb ->
                                pendingImageCallback = cb
                                pickImageLauncher.launch(arrayOf("image/*"))
                            },
                            onSavePdfFile = { file, suggestedName ->
                                pendingBinaryFileToSave = file
                                saveBinaryLauncher.launch(suggestedName)
                            },
                            onShareFile = { file, mime ->
                                shareLocalFile(file, mime)
                            },
                            onSaveTexFile = { texContent, suggestedName ->
                                pendingTextToSave = texContent
                                saveTextLauncher.launch(suggestedName)
                            },
                            onSaveZipFile = { zipFile, suggestedName ->
                                pendingBinaryFileToSave = zipFile
                                saveBinaryLauncher.launch(suggestedName)
                            },
                            onSaveEquationSvg = { svgMarkup, suggestedName ->
                                pendingTextToSave = svgMarkup
                                saveTextLauncher.launch(suggestedName)
                            }
                        )
                    }
                }
            }
        }
    }

    private fun handleExternalUriImport(uri: Uri) {
        try {
            val name = queryDisplayName(uri) ?: "Imported_Document.tex"
            if (name.endsWith(".zip", ignoreCase = true)) {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val imported = repository.importZipProject(name, stream)
                    activeDocState.value = imported
                    Toast.makeText(this, "Imported project ${imported.title}", Toast.LENGTH_SHORT).show()
                }
            } else {
                val text = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                val imported = repository.createDocument(
                    title = name.substringBeforeLast("."),
                    initialContent = text,
                    isProject = false,
                    tags = listOf("Imported")
                )
                activeDocState.value = imported
                Toast.makeText(this, "Opened ${imported.title}", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Could not open file", Toast.LENGTH_SHORT).show()
        }
    }

    private fun shareLocalFile(file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "Share via"))
        } catch (e: Exception) {
            Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        } catch (_: Exception) {
            null
        }
    }
}
