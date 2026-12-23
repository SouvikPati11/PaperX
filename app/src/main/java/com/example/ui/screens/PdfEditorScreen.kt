package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Highlight
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PdfDocumentEntity
import com.example.data.model.SavedSignatureEntity
import com.example.data.repo.DocumentRepository
import com.example.pdf.EditorAnnotation
import com.example.pdf.EditorTool
import com.example.pdf.InkSwatch
import com.example.pdf.NativePdfRenderer
import com.example.pdf.NormalizedPoint
import com.example.pdf.NormalizedRect
import com.example.pdf.PdfBoxProcessor
import com.example.ui.OperationFeedback
import com.example.ui.components.PaperXTopBar
import com.example.ui.theme.InkBlack
import com.example.ui.theme.InkBlue
import com.example.ui.theme.InkGreen
import com.example.ui.theme.InkRed
import com.example.ui.theme.InkYellow
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXWhite
import kotlinx.coroutines.launch
import java.io.File

private val EditorSwatches = listOf(
    InkSwatch("Yellow", InkYellow, InkYellow.toArgb()),
    InkSwatch("Blue", InkBlue, InkBlue.toArgb()),
    InkSwatch("Green", InkGreen, InkGreen.toArgb()),
    InkSwatch("Red", InkRed, InkRed.toArgb()),
    InkSwatch("Black", InkBlack, InkBlack.toArgb()),
)

