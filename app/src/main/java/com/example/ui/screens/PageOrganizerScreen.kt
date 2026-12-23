package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PdfDocumentEntity
import com.example.data.repo.DocumentRepository
import com.example.pdf.NativePdfRenderer
import com.example.pdf.NormalizedRect
import com.example.pdf.PdfBoxProcessor
import com.example.ui.OperationFeedback
import com.example.ui.components.PaperXTopBar
import com.example.ui.components.PdfBadgeIcon
import com.example.ui.theme.PaperXRed
import com.example.util.FormatUtils
import kotlinx.coroutines.launch
import java.io.File

enum class PageOrganizerMode(val routeKey: String, val title: String) {
    ROTATE("rotate", "Rotate PDF"),
    REORDER("reorder", "Reorder Pages"),
    DELETE("delete", "Delete Pages"),
    CROP("crop", "Crop Pages");

    companion object {
        fun fromKey(key: String?): PageOrganizerMode =
            entries.firstOrNull { it.routeKey == key } ?: ROTATE
    }
}

private data class PageEntry(
    val originalIndex: Int,
    val addedRotation: Int = 0,
    val isDeleted: Boolean = false,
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
    val scope = rememberCoroutineScope()
    val unlockedDocs = remember(availableDocs) { availableDocs.filter { !it.isPasswordProtected } }
    var selectedDoc by remember(preselectedDocId, unlockedDocs) {
        mutableStateOf(
            if (preselectedDocId > 0L) unlockedDocs.firstOrNull { it.id == preselectedDocId }
            else unlockedDocs.firstOrNull(),
        )
    }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }
    val pageEntries = remember { mutableStateListOf<PageEntry>() }
    val thumbMap = remember { mutableStateMapOf<Int, Bitmap>() }

    // Crop controls (applies cleanly to all pages)
    var cropLeft by remember { mutableFloatStateOf(0.05f) }
    var cropTop by remember { mutableFloatStateOf(0.05f) }
    var cropRight by remember { mutableFloatStateOf(0.95f) }
    var cropBottom by remember { mutableFloatStateOf(0.95f) }

    DisposableEffect(selectedDoc) {
        val file = selectedDoc?.let { File(it.filePath) }
        val r = if (file != null && file.exists()) runCatching { NativePdfRenderer(file) }.getOrNull() else null
        renderer = r
        pageEntries.clear()
        thumbMap.clear()
        if (r != null) {
            for (i in 0 until r.pageCount) {
                pageEntries.add(PageEntry(originalIndex = i))
            }
        }
        onDispose {
            r?.close()
            if (renderer === r) renderer = null
        }
    }

    LaunchedEffect(renderer) {
        val r = renderer ?: return@LaunchedEffect
        val maxThumbs = minOf(r.pageCount, 30)
        for (i in 0 until maxThumbs) {
            val bmp = r.renderPage(i, targetWidthPx = if (mode == PageOrganizerMode.CROP && i == 0) 900 else 360)
            if (bmp != null) thumbMap[i] = bmp
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(
            title = mode.title,
            onBack = onBack,
            actions = {
                if (mode == PageOrganizerMode.ROTATE && pageEntries.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            for (i in pageEntries.indices) {
                                pageEntries[i] = pageEntries[i].copy(
                                    addedRotation = (pageEntries[i].addedRotation + 90) % 360,
                                )
                            }
                        },
                    ) {
                        Text("Rotate All", color = Color.White, fontWeight = FontWeight.SemiBold)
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
                            "Import an unlocked PDF to ${mode.title.lowercase()}.",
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
        } else if (mode == PageOrganizerMode.CROP) {
            // Interactive crop preview on page 1 + margin sliders
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = "Adjust margins to crop all ${pageEntries.size} page(s) of ${selectedDoc!!.displayName}.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    val previewBmp = thumbMap[0]
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (previewBmp != null) {
                            Image(
                                bitmap = previewBmp.asImageBitmap(),
                                contentDescription = "Crop preview",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val l = cropLeft * size.width
                            val t = cropTop * size.height
                            val r = cropRight * size.width
                            val b = cropBottom * size.height
                            // Dim outside crop rectangle
                            drawRect(Color.Black.copy(alpha = 0.45f), Offset.Zero, Size(size.width, t))
                            drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, b), Size(size.width, size.height - b))
                            drawRect(Color.Black.copy(alpha = 0.45f), Offset(0f, t), Size(l, b - t))
                            drawRect(Color.Black.copy(alpha = 0.45f), Offset(r, t), Size(size.width - r, b - t))
                            drawRect(PaperXRed, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 6f))
                        }
                    }
                }
                item { CropSliderRow("Left margin", cropLeft, 0f, (cropRight - 0.15f).coerceAtLeast(0.05f)) { cropLeft = it } }
                item { CropSliderRow("Right margin", cropRight, (cropLeft + 0.15f).coerceAtMost(0.95f), 1f) { cropRight = it } }
                item { CropSliderRow("Top margin", cropTop, 0f, (cropBottom - 0.15f).coerceAtLeast(0.05f)) { cropTop = it } }
                item { CropSliderRow("Bottom margin", cropBottom, (cropTop + 0.15f).coerceAtMost(0.95f), 1f) { cropBottom = it } }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 148.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                itemsIndexed(pageEntries, key = { idx, e -> "${e.originalIndex}_$idx" }) { idx, entry ->
                    val bmp = thumbMap[entry.originalIndex]
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (entry.isDeleted) 2.dp else 1.dp,
                            color = if (entry.isDeleted) PaperXRed else MaterialTheme.colorScheme.outline,
                        ),
                        modifier = Modifier.fillMaxWidth(),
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
                                        contentDescription = "Page ${entry.originalIndex + 1}",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer(
                                                rotationZ = entry.addedRotation.toFloat(),
                                                alpha = if (entry.isDeleted) 0.3f else 1f,
                                            ),
                                    )
                                } else {
                                    Text("${entry.originalIndex + 1}", style = MaterialTheme.typography.titleLarge)
                                }
                                if (entry.isDeleted) {
                                    Surface(color = PaperXRed, shape = RoundedCornerShape(8.dp)) {
                                        Text("REMOVED", color = Color.White, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Page ${entry.originalIndex + 1}${if (entry.addedRotation != 0) " (${entry.addedRotation}°)" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                when (mode) {
                                    PageOrganizerMode.ROTATE -> {
                                        IconButton(
                                            onClick = {
                                                pageEntries[idx] = entry.copy(addedRotation = (entry.addedRotation + 90) % 360)
                                            },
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
                                        ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Move left") }
                                        IconButton(
                                            onClick = {
                                                if (idx < pageEntries.lastIndex) {
                                                    val m = pageEntries.removeAt(idx)
                                                    pageEntries.add(idx + 1, m)
                                                }
                                            },
                                            enabled = idx < pageEntries.lastIndex,
                                        ) { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Move right") }
                                    }
                                    PageOrganizerMode.DELETE -> {
                                        val remaining = pageEntries.count { !it.isDeleted }
                                        IconButton(
                                            onClick = {
                                                if (!entry.isDeleted && remaining <= 1) {
                                                    onPostMessage("At least 1 page must remain.")
                                                } else {
                                                    pageEntries[idx] = entry.copy(isDeleted = !entry.isDeleted)
                                                }
                                            },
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

        if (selectedDoc != null) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val doc = selectedDoc ?: return@Button
                        val src = File(doc.filePath)
                        val stem = doc.displayName.removeSuffix(".pdf")
                        scope.launch {
                            onSetBusy("Saving updated PDF…")
                            val out = repository.allocateOutputFile("${stem}_${mode.routeKey}.pdf")
                            val res = when (mode) {
                                PageOrganizerMode.ROTATE -> {
                                    val map = pageEntries.associate { it.originalIndex to it.addedRotation }
                                    PdfBoxProcessor.rotatePages(src, map, out)
                                }
                                PageOrganizerMode.REORDER, PageOrganizerMode.DELETE -> {
                                    val keep = pageEntries.filter { !it.isDeleted }.map { it.originalIndex }
                                    PdfBoxProcessor.extractPages(src, keep, out)
                                }
                                PageOrganizerMode.CROP -> {
                                    val rect = NormalizedRect(cropLeft, cropTop, cropRight, cropBottom)
                                    val map = (0 until pageEntries.size).associateWith { rect }
                                    PdfBoxProcessor.cropPages(src, map, out)
                                }
                            }
                            onSetBusy(null)
                            res.onSuccess { file ->
                                val saved = repository.registerFile(file, file.name, openNow = true)
                                onComplete(
                                    OperationFeedback(
                                        title = "${mode.title} Complete!",
                                        summary = "${saved.displayName} • ${saved.pageCount} pages",
                                        document = saved,
                                    ),
                                )
                            }.onFailure { err ->
                                out.delete()
                                onPostMessage(err.message ?: "Operation failed.")
                            }
                        }
                    },
                    enabled = pageEntries.any { !it.isDeleted },
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .height(52.dp)
                        .testTag("organizer_save_btn"),
                ) {
                    Text("Save ${mode.title.removeSuffix(" PDF")}")
                }
            }
        }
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
