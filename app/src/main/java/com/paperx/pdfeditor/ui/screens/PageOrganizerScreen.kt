package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.ManagedPdfPage
import com.paperx.pdfeditor.pdf.NativePdfRenderer
import com.paperx.pdfeditor.pdf.NormalizedRect
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.ui.OperationFeedback
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.PdfBadgeIcon
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.PageRangeParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicLong

enum class PageOrganizerMode(val routeKey: String, val title: String) {
    ROTATE("rotate", "Rotate PDF"),
    CROP("crop", "Crop Pages"),
    REORDER("reorder", "Reorder Pages"),
    DELETE("delete", "Delete Pages");

    companion object {
        fun fromKey(key: String?): PageOrganizerMode =
            entries.firstOrNull { it.routeKey == key } ?: ROTATE
    }
}

private data class PendingPdfImport(
    val file: File,
    val displayName: String,
    val pageCount: Int,
)

@Composable
fun PageOrganizerScreen(
    mode: PageOrganizerMode,
    preselectedDocId: Long,
    availableDocs: List<PdfDocumentEntity>,
    repository: DocumentRepository,
    onImportPdf: () -> Unit,
    onSetBusy: (String?) -> Unit,
    onComplete: (OperationFeedback) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val nextPageId = remember { AtomicLong(1L) }

    val unlockedDocs = remember(availableDocs) { availableDocs.filter { !it.isPasswordProtected } }
    var selectedDoc by remember(preselectedDocId, unlockedDocs) {
        mutableStateOf(
            if (preselectedDocId > 0L) unlockedDocs.firstOrNull { it.id == preselectedDocId }
            else unlockedDocs.firstOrNull(),
        )
    }
    var activeMode by remember(mode) { mutableStateOf(mode) }

    val pageEntries = remember { mutableStateListOf<ManagedPdfPage>() }
    val renderers = remember { mutableStateMapOf<String, NativePdfRenderer>() }
    val thumbMap = remember { mutableStateMapOf<String, Bitmap>() } // key: "$path#$idx"
    val aspectMap = remember { mutableStateMapOf<String, Float>() } // height / width

    // Per-page crop selection & preview
    var selectedCropPagePos by remember { mutableIntStateOf(0) }
    var cropPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cropPreviewAspect by remember { mutableFloatStateOf(1.414f) }

    // Add PDF / Add Pages state
    var pendingImport by remember { mutableStateOf<PendingPdfImport?>(null) }
    val tempImportedFiles = remember { mutableStateListOf<File>() }

    // Drag-and-drop reorder state
    val gridState = rememberLazyGridState()
    var draggedPageId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }

    val addPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                onSetBusy("Reading PDF…")
                val copied = withContext(Dispatchers.IO) {
                    runCatching {
                        val tmp = File(repository.tempDir, "import_pages_${System.currentTimeMillis()}.pdf")
                        tmp.parentFile?.mkdirs()
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tmp).use { output -> input.copyTo(output) }
                        } ?: error("Could not read selected PDF.")
                        val meta = PdfBoxProcessor.inspect(tmp)
                        if (meta.isPasswordProtected) {
                            tmp.delete()
                            error("Unlock password-protected PDFs before adding their pages.")
                        }
                        if (meta.pageCount <= 0) {
                            tmp.delete()
                            error("Selected PDF has no pages.")
                        }
                        PendingPdfImport(tmp, "Imported PDF", meta.pageCount)
                    }
                }
                onSetBusy(null)
                copied.onSuccess { imp ->
                    tempImportedFiles.add(imp.file)
                    pendingImport = imp
                }.onFailure { err ->
                    onPostMessage(err.message ?: "Failed to read selected PDF.")
                }
            }
        }
    }

    // Initialize session when primary doc changes
    DisposableEffect(selectedDoc?.id) {
        val doc = selectedDoc
        renderers.values.forEach { runCatching { it.close() } }
        renderers.clear()
        pageEntries.clear()
        thumbMap.clear()
        aspectMap.clear()
        selectedCropPagePos = 0

        if (doc != null) {
            val file = File(doc.filePath)
            if (file.exists()) {
                val r = runCatching { NativePdfRenderer(file) }.getOrNull()
                if (r != null) {
                    renderers[file.absolutePath] = r
                    for (i in 0 until r.pageCount) {
                        pageEntries.add(
                            ManagedPdfPage(
                                id = nextPageId.getAndIncrement(),
                                sourceFilePath = file.absolutePath,
                                sourcePageIndex = i,
                            ),
                        )
                    }
                }
            }
        }
        onDispose { }
    }

    DisposableEffect(Unit) {
        onDispose {
            renderers.values.forEach { runCatching { it.close() } }
            renderers.clear()
            tempImportedFiles.forEach { runCatching { it.delete() } }
        }
    }

    // Load aspect ratios & thumbnails lazily for every page in session
    LaunchedEffect(pageEntries.size, renderers.size) {
        renderers.forEach { (path, r) ->
            if (!aspectMap.containsKey("$path#0")) {
                val ratios = r.getPageAspectRatios()
                ratios.forEachIndexed { idx, ratio ->
                    aspectMap["$path#$idx"] = ratio
                }
            }
        }
        val toLoad = pageEntries.take(60)
        for (entry in toLoad) {
            val key = "${entry.sourceFilePath}#${entry.sourcePageIndex}"
            if (!thumbMap.containsKey(key)) {
                val r = renderers[entry.sourceFilePath] ?: continue
                val bmp = r.renderPage(entry.sourcePageIndex, targetWidthPx = 360)
                if (bmp != null) thumbMap[key] = bmp
            }
        }
    }

    // Load higher-res preview for the selected Crop page
    val safeCropIdx = selectedCropPagePos.coerceIn(0, (pageEntries.size - 1).coerceAtLeast(0))
    val activeCropEntry = pageEntries.getOrNull(safeCropIdx)
    LaunchedEffect(activeMode, activeCropEntry?.id, activeCropEntry?.sourceFilePath, activeCropEntry?.sourcePageIndex) {
        if (activeMode == PageOrganizerMode.CROP && activeCropEntry != null) {
            val r = renderers[activeCropEntry.sourceFilePath] ?: return@LaunchedEffect
            val key = "${activeCropEntry.sourceFilePath}#${activeCropEntry.sourcePageIndex}"
            cropPreviewAspect = aspectMap[key] ?: 1.414f
            cropPreviewBitmap = r.renderPage(activeCropEntry.sourcePageIndex, targetWidthPx = 960)
        }
    }

    val activePagesCount = pageEntries.count { !it.isDeleted }
    val activeCropRect = activeCropEntry?.cropRect ?: NormalizedRect()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(
            title = if (selectedDoc == null) activeMode.title else "Organize Pages",
            onBack = onBack,
            actions = {
                if (selectedDoc != null) {
                    IconButton(
                        onClick = { addPdfPicker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.testTag("organizer_add_pdf_btn"),
                    ) {
                        Icon(
                            Icons.Rounded.AddCircleOutline,
                            contentDescription = "Add PDF pages",
                            tint = PaperXWhite,
                        )
                    }
                    if (activeMode == PageOrganizerMode.ROTATE && pageEntries.isNotEmpty()) {
                        TextButton(
                            onClick = {
                                for (i in pageEntries.indices) {
                                    pageEntries[i] = pageEntries[i].copy(
                                        addedRotation = (pageEntries[i].addedRotation + 90) % 360,
                                    )
                                }
                            },
                            modifier = Modifier.testTag("organizer_rotate_all_btn"),
                        ) {
                            Text("All +90°", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
        )

        if (selectedDoc == null) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Select a PDF", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        OutlinedButton(onClick = onImportPdf, modifier = Modifier.height(48.dp)) { Text("Import") }
                    }
                }
                if (unlockedDocs.isEmpty()) {
                    item {
                        Text(
                            "Import an unlocked PDF to rotate, crop, reorder, delete, or append pages.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(unlockedDocs, key = { it.id }) { doc ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { selectedDoc = doc },
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                PdfBadgeIcon(size = 38.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                    Text("${doc.pageCount} pages • ${FormatUtils.formatFileSize(doc.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                RadioButton(selected = false, onClick = { selectedDoc = doc }, colors = RadioButtonDefaults.colors(selectedColor = PaperXRed))
                            }
                        }
                    }
                }
            }
        } else {
            // Unified Mode Tabs — switch freely without losing previous edits!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(
                    Triple(PageOrganizerMode.ROTATE, "Rotate", Icons.AutoMirrored.Rounded.RotateRight),
                    Triple(PageOrganizerMode.CROP, "Crop", Icons.Rounded.Crop),
                    Triple(PageOrganizerMode.REORDER, "Reorder", Icons.Rounded.AutoAwesomeMotion),
                    Triple(PageOrganizerMode.DELETE, "Delete", Icons.Rounded.DeleteOutline),
                ).forEach { (m, label, icon) ->
                    val selected = activeMode == m
                    Surface(
                        color = if (selected) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeMode = m }
                            .testTag("organizer_tab_${m.routeKey}"),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (selected) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = label,
                                color = if (selected) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (activeMode == PageOrganizerMode.CROP && activeCropEntry != null) {
                // Per-Page Accurate Aspect-Ratio Crop Editor (ContentScale.Fit, preserves mediaBox)
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item {
                        Text(
                            text = "Select a page to crop (content outside crop stays recoverable in PDF mediaBox):",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(pageEntries.size) { i ->
                                val e = pageEntries[i]
                                if (!e.isDeleted) {
                                    val selected = i == safeCropIdx
                                    val hasCrop = e.cropRect != null && !e.cropRect.isFullPage
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { selectedCropPagePos = i },
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                            Text(
                                                text = "P${i + 1}${if (hasCrop) "•" else ""}",
                                                color = if (selected) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        val isQuarterTurn = (activeCropEntry.addedRotation % 180) != 0
                        val visualHeightOverWidth = if (isQuarterTurn) (1f / cropPreviewAspect.coerceAtLeast(0.3f)) else cropPreviewAspect
                        val widthOverHeight = (1f / visualHeightOverWidth.coerceAtLeast(0.35f)).coerceIn(0.45f, 1.8f)

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .aspectRatio(widthOverHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White),
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = cropPreviewBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Crop preview page ${safeCropIdx + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(rotationZ = activeCropEntry.addedRotation.toFloat()),
                                    )
                                } else {
                                    CircularProgressIndicator(color = PaperXRed)
                                }
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val c = activeCropRect.clamped()
                                    val l = c.left * size.width
                                    val t = c.top * size.height
                                    val r = c.right * size.width
                                    val b = c.bottom * size.height
                                    drawRect(Color.Black.copy(alpha = 0.45f), Offset.Zero, Size(size.width, t))
                                    drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, b), Size(size.width, size.height - b))
                                    drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, t), Size(l, b - t))
                                    drawRect(Color.Black.copy(alpha = 0.45f), Offset(r, t), Size(size.width - r, b - t))
                                    drawRect(PaperXRed, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 6f))
                                }
                            }
                        }
                    }

                    item {
                        CropSliderRow("Left margin", activeCropRect.left, 0f, (activeCropRect.right - 0.15f).coerceAtLeast(0.05f)) { v ->
                            pageEntries[safeCropIdx] = activeCropEntry.copy(cropRect = activeCropRect.copy(left = v).clamped())
                        }
                    }
                    item {
                        CropSliderRow("Right margin", activeCropRect.right, (activeCropRect.left + 0.15f).coerceAtMost(0.95f), 1f) { v ->
                            pageEntries[safeCropIdx] = activeCropEntry.copy(cropRect = activeCropRect.copy(right = v).clamped())
                        }
                    }
                    item {
                        CropSliderRow("Top margin", activeCropRect.top, 0f, (activeCropRect.bottom - 0.15f).coerceAtLeast(0.05f)) { v ->
                            pageEntries[safeCropIdx] = activeCropEntry.copy(cropRect = activeCropRect.copy(top = v).clamped())
                        }
                    }
                    item {
                        CropSliderRow("Bottom margin", activeCropRect.bottom, (activeCropRect.top + 0.15f).coerceAtMost(0.95f), 1f) { v ->
                            pageEntries[safeCropIdx] = activeCropEntry.copy(cropRect = activeCropRect.copy(bottom = v).clamped())
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    pageEntries[safeCropIdx] = activeCropEntry.copy(cropRect = null)
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) { Text("Reset Page") }
                            OutlinedButton(
                                onClick = {
                                    val c = activeCropRect.clamped()
                                    for (i in pageEntries.indices) {
                                        pageEntries[i] = pageEntries[i].copy(cropRect = c)
                                    }
                                    onPostMessage("Applied crop box to all pages.")
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("organizer_crop_apply_all"),
                            ) { Text("Apply to All") }
                        }
                    }
                }
            } else {
                // Grid for Rotate / Drag-and-Drop Reorder / Delete
                if (activeMode == PageOrganizerMode.REORDER) {
                    Text(
                        text = "Long-press and drag any page to reorder, or use arrow buttons.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 148.dp),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(pageEntries, key = { _, e -> e.id }) { idx, entry ->
                        val bmp = thumbMap["${entry.sourceFilePath}#${entry.sourcePageIndex}"]
                        val isDragging = draggedPageId == entry.id
                        val hasCrop = entry.cropRect != null && !entry.cropRect.isFullPage
                        val liveNumber = if (entry.isDeleted) null else pageEntries.take(idx + 1).count { !it.isDeleted }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (entry.isDeleted || isDragging) 2.dp else 1.dp,
                                color = if (entry.isDeleted || isDragging) PaperXRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                            ),
                            shadowElevation = if (isDragging) 10.dp else 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .zIndex(if (isDragging) 10f else 0f)
                                .graphicsLayer {
                                    if (isDragging) {
                                        translationX = dragOffset.x
                                        translationY = dragOffset.y
                                        scaleX = 1.04f
                                        scaleY = 1.04f
                                    }
                                }
                                .then(
                                    if (activeMode == PageOrganizerMode.REORDER) {
                                        Modifier.pointerInput(entry.id) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = {
                                                    draggedPageId = entry.id
                                                    dragOffset = Offset.Zero
                                                },
                                                onDragCancel = {
                                                    draggedPageId = null
                                                    dragOffset = Offset.Zero
                                                },
                                                onDragEnd = {
                                                    draggedPageId = null
                                                    dragOffset = Offset.Zero
                                                },
                                                onDrag = { change, amount ->
                                                    change.consume()
                                                    dragOffset += amount
                                                    val curIdx = pageEntries.indexOfFirst { it.id == entry.id }
                                                    if (curIdx >= 0) {
                                                        val curInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == entry.id }
                                                        if (curInfo != null) {
                                                            val centerX = curInfo.offset.x + curInfo.size.width / 2f + dragOffset.x
                                                            val centerY = curInfo.offset.y + curInfo.size.height / 2f + dragOffset.y
                                                            val targetInfo = gridState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                                item.key != entry.id &&
                                                                    centerX >= item.offset.x && centerX <= item.offset.x + item.size.width &&
                                                                    centerY >= item.offset.y && centerY <= item.offset.y + item.size.height
                                                            }
                                                            if (targetInfo != null) {
                                                                val targetIdx = pageEntries.indexOfFirst { it.id == targetInfo.key }
                                                                if (targetIdx >= 0 && targetIdx != curIdx) {
                                                                    val item = pageEntries.removeAt(curIdx)
                                                                    pageEntries.add(targetIdx, item)
                                                                    dragOffset = Offset.Zero
                                                                }
                                                            }
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    } else Modifier,
                                ),
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.76f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFFF3F4F6)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${liveNumber ?: entry.sourcePageIndex + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer(
                                                    rotationZ = entry.addedRotation.toFloat(),
                                                    alpha = if (entry.isDeleted) 0.28f else 1f,
                                                ),
                                        )
                                    } else {
                                        Text("${entry.sourcePageIndex + 1}", style = MaterialTheme.typography.titleLarge)
                                    }
                                    if (entry.isDeleted) {
                                        Surface(color = PaperXRed, shape = RoundedCornerShape(8.dp)) {
                                            Text("REMOVED", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                        }
                                    } else if (hasCrop) {
                                        Surface(
                                            color = Color.Black.copy(alpha = 0.65f),
                                            shape = CircleShape,
                                            modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                                        ) {
                                            Text("CROP", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                        }
                                    }
                                    if (activeMode == PageOrganizerMode.REORDER) {
                                        Icon(
                                            Icons.Rounded.DragIndicator,
                                            contentDescription = "Drag to reorder",
                                            tint = Color.Black.copy(alpha = 0.6f),
                                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(18.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = buildString {
                                        if (liveNumber != null) append("Page $liveNumber") else append("Removed")
                                        if (entry.addedRotation != 0) append(" • ${entry.addedRotation}°")
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    when (activeMode) {
                                        PageOrganizerMode.ROTATE -> {
                                            IconButton(
                                                onClick = {
                                                    pageEntries[idx] = entry.copy(addedRotation = (entry.addedRotation + 90) % 360)
                                                },
                                                modifier = Modifier.testTag("organizer_rotate_page_$idx"),
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate 90 degrees", tint = PaperXRed)
                                            }
                                        }
                                        PageOrganizerMode.REORDER -> {
                                            IconButton(
                                                onClick = {
                                                    if (idx > 0) {
                                                        val m = pageEntries.removeAt(idx)
                                                        pageEntries.add(idx - 1, m)
                                                    }
                                                },
                                                enabled = idx > 0,
                                                modifier = Modifier.testTag("organizer_move_left_$idx"),
                                            ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Move left") }
                                            IconButton(
                                                onClick = {
                                                    if (idx < pageEntries.lastIndex) {
                                                        val m = pageEntries.removeAt(idx)
                                                        pageEntries.add(idx + 1, m)
                                                    }
                                                },
                                                enabled = idx < pageEntries.lastIndex,
                                                modifier = Modifier.testTag("organizer_move_right_$idx"),
                                            ) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Move right") }
                                        }
                                        PageOrganizerMode.DELETE -> {
                                            IconButton(
                                                onClick = {
                                                    if (!entry.isDeleted && activePagesCount <= 1) {
                                                        onPostMessage("At least 1 page must remain.")
                                                    } else {
                                                        pageEntries[idx] = entry.copy(isDeleted = !entry.isDeleted)
                                                    }
                                                },
                                                modifier = Modifier.testTag("organizer_delete_page_$idx"),
                                            ) {
                                                Icon(
                                                    imageVector = if (entry.isDeleted) Icons.Rounded.RestoreFromTrash else Icons.Rounded.DeleteOutline,
                                                    contentDescription = if (entry.isDeleted) "Restore page" else "Delete page",
                                                    tint = PaperXRed,
                                                )
                                            }
                                        }
                                        PageOrganizerMode.CROP -> Unit
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Unified Bottom Bar (Add PDF + Save All Edits)
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { addPdfPicker.launch(arrayOf("application/pdf")) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(50.dp)
                            .testTag("organizer_add_pages_footer_btn"),
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add PDF", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            val snapshot = pageEntries.toList()
                            if (snapshot.none { !it.isDeleted }) {
                                onPostMessage("Cannot export an empty PDF. Keep at least one page.")
                                return@Button
                            }
                            scope.launch {
                                onSetBusy("Saving organized PDF…")
                                val defaultName = repository.generateDefaultPdfName("PaperX_Organized")
                                val out = repository.allocateOutputFile(defaultName)
                                val res = PdfBoxProcessor.exportManagedPages(snapshot, out)
                                onSetBusy(null)
                                res.onSuccess { file ->
                                    val saved = repository.registerFile(file, file.name, openNow = true)
                                    onComplete(
                                        OperationFeedback(
                                            title = "Pages Saved!",
                                            summary = "${saved.displayName} • ${saved.pageCount} pages",
                                            document = saved,
                                        ),
                                    )
                                }.onFailure { err ->
                                    out.delete()
                                    onPostMessage(err.message ?: "Failed to save organized PDF.")
                                }
                            }
                        },
                        enabled = activePagesCount > 0,
                        colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(50.dp)
                            .testTag("organizer_save_btn"),
                    ) {
                        Text("Save PDF ($activePagesCount)", maxLines = 1)
                    }
                }
            }
        }
    }

    // Add PDF Pages Dialog (All Pages or Selected Range)
    pendingImport?.let { imp ->
        var importAll by remember(imp) { mutableStateOf(true) }
        var rangeText by remember(imp) { mutableStateOf("1-${imp.pageCount}") }
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Add Pages from PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Found ${imp.pageCount} ${if (imp.pageCount == 1) "page" else "pages"}. Choose which pages to append:",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { importAll = true },
                    ) {
                        Checkbox(
                            checked = importAll,
                            onCheckedChange = { importAll = true },
                            colors = CheckboxDefaults.colors(checkedColor = PaperXRed),
                        )
                        Text("All pages (1–${imp.pageCount})")
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { importAll = false },
                    ) {
                        Checkbox(
                            checked = !importAll,
                            onCheckedChange = { importAll = false },
                            colors = CheckboxDefaults.colors(checkedColor = PaperXRed),
                        )
                        Text("Selected pages only")
                    }
                    if (!importAll) {
                        OutlinedTextField(
                            value = rangeText,
                            onValueChange = { rangeText = it },
                            label = { Text("Pages (e.g., 1, 3-5)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val indices = if (importAll) {
                            (0 until imp.pageCount).toList()
                        } else {
                            when (val parsed = PageRangeParser.parse(rangeText, imp.pageCount)) {
                                is PageRangeParser.ParseResult.Success -> parsed.zeroBasedPages
                                is PageRangeParser.ParseResult.Error -> {
                                    onPostMessage(parsed.message)
                                    return@Button
                                }
                            }
                        }
                        scope.launch {
                            val r = withContext(Dispatchers.IO) {
                                runCatching { NativePdfRenderer(imp.file) }.getOrNull()
                            }
                            if (r == null) {
                                onPostMessage("Unable to open selected PDF.")
                            } else {
                                renderers[imp.file.absolutePath] = r
                                indices.forEach { pageIdx ->
                                    pageEntries.add(
                                        ManagedPdfPage(
                                            id = nextPageId.getAndIncrement(),
                                            sourceFilePath = imp.file.absolutePath,
                                            sourcePageIndex = pageIdx,
                                        ),
                                    )
                                }
                                onPostMessage("Added ${indices.size} ${if (indices.size == 1) "page" else "pages"}.")
                            }
                            pendingImport = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                ) { Text("Add Pages") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun CropSliderRow(label: String, value: Float, minV: Float, maxV: Float, onChange: (Float) -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = PaperXRed)
        }
        Slider(
            value = value.coerceIn(minV, maxV),
            onValueChange = onChange,
            valueRange = minV..maxV,
            colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
        )
    }
}
