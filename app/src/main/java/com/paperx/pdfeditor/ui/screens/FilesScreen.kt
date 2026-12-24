package com.paperx.pdfeditor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.ui.FileFilterTab
import com.paperx.pdfeditor.ui.FileSortOrder
import com.paperx.pdfeditor.ui.components.PaperXEmptyState
import com.paperx.pdfeditor.ui.components.PaperXSearchBar
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.PdfBadgeIcon
import com.paperx.pdfeditor.ui.theme.PaperXGold
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils

@Composable
fun FilesScreen(
    title: String = "My Files",
    documents: List<PdfDocumentEntity>,
    selectedTab: FileFilterTab,
    showTabs: Boolean = true,
    searchQuery: String,
    sortOrder: FileSortOrder,
    onSelectTab: (FileFilterTab) -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (FileSortOrder) -> Unit,
    onImportPdf: () -> Unit,
    onOpenDoc: (PdfDocumentEntity) -> Unit,
    onEditDoc: (PdfDocumentEntity) -> Unit,
    onSplitDoc: (PdfDocumentEntity) -> Unit,
    onCompressDoc: (PdfDocumentEntity) -> Unit,
    onRotateDoc: (PdfDocumentEntity) -> Unit,
    onCropDoc: (PdfDocumentEntity) -> Unit,
    onProtectDoc: (PdfDocumentEntity) -> Unit,
    onToggleFavorite: (PdfDocumentEntity) -> Unit,
    onRenameDoc: (PdfDocumentEntity, String) -> Unit,
    onDuplicateDoc: (PdfDocumentEntity) -> Unit,
    onShareDoc: (PdfDocumentEntity) -> Unit,
    onExportDoc: (PdfDocumentEntity) -> Unit,
    onDeleteDoc: (PdfDocumentEntity) -> Unit,
) {
    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var infoTarget by remember { mutableStateOf<PdfDocumentEntity?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PaperXTopBar(
                title = title,
                actions = {
                    IconButton(
                        onClick = { showSearch = !showSearch },
                        modifier = Modifier.testTag("files_search_toggle"),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search files", tint = PaperXWhite)
                    }
                    Box {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier.testTag("files_sort_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = "Sort files", tint = PaperXWhite)
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            FileSortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = order.label,
                                            fontWeight = if (order == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    },
                                    onClick = {
                                        onSortChange(order)
                                        showSortMenu = false
                                    },
                                )
                            }
                        }
                    }
                },
            )

            if (showSearch) {
                PaperXSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = "Filter by file name…",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }

            if (showTabs) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FileFilterTab.entries.forEach { tab ->
                        val active = tab == selectedTab
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = if (active) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .clickable { onSelectTab(tab) }
                                .testTag("files_tab_${tab.name.lowercase()}"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            ) {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }

            if (documents.isEmpty()) {
                val (emptyTitle, emptySub) = when {
                    !showTabs || selectedTab == FileFilterTab.FAVORITES ->
                        "No favorites yet" to "Star important PDFs so they stay right at your fingertips."
                    selectedTab == FileFilterTab.RECENT ->
                        "No recent documents" to "PDFs you open or create offline will appear here."
                    else ->
                        "Your PDF library is empty" to "Tap + to import a PDF from your device using the system document picker."
                }
                PaperXEmptyState(
                    title = emptyTitle,
                    subtitle = emptySub,
                    primaryButtonLabel = "Import PDF",
                    onPrimaryClick = onImportPdf,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(documents, key = { it.id }) { doc ->
                        PdfFileRow(
                            doc = doc,
                            onOpen = { onOpenDoc(doc) },
                            onEdit = { onEditDoc(doc) },
                            onSplit = { onSplitDoc(doc) },
                            onCompress = { onCompressDoc(doc) },
                            onRotate = { onRotateDoc(doc) },
                            onCrop = { onCropDoc(doc) },
                            onProtect = { onProtectDoc(doc) },
                            onToggleFavorite = { onToggleFavorite(doc) },
                            onRename = { renameTarget = doc },
                            onDuplicate = { onDuplicateDoc(doc) },
                            onShare = { onShareDoc(doc) },
                            onExport = { onExportDoc(doc) },
                            onInfo = { infoTarget = doc },
                            onDelete = { deleteTarget = doc },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onImportPdf,
            shape = CircleShape,
            containerColor = PaperXRed,
            contentColor = PaperXWhite,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("files_import_fab"),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Import PDF")
        }
    }

    renameTarget?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.displayName.removeSuffix(".pdf")) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameDoc(target, text)
                        renameTarget = null
                    },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete PDF?") },
            text = { Text("This permanently removes \"${target.displayName}\" from PaperX storage.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDoc(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }

    infoTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { infoTarget = null },
            title = { Text("File Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    InfoLine("Name", target.displayName)
                    InfoLine("Size", FormatUtils.formatFileSize(target.sizeBytes))
                    InfoLine("Pages", if (target.pageCount > 0) target.pageCount.toString() else "Locked")
                    InfoLine("Protected", if (target.isPasswordProtected) "Yes (Password)" else "No")
                    InfoLine("Added", FormatUtils.formatTimestamp(target.createdAt))
                }
            },
            confirmButton = {
                TextButton(onClick = { infoTarget = null }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "$label: ",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PdfFileRow(
    doc: PdfDocumentEntity,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onSplit: () -> Unit,
    onCompress: () -> Unit,
    onRotate: () -> Unit,
    onCrop: () -> Unit,
    onProtect: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .testTag("file_row_${doc.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PdfBadgeIcon(isLocked = doc.isPasswordProtected, size = 44.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                val pagesLabel = when {
                    doc.isPasswordProtected && doc.pageCount == 0 -> "Locked"
                    doc.pageCount == 1 -> "1 page"
                    else -> "${doc.pageCount} pages"
                }
                Text(
                    text = "${FormatUtils.formatFileSize(doc.sizeBytes)} • ${FormatUtils.formatTimestamp(doc.lastOpenedAt.takeIf { it > 0 } ?: doc.createdAt)} • $pagesLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (doc.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = if (doc.isFavorite) "Remove from favorites" else "Add to favorites",
                    tint = if (doc.isFavorite) PaperXGold else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "More actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(text = { Text("Open Reader") }, onClick = { menuExpanded = false; onOpen() })
                    DropdownMenuItem(text = { Text("Edit & Sign") }, onClick = { menuExpanded = false; onEdit() })
                    DropdownMenuItem(text = { Text("Split PDF") }, onClick = { menuExpanded = false; onSplit() })
                    DropdownMenuItem(text = { Text("Compress PDF") }, onClick = { menuExpanded = false; onCompress() })
                    DropdownMenuItem(text = { Text("Rotate Pages") }, onClick = { menuExpanded = false; onRotate() })
                    DropdownMenuItem(text = { Text("Crop Pages") }, onClick = { menuExpanded = false; onCrop() })
                    DropdownMenuItem(text = { Text(if (doc.isPasswordProtected) "Unlock PDF" else "Protect PDF") }, onClick = { menuExpanded = false; onProtect() })
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuExpanded = false; onRename() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menuExpanded = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Save As…") }, onClick = { menuExpanded = false; onExport() })
                    DropdownMenuItem(text = { Text("Share") }, onClick = { menuExpanded = false; onShare() })
                    DropdownMenuItem(text = { Text("File Details") }, onClick = { menuExpanded = false; onInfo() })
                    DropdownMenuItem(text = { Text("Delete", color = PaperXRed) }, onClick = { menuExpanded = false; onDelete() })
                }
            }
        }
    }
}
