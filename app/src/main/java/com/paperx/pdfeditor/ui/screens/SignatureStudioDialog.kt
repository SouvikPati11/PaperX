package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite

private val SignaturePresets = listOf(
    "Black" to Color(0xFF111827),
    "Blue" to Color(0xFF1D4ED8),
    "Red" to Color(0xFFD60A0A),
    "Green" to Color(0xFF15803D),
    "Purple" to Color(0xFF7E22CE),
)

/**
 * Full-screen Signature Studio giving the user maximum drawing space,
 * preset & custom RGB ink colors, adjustable stroke width, Undo, Clear,
 * saved signatures strip, and crisp 1200x480 transparent PNG export preserving exact chosen color.
 */
@Composable
fun SignatureStudioDialog(
    savedSignatures: List<SavedSignatureEntity>,
    initialColor: Color = Color(0xFF111827),
    onDismiss: () -> Unit,
    onSelectSaved: (SavedSignatureEntity) -> Unit,
    onSaveNew: (name: String, strokes: List<List<NormalizedPoint>>, colorArgb: Int, strokeWidthPx: Float) -> Unit,
) {
    val strokes = remember { mutableStateListOf<List<NormalizedPoint>>() }
    val currentStroke = remember { mutableStateListOf<NormalizedPoint>() }
    var sigName by remember { mutableStateOf("My Signature") }

    var selectedColor by remember(initialColor) { mutableStateOf(initialColor) }
    var showCustomColor by remember { mutableStateOf(false) }
    var redCh by remember { mutableFloatStateOf(initialColor.red) }
    var greenCh by remember { mutableFloatStateOf(initialColor.green) }
    var blueCh by remember { mutableFloatStateOf(initialColor.blue) }
    var previewStrokeDp by remember { mutableFloatStateOf(4.5f) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.background,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Surface(color = PaperXRed, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .height(58.dp)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("sig_studio_close_btn"),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close signature studio", tint = PaperXWhite)
                        }
                        Text(
                            text = "Signature Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = PaperXWhite,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                            enabled = strokes.isNotEmpty(),
                            modifier = Modifier.testTag("sig_studio_undo_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo last stroke", tint = PaperXWhite)
                        }
                        IconButton(
                            onClick = {
                                strokes.clear()
                                currentStroke.clear()
                            },
                            enabled = strokes.isNotEmpty() || currentStroke.isNotEmpty(),
                            modifier = Modifier.testTag("sig_studio_clear_btn"),
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear signature", tint = PaperXWhite)
                        }
                    }
                }

                // Saved Signatures Strip (when placing on PDF)
                if (savedSignatures.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("Tap a saved signature to reuse:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(savedSignatures, key = { it.id }) { sig ->
                                val bmp by produceState<Bitmap?>(initialValue = null, key1 = sig.pngPath) {
                                    value = withContext(Dispatchers.IO) {
                                        runCatching { BitmapFactory.decodeFile(sig.pngPath) }.getOrNull()
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.White,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier
                                        .width(120.dp)
                                        .height(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSelectSaved(sig) },
                                ) {
                                    val previewBitmap = bmp
                                    if (previewBitmap != null) {
                                        Image(
                                            bitmap = previewBitmap.asImageBitmap(),
                                            contentDescription = sig.name,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.padding(4.dp),
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(sig.name, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Large Full-Width Drawing Canvas filling available screen space
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(14.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White)
                        .border(2.dp, Color(0xFFCBD5E1), RoundedCornerShape(16.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    currentStroke.clear()
                                    currentStroke.add(
                                        NormalizedPoint(
                                            (start.x / size.width).coerceIn(0f, 1f),
                                            (start.y / size.height).coerceIn(0f, 1f),
                                        ),
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke.add(
                                        NormalizedPoint(
                                            (change.position.x / size.width).coerceIn(0f, 1f),
                                            (change.position.y / size.height).coerceIn(0f, 1f),
                                        ),
                                    )
                                },
                                onDragEnd = {
                                    if (currentStroke.size >= 2) strokes.add(currentStroke.toList())
                                    currentStroke.clear()
                                },
                            )
                        }
                        .testTag("sig_studio_canvas"),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        // Subtle baseline guide
                        val baseY = size.height * 0.72f
                        drawLine(
                            color = Color(0xFFE2E8F0),
                            start = Offset(size.width * 0.08f, baseY),
                            end = Offset(size.width * 0.92f, baseY),
                            strokeWidth = 3f,
                        )
                        val strokePx = previewStrokeDp.dp.toPx()
                        val drawOne: (List<NormalizedPoint>) -> Unit = { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts.first().x * size.width, pts.first().y * size.height)
                                    pts.drop(1).forEach { lineTo(it.x * size.width, it.y * size.height) }
                                }
                                drawPath(
                                    path = path,
                                    color = selectedColor,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                                )
                            }
                        }
                        strokes.forEach(drawOne)
                        drawOne(currentStroke)
                    }
                    if (strokes.isEmpty() && currentStroke.isEmpty()) {
                        Text(
                            text = "Sign freely inside this canvas",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color(0xFF94A3B8),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }

                // Controls Panel: Color Picker + Custom RGB + Stroke Thickness + Name + Save
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                SignaturePresets.forEach { (name, color) ->
                                    val active = selectedColor.toArgb() == color.toArgb()
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (active) 3.dp else 1.dp,
                                                color = if (active) PaperXRed else MaterialTheme.colorScheme.outline,
                                                shape = CircleShape,
                                            )
                                            .clickable {
                                                selectedColor = color
                                                redCh = color.red
                                                greenCh = color.green
                                                blueCh = color.blue
                                                showCustomColor = false
                                            }
                                            .padding(6.dp)
                                            .clip(CircleShape)
                                            .background(color)
                                            .testTag("sig_color_${name.lowercase()}"),
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showCustomColor = !showCustomColor },
                                modifier = Modifier.testTag("sig_color_custom_toggle"),
                            ) {
                                Icon(
                                    Icons.Rounded.Palette,
                                    contentDescription = "Custom ink color",
                                    tint = if (showCustomColor) PaperXRed else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        if (showCustomColor) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(selectedColor)
                                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("R ${(redCh * 255).toInt()} • G ${(greenCh * 255).toInt()} • B ${(blueCh * 255).toInt()}", style = MaterialTheme.typography.labelSmall)
                                    Slider(
                                        value = redCh,
                                        onValueChange = { redCh = it; selectedColor = Color(redCh, greenCh, blueCh) },
                                        colors = SliderDefaults.colors(thumbColor = Color.Red, activeTrackColor = Color.Red),
                                    )
                                    Slider(
                                        value = greenCh,
                                        onValueChange = { greenCh = it; selectedColor = Color(redCh, greenCh, blueCh) },
                                        colors = SliderDefaults.colors(thumbColor = Color(0xFF15803D), activeTrackColor = Color(0xFF15803D)),
                                    )
                                    Slider(
                                        value = blueCh,
                                        onValueChange = { blueCh = it; selectedColor = Color(redCh, greenCh, blueCh) },
                                        colors = SliderDefaults.colors(thumbColor = Color(0xFF1D4ED8), activeTrackColor = Color(0xFF1D4ED8)),
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Pen Thickness", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(96.dp))
                            Slider(
                                value = previewStrokeDp,
                                onValueChange = { previewStrokeDp = it },
                                valueRange = 2f..10f,
                                colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        OutlinedTextField(
                            value = sigName,
                            onValueChange = { sigName = it },
                            label = { Text("Signature label") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("sig_studio_name_input"),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1f).height(50.dp),
                            ) { Text("Cancel") }
                            Button(
                                onClick = {
                                    onSaveNew(
                                        sigName.trim().ifEmpty { "Signature" },
                                        strokes.toList(),
                                        selectedColor.toArgb(),
                                        previewStrokeDp * 3.4f,
                                    )
                                },
                                enabled = strokes.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.weight(1.4f).height(50.dp).testTag("sig_studio_save_btn"),
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Save & Use")
                            }
                        }
                    }
                }
            }
        }
    }
}

fun renderHighResSignatureBitmap(
    strokes: List<List<NormalizedPoint>>,
    colorArgb: Int,
    width: Int = 1200,
    height: Int = 480,
    strokeWidthPx: Float = 15f,
): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = colorArgb
        style = AndroidPaint.Style.STROKE
        strokeWidth = strokeWidthPx.coerceIn(4f, 42f)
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
