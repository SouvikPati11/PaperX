package com.paperx.pdfeditor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.pdf.WatermarkConfig
import com.paperx.pdfeditor.pdf.WatermarkFontStyle
import com.paperx.pdfeditor.pdf.WatermarkPosition
import com.paperx.pdfeditor.pdf.WatermarkStyle
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.PageRangeParser

fun watermarkPreviewFontStyle(font: WatermarkFontStyle): Triple<FontFamily, FontWeight, FontStyle> = when (font) {
    WatermarkFontStyle.HELVETICA -> Triple(FontFamily.SansSerif, FontWeight.Normal, FontStyle.Normal)
    WatermarkFontStyle.HELVETICA_BOLD -> Triple(FontFamily.SansSerif, FontWeight.Bold, FontStyle.Normal)
    WatermarkFontStyle.HELVETICA_OBLIQUE -> Triple(FontFamily.SansSerif, FontWeight.Normal, FontStyle.Italic)
    WatermarkFontStyle.TIMES_ROMAN -> Triple(FontFamily.Serif, FontWeight.Normal, FontStyle.Normal)
    WatermarkFontStyle.TIMES_BOLD -> Triple(FontFamily.Serif, FontWeight.Bold, FontStyle.Normal)
    WatermarkFontStyle.COURIER_BOLD -> Triple(FontFamily.Monospace, FontWeight.Bold, FontStyle.Normal)
}

fun defaultRotationForWatermarkStyle(style: WatermarkStyle, currentRotation: Float): Float = when (style) {
    WatermarkStyle.SIMPLE_TEXT -> 0f
    WatermarkStyle.CENTERED -> 0f
    WatermarkStyle.DIAGONAL -> 45f
    WatermarkStyle.TILED -> 35f
    WatermarkStyle.TOP_LEFT -> 0f
    WatermarkStyle.TOP_RIGHT -> 0f
    WatermarkStyle.BOTTOM_LEFT -> 0f
    WatermarkStyle.BOTTOM_RIGHT -> 0f
    WatermarkStyle.CUSTOM -> currentRotation
}

fun positionForWatermarkStyle(style: WatermarkStyle): WatermarkPosition = when (style) {
    WatermarkStyle.TILED -> WatermarkPosition.TILED
    WatermarkStyle.TOP_LEFT -> WatermarkPosition.TOP_LEFT
    WatermarkStyle.TOP_RIGHT -> WatermarkPosition.TOP_RIGHT
    WatermarkStyle.BOTTOM_LEFT -> WatermarkPosition.BOTTOM_LEFT
    WatermarkStyle.BOTTOM_RIGHT -> WatermarkPosition.BOTTOM_RIGHT
    else -> WatermarkPosition.CENTER
}