@Composable
fun PdfEditorScreen(
    docId: Long,
    repository: DocumentRepository,
    onSetBusy: (String?) -> Unit,
    onComplete: (OperationFeedback) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()

    var doc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var activeTool by remember { mutableStateOf(EditorTool.HIGHLIGHT) }
    var activeSwatch by remember { mutableStateOf(EditorSwatches.first()) }

    val annotations = remember { mutableStateListOf<EditorAnnotation>() }
    val redoStack = remember { mutableStateListOf<EditorAnnotation>() }

    // Active drag gesture preview state
    var liveStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var liveEnd by remember { mutableStateOf<NormalizedPoint?>(null) }
    val liveStroke = remember { mutableStateListOf<NormalizedPoint>() }

    var pendingTextPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var pendingSignaturePoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var showSignatureSheet by remember { mutableStateOf(false) }

    val savedSignatures by repository.savedSignatures
        .collectAsStateWithLifecycle(initialValue = emptyList())

    LaunchedEffect(docId) {
        val loaded = repository.getById(docId)
        if (loaded == null) {
            loadError = "Document not found."
            return@LaunchedEffect
        }
        if (loaded.isPasswordProtected) {
            loadError = "Unlock this password-protected PDF before editing."
            return@LaunchedEffect
        }
        doc = loaded
        val r = runCatching { NativePdfRenderer(File(loaded.filePath)) }.getOrNull()
        if (r == null) {
            loadError = "Could not open PDF for editing."
        } else {
            renderer = r
            pageCount = r.pageCount
        }
    }

    DisposableEffect(Unit) {
        onDispose { renderer?.close() }
    }

    LaunchedEffect(renderer, currentPage) {
        val r = renderer ?: return@LaunchedEffect
        pageBitmap = r.renderPage(currentPage, targetWidthPx = 1100)
    }

    val pageAnnotations = annotations.filter { it.pageIndex == currentPage }
    val sigBitmaps = remember(savedSignatures, annotations.size) {
        val paths = (savedSignatures.map { it.pngPath } +
            annotations.filterIsInstance<EditorAnnotation.SignatureStamp>().map { it.pngPath }).distinct()
        paths.mapNotNull { path ->
            val f = File(path)
            if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.let { path to it } else null
        }.toMap()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFECEFF3)),
    ) {
        PaperXTopBar(
            title = "PDF Editor",
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = {
                        if (annotations.isNotEmpty()) {
                            redoStack.add(annotations.removeAt(annotations.lastIndex))
                        }
                    },
                    enabled = annotations.isNotEmpty(),
                    modifier = Modifier.testTag("editor_undo_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = PaperXWhite)
                }
                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            annotations.add(redoStack.removeAt(redoStack.lastIndex))
                        }
                    },
                    enabled = redoStack.isNotEmpty(),
                    modifier = Modifier.testTag("editor_redo_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo", tint = PaperXWhite)
                }
                IconButton(
                    onClick = {
                        val targetDoc = doc ?: return@IconButton
                        if (annotations.isEmpty()) {
                            onPostMessage("Add a highlight, note, drawing, or signature first.")
                            return@IconButton
                        }
                        scope.launch {
                            onSetBusy("Saving annotated PDF…")
                            val out = repository.allocateOutputFile(
                                "${targetDoc.displayName.removeSuffix(".pdf")}_edited.pdf",
                            )
                            val res = PdfBoxProcessor.applyAnnotationsAndSave(
                                input = File(targetDoc.filePath),
                                annotations = annotations.toList(),
                                output = out,
                            )
                            onSetBusy(null)
                            res.onSuccess { file ->
                                val saved = repository.registerFile(file, file.name, openNow = true)
                                onComplete(
                                    OperationFeedback(
                                        title = "Edits Saved!",
                                        summary = "Created ${saved.displayName} with ${annotations.size} annotation(s) embedded.",
                                        document = saved,
                                    ),
                                )
                            }.onFailure { err ->
                                out.delete()
                                onPostMessage(err.message ?: "Failed to save edits.")
                            }
                        }
                    },
                    modifier = Modifier.testTag("editor_save_btn"),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Save edits", tint = PaperXWhite)
                }
            },
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                loadError != null -> Text(loadError!!, color = MaterialTheme.colorScheme.error)
                pageBitmap == null -> CircularProgressIndicator(color = PaperXRed)
                else -> {
                    val bmp = pageBitmap!!
                    val ratio = bmp.width.toFloat() / bmp.height.toFloat()
                    Box(
                        modifier = Modifier
                            .aspectRatio(ratio)
                            .fillMaxSize()
                            .shadow(6.dp, RoundedCornerShape(6.dp))
                            .background(Color.White)
                            .pointerInput(activeTool, activeSwatch, currentPage) {
                                detectTapGestures { offset ->
                                    val nx = (offset.x / size.width).coerceIn(0f, 1f)
                                    val ny = (offset.y / size.height).coerceIn(0f, 1f)
                                    when (activeTool) {
                                        EditorTool.TEXT -> pendingTextPoint = NormalizedPoint(nx, ny)
                                        EditorTool.SIGNATURE -> {
                                            pendingSignaturePoint = NormalizedPoint(nx, ny)
                                            showSignatureSheet = true
                                        }
                                        EditorTool.ERASER -> {
                                            val hit = pageAnnotations.lastOrNull()
                                            if (hit != null) annotations.remove(hit)
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                            .pointerInput(activeTool, activeSwatch, currentPage) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val pt = NormalizedPoint(
                                            (start.x / size.width).coerceIn(0f, 1f),
                                            (start.y / size.height).coerceIn(0f, 1f),
                                        )
                                        if (activeTool == EditorTool.HIGHLIGHT) {
                                            liveStart = pt
                                            liveEnd = pt
                                        } else if (activeTool == EditorTool.DRAW) {
                                            liveStroke.clear()
                                            liveStroke.add(pt)
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = NormalizedPoint(
                                            (change.position.x / size.width).coerceIn(0f, 1f),
                                            (change.position.y / size.height).coerceIn(0f, 1f),
                                        )
                                        if (activeTool == EditorTool.HIGHLIGHT) {
                                            liveEnd = pt
                                        } else if (activeTool == EditorTool.DRAW) {
                                            liveStroke.add(pt)
                                        }
                                    },
                                    onDragEnd = {
                                        if (activeTool == EditorTool.HIGHLIGHT && liveStart != null && liveEnd != null) {
                                            val a = liveStart!!
                                            val b = liveEnd!!
                                            val rect = NormalizedRect(
                                                minOf(a.x, b.x),
                                                minOf(a.y, b.y),
                                                maxOf(a.x, b.x),
                                                maxOf(a.y, b.y),
                                            ).clamped()
                                            annotations.add(
                                                EditorAnnotation.HighlightRect(
                                                    id = System.nanoTime(),
                                                    pageIndex = currentPage,
                                                    rect = rect,
                                                    colorArgb = activeSwatch.argb,
                                                ),
                                            )
                                            redoStack.clear()
                                        } else if (activeTool == EditorTool.DRAW && liveStroke.size >= 2) {
                                            annotations.add(
                                                EditorAnnotation.FreehandStroke(
                                                    id = System.nanoTime(),
                                                    pageIndex = currentPage,
                                                    points = liveStroke.toList(),
                                                    colorArgb = activeSwatch.argb,
                                                ),
                                            )
                                            redoStack.clear()
                                        }
                                        liveStart = null
                                        liveEnd = null
                                        liveStroke.clear()
                                    },
                                )
                            },
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Editable PDF page ${currentPage + 1}",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Render saved annotations + active gesture
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            pageAnnotations.forEach { ann ->
                                when (ann) {
                                    is EditorAnnotation.HighlightRect -> {
                                        val r = ann.rect
                                        drawRect(
                                            color = Color(ann.colorArgb).copy(alpha = ann.alpha),
                                            topLeft = Offset(r.left * w, r.top * h),
                                            size = Size((r.right - r.left) * w, (r.bottom - r.top) * h),
                                        )
                                    }
                                    is EditorAnnotation.FreehandStroke -> {
                                        if (ann.points.size >= 2) {
                                            val path = Path().apply {
                                                moveTo(ann.points.first().x * w, ann.points.first().y * h)
                                                ann.points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                                            }
                                            drawPath(
                                                path = path,
                                                color = Color(ann.colorArgb),
                                                style = Stroke(width = maxOf(3f, ann.strokeWidthNorm * w), cap = StrokeCap.Round, join = StrokeJoin.Round),
                                            )
                                        }
                                    }
                                    is EditorAnnotation.TextNote -> {
                                        drawCircle(
                                            color = Color(ann.colorArgb).copy(alpha = 0.2f),
                                            radius = 10f,
                                            center = Offset(ann.xNorm * w, ann.yNorm * h),
                                        )
                                    }
                                    is EditorAnnotation.SignatureStamp -> {
                                        val r = ann.rect
                                        drawRect(
                                            color = Color(0xFF2563EB),
                                            topLeft = Offset(r.left * w, r.top * h),
                                            size = Size((r.right - r.left) * w, (r.bottom - r.top) * h),
                                            style = Stroke(width = 2f),
                                        )
                                    }
                                }
                            }

                            // Active drag previews
                            if (liveStart != null && liveEnd != null) {
                                val l = minOf(liveStart!!.x, liveEnd!!.x) * w
                                val t = minOf(liveStart!!.y, liveEnd!!.y) * h
                                val rt = maxOf(liveStart!!.x, liveEnd!!.x) * w
                                val b = maxOf(liveStart!!.y, liveEnd!!.y) * h
                                drawRect(
                                    color = activeSwatch.color.copy(alpha = 0.35f),
                                    topLeft = Offset(l, t),
                                    size = Size(rt - l, b - t),
                                )
                            }
                            if (liveStroke.size >= 2) {
                                val path = Path().apply {
                                    moveTo(liveStroke.first().x * w, liveStroke.first().y * h)
                                    liveStroke.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                                }
                                drawPath(
                                    path = path,
                                    color = activeSwatch.color,
                                    style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                )
                            }
                        }

                        // Overlay text labels & signature bitmaps crisply on top
                        pageAnnotations.forEach { ann ->
                            if (ann is EditorAnnotation.TextNote) {
                                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                                    Text(
                                        text = ann.text,
                                        color = Color(ann.colorArgb),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(
                                            start = maxWidth * ann.xNorm.coerceIn(0f, 0.8f),
                                            top = maxHeight * ann.yNorm.coerceIn(0f, 0.9f),
                                        ),
                                    )
                                }
                            } else if (ann is EditorAnnotation.SignatureStamp) {
                                val sigBmp = sigBitmaps[ann.pngPath]
                                if (sigBmp != null) {
                                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                                        val r = ann.rect
                                        Image(
                                            bitmap = sigBmp.asImageBitmap(),
                                            contentDescription = "Placed signature",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .padding(
                                                    start = maxWidth * r.left,
                                                    top = maxHeight * r.top,
                                                )
                                                .width(maxWidth * (r.right - r.left))
                                                .height(maxHeight * (r.bottom - r.top)),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact page switcher if multi-page
        if (pageCount > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { if (currentPage > 0) currentPage-- }, enabled = currentPage > 0) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page")
                }
                Text("Page ${currentPage + 1} / $pageCount", style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { if (currentPage < pageCount - 1) currentPage++ }, enabled = currentPage < pageCount - 1) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page")
                }
            }
        }

        // Bottom Editor Toolbar + Color Swatch Row matching reference image
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = 8.dp, bottom = 10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    EditorToolBtn(Icons.Rounded.Highlight, "Highlight", activeTool == EditorTool.HIGHLIGHT) { activeTool = EditorTool.HIGHLIGHT }
                    EditorToolBtn(Icons.Rounded.TextFields, "Text", activeTool == EditorTool.TEXT) { activeTool = EditorTool.TEXT }
                    EditorToolBtn(Icons.Rounded.Brush, "Draw", activeTool == EditorTool.DRAW) { activeTool = EditorTool.DRAW }
                    EditorToolBtn(Icons.Rounded.Draw, "Signature", activeTool == EditorTool.SIGNATURE) {
                        activeTool = EditorTool.SIGNATURE
                        pendingSignaturePoint = NormalizedPoint(0.28f, 0.72f)
                        showSignatureSheet = true
                    }
                    EditorToolBtn(Icons.Rounded.AutoFixOff, "Erase", activeTool == EditorTool.ERASER) { activeTool = EditorTool.ERASER }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EditorSwatches.forEach { swatch ->
                        val selected = swatch.name == activeSwatch.name
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(swatch.color)
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) PaperXRed else Color.Gray.copy(alpha = 0.4f),
                                    shape = CircleShape,
                                )
                                .clickable { activeSwatch = swatch },
                        )
                    }
                }
            }
        }
    }

    pendingTextPoint?.let { pt ->
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingTextPoint = null },
            title = { Text("Add Text Note") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (noteText.isNotBlank()) {
                            annotations.add(
                                EditorAnnotation.TextNote(
                                    id = System.nanoTime(),
                                    pageIndex = currentPage,
                                    xNorm = pt.x,
                                    yNorm = pt.y,
                                    text = noteText.trim(),
                                    colorArgb = activeSwatch.argb,
                                ),
                            )
                            redoStack.clear()
                        }
                        pendingTextPoint = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { pendingTextPoint = null }) { Text("Cancel") } },
        )
    }

    if (showSignatureSheet) {
        SignaturePadDialog(
            savedSignatures = savedSignatures,
            inkColor = if (activeSwatch.color == InkYellow) InkBlack else activeSwatch.color,
            onDismiss = { showSignatureSheet = false },
            onSelectSaved = { sig ->
                val anchor = pendingSignaturePoint ?: NormalizedPoint(0.28f, 0.72f)
                val rect = NormalizedRect(
                    left = anchor.x.coerceIn(0.05f, 0.55f),
                    top = anchor.y.coerceIn(0.05f, 0.80f),
                    right = (anchor.x + 0.38f).coerceAtMost(0.95f),
                    bottom = (anchor.y + 0.14f).coerceAtMost(0.95f),
                )
                annotations.add(
                    EditorAnnotation.SignatureStamp(
                        id = System.nanoTime(),
                        pageIndex = currentPage,
                        rect = rect,
                        pngPath = sig.pngPath,
                    ),
                )
                redoStack.clear()
                showSignatureSheet = false
            },
            onSaveNew = { name, strokes ->
                val bmp = renderSignatureBitmap(strokes, InkBlack.toArgb())
                val file = File(repository.signaturesDir, "sig_${System.currentTimeMillis()}.png")
                PdfBoxProcessor.writeBitmapAsPng(bmp, file)
                bmp.recycle()
                scope.launch {
                    val saved = repository.saveSignature(name, file)
                    val anchor = pendingSignaturePoint ?: NormalizedPoint(0.28f, 0.72f)
                    val rect = NormalizedRect(
                        left = anchor.x.coerceIn(0.05f, 0.55f),
                        top = anchor.y.coerceIn(0.05f, 0.80f),
                        right = (anchor.x + 0.38f).coerceAtMost(0.95f),
                        bottom = (anchor.y + 0.14f).coerceAtMost(0.95f),
                    )
                    annotations.add(
                        EditorAnnotation.SignatureStamp(
                            id = System.nanoTime(),
                            pageIndex = currentPage,
                            rect = rect,
                            pngPath = saved.pngPath,
                        ),
                    )
                    redoStack.clear()
                }
                showSignatureSheet = false
            },
        )
    }
}

