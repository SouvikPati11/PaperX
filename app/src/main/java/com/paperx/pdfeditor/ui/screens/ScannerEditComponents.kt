package com.paperx.pdfeditor.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paperx.pdfeditor.pdf.DocumentQuad
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.paperx.pdfeditor.pdf.NormalizedPoint
import com.paperx.pdfeditor.pdf.ScanFilter
import com.paperx.pdfeditor.pdf.ScannedPage
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Pure session helpers kept internal for straightforward JVM/Robolectric unit testing.
 */
internal object ScannerSessionHelper {
    fun <T> movePage(list: MutableList<T>, fromIndex: Int, toIndex: Int): Boolean {
        if (fromIndex !in list.indices || toIndex !in list.indices || fromIndex == toIndex) {
            return false
        }
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        return true
    }

    /**
     * Rotates normalized document quad corners 90° clockwise to stay locked onto
     * the same document edges when the user rotates a page.
     */
    fun rotateQuad90Cw(quad: DocumentQuad): DocumentQuad {
        fun rot(p: NormalizedPoint): NormalizedPoint = NormalizedPoint(1f - p.y, p.x)
        return DocumentQuad(
            topLeft = rot(quad.bottomLeft),
            topRight = rot(quad.topLeft),
            bottomRight = rot(quad.topRight),
            bottomLeft = rot(quad.bottomRight),
        ).clamped()
    }
}

@Composable
internal fun ScannerFilterStrip(
    baseBitmap: Bitmap?,
    activeFilter: ScanFilter,
    showApplyAll: Boolean,
    onSelectFilter: (ScanFilter) -> Unit,
    onApplyAll: () -> Unit,
) {
    val thumbnails = remember(baseBitmap) {
        if (baseBitmap == null) emptyMap()
        else ScanFilter.entries.associateWith { filter ->
            ImageFilterPipeline.renderFilterThumbnail(baseBitmap, filter, maxThumbDim = 108)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF181818))
            .padding(top = 6.dp, bottom = 4.dp),
    ) {
        if (showApplyAll) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Filter: ${activeFilter.label}",
                    color = Color(0xFFDADADA),
                    style = MaterialTheme.typography.labelMedium,
                )
                TextButton(
                    onClick = onApplyAll,
                    modifier = Modifier.testTag("scan_apply_filter_all_btn"),
                ) {
                    Icon(Icons.Rounded.DoneAll, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Apply to all", color = PaperXRed, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(ScanFilter.entries, key = { it.name }) { filter ->
                val selected = activeFilter == filter
                val thumb = thumbnails[filter]
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(66.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectFilter(filter) }
                        .padding(vertical = 2.dp)
                        .testTag("scan_filter_${filter.name.lowercase()}"),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF2B2B2B),
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) PaperXRed else Color(0xFF424242),
                        ),
                        modifier = Modifier.size(width = 58.dp, height = 64.dp),
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb.asImageBitmap(),
                                contentDescription = "${filter.label} filter preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = filter.label.take(3),
                                    color = PaperXWhite,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = filter.label,
                        color = if (selected) PaperXWhite else Color(0xFFBBBBBB),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            fontSize = 11.sp,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ScannerAdjustPanel(
    brightness: Float,
    contrast: Float,
    onBrightnessChange: (Float) -> Unit,
    onContrastChange: (Float) -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF181818))
            .padding(horizontal = 16.dp, vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Brightness6, contentDescription = null, tint = Color(0xFFDADADA), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Brightness", color = PaperXWhite, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
            Slider(
                value = brightness,
                onValueChange = onBrightnessChange,
                valueRange = -100f..100f,
                colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
                modifier = Modifier.weight(1f).testTag("scan_brightness_slider"),
            )
            Text(
                text = brightness.roundToInt().let { if (it > 0) "+$it" else "$it" },
                color = Color(0xFFDADADA),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End,
                modifier = Modifier.width(36.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Contrast, contentDescription = null, tint = Color(0xFFDADADA), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Contrast", color = PaperXWhite, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(72.dp))
            Slider(
                value = contrast,
                onValueChange = onContrastChange,
                valueRange = 0.5f..2.0f,
                colors = SliderDefaults.colors(thumbColor = PaperXRed, activeTrackColor = PaperXRed),
                modifier = Modifier.weight(1f).testTag("scan_contrast_slider"),
            )
            Text(
                text = String.format(java.util.Locale.US, "%.2fx", contrast),
                color = Color(0xFFDADADA),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End,
                modifier = Modifier.width(36.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(
                onClick = onReset,
                modifier = Modifier.testTag("scan_adjust_reset_btn"),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, tint = PaperXWhite, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset Adjustments", color = PaperXWhite, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
internal fun ScannerPagesGridView(
    pages: List<ScannedPage>,
    selectedIndex: Int,
    onSelectPage: (Int) -> Unit,
    onMovePage: (Int, Int) -> Unit,
    onRotatePage: (Int) -> Unit,
    onDeletePage: (Int) -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        itemsIndexed(pages, key = { _, page -> page.id }) { index, page ->
            var thumb by remember(page) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page) {
                thumb = withContext(Dispatchers.IO) {
                    ImageFilterPipeline.renderProcessedPage(page, maxDimension = 420)
                }
            }
            val isSelected = index == selectedIndex
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF222222),
                border = BorderStroke(
                    width = if (isSelected) 2.dp else 1.dp,
                    color = if (isSelected) PaperXRed else Color(0xFF383838),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectPage(index) }
                    .testTag("scan_page_card_$index"),
            ) {
                Column(modifier = Modifier.padding(8.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.75f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF121212)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumb != null) {
                            Image(
                                bitmap = thumb!!.asImageBitmap(),
                                contentDescription = "Scanned page ${index + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        // Page index badge
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .clip(CircleShape)
                                .background(PaperXRed)
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "${index + 1}",
                                color = PaperXWhite,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        // Filter badge
                        Surface(
                            color = Color.Black.copy(alpha = 0.68f),
                            shape = RoundedCornerShape(6.dp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp),
                        ) {
                            Text(
                                text = page.filter.label,
                                color = PaperXWhite,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onMovePage(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.testTag("scan_move_prev_$index"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Move page earlier",
                                tint = if (index > 0) PaperXWhite else Color(0xFF555555),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { onRotatePage(index) },
                            modifier = Modifier.testTag("scan_rotate_page_$index"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.RotateRight,
                                contentDescription = "Rotate page",
                                tint = PaperXWhite,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { onDeletePage(index) },
                            modifier = Modifier.testTag("scan_delete_page_$index"),
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete page",
                                tint = Color(0xFFFF6B6B),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        IconButton(
                            onClick = { onMovePage(index, index + 1) },
                            enabled = index < pages.lastIndex,
                            modifier = Modifier.testTag("scan_move_next_$index"),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Move page later",
                                tint = if (index < pages.lastIndex) PaperXWhite else Color(0xFF555555),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF1F1F1F),
                border = BorderStroke(1.dp, PaperXRed.copy(alpha = 0.7f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.68f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onAddPage)
                    .testTag("scan_grid_add_page"),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, tint = PaperXRed, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Scan\nAnother Page",
                        color = PaperXWhite,
                        style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
