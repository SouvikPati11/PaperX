package com.paperx.pdfeditor.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paperx.pdfeditor.R
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.DocumentEdgeDetector
import com.paperx.pdfeditor.pdf.DocumentQuad
import com.paperx.pdfeditor.pdf.DocumentQuadSmoother
import com.paperx.pdfeditor.pdf.ExportQuality
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.NormalizedRect
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.paperx.pdfeditor.ui.OperationFeedback
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

private enum class ScannerMode { CAPTURE, REVIEW, PAGES }
private enum class ReviewToolTab { FILTERS, ADJUST, CROP }

@Composable
fun ScannerScreen(
    defaultPageSize: PdfPageSize,
    repository: DocumentRepository,
    appendToDocId: Long = -1L,
    onSetBusy: (String?) -> Unit,
    onComplete: (OperationFeedback) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val pages = remember { mutableStateListOf<ScannedPage>() }
    var activeFilter by remember { mutableStateOf(ScanFilter.ORIGINAL) }
    var exportQuality by remember { mutableStateOf(ExportQuality.HIGH_QUALITY) }
    var mode by remember { mutableStateOf(ScannerMode.CAPTURE) }
    var reviewIndex by remember { mutableIntStateOf(0) }
    var activeToolTab by remember { mutableStateOf(ReviewToolTab.FILTERS) }

    var flashEnabled by remember { mutableStateOf(false) }
    var useBackCamera by remember { mutableStateOf(true) }
    var autoEdgeEnabled by remember { mutableStateOf(true) }
    var liveDetectedQuad by remember { mutableStateOf<DocumentQuad?>(null) }
    var liveFrameWidth by remember { mutableIntStateOf(0) }
    var liveFrameHeight by remember { mutableIntStateOf(0) }
    val quadSmoother = remember { DocumentQuadSmoother() }
    var isCapturing by remember { mutableStateOf(false) }
    var showShutterFlash by remember { mutableStateOf(false) }
    var lastThumbBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    val savePdfAction: () -> Unit = {
        val snapshot = pages.toList()
        if (snapshot.isEmpty()) {
            onPostMessage("Capture or import at least one page first.")
        } else {
            scope.launch {
                val isAppending = appendToDocId > 0L
                onSetBusy(
                    if (isAppending) "Adding ${snapshot.size} ${if (snapshot.size == 1) "page" else "pages"} (${exportQuality.label})…"
                    else "Saving ${exportQuality.label} PDF (${snapshot.size} ${if (snapshot.size == 1) "page" else "pages"})…",
                )
                if (isAppending) {
                    val targetDoc = repository.getById(appendToDocId)
                    if (targetDoc == null) {
                        onSetBusy(null)
                        onPostMessage("Original PDF could not be found.")
                        return@launch
                    }
                    val tempScanPdf = File(repository.tempDir, "append_scan_${System.currentTimeMillis()}.pdf")
                    val scanRes = PdfBoxProcessor.scannedPagesToPdf(
                        pages = snapshot,
                        pageSize = defaultPageSize,
                        output = tempScanPdf,
                        tempDir = repository.tempDir,
                        exportQuality = exportQuality,
                    )
                    if (scanRes.isFailure) {
                        onSetBusy(null)
                        tempScanPdf.delete()
                        onPostMessage(scanRes.exceptionOrNull()?.message ?: "Failed to process scanned pages.")
                        return@launch
                    }
                    val targetFile = File(targetDoc.filePath)
                    val mergeRes = PdfBoxProcessor.appendPdfToPdf(targetFile, tempScanPdf, targetFile)
                    tempScanPdf.delete()
                    onSetBusy(null)
                    mergeRes.onSuccess {
                        repository.refreshDocumentFile(targetDoc)
                        repository.cleanupScanFiles(snapshot.map { it.originalPath })
                        onPostMessage("Added ${snapshot.size} ${if (snapshot.size == 1) "page" else "pages"} to PDF.")
                        onBack()
                    }.onFailure { err ->
                        onPostMessage(err.message ?: "Failed to add pages to PDF.")
                    }
                } else {
                    val defaultName = repository.generateDefaultPdfName("PaperX_Scan")
                    val out = repository.allocateOutputFile(defaultName)
                    val res = PdfBoxProcessor.scannedPagesToPdf(
                        pages = snapshot,
                        pageSize = defaultPageSize,
                        output = out,
                        tempDir = repository.tempDir,
                        exportQuality = exportQuality,
                    )
                    onSetBusy(null)
                    res.onSuccess { file ->
                        val saved = repository.registerFile(file, file.name, openNow = true)
                        repository.cleanupScanFiles(snapshot.map { it.originalPath })
                        onComplete(
                            OperationFeedback(
                                title = "Scan Saved as PDF!",
                                summary = "${saved.displayName} • ${saved.pageCount} ${if (saved.pageCount == 1) "page" else "pages"} • ${exportQuality.label} • ${FormatUtils.formatFileSize(saved.sizeBytes)}",
                                document = saved,
                            ),
                        )
                    }.onFailure { err ->
                        out.delete()
                        onPostMessage(err.message ?: "Failed to create scanned PDF.")
                    }
                }
            }
        }
    }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                onSetBusy("Importing ${uris.size} ${if (uris.size == 1) "photo" else "photos"}…")
                val imported = withContext(Dispatchers.IO) {
                    val result = mutableListOf<ScannedPage>()
                    uris.forEachIndexed { idx, uri ->
                        val tmp = File(repository.scansDir, "scan_pick_${System.currentTimeMillis()}_$idx.jpg")
                        tmp.parentFile?.mkdirs()
                        val copied = runCatching {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                FileOutputStream(tmp).use { output -> input.copyTo(output) }
                            } ?: error("Unable to open image stream.")
                            tmp.exists() && tmp.length() > 0L
                        }.getOrDefault(false)
                        if (!copied) {
                            runCatching { tmp.delete() }
                        } else {
                            val detected = if (autoEdgeEnabled) {
                                val probe = ImageFilterPipeline.decodeSampledBitmap(tmp, maxDimension = 800)
                                probe?.let { bmp ->
                                    try { DocumentEdgeDetector.detectDocumentQuad(bmp) } finally { bmp.recycle() }
                                }
                            } else null
                            result.add(
                                ScannedPage(
                                    id = System.nanoTime(),
                                    originalPath = tmp.absolutePath,
                                    filter = activeFilter,
                                    cropQuad = detected,
                                ),
                            )
                        }
                    }
                    result
                }
                onSetBusy(null)
                if (imported.isNotEmpty()) {
                    pages.addAll(imported)
                    reviewIndex = pages.lastIndex
                    activeToolTab = ReviewToolTab.FILTERS
                    mode = ScannerMode.REVIEW
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(flashEnabled, cameraRef) {
        cameraRef?.cameraControl?.enableTorch(flashEnabled)
    }

    LaunchedEffect(pages.lastOrNull()?.id, pages.lastOrNull()?.originalPath) {
        val last = pages.lastOrNull()
        lastThumbBitmap = if (last != null) {
            withContext(Dispatchers.IO) {
                ImageFilterPipeline.decodeSampledBitmap(File(last.originalPath), maxDimension = 180)
            }
        } else null
    }

    LaunchedEffect(showShutterFlash) {
        if (showShutterFlash) {
            delay(110)
            showShutterFlash = false
        }
    }

    BackHandler {
        when (mode) {
            ScannerMode.PAGES -> mode = if (pages.isNotEmpty()) ScannerMode.REVIEW else ScannerMode.CAPTURE
            ScannerMode.REVIEW -> {
                if (activeToolTab == ReviewToolTab.CROP) {
                    activeToolTab = ReviewToolTab.FILTERS
                } else {
                    mode = ScannerMode.CAPTURE
                }
            }
            ScannerMode.CAPTURE -> onBack()
        }
    }

    when (mode) {
        ScannerMode.PAGES -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF121212)),
            ) {
                PaperXTopBar(
                    title = "Scanned Pages (${pages.size})",
                    onBack = { mode = if (pages.isNotEmpty()) ScannerMode.REVIEW else ScannerMode.CAPTURE },
                )
                ScannerPagesGridView(
                    pages = pages,
                    selectedIndex = reviewIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
                    onSelectPage = { idx ->
                        reviewIndex = idx
                        activeToolTab = ReviewToolTab.FILTERS
                        mode = ScannerMode.REVIEW
                    },
                    onMovePage = { from, to ->
                        if (ScannerSessionHelper.movePage(pages, from, to)) {
                            reviewIndex = to
                        }
                    },
                    onRotatePage = { idx ->
                        val p = pages[idx]
                        pages[idx] = p.copy(
                            rotationDegrees = (p.rotationDegrees + 90) % 360,
                            cropQuad = p.cropQuad?.let { ScannerSessionHelper.rotateQuad90Cw(it) },
                        )
                    },
                    onDeletePage = { idx ->
                        pages.removeAt(idx)
                        if (pages.isEmpty()) {
                            mode = ScannerMode.CAPTURE
                        } else {
                            reviewIndex = (idx - 1).coerceAtLeast(0)
                        }
                    },
                    onAddPage = { mode = ScannerMode.CAPTURE },
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF181818))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton(
                        onClick = { mode = ScannerMode.CAPTURE },
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("+ Add Page", color = PaperXWhite)
                    }
                    Button(
                        onClick = savePdfAction,
                        enabled = pages.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("scan_grid_save_pdf_btn"),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF")
                    }
                }
            }
        }

        ScannerMode.REVIEW -> {
            if (pages.isEmpty()) {
                mode = ScannerMode.CAPTURE
                return
            }
            val safeIdx = reviewIndex.coerceIn(0, pages.lastIndex)
            val current = pages[safeIdx]
            val isCropTab = activeToolTab == ReviewToolTab.CROP

            // Cache uncropped rotated base for Crop overlay and cropped base for instant filter/slider preview
            var uncroppedBase by remember(current.originalPath, current.rotationDegrees) {
                mutableStateOf<Bitmap?>(null)
            }
            var croppedBase by remember(current.originalPath, current.rotationDegrees, current.cropQuad, current.cropRect) {
                mutableStateOf<Bitmap?>(null)
            }

            LaunchedEffect(current.originalPath, current.rotationDegrees) {
                uncroppedBase = withContext(Dispatchers.IO) {
                    ImageFilterPipeline.renderGeometryBase(current, maxDimension = 1280, applyCrop = false)
                }
            }
            LaunchedEffect(current.originalPath, current.rotationDegrees, current.cropQuad, current.cropRect) {
                croppedBase = withContext(Dispatchers.IO) {
                    ImageFilterPipeline.renderGeometryBase(current, maxDimension = 1280, applyCrop = true)
                }
            }

            val composeColorFilter = remember(current.filter, current.brightness, current.contrast) {
                val matrix = ImageFilterPipeline.buildColorMatrix(current.filter, current.brightness, current.contrast)
                ColorFilter.colorMatrix(ColorMatrix(matrix.array))
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF121212)),
            ) {
                PaperXTopBar(
                    title = "Page ${safeIdx + 1} / ${pages.size}",
                    onBack = { mode = ScannerMode.CAPTURE },
                    actions = {
                        IconButton(
                            onClick = {
                                pages[safeIdx] = current.copy(
                                    rotationDegrees = (current.rotationDegrees + 90) % 360,
                                    cropQuad = current.cropQuad?.let { ScannerSessionHelper.rotateQuad90Cw(it) },
                                )
                            },
                            modifier = Modifier.testTag("scan_review_rotate_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate page 90°", tint = PaperXWhite)
                        }
                        IconButton(
                            onClick = { mode = ScannerMode.PAGES },
                            modifier = Modifier.testTag("scan_manage_pages_btn"),
                        ) {
                            Icon(Icons.Rounded.GridView, contentDescription = "Manage and reorder pages", tint = PaperXWhite)
                        }
                        IconButton(
                            onClick = {
                                pages.removeAt(safeIdx)
                                if (pages.isEmpty()) mode = ScannerMode.CAPTURE
                                else reviewIndex = (safeIdx - 1).coerceAtLeast(0)
                            },
                            modifier = Modifier.testTag("scan_review_delete_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete page", tint = PaperXWhite)
                        }
                    },
                )

                // Preview / Interactive 4-corner Crop area
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isCropTab) {
                        val bmp = uncroppedBase
                        if (bmp != null) {
                            val activeQuad = current.cropQuad ?: DocumentQuad.fromRect(current.cropRect)
                            ScannerCropOverlay(
                                bitmap = bmp,
                                quad = activeQuad,
                                onQuadChange = { newQuad ->
                                    pages[safeIdx] = current.copy(cropQuad = newQuad, cropRect = NormalizedRect())
                                },
                            )
                        } else {
                            CircularProgressIndicator(color = PaperXRed)
                        }
                    } else {
                        val bmp = croppedBase
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Edited document preview",
                                contentScale = ContentScale.Fit,
                                colorFilter = composeColorFilter,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            CircularProgressIndicator(color = PaperXRed)
                        }
                    }
                }

                // Tool Panel
                when (activeToolTab) {
                    ReviewToolTab.FILTERS -> {
                        ScannerFilterStrip(
                            baseBitmap = croppedBase,
                            activeFilter = current.filter,
                            showApplyAll = pages.size > 1,
                            onSelectFilter = { f ->
                                pages[safeIdx] = current.copy(filter = f)
                                activeFilter = f
                            },
                            onApplyAll = {
                                for (i in pages.indices) {
                                    pages[i] = pages[i].copy(
                                        filter = current.filter,
                                        brightness = current.brightness,
                                        contrast = current.contrast,
                                    )
                                }
                                onPostMessage("Applied ${current.filter.label} & adjustments to all ${pages.size} pages.")
                            },
                        )
                    }
                    ReviewToolTab.ADJUST -> {
                        ScannerAdjustPanel(
                            brightness = current.brightness,
                            contrast = current.contrast,
                            onBrightnessChange = { b -> pages[safeIdx] = current.copy(brightness = b) },
                            onContrastChange = { c -> pages[safeIdx] = current.copy(contrast = c) },
                            onReset = { pages[safeIdx] = current.copy(brightness = 0f, contrast = 1f) },
                        )
                    }
                    ReviewToolTab.CROP -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color(0xFF181818))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val bmp = uncroppedBase ?: return@OutlinedButton
                                    scope.launch {
                                        val found = withContext(Dispatchers.IO) {
                                            DocumentEdgeDetector.detectDocumentQuad(bmp)
                                        }
                                        if (found != null) {
                                            pages[safeIdx] = current.copy(cropQuad = found, cropRect = NormalizedRect())
                                            onPostMessage("Document edges detected.")
                                        } else {
                                            onPostMessage("No clear edges found. Drag corners manually.")
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("scan_auto_detect_btn"),
                            ) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = PaperXWhite, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Auto", color = PaperXWhite, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    pages[safeIdx] = current.copy(cropQuad = null, cropRect = NormalizedRect())
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("scan_reset_crop_btn"),
                            ) {
                                Icon(Icons.Rounded.CropFree, contentDescription = null, tint = PaperXWhite, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Full", color = PaperXWhite, maxLines = 1)
                            }
                            Button(
                                onClick = { activeToolTab = ReviewToolTab.FILTERS },
                                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("scan_apply_crop_btn"),
                            ) {
                                Text("Apply")
                            }
                        }
                    }
                }

                // Tool Switcher Tabs (Filters / Adjust / Crop)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141414))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val tabs = listOf(
                        Triple(ReviewToolTab.FILTERS, "Filters", Icons.Rounded.FilterBAndW),
                        Triple(ReviewToolTab.ADJUST, "Adjust", Icons.Rounded.Tune),
                        Triple(ReviewToolTab.CROP, "Crop", Icons.Rounded.Crop),
                    )
                    tabs.forEach { (tab, label, icon) ->
                        val selected = activeToolTab == tab
                        Surface(
                            color = if (selected) PaperXRed.copy(alpha = 0.22f) else Color.Transparent,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeToolTab = tab }
                                .testTag("scan_tab_${tab.name.lowercase()}"),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    icon,
                                    contentDescription = label,
                                    tint = if (selected) PaperXRed else Color(0xFFBBBBBB),
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    color = if (selected) PaperXWhite else Color(0xFFBBBBBB),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                // Export Quality Selector Row (High Quality default)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141414))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quality",
                        color = Color(0xFFBBBBBB),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(end = 2.dp),
                    )
                    ExportQuality.entries.forEach { q ->
                        val active = exportQuality == q
                        Surface(
                            color = if (active) PaperXRed else Color(0xFF232323),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { exportQuality = q }
                                .testTag("scan_quality_${q.name.lowercase()}"),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
                                Text(
                                    text = q.label,
                                    color = PaperXWhite,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Bottom Primary Actions (+ Add Page / Save PDF)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141414))
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { mode = ScannerMode.CAPTURE },
                        modifier = Modifier.weight(1f).height(48.dp).testTag("scan_add_page_btn"),
                    ) {
                        Text("+ Add Page", color = PaperXWhite)
                    }
                    Button(
                        onClick = savePdfAction,
                        colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                        modifier = Modifier.weight(1f).height(48.dp).testTag("scan_save_pdf_btn"),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Save PDF (${pages.size})")
                    }
                }
            }
        }

        ScannerMode.CAPTURE -> {
            val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
            DisposableEffect(Unit) {
                onDispose { analysisExecutor.shutdownNow() }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            ) {
                PaperXTopBar(
                    title = if (appendToDocId > 0L) "Add Scanned Pages" else "Scan to PDF",
                    onBack = onBack,
                    actions = {
                        if (hasCameraPermission) {
                            IconButton(
                                onClick = {
                                    autoEdgeEnabled = !autoEdgeEnabled
                                    quadSmoother.reset()
                                    if (!autoEdgeEnabled) liveDetectedQuad = null
                                },
                                modifier = Modifier.testTag("scan_auto_edge_toggle"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = if (autoEdgeEnabled) "Disable auto edge detection" else "Enable auto edge detection",
                                    tint = if (autoEdgeEnabled) Color(0xFF4ADE80) else PaperXWhite.copy(alpha = 0.6f),
                                )
                            }
                            IconButton(onClick = { flashEnabled = !flashEnabled }) {
                                Icon(
                                    imageVector = if (flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                    contentDescription = "Toggle flash",
                                    tint = PaperXWhite,
                                )
                            }
                            IconButton(
                                onClick = { useBackCamera = !useBackCamera },
                                modifier = Modifier.testTag("scan_switch_cam_btn"),
                            ) {
                                Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch camera", tint = PaperXWhite)
                            }
                        }
                    },
                )

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    if (hasCameraPermission) {
                        val previewView = remember {
                            PreviewView(context).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                            }
                        }
                        val lastAnalysisMs = remember { AtomicLong(0L) }
                        val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

                        DisposableEffect(useBackCamera, lifecycleOwner, autoEdgeEnabled) {
                            val future = ProcessCameraProvider.getInstance(context)
                            var boundProvider: ProcessCameraProvider? = null
                            future.addListener({
                                runCatching {
                                    val provider = future.get()
                                    boundProvider = provider
                                    val preview = Preview.Builder().build().also {
                                        it.surfaceProvider = previewView.surfaceProvider
                                    }
                                    val captureTarget = ImageFilterPipeline.recommendedCaptureSize(context)
                                    val resSelector = ResolutionSelector.Builder()
                                        .setResolutionStrategy(
                                            ResolutionStrategy(
                                                captureTarget,
                                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                            ),
                                        )
                                        .build()
                                    val capture = ImageCapture.Builder()
                                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                                        .setResolutionSelector(resSelector)
                                        .setJpegQuality(92)
                                        .build()
                                    imageCapture = capture
                                    val selector = if (useBackCamera) CameraSelector.DEFAULT_BACK_CAMERA
                                    else CameraSelector.DEFAULT_FRONT_CAMERA
                                    provider.unbindAll()
                                    quadSmoother.reset()
                                    liveDetectedQuad = null

                                    if (autoEdgeEnabled) {
                                        val analysis = ImageAnalysis.Builder()
                                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                            .build()
                                        analysis.setAnalyzer(analysisExecutor) { proxy ->
                                            try {
                                                val now = System.currentTimeMillis()
                                                if (now - lastAnalysisMs.get() >= 180L) {
                                                    lastAnalysisMs.set(now)
                                                    val detected = DocumentEdgeDetector.detectFromImageProxyWithInfo(proxy)
                                                    mainExecutor.execute {
                                                        liveFrameWidth = detected.frameWidth
                                                        liveFrameHeight = detected.frameHeight
                                                        liveDetectedQuad = quadSmoother.update(detected.quad)
                                                    }
                                                }
                                            } finally {
                                                proxy.close()
                                            }
                                        }
                                        cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture, analysis)
                                    } else {
                                        cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                                    }
                                }.onFailure {
                                    onPostMessage("Camera unavailable on this device. Use the Photo Picker below.")
                                }
                            }, mainExecutor)
                            onDispose {
                                quadSmoother.reset()
                                runCatching { boundProvider?.unbindAll() }
                            }
                        }

                        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

                        // Live detected document quad overlay mapped through PreviewView FILL_CENTER transform
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val rawQuad = if (autoEdgeEnabled) liveDetectedQuad else null
                            val quad = if (rawQuad != null && liveFrameWidth > 0 && liveFrameHeight > 0) {
                                DocumentEdgeDetector.mapNormalizedQuadToViewport(
                                    quad = rawQuad,
                                    frameWidth = liveFrameWidth,
                                    frameHeight = liveFrameHeight,
                                    viewWidth = size.width,
                                    viewHeight = size.height,
                                    isFillCenter = true,
                                )
                            } else rawQuad
                            if (quad != null) {
                                val tl = Offset(quad.topLeft.x * size.width, quad.topLeft.y * size.height)
                                val tr = Offset(quad.topRight.x * size.width, quad.topRight.y * size.height)
                                val br = Offset(quad.bottomRight.x * size.width, quad.bottomRight.y * size.height)
                                val bl = Offset(quad.bottomLeft.x * size.width, quad.bottomLeft.y * size.height)
                                val path = Path().apply {
                                    moveTo(tl.x, tl.y)
                                    lineTo(tr.x, tr.y)
                                    lineTo(br.x, br.y)
                                    lineTo(bl.x, bl.y)
                                    close()
                                }
                                drawPath(path, color = Color(0x334ADE80))
                                drawPath(path, color = Color(0xFF4ADE80), style = Stroke(width = 6f))
                                listOf(tl, tr, br, bl).forEach { corner ->
                                    drawCircle(color = Color(0xFF4ADE80), radius = 10f, center = corner)
                                }
                            } else {
                                val pad = 34.dp.toPx()
                                val len = 36.dp.toPx()
                                val stroke = 4.dp.toPx()
                                val c = Color.White.copy(alpha = 0.85f)
                                val l = pad; val t = pad; val r = size.width - pad; val b = size.height - pad
                                drawLine(c, Offset(l, t), Offset(l + len, t), stroke)
                                drawLine(c, Offset(l, t), Offset(l, t + len), stroke)
                                drawLine(c, Offset(r, t), Offset(r - len, t), stroke)
                                drawLine(c, Offset(r, t), Offset(r, t + len), stroke)
                                drawLine(c, Offset(l, b), Offset(l + len, b), stroke)
                                drawLine(c, Offset(l, b), Offset(l, b - len), stroke)
                                drawLine(c, Offset(r, b), Offset(r - len, b), stroke)
                                drawLine(c, Offset(r, b), Offset(r, b - len), stroke)
                            }
                        }

                        // Status pill showing live auto-detection / multi-page count
                        Surface(
                            color = Color.Black.copy(alpha = 0.58f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp),
                        ) {
                            Text(
                                text = when {
                                    autoEdgeEnabled && liveDetectedQuad != null -> "Document detected • Tap shutter"
                                    autoEdgeEnabled -> "Align document inside frame"
                                    else -> "Manual framing mode"
                                },
                                color = if (autoEdgeEnabled && liveDetectedQuad != null) Color(0xFF4ADE80) else PaperXWhite,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            )
                        }

                        // Brief shutter flash feedback
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showShutterFlash,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Box(modifier = Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.65f)))
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = null,
                                tint = PaperXRed,
                                modifier = Modifier.size(56.dp),
                            )
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = stringResource(R.string.camera_permission_rationale),
                                color = PaperXWhite,
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(20.dp))
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scan_grant_camera_btn"),
                            ) { Text("Grant Camera Permission") }
                            if (permissionDeniedOnce) {
                                Spacer(Modifier.height(8.dp))
                                TextButton(
                                    onClick = {
                                        val intent = Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", context.packageName, null),
                                        )
                                        context.startActivity(intent)
                                    },
                                    modifier = Modifier.height(48.dp).testTag("scan_open_settings_btn"),
                                ) {
                                    Text("Open App Settings", color = PaperXWhite)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("scan_denied_picker_btn"),
                            ) { Text("Import from Photo Picker", color = PaperXWhite) }
                        }
                    }
                }

                // Bottom Filter Selector + Shutter + Multi-Page Thumbnail Strip
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF141414))
                        .navigationBarsPadding()
                        .padding(bottom = 14.dp, top = 8.dp),
                ) {
                    // Scrollable filter preset bar showing full names for next capture
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(ScanFilter.entries, key = { it.name }) { f ->
                            val active = activeFilter == f
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) PaperXRed else Color(0xFF232323),
                                modifier = Modifier
                                    .widthIn(min = 66.dp)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { activeFilter = f }
                                    .testTag("scan_capture_filter_${f.name.lowercase()}"),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                                    Text(
                                        text = f.label,
                                        color = PaperXWhite,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        IconButton(
                            onClick = {
                                galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.size(56.dp).testTag("scan_gallery_btn"),
                        ) {
                            Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick photos from gallery", tint = PaperXWhite, modifier = Modifier.size(28.dp))
                        }

                        // Shutter button: stays on camera for rapid multi-page scanning
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(74.dp)
                                .clip(CircleShape)
                                .border(4.dp, PaperXWhite, CircleShape)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(if (isCapturing) Color(0xFFCCCCCC) else PaperXWhite)
                                .clickable(enabled = hasCameraPermission && imageCapture != null && !isCapturing) {
                                    val capture = imageCapture ?: return@clickable
                                    isCapturing = true
                                    val outFile = File(repository.scansDir, "scan_${System.currentTimeMillis()}.jpg")
                                    outFile.parentFile?.mkdirs()
                                    val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                                    capture.takePicture(
                                        opts,
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageSavedCallback {
                                            override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                                showShutterFlash = true
                                                scope.launch {
                                                    val detected = if (autoEdgeEnabled) {
                                                        withContext(Dispatchers.IO) {
                                                            val probe = ImageFilterPipeline.decodeSampledBitmap(outFile, maxDimension = 800)
                                                            probe?.let { bmp ->
                                                                try { DocumentEdgeDetector.detectDocumentQuad(bmp) } finally { bmp.recycle() }
                                                            }
                                                        }
                                                    } else null
                                                    pages.add(
                                                        ScannedPage(
                                                            id = System.nanoTime(),
                                                            originalPath = outFile.absolutePath,
                                                            filter = activeFilter,
                                                            cropQuad = detected,
                                                        ),
                                                    )
                                                    isCapturing = false
                                                }
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                isCapturing = false
                                                onPostMessage("Capture failed: ${exception.message}")
                                            }
                                        },
                                    )
                                }
                                .testTag("scan_shutter_btn"),
                        ) {
                            if (isCapturing) {
                                CircularProgressIndicator(color = PaperXRed, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                            }
                        }

                        // Multi-page thumbnail badge: tap to review/edit/reorder/export all captured pages
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = pages.isNotEmpty()) {
                                    reviewIndex = pages.lastIndex
                                    activeToolTab = ReviewToolTab.FILTERS
                                    mode = ScannerMode.REVIEW
                                }
                                .testTag("scan_review_thumb_btn"),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (pages.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF2B2B2B),
                                    border = BorderStroke(2.dp, PaperXRed),
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    if (lastThumbBitmap != null) {
                                        Image(
                                            bitmap = lastThumbBitmap!!.asImageBitmap(),
                                            contentDescription = "Review ${pages.size} scanned pages",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(CircleShape)
                                        .background(PaperXRed)
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = "${pages.size}",
                                        color = PaperXWhite,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    )
                                }
                            } else {
                                Text(
                                    text = "0",
                                    color = Color(0xFF666666),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }

                    if (pages.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    reviewIndex = pages.lastIndex
                                    activeToolTab = ReviewToolTab.FILTERS
                                    mode = ScannerMode.REVIEW
                                },
                                modifier = Modifier.weight(1f).height(48.dp).testTag("scan_review_btn"),
                            ) {
                                Text("Edit (${pages.size})", color = PaperXWhite)
                            }
                            Button(
                                onClick = savePdfAction,
                                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("scan_capture_save_btn"),
                            ) {
                                Text("Save PDF")
                            }
                        }
                    }
                }
            }
        }
    }
}