/**
 * Reusable bottom sheet for adding or editing a PaperX watermark inside Edit PDF.
 * Exposes all 9 styles, font styles, color, size, opacity, rotation, tile spacing,
 * custom position coordinates, and all-pages vs selected-pages targeting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WatermarkEditorSheet(
    initialConfig: WatermarkConfig?,
    pageCount: Int,
    currentPageIndex: Int,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)? = null,
    onError: (String) -> Unit,
    onSave: (WatermarkConfig) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    var text by remember(initialConfig) { mutableStateOf(initialConfig?.text ?: "CONFIDENTIAL") }
    var selectedStyle by remember(initialConfig) {
        mutableStateOf(initialConfig?.effectiveStyle ?: WatermarkStyle.DIAGONAL)
    }
    var selectedFont by remember(initialConfig) {
        mutableStateOf(initialConfig?.fontStyle ?: WatermarkFontStyle.HELVETICA_BOLD)
    }
    var selectedColor by remember(initialConfig) {
        mutableStateOf(
            initialConfig?.let { Color(it.colorArgb) } ?: colorSwatches[0].second,
        )
    }
    var fontSizePt by remember(initialConfig) { mutableFloatStateOf(initialConfig?.fontSizePt ?: 42f) }
    var opacity by remember(initialConfig) { mutableFloatStateOf(initialConfig?.opacity ?: 0.32f) }
    var rotationDeg by remember(initialConfig) { mutableFloatStateOf(initialConfig?.rotationDegrees ?: 45f) }
    var tileSpacing by remember(initialConfig) { mutableFloatStateOf(initialConfig?.tileSpacingNorm ?: 0.34f) }
    var customX by remember(initialConfig) { mutableFloatStateOf(initialConfig?.customXNorm ?: 0.5f) }
    var customY by remember(initialConfig) { mutableFloatStateOf(initialConfig?.customYNorm ?: 0.5f) }
    var applyAllPages by remember(initialConfig) { mutableStateOf(initialConfig?.targetPages == null) }
    var pageRangeText by remember(initialConfig, currentPageIndex) {
        mutableStateOf(
            initialConfig?.targetPages?.sorted()?.joinToString(", ") { (it + 1).toString() }
                ?: "${currentPageIndex + 1}",
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (initialConfig == null) "Add Watermark" else "Edit Watermark",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Watermark Text") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("editor_watermark_text_input"),
            )

            Column {
                Text("Style (9 options)", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WatermarkStyle.entries) { st ->
                        SheetOptionChip(
                            label = st.label,
                            active = selectedStyle == st,
                            tag = "editor_wm_style_${st.name.lowercase()}",
                            onClick = {
                                selectedStyle = st
                                rotationDeg = defaultRotationForWatermarkStyle(st, rotationDeg)
                            },
                        )
                    }
                }
            }

            Column {
                Text("Font Style", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(WatermarkFontStyle.entries) { fs ->
                        SheetOptionChip(
                            label = fs.label,
                            active = selectedFont == fs,
                            tag = "editor_wm_font_${fs.name.lowercase()}",
                            onClick = { selectedFont = fs },
                        )
                    }
                }
            }

            Column {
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
                                .testTag("editor_wm_color_${name.lowercase()}"),
                        )
                    }
                }
            }

            SheetSliderRow("Font Size", "${fontSizePt.toInt()} pt", fontSizePt, 12f..96f) { fontSizePt = it }
            SheetSliderRow("Opacity", "${(opacity * 100).toInt()}%", opacity, 0.08f..0.95f) { opacity = it }
            SheetSliderRow("Rotation", "${rotationDeg.toInt()}°", rotationDeg, -90f..90f) { rotationDeg = it }

            if (selectedStyle == WatermarkStyle.TILED) {
                SheetSliderRow("Tile Spacing", "${(tileSpacing * 100).toInt()}%", tileSpacing, 0.20f..0.52f) {
                    tileSpacing = it
                }
            }

            if (selectedStyle == WatermarkStyle.CUSTOM) {
                SheetSliderRow("Horizontal Position", "${(customX * 100).toInt()}%", customX, 0.05f..0.95f) {
                    customX = it
                }
                SheetSliderRow("Vertical Position", "${(customY * 100).toInt()}%", customY, 0.05f..0.95f) {
                    customY = it
                }
                Text(
                    text = "Tip: You can also drag directly on the PDF page preview when Watermark tool is active.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { applyAllPages = !applyAllPages },
                ) {
                    Checkbox(
                        checked = applyAllPages,
                        onCheckedChange = { applyAllPages = it },
                        colors = CheckboxDefaults.colors(checkedColor = PaperXRed),
                    )
                    Text("Apply to all $pageCount page(s)")
                }
                if (!applyAllPages) {
                    OutlinedTextField(
                        value = pageRangeText,
                        onValueChange = { pageRangeText = it },
                        label = { Text("Pages (e.g., 1, 3-5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("editor_wm_pages_input"),
                    )
                }
            }

            Text(
                text = "PaperX watermarks added here are embedded permanently when you save. Pre-existing embedded PDF watermarks cannot be automatically removed.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        modifier = Modifier.height(48.dp).testTag("editor_wm_delete_btn"),
                    ) {
                        Text("Remove", color = PaperXRed)
                    }
                }
                Button(
                    onClick = {
                        val trimmed = text.trim()
                        if (trimmed.none { it.code in 32..126 }) {
                            onError("Enter watermark text using printable characters.")
                            return@Button
                        }
                        val targets = if (applyAllPages) null else {
                            when (val parsed = PageRangeParser.parse(pageRangeText, pageCount.coerceAtLeast(1))) {
                                is PageRangeParser.ParseResult.Success -> parsed.zeroBasedPages.toSet()
                                is PageRangeParser.ParseResult.Error -> {
                                    onError(parsed.message)
                                    return@Button
                                }
                            }
                        }
                        onSave(
                            WatermarkConfig(
                                text = trimmed,
                                colorArgb = selectedColor.toArgb(),
                                fontSizePt = fontSizePt,
                                opacity = opacity,
                                rotationDegrees = rotationDeg,
                                position = positionForWatermarkStyle(selectedStyle),
                                targetPages = targets,
                                style = selectedStyle,
                                fontStyle = selectedFont,
                                customXNorm = customX,
                                customYNorm = customY,
                                tileSpacingNorm = tileSpacing,
                            ),
                        )
                    },
                    enabled = text.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("editor_wm_save_btn"),
                ) {
                    Text(if (initialConfig == null) "Add to PDF" else "Update", color = PaperXWhite)
                }
            }
        }
    }
}

@Composable
private fun SheetOptionChip(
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
private fun SheetSliderRow(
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
