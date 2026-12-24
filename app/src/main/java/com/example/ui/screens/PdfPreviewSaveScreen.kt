package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PdfDocumentEntity
import com.example.data.repo.DocumentRepository
import com.example.pdf.NativePdfRenderer
import com.example.ui.components.PaperXTopBar
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXWhite
import com.example.util.FormatUtils
import com.example.util.ShareExportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Dedicated full-screen PDF Preview & Save page replacing the old result popup dialog.
 * Shows an editable PDF filename (defaulting to PaperX_Document_XXX.pdf), responsive page
 * thumbnail grid with page numbers, tap-to-edit-page navigation, quick follow-up tool chips,
 * Save PDF / Save As / Share PDF actions, status feedback, and an unsaved-changes guard.
 */
@Composable
fun PdfPreviewSaveScreen(
    docId: Long,
    initiallyUnsaved: Boolean,
    repository: DocumentRepository,
    onSetBusy: (String?) -> Unit,
    onPostMessage: (String) -> Unit,
    onOpenReader: (Long) -> Unit,
    onEditPage: (Long, Int) -> Unit,
    onOrganize: (Long) -> Unit,
    onWatermark: (Long) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var doc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var fileNameInput by remember { mutableStateOf("") }
    var originalName by remember { mutableStateOf("") }
    var isSaved by remember { mutableStateOf(!initiallyUnsaved) }
    var isSaving by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) } // (isSuccess, msg)
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var pageCount by remember { mutableIntStateOf(0) }
    var isLocked by remember { mutableStateOf(false) }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { destUri ->
        val current = doc ?: return@rememberLauncherForActivityResult
        if (destUri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    ShareExportUtils.exportToUri(context, File(current.filePath), destUri)
                }
                res.onSuccess {
                    isSaved = true
                    statusBanner = true to "Saved a copy to your chosen folder."
                }.onFailure { err ->
                    statusBanner = false to "Save failed: ${err.message}"
                }
            }
        }
    }

    LaunchedEffect(docId) {
        val loaded = repository.getById(docId)
        if (loaded == null) {
            onPostMessage("PDF file could not be found.")
            onBack()
            return@LaunchedEffect
        }
        doc = loaded
        val stem = loaded.displayName.removeSuffix(".pdf")
        fileNameInput = stem
        originalName = stem
        isLocked = loaded.isPasswordProtected

        if (!loaded.isPasswordProtected) {
            val file = File(loaded.filePath)
            val r = withContext(Dispatchers.IO) {
                runCatching { NativePdfRenderer(file) }.getOrNull()
            }
            renderer?.close()
            renderer = r
            pageCount = r?.pageCount ?: loaded.pageCount
        } else {
            pageCount = loaded.pageCount
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            renderer?.close()
            renderer = null
        }
    }

    val hasPendingRename = fileNameInput.trim().isNotEmpty() &&
        FormatUtils.sanitizePdfFileName(fileNameInput.trim()) != FormatUtils.sanitizePdfFileName(originalName)
    val hasUnsavedChanges = !isSaved || hasPendingRename

    val handleBack = {
        if (hasUnsavedChanges) showUnsavedDialog = true else onBack()
    }
    BackHandler(onBack = handleBack)

    val persistSave: (afterSave: ((PdfDocumentEntity) -> Unit)?) -> Unit = { afterSave ->
        val current = doc
        if (current != null && !isSaving) {
            val desired = fileNameInput.trim().ifEmpty { repository.generateDefaultPdfName("PaperX_Document").removeSuffix(".pdf") }
            scope.launch {
                isSaving = true
                onSetBusy("Saving PDF…")
                val res = repository.renameFileAndRecord(current, desired)
                onSetBusy(null)
                isSaving = false
                res.onSuccess { updated ->
                    doc = updated
                    val stem = updated.displayName.removeSuffix(".pdf")
                    fileNameInput = stem
                    originalName = stem
                    isSaved = true
                    statusBanner = true to "Saved as ${updated.displayName}"
                    afterSave?.invoke(updated)
                }.onFailure { err ->
                    statusBanner = false to (err.message ?: "Could not save PDF.")
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(
            title = "Preview & Save PDF",
            onBack = handleBack,
            actions = {
                doc?.let { current ->
                    TextButton(
                        onClick = { persistSave { onOpenReader(it.id) } },
                        modifier = Modifier.testTag("preview_open_reader_btn"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "Open in reader",
                            tint = PaperXWhite,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Read", color = PaperXWhite)
                    }
                }
            },
        )

        val currentDoc = doc
        if (currentDoc == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = PaperXRed)
            }
        } else {
            // Editable Title & Document Info
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    OutlinedTextField(
                        value = fileNameInput,
                        onValueChange = {
                            fileNameInput = it
                            if (statusBanner?.first == true) statusBanner = null
                        },
                        label = { Text("PDF File Name") },
                        suffix = { Text(".pdf", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preview_filename_input"),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$pageCount ${if (pageCount == 1) "page" else "pages"} • ${FormatUtils.formatFileSize(currentDoc.sizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isLocked) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Password protected", style = MaterialTheme.typography.labelSmall, color = PaperXRed)
                            }
                        } else {
                            Text(
                                text = "Tap a page to edit it",
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperXRed,
                            )
                        }
                    }

                    statusBanner?.let { (success, msg) ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = if (success) Color(0xFFE8F5E9) else Color(0xFFFFEBEE),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (success) Color(0xFF2E7D32) else Color(0xFFC62828),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (success) Color(0xFF1B5E20) else Color(0xFFB71C1C),
                                )
                            }
                        }
                    }
                }
            }

            // Quick Follow-Up Tools Strip (Chained Workflow!)
            if (!isLocked) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        PreviewActionChip("Organize & Add", Icons.Rounded.AutoAwesomeMotion, "preview_chip_organize") {
                            persistSave { onOrganize(it.id) }
                        }
                    }
                    item {
                        PreviewActionChip("Watermark", Icons.Rounded.BrandingWatermark, "preview_chip_watermark") {
                            persistSave { onWatermark(it.id) }
                        }
                    }
                    item {
                        PreviewActionChip("Edit Page 1", Icons.Rounded.Edit, "preview_chip_edit") {
                            persistSave { onEditPage(it.id, 0) }
                        }
                    }
                    item {
                        PreviewActionChip("Save As…", Icons.Rounded.FolderOpen, "preview_chip_save_as") {
                            persistSave { updated ->
                                saveAsLauncher.launch(updated.displayName)
                            }
                        }
                    }
                }
            }

            // Responsive Page Thumbnail Grid
            if (isLocked) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(52.dp))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "This PDF is password protected.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Save or share it safely, or tap Read to unlock it with your password.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(pageCount, key = { it }) { idx ->
                        PreviewThumbnailCard(
                            pageIndex = idx,
                            renderer = renderer,
                            onTapPage = {
                                persistSave { updated -> onEditPage(updated.id, idx) }
                            },
                        )
                    }
                }
            }

            // Bottom Primary Save + Share Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            persistSave { updated ->
                                ShareExportUtils.sharePdf(
                                    context = context,
                                    file = File(updated.filePath),
                                    displayName = updated.displayName,
                                )
                            }
                        },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("preview_share_pdf_btn"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Share PDF", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { persistSave(null) },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.25f)
                            .height(50.dp)
                            .testTag("preview_save_pdf_btn"),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (hasPendingRename || !isSaved) "Save PDF" else "Saved ✓", maxLines = 1)
                    }
                }
            }
        }
    }

    if (showUnsavedDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedDialog = false },
            title = { Text("Save your changes?") },
            text = {
                Text(
                    "Your PDF \"${FormatUtils.sanitizePdfFileName(fileNameInput)}\" hasn't been confirmed yet. Would you like to save the name and finish?",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnsavedDialog = false
                        persistSave { onBack() }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                ) { Text("Save & Exit") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnsavedDialog = false
                        onBack()
                    },
                ) { Text("Leave Anyway") }
            },
        )
    }
}

@Composable
private fun PreviewActionChip(
    label: String,
    icon: ImageVector,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun PreviewThumbnailCard(
    pageIndex: Int,
    renderer: NativePdfRenderer?,
    onTapPage: () -> Unit,
) {
    var bitmap by remember(renderer, pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(renderer, pageIndex) {
        val r = renderer ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) { r.renderPage(pageIndex, targetWidthPx = 420) }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onTapPage)
            .testTag("preview_page_thumb_$pageIndex"),
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Preview page ${pageIndex + 1}, tap to edit",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    CircularProgressIndicator(color = PaperXRed, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.62f))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${pageIndex + 1}",
                        color = PaperXWhite,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Page ${pageIndex + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Edit",
                    style = MaterialTheme.typography.labelSmall,
                    color = PaperXRed,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
