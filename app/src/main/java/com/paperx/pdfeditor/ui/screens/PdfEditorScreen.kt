package com.paperx.pdfeditor.ui.screens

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
import androidx.compose.material.icons.automirrored.rounded.BrandingWatermark
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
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
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.EditorAnnotation
import com.paperx.pdfeditor.pdf.EditorTool
import com.paperx.pdfeditor.pdf.EraseMode
import com.paperx.pdfeditor.pdf.InkSwatch
import com.paperx.pdfeditor.pdf.NativePdfRenderer
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.NormalizedRect
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.WatermarkConfig
import com.paperx.pdfeditor.pdf.WatermarkStyle
import com.paperx.pdfeditor.ui.OperationFeedback
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.WatermarkEditorSheet
import com.paperx.pdfeditor.ui.components.watermarkPreviewFontStyle
import com.paperx.pdfeditor.ui.theme.InkBlack
import com.paperx.pdfeditor.ui.theme.InkBlue
import com.paperx.pdfeditor.ui.theme.InkGreen
import com.paperx.pdfeditor.ui.theme.InkRed
import com.paperx.pdfeditor.ui.theme.InkYellow
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val EditorSwatches = listOf(
    InkSwatch("Yellow", InkYellow, InkYellow.toArgb()),
    InkSwatch("Blue", InkBlue, InkBlue.toArgb()),
    InkSwatch("Green", InkGreen, InkGreen.toArgb()),
    InkSwatch("Red", InkRed, InkRed.toArgb()),
    InkSwatch("Black", InkBlack, InkBlack.toArgb()),
)

private sealed class EditorHistoryAction {
    data class Added(val annotation: EditorAnnotation) : EditorHistoryAction()
    data class Removed(val annotation: EditorAnnotation, val index: Int) : EditorHistoryAction()
}

private fun distToSegmentSq(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq <= 0.000001f) {
        val ex = px - ax
        val ey = py - ay
        return ex * ex + ey * ey
    }
    val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    val ex = px - (ax + t * dx)
    val ey = py - (ay + t * dy)
    return ex * ex + ey * ey
}

private fun hitsAnnotation(ann: EditorAnnotation, pt: NormalizedPoint, radiusNorm: Float): Boolean {
    val rSq = radiusNorm * radiusNorm
    return when (ann) {
        is EditorAnnotation.HighlightRect -> {
            pt.x >= ann.rect.left - radiusNorm && pt.x <= ann.rect.right + radiusNorm &&
                pt.y >= ann.rect.top - radiusNorm && pt.y <= ann.rect.bottom + radiusNorm
        }
        is EditorAnnotation.SignatureStamp -> {
            pt.x >= ann.rect.left - radiusNorm && pt.x <= ann.rect.right + radiusNorm &&
                pt.y >= ann.rect.top - radiusNorm && pt.y <= ann.rect.bottom + radiusNorm
        }
        is EditorAnnotation.TextNote -> {
            val dx = pt.x - ann.xNorm
            val dy = pt.y - ann.yNorm
            (dx * dx + dy * dy) <= (radiusNorm + 0.05f) * (radiusNorm + 0.05f)
        }
        is EditorAnnotation.FreehandStroke -> {
            val pts = ann.points
            if (pts.isEmpty()) false
            else if (pts.size == 1) {
                val dx = pt.x - pts[0].x
                val dy = pt.y - pts[0].y
                dx * dx + dy * dy <= rSq
            } else {
                pts.zipWithNext().any { (a, b) -> distToSegmentSq(pt.x, pt.y, a.x, a.y, b.x, b.y) <= rSq }
            }
        }
        is EditorAnnotation.RedactionStroke -> {
            val pts = ann.points
            val hitR = radiusNorm + ann.strokeWidthNorm * 0.5f
            val hitRSq = hitR * hitR
            if (pts.isEmpty()) false
            else if (pts.size == 1) {
                val dx = pt.x - pts[0].x
                val dy = pt.y - pts[0].y
                dx * dx + dy * dy <= hitRSq
            } else {
                pts.zipWithNext().any { (a, b) -> distToSegmentSq(pt.x, pt.y, a.x, a.y, b.x, b.y) <= hitRSq }
            }
        }
    }
}

