package com.vellum.latex.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vellum.latex.data.*
import com.vellum.latex.ui.components.VIcon
import com.vellum.latex.ui.theme.LocalVellumPalette
import com.vellum.latex.ui.theme.VellumHaptics
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    repository: VellumRepository,
    themeMode: Int,
    onCycleTheme: () -> Unit,
    onOpenDocument: (VellumDocument) -> Unit,
    onImportExternalFile: () -> Unit
) {
    val palette = LocalVellumPalette.current
    val view = LocalView.current

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<VellumDocument?>(null) }

    val documents by remember(searchQuery, activeFilter, refreshTick) {
        derivedStateOf { repository.searchDocuments(searchQuery, activeFilter) }
    }
    val dateFmt = remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = palette.canvas,
        contentWindowInsets = WindowInsets.safeDrawing,
        floatingActionButton = {
            if (activeFilter != LibraryFilter.TRASH) {
                Row(
                    modifier = Modifier
                        .shadow(10.dp, RoundedCornerShape(18.dp), spotColor = palette.accent.copy(alpha = 0.3f))
                        .clip(RoundedCornerShape(18.dp))
                        .background(palette.accent)
                        .clickable {
                            VellumHaptics.tap(view)
                            showCreateSheet = true
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VIcon("plus", Color.White, 18.dp)
                    Text("New", style = MaterialTheme.typography.titleSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 18.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Vellum", style = MaterialTheme.typography.displaySmall, color = palette.inkPrimary)
                    Text("Offline Mathematical Studio", style = MaterialTheme.typography.bodySmall, color = palette.inkTertiary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(palette.recessed)
                            .clickable {
                                VellumHaptics.tap(view)
                                onImportExternalFile()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        VIcon("folder", palette.inkPrimary, 18.dp)
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(palette.recessed)
                            .clickable {
                                VellumHaptics.tap(view)
                                onCycleTheme()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        VIcon("theme", palette.inkPrimary, 18.dp)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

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
                    if (searchQuery.isEmpty()) {
                        Text("Search titles, tags, or equations", style = MaterialTheme.typography.bodyMedium, color = palette.inkTertiary)
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = palette.inkPrimary, fontSize = 14.sp),
                        cursorBrush = SolidColor(palette.accent),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    VIcon("close", palette.inkTertiary, 16.dp, Modifier.clickable { searchQuery = "" })
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(11.dp))
                    .background(palette.recessed)
                    .padding(3.dp)
            ) {
                LibraryFilter.entries.forEach { f ->
                    val active = f == activeFilter
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) palette.surface else Color.Transparent)
                            .clickable {
                                VellumHaptics.tap(view)
                                activeFilter = f
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = f.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (active) palette.inkPrimary else palette.inkSecondary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            if (documents.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (activeFilter == LibraryFilter.TRASH) "Trash is empty" else "No manuscripts yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.inkSecondary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (activeFilter == LibraryFilter.TRASH) "Deleted items stay recoverable for 30 days." else "Tap + New to create a blank note or choose a template.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.inkTertiary
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 96.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentCard(
                            doc = doc,
                            dateText = dateFmt.format(Date(doc.updatedAt)),
                            onClick = {
                                if (!doc.isTrashed) onOpenDocument(doc)
                            },
                            onTogglePin = {
                                VellumHaptics.tap(view)
                                repository.updateDocumentMeta(doc.copy(isPinned = !doc.isPinned))
                                refreshTick++
                            },
                            onRename = { renameTarget = doc },
                            onTrashOrRestore = {
                                VellumHaptics.tap(view)
                                if (doc.isTrashed) repository.restoreFromTrash(doc.id) else repository.moveToTrash(doc.id)
                                refreshTick++
                            },
                            onDeleteForever = {
                                repository.deletePermanently(doc.id)
                                refreshTick++
                            }
                        )
                    }
                }
            }
        }
    }

    if (showCreateSheet) {
        val blanks = remember { repository.blankStarters() }
        val templates = remember { repository.builtInTemplates() }
        ModalBottomSheet(onDismissRequest = { showCreateSheet = false }, containerColor = palette.surface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 26.dp)
            ) {
                Text("New Manuscript", style = MaterialTheme.typography.headlineSmall, color = palette.inkPrimary)
                Spacer(Modifier.height(12.dp))

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 500.dp)
                ) {
                    item {
                        Text(
                            "START CLEAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkTertiary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    items(blanks) { tpl ->
                        TemplateOptionRow(tpl = tpl, highlight = true) {
                            VellumHaptics.confirm(view)
                            val created = repository.createDocument(
                                title = tpl.name,
                                initialContent = tpl.mainTex,
                                isProject = tpl.isProject,
                                bibContent = tpl.bibTex,
                                tags = emptyList()
                            )
                            showCreateSheet = false
                            refreshTick++
                            onOpenDocument(created)
                        }
                    }

                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "TEMPLATES & EXAMPLES",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.inkTertiary,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                    items(templates) { tpl ->
                        TemplateOptionRow(tpl = tpl, highlight = false) {
                            VellumHaptics.confirm(view)
                            val created = repository.createDocument(
                                title = tpl.name,
                                initialContent = tpl.mainTex,
                                isProject = tpl.isProject,
                                bibContent = tpl.bibTex,
                                tags = listOf(tpl.category)
                            )
                            showCreateSheet = false
                            refreshTick++
                            onOpenDocument(created)
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        var newTitle by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = palette.surface,
            title = { Text("Rename Document", color = palette.inkPrimary) },
            text = {
                OutlinedTextField(value = newTitle, onValueChange = { newTitle = it }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newTitle.isNotBlank()) {
                        repository.updateDocumentMeta(target.copy(title = newTitle.trim()))
                        refreshTick++
                    }
                    renameTarget = null
                }) { Text("Save", color = palette.accent) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = palette.inkSecondary) }
            }
        )
    }
}