@Composable
private fun EditorToolBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) PaperXRed else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) PaperXRed else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
fun SignaturePadDialog(
    savedSignatures: List<SavedSignatureEntity>,
    inkColor: Color = InkBlack,
    onDismiss: () -> Unit,
    onSelectSaved: (SavedSignatureEntity) -> Unit,
    onSaveNew: (name: String, strokes: List<List<NormalizedPoint>>) -> Unit,
) {
    val strokes = remember { mutableStateListOf<List<NormalizedPoint>>() }
    val currentStroke = remember { mutableStateListOf<NormalizedPoint>() }
    var sigName by remember { mutableStateOf("My Signature") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (savedSignatures.isNotEmpty()) {
                    Text("Saved Signatures", style = MaterialTheme.typography.labelMedium)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(savedSignatures, key = { it.id }) { sig ->
                            val bmp = remember(sig.pngPath) { BitmapFactory.decodeFile(sig.pngPath) }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .width(108.dp)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectSaved(sig) },
                            ) {
                                if (bmp != null) {
                                    Image(bmp.asImageBitmap(), contentDescription = sig.name, contentScale = ContentScale.Fit, modifier = Modifier.padding(4.dp))
                                } else {
                                    Box(contentAlignment = Alignment.Center) { Text(sig.name, style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }
                Text("Draw New Signature", style = MaterialTheme.typography.labelMedium)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.5.dp, Color(0xFF94A3B8), RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    currentStroke.clear()
                                    currentStroke.add(NormalizedPoint((start.x / size.width).coerceIn(0f, 1f), (start.y / size.height).coerceIn(0f, 1f)))
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke.add(NormalizedPoint((change.position.x / size.width).coerceIn(0f, 1f), (change.position.y / size.height).coerceIn(0f, 1f)))
                                },
                                onDragEnd = {
                                    if (currentStroke.size >= 2) strokes.add(currentStroke.toList())
                                    currentStroke.clear()
                                },
                            )
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        val drawOne: (List<NormalizedPoint>) -> Unit = { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts.first().x * size.width, pts.first().y * size.height)
                                    pts.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                                }
                                drawPath(path, inkColor, style = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                            }
                        }
                        strokes.forEach(drawOne)
                        drawOne(currentStroke)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = sigName,
                        onValueChange = { sigName = it },
                        label = { Text("Label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { strokes.clear(); currentStroke.clear() }) { Text("Clear") }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSaveNew(sigName, strokes.toList()) },
                enabled = strokes.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
            ) { Text("Use & Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun renderSignatureBitmap(strokes: List<List<NormalizedPoint>>, colorArgb: Int, width: Int = 600, height: Int = 240): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        style = AndroidPaint.Style.STROKE
        strokeWidth = 9f
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    strokes.forEach { pts ->
        if (pts.size >= 2) {
            val path = AndroidPath().apply {
                moveTo(pts.first().x * width, pts.first().y * height)
                pts.drop(1).forEach { lineTo(it.x * width, it.y * height) }
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}