@Composable
fun PdfEditorScreen(
    docId: Long,
    initialPage: Int = 0,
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
    var currentPage by remember(initialPage) { mutableIntStateOf(initialPage.coerceAtLeast(0)) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var activeTool by remember { mutableStateOf(EditorTool.HIGHLIGHT) }
    var activeSwatch by remember { mutableStateOf(EditorSwatches.first()) }
    var eraseMode by remember { mutableStateOf(EraseMode.ANNOTATIONS) }
    var eraserSizeNorm by remember { mutableFloatStateOf(0.045f) }
    var eraserCursor by remember { mutableStateOf<NormalizedPoint?>(null) }

    val annotations = remember { mutableStateListOf<EditorAnnotation>() }
    val watermarks = remember { mutableStateListOf<WatermarkConfig>() }
    val undoStack = remember { mutableStateListOf<EditorHistoryAction>() }
    val redoStack = remember { mutableStateListOf<EditorHistoryAction>() }
    var pageDimensions by remember { mutableStateOf<List<NativePdfRenderer.PageDimension>>(emptyList()) }
    var showWatermarkSheet by remember { mutableStateOf(false) }
    var editingWatermarkIndex by remember { mutableStateOf<Int?>(null) }

    // Active drag gesture preview state
    var liveStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var liveEnd by remember { mutableStateOf<NormalizedPoint?>(null) }
    val liveStroke = remember { mutableStateListOf<NormalizedPoint>() }

    var pendingTextPoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var pendingSignaturePoint by remember { mutableStateOf<NormalizedPoint?>(null) }
    var showSignatureSheet by remember { mutableStateOf(false) }

    val savedSignatures by repository.savedSignatures
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val density = LocalDensity.current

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
            pageDimensions = r.getPageDimensions()
            currentPage = currentPage.coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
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
    val signaturePaths = remember(savedSignatures, annotations.count { it is EditorAnnotation.SignatureStamp }) {
        (savedSignatures.map { it.pngPath } +
            annotations.filterIsInstance<EditorAnnotation.SignatureStamp>().map { it.pngPath }).distinct()
    }
    var sigBitmaps by remember { mutableStateOf<Map<String, Bitmap>>(emptyMap()) }
    LaunchedEffect(signaturePaths) {
        sigBitmaps = withContext(Dispatchers.IO) {
            signaturePaths.mapNotNull { path ->
                runCatching {
                    val f = File(path)
                    if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.let { path to it } else null
                }.getOrNull()
            }.toMap()
        }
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
                        if (undoStack.isNotEmpty()) {
                            val action = undoStack.removeAt(undoStack.lastIndex)
                            when (action) {
                                is EditorHistoryAction.Added -> annotations.remove(action.annotation)
                                is EditorHistoryAction.Removed -> annotations.add(action.index.coerceIn(0, annotations.size), action.annotation)
                            }
                            redoStack.add(action)
                        }
                    },
                    enabled = undoStack.isNotEmpty(),
                    modifier = Modifier.testTag("editor_undo_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", tint = PaperXWhite)
                }
                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            val action = redoStack.removeAt(redoStack.lastIndex)
                            when (action) {
                                is EditorHistoryAction.Added -> annotations.add(action.annotation)
                                is EditorHistoryAction.Removed -> annotations.remove(action.annotation)
                            }
                            undoStack.add(action)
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
                        if (annotations.isEmpty() && watermarks.isEmpty()) {
                            onPostMessage("Add a highlight, note, drawing, signature, or watermark first.")
                            return@IconButton
                        }
                        scope.launch {
                            onSetBusy("Saving edited PDF…")
                            val out = repository.allocateOutputFile(
                                "${targetDoc.displayName.removeSuffix(".pdf")}_edited.pdf",
                            )
                            val res = PdfBoxProcessor.applyAnnotationsAndSave(
                                input = File(targetDoc.filePath),
                                annotations = annotations.toList(),
                                output = out,
                                watermarks = watermarks.toList(),
                            )
                            onSetBusy(null)
                            res.onSuccess { file ->
                                val saved = repository.registerFile(file, file.name, openNow = true)
                                val totalItems = annotations.size + watermarks.size
                                val wmSuffix = if (watermarks.isNotEmpty()) {
                                    " incl. ${watermarks.size} watermark(s)"
                                } else ""
                                onComplete(
                                    OperationFeedback(
                                        title = "Edits Saved!",
                                        summary = "Created ${saved.displayName} with $totalItems edit(s)$wmSuffix embedded.",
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
                            .pointerInput(activeTool, activeSwatch, currentPage, eraseMode, eraserSizeNorm) {
                                detectTapGestures { offset ->
                                    val pt = NormalizedPoint(
                                        (offset.x / size.width).coerceIn(0f, 1f),
                                        (offset.y / size.height).coerceIn(0f, 1f),
                                    )
                                    when (activeTool) {
                                        EditorTool.TEXT -> pendingTextPoint = pt
                                        EditorTool.SIGNATURE -> {
                                            pendingSignaturePoint = pt
                                            showSignatureSheet = true
                                        }
                                        EditorTool.ERASER -> {
                                            if (eraseMode == EraseMode.ANNOTATIONS) {
                                                val idx = annotations.indexOfLast {
                                                    it.pageIndex == currentPage && hitsAnnotation(it, pt, eraserSizeNorm)
                                                }
                                                if (idx >= 0) {
                                                    val removed = annotations.removeAt(idx)
                                                    undoStack.add(EditorHistoryAction.Removed(removed, idx))
                                                    redoStack.clear()
                                                }
                                            } else {
                                                val redaction = EditorAnnotation.RedactionStroke(
                                                    id = System.nanoTime(),
                                                    pageIndex = currentPage,
                                                    points = listOf(pt),
                                                    colorArgb = android.graphics.Color.WHITE,
                                                    strokeWidthNorm = eraserSizeNorm * 2f,
                                                )
                                                annotations.add(redaction)
                                                undoStack.add(EditorHistoryAction.Added(redaction))
                                                redoStack.clear()
                                            }
                                        }
                                        EditorTool.WATERMARK -> {
                                            val customIdx = watermarks.indexOfLast {
                                                it.effectiveStyle == WatermarkStyle.CUSTOM &&
                                                    (it.targetPages == null || currentPage in it.targetPages)
                                            }
                                            if (customIdx >= 0) {
                                                watermarks[customIdx] = watermarks[customIdx].copy(
                                                    customXNorm = pt.x.coerceIn(0.05f, 0.95f),
                                                    customYNorm = pt.y.coerceIn(0.05f, 0.95f),
                                                )
                                            }
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                            .pointerInput(activeTool, activeSwatch, currentPage, eraseMode, eraserSizeNorm) {
                                detectDragGestures(
                                    onDragStart = { start ->
                                        val pt = NormalizedPoint(
                                            (start.x / size.width).coerceIn(0f, 1f),
                                            (start.y / size.height).coerceIn(0f, 1f),
                                        )
                                        when (activeTool) {
                                            EditorTool.HIGHLIGHT -> {
                                                liveStart = pt
                                                liveEnd = pt
                                            }
                                            EditorTool.DRAW -> {
                                                liveStroke.clear()
                                                liveStroke.add(pt)
                                            }
                                            EditorTool.ERASER -> {
                                                eraserCursor = pt
                                                if (eraseMode == EraseMode.ANNOTATIONS) {
                                                    val idx = annotations.indexOfLast {
                                                        it.pageIndex == currentPage && hitsAnnotation(it, pt, eraserSizeNorm)
                                                    }
                                                    if (idx >= 0) {
                                                        val removed = annotations.removeAt(idx)
                                                        undoStack.add(EditorHistoryAction.Removed(removed, idx))
                                                        redoStack.clear()
                                                    }
                                                } else {
                                                    liveStroke.clear()
                                                    liveStroke.add(pt)
                                                }
                                            }
                                            else -> Unit
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val pt = NormalizedPoint(
                                            (change.position.x / size.width).coerceIn(0f, 1f),
                                            (change.position.y / size.height).coerceIn(0f, 1f),
                                        )
                                        when (activeTool) {
                                            EditorTool.HIGHLIGHT -> liveEnd = pt
                                            EditorTool.DRAW -> liveStroke.add(pt)
                                            EditorTool.ERASER -> {
                                                eraserCursor = pt
                                                if (eraseMode == EraseMode.ANNOTATIONS) {
                                                    val idx = annotations.indexOfLast {
                                                        it.pageIndex == currentPage && hitsAnnotation(it, pt, eraserSizeNorm)
                                                    }
                                                    if (idx >= 0) {
                                                        val removed = annotations.removeAt(idx)
                                                        undoStack.add(EditorHistoryAction.Removed(removed, idx))
                                                        redoStack.clear()
                                                    }
                                                } else {
                                                    liveStroke.add(pt)
                                                }
                                            }
                                            EditorTool.WATERMARK -> {
                                                val customIdx = watermarks.indexOfLast {
                                                    it.effectiveStyle == WatermarkStyle.CUSTOM &&
                                                        (it.targetPages == null || currentPage in it.targetPages)
                                                }
                                                if (customIdx >= 0) {
                                                    watermarks[customIdx] = watermarks[customIdx].copy(
                                                        customXNorm = pt.x.coerceIn(0.05f, 0.95f),
                                                        customYNorm = pt.y.coerceIn(0.05f, 0.95f),
                                                    )
                                                }
                                            }
                                            else -> Unit
                                        }
                                    },
                                    onDragCancel = {
                                        liveStart = null
                                        liveEnd = null
                                        liveStroke.clear()
                                        eraserCursor = null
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
                                            val ann = EditorAnnotation.HighlightRect(
                                                id = System.nanoTime(),
                                                pageIndex = currentPage,
                                                rect = rect,
                                                colorArgb = activeSwatch.argb,
                                            )
                                            annotations.add(ann)
                                            undoStack.add(EditorHistoryAction.Added(ann))
                                            redoStack.clear()
                                        } else if (activeTool == EditorTool.DRAW && liveStroke.size >= 2) {
                                            val ann = EditorAnnotation.FreehandStroke(
                                                id = System.nanoTime(),
                                                pageIndex = currentPage,
                                                points = liveStroke.toList(),
                                                colorArgb = activeSwatch.argb,
                                            )
                                            annotations.add(ann)
                                            undoStack.add(EditorHistoryAction.Added(ann))
                                            redoStack.clear()
                                        } else if (activeTool == EditorTool.ERASER && eraseMode == EraseMode.REDACT && liveStroke.isNotEmpty()) {
                                            val ann = EditorAnnotation.RedactionStroke(
                                                id = System.nanoTime(),
                                                pageIndex = currentPage,
                                                points = liveStroke.toList(),
                                                colorArgb = android.graphics.Color.WHITE,
                                                strokeWidthNorm = eraserSizeNorm * 2f,
                                            )
                                            annotations.add(ann)
                                            undoStack.add(EditorHistoryAction.Added(ann))
                                            redoStack.clear()
                                        }
                                        liveStart = null
                                        liveEnd = null
                                        liveStroke.clear()
                                        eraserCursor = null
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
                                    is EditorAnnotation.RedactionStroke -> {
                                        if (ann.points.size == 1) {
                                            drawCircle(
                                                color = Color(ann.colorArgb),
                                                radius = maxOf(6f, ann.strokeWidthNorm * w * 0.5f),
                                                center = Offset(ann.points.first().x * w, ann.points.first().y * h),
                                            )
                                        } else if (ann.points.size >= 2) {
                                            val path = Path().apply {
                                                moveTo(ann.points.first().x * w, ann.points.first().y * h)
                                                ann.points.drop(1).forEach { lineTo(it.x * w, it.y * h) }
                                            }
                                            drawPath(
                                                path = path,
                                                color = Color(ann.colorArgb),
                                                style = Stroke(width = maxOf(8f, ann.strokeWidthNorm * w), cap = StrokeCap.Round, join = StrokeJoin.Round),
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
                                if (activeTool == EditorTool.ERASER && eraseMode == EraseMode.REDACT) {
                                    drawPath(
                                        path = path,
                                        color = Color.White,
                                        style = Stroke(width = eraserSizeNorm * 2f * w, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                } else {
                                    drawPath(
                                        path = path,
                                        color = activeSwatch.color,
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                }
                            }
                            // Live circular eraser area cursor preview
                            eraserCursor?.let { cur ->
                                if (activeTool == EditorTool.ERASER) {
                                    val radiusPx = eraserSizeNorm * w
                                    val center = Offset(cur.x * w, cur.y * h)
                                    drawCircle(
                                        color = if (eraseMode == EraseMode.ANNOTATIONS) PaperXRed.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.65f),
                                        radius = radiusPx,
                                        center = center,
                                    )
                                    drawCircle(
                                        color = PaperXRed,
                                        radius = radiusPx,
                                        center = center,
                                        style = Stroke(width = 3f),
                                    )
                                }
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
                        // Live PaperX watermark preview matched 1:1 to PDFBox coordinate & font math
                        val pageWatermarks = watermarks.filter { it.targetPages == null || currentPage in it.targetPages }
                        if (pageWatermarks.isNotEmpty()) {
                            val pdfWidthPt = pageDimensions.getOrNull(currentPage)?.width?.coerceAtLeast(1f) ?: 595f
                            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                                val containerW = constraints.maxWidth.toFloat()
                                val containerH = constraints.maxHeight.toFloat()
                                val scaleFactor = containerW / pdfWidthPt
                                pageWatermarks.forEach { wm ->
                                    val (family, weight, fStyle) = watermarkPreviewFontStyle(wm.fontStyle)
                                    val previewFontSp = with(density) { (wm.fontSizePt * scaleFactor).coerceAtLeast(8f).toSp() }
                                    val centers = PdfBoxProcessor.resolveWatermarkCenters(wm)
                                    centers.forEach { (vx, vy) ->
                                        var labelSize by remember { mutableStateOf(IntSize.Zero) }
                                        Text(
                                            text = wm.text.trim(),
                                            color = Color(wm.colorArgb),
                                            fontSize = previewFontSp,
                                            fontFamily = family,
                                            fontWeight = weight,
                                            fontStyle = fStyle,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .onSizeChanged { labelSize = it }
                                                .offset {
                                                    IntOffset(
                                                        x = (vx * containerW - labelSize.width / 2f).roundToInt(),
                                                        y = (vy * containerH - labelSize.height / 2f).roundToInt(),
                                                    )
                                                }
                                                .alpha(wm.opacity)
                                                .graphicsLayer(rotationZ = -wm.rotationDegrees),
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
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp),
                ) {
                    item { EditorToolBtn(Icons.Rounded.Highlight, "Highlight", activeTool == EditorTool.HIGHLIGHT, "editor_tool_highlight") { activeTool = EditorTool.HIGHLIGHT } }
                    item { EditorToolBtn(Icons.Rounded.TextFields, "Text", activeTool == EditorTool.TEXT, "editor_tool_text") { activeTool = EditorTool.TEXT } }
                    item { EditorToolBtn(Icons.Rounded.Brush, "Draw", activeTool == EditorTool.DRAW, "editor_tool_draw") { activeTool = EditorTool.DRAW } }
                    item {
                        EditorToolBtn(Icons.Rounded.Draw, "Sign", activeTool == EditorTool.SIGNATURE, "editor_tool_signature") {
                            activeTool = EditorTool.SIGNATURE
                            pendingSignaturePoint = NormalizedPoint(0.28f, 0.72f)
                            showSignatureSheet = true
                        }
                    }
                    item {
                        EditorToolBtn(Icons.AutoMirrored.Rounded.BrandingWatermark, "Watermark", activeTool == EditorTool.WATERMARK, "editor_tool_watermark") {
                            activeTool = EditorTool.WATERMARK
                            if (watermarks.isEmpty()) {
                                editingWatermarkIndex = null
                                showWatermarkSheet = true
                            }
                        }
                    }
                    item { EditorToolBtn(Icons.Rounded.AutoFixOff, "Erase", activeTool == EditorTool.ERASER, "editor_tool_eraser") { activeTool = EditorTool.ERASER } }
                }
                if (activeTool == EditorTool.WATERMARK) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "PaperX Watermarks (${watermarks.size})",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Button(
                                onClick = {
                                    editingWatermarkIndex = null
                                    showWatermarkSheet = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.height(48.dp).testTag("editor_add_watermark_btn"),
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add", color = PaperXWhite)
                            }
                        }
                        if (watermarks.isNotEmpty()) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(watermarks.size) { idx ->
                                    val wm = watermarks[idx]
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(start = 10.dp, end = 2.dp),
                                        ) {
                                            Text(
                                                text = "${wm.text} • ${wm.effectiveStyle.label}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                            )
                                            IconButton(
                                                onClick = {
                                                    editingWatermarkIndex = idx
                                                    showWatermarkSheet = true
                                                },
                                                modifier = Modifier.testTag("editor_wm_edit_$idx"),
                                            ) {
                                                Icon(Icons.Rounded.Edit, contentDescription = "Edit watermark", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { watermarks.removeAt(idx) },
                                                modifier = Modifier.testTag("editor_wm_remove_$idx"),
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = "Remove watermark", tint = PaperXRed, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Watermarks added here can be edited or removed before saving. Pre-existing embedded PDF watermarks cannot be removed automatically.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (activeTool == EditorTool.ERASER) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            EraseMode.entries.forEach { m ->
                                val selected = eraseMode == m
                                Surface(
                                    color = if (selected) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { eraseMode = m }
                                        .testTag("editor_erase_mode_${m.name.lowercase()}"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = m.label,
                                            color = if (selected) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Size", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(42.dp))
                            Slider(
                                value = eraserSizeNorm,
                                onValueChange = { eraserSizeNorm = it },
                                valueRange = 0.02f..0.09f,
                                colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
                                modifier = Modifier.weight(1f).testTag("editor_eraser_size_slider"),
                            )
                        }
                        Text(
                            text = if (eraseMode == EraseMode.ANNOTATIONS) {
                                "Tap or drag over highlights, drawings, notes, or signatures to remove them."
                            } else {
                                "Covers content visually with opaque white ink — does not strip underlying PDF text bytes."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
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
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) PaperXRed else Color.Gray.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                    )
                                    .clickable { activeSwatch = swatch }
                                    .padding(7.dp)
                                    .clip(CircleShape)
                                    .background(swatch.color),
                            )
                        }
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
                            val ann = EditorAnnotation.TextNote(
                                id = System.nanoTime(),
                                pageIndex = currentPage,
                                xNorm = pt.x,
                                yNorm = pt.y,
                                text = noteText.trim(),
                                colorArgb = activeSwatch.argb,
                            )
                            annotations.add(ann)
                            undoStack.add(EditorHistoryAction.Added(ann))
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
        SignatureStudioDialog(
            savedSignatures = savedSignatures,
            initialColor = if (activeSwatch.color == InkYellow) InkBlack else activeSwatch.color,
            onDismiss = { showSignatureSheet = false },
            onSelectSaved = { sig ->
                val anchor = pendingSignaturePoint ?: NormalizedPoint(0.28f, 0.72f)
                val rect = NormalizedRect(
                    left = anchor.x.coerceIn(0.05f, 0.55f),
                    top = anchor.y.coerceIn(0.05f, 0.80f),
                    right = (anchor.x + 0.38f).coerceAtMost(0.95f),
                    bottom = (anchor.y + 0.14f).coerceAtMost(0.95f),
                )
                val ann = EditorAnnotation.SignatureStamp(
                    id = System.nanoTime(),
                    pageIndex = currentPage,
                    rect = rect,
                    pngPath = sig.pngPath,
                )
                annotations.add(ann)
                undoStack.add(EditorHistoryAction.Added(ann))
                redoStack.clear()
                showSignatureSheet = false
            },
            onSaveNew = { name, strokes, colorArgb, strokeWidthPx ->
                showSignatureSheet = false
                val anchor = pendingSignaturePoint ?: NormalizedPoint(0.28f, 0.72f)
                val targetPage = currentPage
                scope.launch {
                    val file = File(repository.signaturesDir, "sig_${System.currentTimeMillis()}.png")
                    val saveRes = withContext(Dispatchers.IO) {
                        runCatching {
                            val bmp = renderHighResSignatureBitmap(
                                strokes = strokes,
                                colorArgb = colorArgb,
                                strokeWidthPx = strokeWidthPx,
                            )
                            try {
                                PdfBoxProcessor.writeBitmapAsPng(bmp, file)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            repository.saveSignature(name, file)
                        }
                    }
                    saveRes.onSuccess { saved ->
                        val rect = NormalizedRect(
                            left = anchor.x.coerceIn(0.05f, 0.55f),
                            top = anchor.y.coerceIn(0.05f, 0.80f),
                            right = (anchor.x + 0.38f).coerceAtMost(0.95f),
                            bottom = (anchor.y + 0.14f).coerceAtMost(0.95f),
                        )
                        val ann = EditorAnnotation.SignatureStamp(
                            id = System.nanoTime(),
                            pageIndex = targetPage,
                            rect = rect,
                            pngPath = saved.pngPath,
                        )
                        annotations.add(ann)
                        undoStack.add(EditorHistoryAction.Added(ann))
                        redoStack.clear()
                    }.onFailure { err ->
                        runCatching { file.delete() }
                        onPostMessage(err.message ?: "Failed to save signature.")
                    }
                }
            },
        )
    }

    if (showWatermarkSheet) {
        val editIdx = editingWatermarkIndex
        val existing = editIdx?.let { watermarks.getOrNull(it) }
        WatermarkEditorSheet(
            initialConfig = existing,
            pageCount = pageCount.coerceAtLeast(1),
            currentPageIndex = currentPage,
            onDismiss = {
                showWatermarkSheet = false
                editingWatermarkIndex = null
            },
            onDelete = if (editIdx != null && existing != null) {
                {
                    watermarks.removeAt(editIdx)
                    showWatermarkSheet = false
                    editingWatermarkIndex = null
                }
            } else null,
            onError = onPostMessage,
            onSave = { updated ->
                if (editIdx != null && editIdx in watermarks.indices) {
                    watermarks[editIdx] = updated
                } else {
                    watermarks.add(updated)
                }
                showWatermarkSheet = false
                editingWatermarkIndex = null
            },
        )
    }
}

@Composable
private fun EditorToolBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tag: String = "",
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier),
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
                            val bmp by produceState<Bitmap?>(initialValue = null, key1 = sig.pngPath) {
                                value = withContext(Dispatchers.IO) {
                                    runCatching { BitmapFactory.decodeFile(sig.pngPath) }.getOrNull()
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .width(108.dp)
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSelectSaved(sig) },
                            ) {
                                val previewBmp = bmp
                                if (previewBmp != null) {
                                    Image(previewBmp.asImageBitmap(), contentDescription = sig.name, contentScale = ContentScale.Fit, modifier = Modifier.padding(4.dp))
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
