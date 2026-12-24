package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PdfDocumentEntity
import com.example.data.repo.DocumentRepository
import com.example.pdf.NativePdfRenderer
import com.example.pdf.PdfBoxProcessor
import com.example.pdf.WatermarkConfig
import com.example.pdf.WatermarkPosition
import com.example.ui.OperationFeedback
import com.example.ui.components.PaperXTopBar
import com.example.ui.components.PdfBadgeIcon
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXWhite
import com.example.util.FormatUtils
import com.example.util.PageRangeParser
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun WatermarkScreen(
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

    var text by remember { mutableStateOf("CONFIDENTIAL") }
    val colorSwatches = remember {
        listOf(
            "Gray" to Color(0xFF6B7280),
            "Red" to Color(0xFFD60A0A),
            "Blue" to Color(0xFF1D4ED8),
            "Black" to Color(0xFF111827),
            "Green" to Color(0xFF15803D),
            "Purple" to Color(0xFF7E22CE),
        )
    }
    var selectedColor by remember { mutableStateOf(colorSwatches[0].second) }
    var fontSizePt by remember { mutableFloatStateOf(42f) }
    var opacity by remember { mutableFloatStateOf(0.32f) }
    var rotationDeg by remember { mutableFloatStateOf(45f) }
    var position by remember { mutableStateOf(WatermarkPosition.CENTER) }
    var applyAllPages by remember { mutableStateOf(true) }
    var pageRangeText by remember { mutableStateOf("1") }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewAspect by remember { mutableFloatStateOf(1.414f) }
    var renderer by remember { mutableStateOf<NativePdfRenderer?>(null) }

    DisposableEffect(selectedDoc?.id) {
        val file = selectedDoc?.let { File(it.filePath) }
        val r = if (file != null && file.exists()) runCatching { NativePdfRenderer(file) }.getOrNull() else null
        renderer = r
        onDispose {
            r?.close()
            if (renderer === r) renderer = null
        }
    }

    LaunchedEffect(renderer) {
        val r = renderer ?: return@LaunchedEffect
        val ratios = r.getPageAspectRatios()
        previewAspect = ratios.firstOrNull() ?: 1.414f
        previewBitmap = r.renderPage(0, targetWidthPx = 760)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "Add Watermark", onBack = onBack)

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
                            "Import an unlocked PDF to add a permanent watermark.",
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
            val currentDoc = selectedDoc!!
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Live Preview over Page 1
                item {
                    val widthOverHeight = (1f / previewAspect.coerceAtLeast(0.4f)).coerceIn(0.55f, 1.5f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(widthOverHeight)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val bmp = previewBitmap
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Watermark preview on page 1",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                CircularProgressIndicator(color = PaperXRed, modifier = Modifier.size(28.dp))
                            }

                            // Watermark Preview Overlay
                            if (text.isNotBlank()) {
                                val previewFontSp = (fontSizePt * 0.42f).coerceIn(10f, 34f).sp
                                if (position == WatermarkPosition.TILED) {
                                    Column(
                                        modifier = Modifier.fillMaxSize().padding(12.dp),
                                        verticalArrangement = Arrangement.SpaceEvenly,
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        repeat(3) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceEvenly,
                                            ) {
                                                repeat(2) {
                                                    Text(
                                                        text = text.trim(),
                                                        color = selectedColor,
                                                        fontSize = (previewFontSp.value * 0.72f).sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        modifier = Modifier
                                                            .alpha(opacity)
                                                            .graphicsLayer(rotationZ = -rotationDeg),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    val align = when (position) {
                                        WatermarkPosition.TOP_LEFT -> Alignment.TopStart
                                        WatermarkPosition.TOP_RIGHT -> Alignment.TopEnd
                                        WatermarkPosition.BOTTOM_LEFT -> Alignment.BottomStart
                                        WatermarkPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
                                        else -> Alignment.Center
                                    }
                                    Box(
                                        modifier = Modifier.fillMaxSize().padding(18.dp),
                                        contentAlignment = align,
                                    ) {
                                        Text(
                                            text = text.trim(),
                                            color = selectedColor,
                                            fontSize = previewFontSp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier
                                                .alpha(opacity)
                                                .graphicsLayer(rotationZ = -rotationDeg),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Watermark Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("watermark_text_input"),
                    )
                }

                item {
                    Text("Color", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        colorSwatches.forEach { (name, color) ->
                            val selected = selectedColor == color
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) PaperXRed else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape,
                                    )
                                    .clickable { selectedColor = color }
                                    .padding(6.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .testTag("watermark_color_${name.lowercase()}"),
                            )
                        }
                    }
                }

                item {
                    Text("Position", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WatermarkPosition.entries) { pos ->
                            val active = position == pos
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { position = pos }
                                    .testTag("watermark_pos_${pos.name.lowercase()}"),
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
                                    Text(
                                        text = pos.label,
                                        color = if (active) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    WatermarkSliderRow("Font Size", "${fontSizePt.toInt()} pt", fontSizePt, 14f..96f) { fontSizePt = it }
                }
                item {
                    WatermarkSliderRow("Opacity", "${(opacity * 100).toInt()}%", opacity, 0.1f..0.95f) { opacity = it }
                }
                item {
                    WatermarkSliderRow("Rotation", "${rotationDeg.toInt()}°", rotationDeg, -90f..90f) { rotationDeg = it }
                }

                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { applyAllPages = !applyAllPages },
                    ) {
                        Checkbox(
                            checked = applyAllPages,
                            onCheckedChange = { applyAllPages = it },
                            colors = CheckboxDefaults.colors(checkedColor = PaperXRed),
                        )
                        Text("Apply to all ${currentDoc.pageCount} pages")
                    }
                    if (!applyAllPages) {
                        OutlinedTextField(
                            value = pageRangeText,
                            onValueChange = { pageRangeText = it },
                            label = { Text("Pages (e.g., 1, 3-5)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("watermark_pages_input"),
                        )
                    }
                }
            }

            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        val trimmed = text.trim()
                        if (trimmed.isEmpty()) {
                            onPostMessage("Enter watermark text first.")
                            return@Button
                        }
                        val targets = if (applyAllPages) null else {
                            when (val parsed = PageRangeParser.parse(pageRangeText, currentDoc.pageCount)) {
                                is PageRangeParser.ParseResult.Success -> parsed.zeroBasedPages.toSet()
                                is PageRangeParser.ParseResult.Error -> {
                                    onPostMessage(parsed.message)
                                    return@Button
                                }
                            }
                        }
                        scope.launch {
                            onSetBusy("Applying watermark…")
                            val out = repository.allocateOutputFile(repository.generateDefaultPdfName("PaperX_Watermarked"))
                            val config = WatermarkConfig(
                                text = trimmed,
                                colorArgb = selectedColor.toArgb(),
                                fontSizePt = fontSizePt,
                                opacity = opacity,
                                rotationDegrees = rotationDeg,
                                position = position,
                                targetPages = targets,
                            )
                            val res = PdfBoxProcessor.applyWatermark(File(currentDoc.filePath), config, out)
                            onSetBusy(null)
                            res.onSuccess { file ->
                                val saved = repository.registerFile(file, file.name, openNow = true)
                                onComplete(
                                    OperationFeedback(
                                        title = "Watermark Added!",
                                        summary = "${saved.displayName} • ${saved.pageCount} pages",
                                        document = saved,
                                    ),
                                )
                            }.onFailure { err ->
                                out.delete()
                                onPostMessage(err.message ?: "Failed to apply watermark.")
                            }
                        }
                    },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp)
                        .height(52.dp)
                        .testTag("watermark_apply_btn"),
                ) {
                    Text("Apply Watermark")
                }
            }
        }
    }
}

@Composable
private fun WatermarkSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = PaperXRed)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
        )
    }
}
