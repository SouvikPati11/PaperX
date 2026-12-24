package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.PdfDocumentEntity
import com.example.data.repo.DocumentRepository
import com.example.pdf.NativePdfRenderer
import com.example.pdf.PdfBoxProcessor
import com.example.pdf.WatermarkConfig
import com.example.pdf.WatermarkFontStyle
import com.example.pdf.WatermarkPosition
import com.example.pdf.WatermarkStyle
import com.example.ui.OperationFeedback
import com.example.ui.components.PaperXTopBar
import com.example.ui.components.PdfBadgeIcon
import com.example.ui.theme.PaperXRed
import com.example.ui.theme.PaperXWhite
import com.example.util.FormatUtils
import com.example.util.PageRangeParser
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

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
    val density = LocalDensity.current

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
    var selectedStyle by remember { mutableStateOf(WatermarkStyle.DIAGONAL) }
    var cornerPosition by remember { mutableStateOf(WatermarkPosition.BOTTOM_RIGHT) }
    var selectedFont by remember { mutableStateOf(WatermarkFontStyle.HELVETICA_BOLD) }
    var fontSizePt by remember { mutableFloatStateOf(42f) }
    var opacity by remember { mutableFloatStateOf(0.32f) }
    var rotationDeg by remember { mutableFloatStateOf(45f) }
    var tileSpacing by remember { mutableFloatStateOf(0.34f) }
    var customX by remember { mutableFloatStateOf(0.5f) }
    var customY by remember { mutableFloatStateOf(0.5f) }
    var applyAllPages by remember { mutableStateOf(true) }
    var pageRangeText by remember { mutableStateOf("1") }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewDim by remember { mutableStateOf(NativePdfRenderer.PageDimension(595f, 842f)) }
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
        val dims = r.getPageDimensions()
        previewDim = dims.firstOrNull() ?: NativePdfRenderer.PageDimension(595f, 842f)
        previewBitmap = r.renderPage(0, targetWidthPx = 840)
    }

    val liveConfig = remember(
        text, selectedColor, selectedStyle, cornerPosition, selectedFont,
        fontSizePt, opacity, rotationDeg, tileSpacing, customX, customY,
    ) {
        WatermarkConfig(
            text = text.trim(),
            colorArgb = selectedColor.toArgb(),
            fontSizePt = fontSizePt,
            opacity = opacity,
            rotationDegrees = rotationDeg,
            position = if (selectedStyle == WatermarkStyle.CORNER) cornerPosition else WatermarkPosition.CENTER,
            style = selectedStyle,
            fontStyle = selectedFont,
            customXNorm = customX,
            customYNorm = customY,
            tileSpacingNorm = tileSpacing,
        )
    }
    val previewCenters = remember(liveConfig) { PdfBoxProcessor.resolveWatermarkCenters(liveConfig) }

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
                // Live PDF Preview matched 1:1 to PDFBox coordinate & font math
                item {
                    val widthOverHeight = previewDim.widthOverHeight.coerceIn(0.45f, 1.9f)
                    val isCustom = selectedStyle == WatermarkStyle.CUSTOM
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(widthOverHeight)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .border(
                                        width = if (isCustom) 2.dp else 1.dp,
                                        color = if (isCustom) PaperXRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .then(
                                        if (isCustom) {
                                            Modifier
                                                .pointerInput(Unit) {
                                                    detectTapGestures { offset ->
                                                        if (size.width > 0 && size.height > 0) {
                                                            customX = (offset.x / size.width).coerceIn(0.05f, 0.95f)
                                                            customY = (offset.y / size.height).coerceIn(0.05f, 0.95f)
                                                        }
                                                    }
                                                }
                                                .pointerInput(Unit) {
                                                    detectDragGestures { change, _ ->
                                                        change.consume()
                                                        if (size.width > 0 && size.height > 0) {
                                                            customX = (change.position.x / size.width).coerceIn(0.05f, 0.95f)
                                                            customY = (change.position.y / size.height).coerceIn(0.05f, 0.95f)
                                                        }
                                                    }
                                                }
                                        } else Modifier,
                                    ),
                            ) {
                                val containerW = constraints.maxWidth.toFloat()
                                val containerH = constraints.maxHeight.toFloat()
                                val pdfWidthPt = previewDim.width.coerceAtLeast(1f)
                                val scaleFactor = containerW / pdfWidthPt
                                val previewFontSp = with(density) { (fontSizePt * scaleFactor).coerceAtLeast(8f).toSp() }

                                val bmp = previewBitmap
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Watermark preview on page 1",
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        color = PaperXRed,
                                        modifier = Modifier.size(28.dp).align(Alignment.Center),
                                    )
                                }

                                if (text.isNotBlank()) {
                                    val (family, weight, fStyle) = previewFontStyle(selectedFont)
                                    previewCenters.forEach { (vx, vy) ->
                                        var labelSize by remember { mutableStateOf(IntSize.Zero) }
                                        Text(
                                            text = text.trim(),
                                            color = selectedColor,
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
                                                .alpha(opacity)
                                                .graphicsLayer(rotationZ = -rotationDeg),
                                        )
                                    }
                                }
                            }
                        }
                        if (isCustom) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Tap or drag on the page to position (${(customX * 100).roundToInt()}%, ${(customY * 100).roundToInt()}%)",
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperXRed,
                            )
                        }
                    }
                }

                // Watermark Text
                item {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("Watermark Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("watermark_text_input"),
                    )
                }

                // 6 Watermark Styles
                item {
                    Text("Style", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WatermarkStyle.entries) { st ->
                            val active = selectedStyle == st
                            WatermarkChip(
                                label = st.label,
                                active = active,
                                tag = "watermark_style_${st.name.lowercase()}",
                                onClick = {
                                    selectedStyle = st
                                    when (st) {
                                        WatermarkStyle.SIMPLE_TEXT -> rotationDeg = 0f
                                        WatermarkStyle.DIAGONAL -> rotationDeg = 45f
                                        WatermarkStyle.TILED -> rotationDeg = 35f
                                        WatermarkStyle.CENTER -> rotationDeg = 0f
                                        WatermarkStyle.CORNER -> rotationDeg = 0f
                                        WatermarkStyle.CUSTOM -> Unit
                                    }
                                },
                            )
                        }
                    }
                }

                // Corner selector when Style == CORNER
                if (selectedStyle == WatermarkStyle.CORNER) {
                    item {
                        Text("Corner Position", style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.height(6.dp))
                        val corners = listOf(
                            WatermarkPosition.TOP_LEFT,
                            WatermarkPosition.TOP_RIGHT,
                            WatermarkPosition.BOTTOM_LEFT,
                            WatermarkPosition.BOTTOM_RIGHT,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(corners) { cp ->
                                WatermarkChip(
                                    label = cp.label,
                                    active = cornerPosition == cp,
                                    tag = "watermark_pos_${cp.name.lowercase()}",
                                    onClick = { cornerPosition = cp },
                                )
                            }
                        }
                    }
                }

                // Font Style Selector
                item {
                    Text("Font Style", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(WatermarkFontStyle.entries) { fs ->
                            WatermarkChip(
                                label = fs.label,
                                active = selectedFont == fs,
                                tag = "watermark_font_${fs.name.lowercase()}",
                                onClick = { selectedFont = fs },
                            )
                        }
                    }
                }

                // Color Swatches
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
                    WatermarkSliderRow("Font Size", "${fontSizePt.toInt()} pt", fontSizePt, 12f..96f) { fontSizePt = it }
                }
                item {
                    WatermarkSliderRow("Opacity", "${(opacity * 100).toInt()}%", opacity, 0.08f..0.95f) { opacity = it }
                }
                item {
                    WatermarkSliderRow("Rotation", "${rotationDeg.toInt()}°", rotationDeg, -90f..90f) { rotationDeg = it }
                }

                if (selectedStyle == WatermarkStyle.TILED) {
                    item {
                        WatermarkSliderRow(
                            label = "Tile Spacing",
                            valueText = "${(tileSpacing * 100).toInt()}%",
                            value = tileSpacing,
                            range = 0.20f..0.52f,
                        ) { tileSpacing = it }
                    }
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
                            val config = liveConfig.copy(text = trimmed, targetPages = targets)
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

private fun previewFontStyle(font: WatermarkFontStyle): Triple<FontFamily, FontWeight, FontStyle> = when (font) {
    WatermarkFontStyle.HELVETICA -> Triple(FontFamily.SansSerif, FontWeight.Normal, FontStyle.Normal)
    WatermarkFontStyle.HELVETICA_BOLD -> Triple(FontFamily.SansSerif, FontWeight.Bold, FontStyle.Normal)
    WatermarkFontStyle.HELVETICA_OBLIQUE -> Triple(FontFamily.SansSerif, FontWeight.Normal, FontStyle.Italic)
    WatermarkFontStyle.TIMES_ROMAN -> Triple(FontFamily.Serif, FontWeight.Normal, FontStyle.Normal)
    WatermarkFontStyle.TIMES_BOLD -> Triple(FontFamily.Serif, FontWeight.Bold, FontStyle.Normal)
    WatermarkFontStyle.COURIER_BOLD -> Triple(FontFamily.Monospace, FontWeight.Bold, FontStyle.Normal)
}

@Composable
private fun WatermarkChip(
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 14.dp)) {
            Text(
                text = label,
                color = if (active) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
            )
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