@Composable
private fun TemplateOptionRow(
    tpl: LatexTemplate,
    highlight: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalVellumPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlight) palette.accentSoft else palette.canvas)
            .border(0.5.dp, if (highlight) palette.accent.copy(alpha = 0.25f) else palette.hairline, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tpl.name, style = MaterialTheme.typography.titleSmall, color = palette.inkPrimary)
                if (tpl.isProject) {
                    Text(
                        "PROJECT",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(palette.accentSoft)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = palette.inkSecondary)
        }
        VIcon(if (tpl.isProject) "folder" else "doc", if (highlight) palette.accent else palette.inkTertiary, 18.dp)
    }
}

@Composable
private fun DocumentCard(
    doc: VellumDocument,
    dateText: String,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onTrashOrRestore: () -> Unit,
    onDeleteForever: () -> Unit
) {
    val palette = LocalVellumPalette.current
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surface)
            .border(0.5.dp, palette.hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                VIcon(if (doc.isProject) "folder" else "doc", if (doc.isPinned) palette.accent else palette.inkTertiary, 17.dp)
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.inkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                    VIcon("more", palette.inkTertiary, 17.dp)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!doc.isTrashed) {
                        DropdownMenuItem(
                            text = { Text(if (doc.isPinned) "Unpin" else "Pin to Top") },
                            onClick = { menuOpen = false; onTogglePin() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { menuOpen = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Trash", color = palette.danger) },
                            onClick = { menuOpen = false; onTrashOrRestore() }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text("Restore") },
                            onClick = { menuOpen = false; onTrashOrRestore() }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Permanently", color = palette.danger) },
                            onClick = { menuOpen = false; onDeleteForever() }
                        )
                    }
                }
            }
        }

        if (doc.previewSnippet.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = doc.previewSnippet,
                fontFamily = FontFamily.Serif,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
                color = palette.inkSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$dateText · ${doc.wordCount} words",
                style = MaterialTheme.typography.labelSmall,
                color = palette.inkTertiary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (doc.isPinned) {
                    Text(
                        "Pinned",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.accentSoft)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                if (doc.isProject) {
                    Text(
                        "Project",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.inkSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(palette.recessed)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}
