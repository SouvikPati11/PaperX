package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import com.example.R
import com.example.data.prefs.PdfPageSize
import com.example.data.repo.DocumentRepository
import com.example.pdf.ImageFilterPipeline
import com.example.pdf.NormalizedRect
import com.example.pdf.PdfBoxProcessor
import com.example.pdf.ScanFilter
import com.example.pdf.ScannedPage
import com.example.ui.OperationFeedback
import com.example.ui.components.PaperXTopBar
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXWhite
import com.example.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun ScannerScreen(
    defaultPageSize: PdfPageSize,
    repository: DocumentRepository,
    onSetBusy: (String?) -> Unit,
    onComplete: (OperationFeedback) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> hasCameraPermission = granted }

    val pages = remember { mutableStateListOf<ScannedPage>() }
    var activeFilter by remember { mutableStateOf(ScanFilter.ORIGINAL) }
    var reviewMode by remember { mutableStateOf(false) }
    var reviewIndex by remember { mutableIntStateOf(0) }
    var showCropControls by remember { mutableStateOf(false) }

    var flashEnabled by remember { mutableStateOf(false) }
    var useBackCamera by remember { mutableStateOf(true) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    uris.forEachIndexed { idx, uri ->
                        val tmp = File(repository.scansDir, "scan_pick_${System.currentTimeMillis()}_$idx.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(tmp).use { output -> input.copyTo(output) }
                        }
                        if (tmp.exists() && tmp.length() > 0) {
                            pages.add(
                                ScannedPage(
                                    id = System.nanoTime(),
                                    originalPath = tmp.absolutePath,
                                    filter = activeFilter,
                                ),
                            )
                        }
                    }
                }
                if (pages.isNotEmpty()) {
                    reviewIndex = pages.lastIndex
                    reviewMode = true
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

    if (reviewMode && pages.isNotEmpty()) {
        val safeIdx = reviewIndex.coerceIn(0, pages.lastIndex)
        val current = pages[safeIdx]
        var previewBmp by remember { mutableStateOf<Bitmap?>(null) }

        LaunchedEffect(current) {
            previewBmp = withContext(Dispatchers.IO) {
                ImageFilterPipeline.renderProcessedPage(
                    current.copy(cropRect = if (showCropControls) NormalizedRect() else current.cropRect),
                    maxDimension = 1200,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF121212)),
        ) {
            PaperXTopBar(
                title = "Scan ${safeIdx + 1} / ${pages.size}",
                onBack = { reviewMode = false },
                actions = {
                    IconButton(
                        onClick = {
                            pages[safeIdx] = current.copy(rotationDegrees = (current.rotationDegrees + 90) % 360)
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.RotateRight, contentDescription = "Rotate scan", tint = PaperXWhite)
                    }
                    IconButton(onClick = { showCropControls = !showCropControls }) {
                        Icon(
                            Icons.Rounded.Crop,
                            contentDescription = "Crop scan",
                            tint = if (showCropControls) Color(0xFFFACC15) else PaperXWhite,
                        )
                    }
                    IconButton(
                        onClick = {
                            pages.removeAt(safeIdx)
                            if (pages.isEmpty()) reviewMode = false
                            else reviewIndex = (safeIdx - 1).coerceAtLeast(0)
                        },
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete scan", tint = PaperXWhite)
                    }
                },
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (previewBmp != null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Image(
                            bitmap = previewBmp!!.asImageBitmap(),
                            contentDescription = "Scanned document preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (showCropControls) {
                            val r = current.cropRect
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val l = r.left * size.width
                                val t = r.top * size.height
                                val rt = r.right * size.width
                                val b = r.bottom * size.height
                                drawRect(PaperXRed, Offset(l, t), Size(rt - l, b - t), style = Stroke(6f))
                            }
                        }
                    }
                }
            }

            if (showCropControls) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1E1E1E))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    val r = current.cropRect
                    ScanCropSlider("Left", r.left, 0f, (r.right - 0.15f).coerceAtLeast(0.05f)) {
                        pages[safeIdx] = current.copy(cropRect = r.copy(left = it))
                    }
                    ScanCropSlider("Right", r.right, (r.left + 0.15f).coerceAtMost(0.95f), 1f) {
                        pages[safeIdx] = current.copy(cropRect = r.copy(right = it))
                    }
                    ScanCropSlider("Top", r.top, 0f, (r.bottom - 0.15f).coerceAtLeast(0.05f)) {
                        pages[safeIdx] = current.copy(cropRect = r.copy(top = it))
                    }
                    ScanCropSlider("Bottom", r.bottom, (r.top + 0.15f).coerceAtMost(0.95f), 1f) {
                        pages[safeIdx] = current.copy(cropRect = r.copy(bottom = it))
                    }
                }
            }

            // Filter Strip matching PaperX reference
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF181818))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScanFilter.entries.forEach { f ->
                    val selected = current.filter == f
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) PaperXRed else Color(0xFF2B2B2B),
                        border = if (selected) BorderStroke(2.dp, PaperXWhite) else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                pages[safeIdx] = current.copy(filter = f)
                                activeFilter = f
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = f.label,
                                color = PaperXWhite,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF181818))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = { reviewMode = false },
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text("+ Add Page", color = PaperXWhite)
                }
                Button(
                    onClick = {
                        val snapshot = pages.toList()
                        scope.launch {
                            onSetBusy("Saving scanned PDF (${snapshot.size} pages)…")
                            val out = repository.allocateOutputFile("Scan_${System.currentTimeMillis() / 1000}.pdf")
                            val res = PdfBoxProcessor.scannedPagesToPdf(
                                pages = snapshot,
                                pageSize = defaultPageSize,
                                output = out,
                                tempDir = repository.tempDir,
                            )
                            onSetBusy(null)
                            res.onSuccess { file ->
                                val saved = repository.registerFile(file, file.name, openNow = true)
                                onComplete(
                                    OperationFeedback(
                                        title = "Scan Saved as PDF!",
                                        summary = "${saved.displayName} • ${saved.pageCount} pages • ${FormatUtils.formatFileSize(saved.sizeBytes)}",
                                        document = saved,
                                    ),
                                )
                            }.onFailure { err ->
                                onPostMessage(err.message ?: "Failed to create scanned PDF.")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("scan_save_pdf_btn"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save PDF")
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        PaperXTopBar(
            title = "Scan to PDF",
            onBack = onBack,
            actions = {
                if (hasCameraPermission) {
                    IconButton(onClick = { flashEnabled = !flashEnabled }) {
                        Icon(
                            imageVector = if (flashEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                            contentDescription = "Toggle flash",
                            tint = PaperXWhite,
                        )
                    }
                }
                if (pages.isNotEmpty()) {
                    TextButton(onClick = { reviewIndex = pages.lastIndex; reviewMode = true }) {
                        Text("Review (${pages.size})", color = PaperXWhite, fontWeight = FontWeight.Bold)
                    }
                }
            },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (hasCameraPermission) {
                val previewView = remember { PreviewView(context) }
                DisposableEffect(useBackCamera, lifecycleOwner) {
                    val future = ProcessCameraProvider.getInstance(context)
                    var boundProvider: ProcessCameraProvider? = null
                    future.addListener({
                        runCatching {
                            val provider = future.get()
                            boundProvider = provider
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            imageCapture = capture
                            val selector = if (useBackCamera) CameraSelector.DEFAULT_BACK_CAMERA
                            else CameraSelector.DEFAULT_FRONT_CAMERA
                            provider.unbindAll()
                            cameraRef = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                        }.onFailure {
                            onPostMessage("Camera unavailable on this device. Use the gallery picker below.")
                        }
                    }, ContextCompat.getMainExecutor(context))
                    onDispose {
                        runCatching { boundProvider?.unbindAll() }
                    }
                }
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

                // White L-shaped framing guide overlay matching reference image
                Canvas(modifier = Modifier.fillMaxSize().padding(34.dp)) {
                    val stroke = 8f
                    val len = 64f
                    val c = Color.White
                    // Top-left
                    drawLine(c, Offset(0f, 0f), Offset(len, 0f), stroke)
                    drawLine(c, Offset(0f, 0f), Offset(0f, len), stroke)
                    // Top-right
                    drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), stroke)
                    drawLine(c, Offset(size.width, 0f), Offset(size.width, len), stroke)
                    // Bottom-left
                    drawLine(c, Offset(0f, size.height), Offset(len, size.height), stroke)
                    drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), stroke)
                    // Bottom-right
                    drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), stroke)
                    drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), stroke)
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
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
                        modifier = Modifier.height(48.dp),
                    ) { Text("Grant Camera Permission") }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.height(48.dp),
                    ) { Text("Import from Photo Picker", color = PaperXWhite) }
                }
            }
        }

        // Bottom Filter Selector + Shutter Controls matching reference image
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF141414))
                .navigationBarsPadding()
                .padding(bottom = 16.dp, top = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ScanFilter.entries.forEach { f ->
                    val active = activeFilter == f
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) Color(0xFF2B2B2B) else Color(0xFF1E1E1E),
                        border = BorderStroke(if (active) 2.dp else 1.dp, if (active) PaperXRed else Color(0xFF3A3A3A)),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { activeFilter = f },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = f.label,
                                color = if (active) PaperXWhite else Color(0xFFCCCCCC),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(
                    onClick = {
                        galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.testTag("scan_gallery_btn"),
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = "Pick photo from gallery", tint = PaperXWhite, modifier = Modifier.size(28.dp))
                }

                // Shutter button
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(4.dp, PaperXWhite, CircleShape)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(PaperXWhite)
                        .clickable(enabled = hasCameraPermission && imageCapture != null) {
                            val capture = imageCapture ?: return@clickable
                            val outFile = File(repository.scansDir, "scan_${System.currentTimeMillis()}.jpg")
                            outFile.parentFile?.mkdirs()
                            val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
                            capture.takePicture(
                                opts,
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageSavedCallback {
                                    override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                                        pages.add(
                                            ScannedPage(
                                                id = System.nanoTime(),
                                                originalPath = outFile.absolutePath,
                                                filter = activeFilter,
                                            ),
                                        )
                                        reviewIndex = pages.lastIndex
                                        reviewMode = true
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        onPostMessage("Capture failed: ${exception.message}")
                                    }
                                },
                            )
                        }
                        .testTag("scan_shutter_btn"),
                )

                IconButton(
                    onClick = { useBackCamera = !useBackCamera },
                    enabled = hasCameraPermission,
                    modifier = Modifier.testTag("scan_switch_cam_btn"),
                ) {
                    Icon(Icons.Rounded.Cameraswitch, contentDescription = "Switch camera", tint = PaperXWhite, modifier = Modifier.size(28.dp))
                }
            }
        }
    }
}

@Composable
private fun ScanCropSlider(label: String, value: Float, minV: Float, maxV: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = PaperXWhite, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(48.dp))
        Slider(
            value = value.coerceIn(minV, maxV),
            onValueChange = onChange,
            valueRange = minV..maxV,
            colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
            modifier = Modifier.weight(1f),
        )
    }
}
