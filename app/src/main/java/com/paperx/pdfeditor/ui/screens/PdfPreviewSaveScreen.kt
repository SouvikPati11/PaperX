package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.NativePdfRenderer
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.ShareQualityDialog
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.ShareExportUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Dedicated full-screen PDF Preview & Save page.
 * Shows editable filename, responsive thumbnail grid reflecting true page aspect ratios,
 * clearly visible Add Page (camera scan, image import, PDF import) and View PDF actions
 * working seamlessly both before and after saving without losing edits or existing pages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPreviewSaveScreen(
    docId: Long,
    initiallyUnsaved: Boolean,
    defaultPageSize: PdfPageSize = PdfPageSize.FIT,
    repository: DocumentRepository,
    onSetBusy: (String?) -> Unit,
    onPostMessage: (String) -> Unit,
    onOpenReader: (Long) -> Unit,
    onAddPageWithCamera: (Long) -> Unit,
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
    var statusBanner by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var showUnsavedDialog by remember { mutableStateOf(false) }
    var showAddPageSheet by remember { mutableStateOf(false) }
    var shareTargetDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var pageRatios by remember { mutableStateOf<List<Float>>(emptyList()) }
    var isLocked by remember { mutableStateOf(false) }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }
    var refreshVersion by remember { mutableIntStateOf(0) }

    // Refresh document metadata and thumbnails whenever returning from Scanner / Reader / Editor
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (doc != null) refreshVersion++
    }

    LaunchedEffect(docId, refreshVersion) {
        val loaded = repository.getById(docId)
        if (loaded == null) {
            onPostMessage("PDF file could not be found.")
            onBack()
            return@LaunchedEffect
        }
        val firstLoad = doc == null
        doc = loaded
        if (firstLoad) {
            val stem = loaded.displayName.removeSuffix(".pdf")
            fileNameInput = stem
            originalName = stem
        }
        isLocked = loaded.isPasswordProtected

        if (!loaded.isPasswordProtected) {
            val file = File(loaded.filePath)
            val newRenderer = withContext(Dispatchers.IO) {
                runCatching { NativePdfRenderer(file) }.getOrNull()
            }
            val old = renderer
            renderer = newRenderer
            old?.close()
            pageCount = newRenderer?.pageCount ?: loaded.pageCount
            pageRatios = newRenderer?.getPageAspectRatios().orEmpty()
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

    val persistSave: (markSaved: Boolean, afterSave: ((PdfDocumentEntity) -> Unit)?) -> Unit =
        { markSaved, afterSave ->
            val current = doc
            if (current != null && !isSaving) {
                val desired = fileNameInput.trim()
                    .ifEmpty { repository.generateDefaultPdfName("PaperX_Document").removeSuffix(".pdf") }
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
                        if (markSaved) {
                            isSaved = true
                            statusBanner = true to "Saved as ${updated.displayName}"
                        }
                        afterSave?.invoke(updated)
                    }.onFailure { err ->
                        statusBanner = false to (err.message ?: "Could not save PDF.")
                    }
                }
            }
        }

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

    val appendImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
    ) { uris ->
        val current = doc ?: return@rememberLauncherForActivityResult
        if (uris.isNotEmpty()) {
            scope.launch {
                onSetBusy("Adding ${uris.size} ${if (uris.size == 1) "image" else "images"}…")
                val tempFiles = withContext(Dispatchers.IO) {
                    uris.mapIndexedNotNull { idx, uri ->
                        val tmp = File(repository.tempDir, "append_img_${System.currentTimeMillis()}_$idx.jpg")
                        tmp.parentFile?.mkdirs()
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(tmp).use { output -> input.copyTo(output) }
                            } ?: error("Unable to open selected image.")
                            tmp.takeIf { it.exists() && it.length() > 0L }
                                ?: run {
                                    runCatching { tmp.delete() }
                                    null
                                }
                        }.onFailure {
                            runCatching { tmp.delete() }
                        }.getOrNull()
                    }
                }
                val targetFile = File(current.filePath)
                val appendRes = if (tempFiles.isNotEmpty()) {
                    PdfBoxProcessor.appendImagesToPdf(
                        existingPdf = targetFile,
                        imageFiles = tempFiles,
                        pageSize = defaultPageSize,
                        output = targetFile,
                    )
                } else {
                    Result.failure(IllegalStateException("Could not read selected images."))
                }
                tempFiles.forEach { runCatching { it.delete() } }
                onSetBusy(null)
                appendRes.onSuccess {
                    val refreshed = repository.refreshDocumentFile(current)
                    doc = refreshed
                    refreshVersion++
                    statusBanner = true to "Added ${tempFiles.size} ${if (tempFiles.size == 1) "page" else "pages"}. Total: ${refreshed.pageCount}."
                }.onFailure { err ->
                    statusBanner = false to (err.message ?: "Failed to add images.")
                }
            }
        }
    }

    val appendPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val current = doc ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                onSetBusy("Appending PDF pages…")
                val tmpPdf = File(repository.tempDir, "append_doc_${System.currentTimeMillis()}.pdf")
                val copyOk = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tmpPdf).use { output -> input.copyTo(output) }
                        }
                        tmpPdf.exists() && tmpPdf.length() > 0L
                    }.getOrDefault(false)
                }
                if (!copyOk) {
                    onSetBusy(null)
                    tmpPdf.delete()
                    statusBanner = false to "Could not read selected PDF."
                    return@launch
                }
                val targetFile = File(current.filePath)
                val mergeRes = PdfBoxProcessor.appendPdfToPdf(targetFile, tmpPdf, targetFile)
                tmpPdf.delete()
                onSetBusy(null)
                mergeRes.onSuccess {
                    val refreshed = repository.refreshDocumentFile(current)
                    doc = refreshed
                    refreshVersion++
                    statusBanner = true to "Appended PDF pages. Total: ${refreshed.pageCount}."
                }.onFailure { err ->
                    statusBanner = false to (err.message ?: "Failed to append PDF.")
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
                doc?.let {
                    TextButton(
                        onClick = { persistSave(isSaved) { updated -> onOpenReader(updated.id) } },
                        modifier = Modifier.testTag("preview_open_reader_btn"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = "View PDF in reader",
                            tint = PaperXWhite,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("View", color = PaperXWhite)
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
            // Editable Filename + Metadata + Status Banner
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

            // Prominent Add Page + View PDF primary action row (available before and after saving)
            if (!isLocked) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { showAddPageSheet = true },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.2.dp, PaperXRed),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("preview_add_page_btn"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Page", color = PaperXRed, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { persistSave(isSaved) { updated -> onOpenReader(updated.id) } },
                        enabled = !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("preview_view_pdf_btn"),
                    ) {
                        Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("View PDF", fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }

                // Secondary Quick Tools strip
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        PreviewActionChip("Organize", Icons.Rounded.AutoAwesomeMotion, "preview_chip_organize") {
                            persistSave(isSaved) { onOrganize(it.id) }
                        }
                    }
                    item {
                        PreviewActionChip("Watermark", Icons.AutoMirrored.Rounded.BrandingWatermark, "preview_chip_watermark") {
                            persistSave(isSaved) { onWatermark(it.id) }
                        }
                    }
                    item {
                        PreviewActionChip("Edit Page 1", Icons.Rounded.Edit, "preview_chip_edit") {
                            persistSave(isSaved) { onEditPage(it.id, 0) }
                        }
                    }
                    item {
                        PreviewActionChip("Save As…", Icons.Rounded.FolderOpen, "preview_chip_save_as") {
                            persistSave(true) { updated ->
                                saveAsLauncher.launch(updated.displayName)
                            }
                        }
                    }
                }
            }

            // Responsive Page Thumbnail Grid using true page aspect ratios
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
                            text = "Save or share it safely, or tap View to unlock it with your password.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(pageCount, key = { "${refreshVersion}_$it" }) { idx ->
                        val ratio = pageRatios.getOrNull(idx) ?: 1.414f
                        PreviewThumbnailCard(
                            pageIndex = idx,
                            heightOverWidth = ratio,
                            renderer = renderer,
                            onTapPage = {
                                persistSave(isSaved) { updated -> onEditPage(updated.id, idx) }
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
                            persistSave(true) { updated ->
                                shareTargetDoc = updated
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
                        onClick = { persistSave(true, null) },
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

    if (showAddPageSheet) {
        ModalBottomSheet(onDismissRequest = { showAddPageSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Text("Add Page to PDF", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "New pages are appended to this PDF while preserving all existing pages and edits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                AddPageOptionRow(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Scan with Camera",
                    subtitle = "Capture, detect edges, crop & filter new pages",
                    tag = "add_page_camera_opt",
                    onClick = {
                        showAddPageSheet = false
                        persistSave(isSaved) { updated -> onAddPageWithCamera(updated.id) }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                AddPageOptionRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = "Import Images",
                    subtitle = "Add high-resolution photos from your device",
                    tag = "add_page_images_opt",
                    onClick = {
                        showAddPageSheet = false
                        persistSave(isSaved) {
                            appendImagesLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                AddPageOptionRow(
                    icon = Icons.Rounded.PictureAsPdf,
                    title = "Import PDF Pages",
                    subtitle = "Append pages from another PDF document",
                    tag = "add_page_pdf_opt",
                    onClick = {
                        showAddPageSheet = false
                        persistSave(isSaved) {
                            appendPdfLauncher.launch(arrayOf("application/pdf"))
                        }
                    },
                )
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
                        persistSave(true) { onBack() }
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

    shareTargetDoc?.let { target ->
        ShareQualityDialog(
            sourceFile = File(target.filePath),
            displayName = target.displayName,
            isPasswordProtected = target.isPasswordProtected,
            onDismiss = { shareTargetDoc = null },
        )
    }
}

@Composable
private fun AddPageOptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            color = PaperXRed.copy(alpha = 0.12f),
            shape = CircleShape,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
    heightOverWidth: Float,
    renderer: NativePdfRenderer?,
    onTapPage: () -> Unit,
) {
    var bitmap by remember(renderer, pageIndex) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(renderer, pageIndex) {
        val r = renderer ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) { r.renderPage(pageIndex, targetWidthPx = 420) }
    }
    val thumbRatio = (1f / heightOverWidth.coerceAtLeast(0.25f)).coerceIn(0.5f, 1.8f)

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
                    .aspectRatio(thumbRatio)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = bitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Preview page ${pageIndex + 1}, tap to edit",
                        contentScale = ContentScale.FillWidth,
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
