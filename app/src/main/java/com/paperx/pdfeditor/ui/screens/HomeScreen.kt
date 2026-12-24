package com.paperx.pdfeditor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.ui.components.PaperXSearchBar
import com.paperx.pdfeditor.ui.components.PastelToolCard
import com.paperx.pdfeditor.ui.components.PdfBadgeIcon
import com.paperx.pdfeditor.ui.components.QuickToolTile
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.ui.theme.TileAmberBg
import com.paperx.pdfeditor.ui.theme.TileAmberBgDark
import com.paperx.pdfeditor.ui.theme.TileAmberIcon
import com.paperx.pdfeditor.ui.theme.TileBlueBg
import com.paperx.pdfeditor.ui.theme.TileBlueBgDark
import com.paperx.pdfeditor.ui.theme.TileBlueIcon
import com.paperx.pdfeditor.ui.theme.TileCyanBg
import com.paperx.pdfeditor.ui.theme.TileCyanBgDark
import com.paperx.pdfeditor.ui.theme.TileCyanIcon
import com.paperx.pdfeditor.ui.theme.TileGreenBg
import com.paperx.pdfeditor.ui.theme.TileGreenBgDark
import com.paperx.pdfeditor.ui.theme.TileGreenIcon
import com.paperx.pdfeditor.ui.theme.TileLavenderBg
import com.paperx.pdfeditor.ui.theme.TileLavenderBgDark
import com.paperx.pdfeditor.ui.theme.TileLavenderIcon
import com.paperx.pdfeditor.ui.theme.TileMintBg
import com.paperx.pdfeditor.ui.theme.TileMintBgDark
import com.paperx.pdfeditor.ui.theme.TileMintIcon
import com.paperx.pdfeditor.ui.theme.TileRoseBg
import com.paperx.pdfeditor.ui.theme.TileRoseBgDark
import com.paperx.pdfeditor.ui.theme.TileRoseIcon
import com.paperx.pdfeditor.ui.theme.TileSkyBg
import com.paperx.pdfeditor.ui.theme.TileSkyBgDark
import com.paperx.pdfeditor.ui.theme.TileSkyIcon
import com.paperx.pdfeditor.util.FormatUtils

@Composable
fun HomeScreen(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    recentDocs: List<PdfDocumentEntity>,
    allDocs: List<PdfDocumentEntity>,
    onReadPdf: () -> Unit,
    onOpenDoc: (PdfDocumentEntity) -> Unit,
    onMerge: () -> Unit,
    onSplit: () -> Unit,
    onCompress: () -> Unit,
    onImageToPdf: () -> Unit,
    onScan: () -> Unit,
    onRotate: () -> Unit,
    onReorder: () -> Unit,
    onEditPdf: () -> Unit,
    onSignPdf: () -> Unit,
    onProtectPdf: () -> Unit,
    onDeletePages: () -> Unit,
    onSeeAllTools: () -> Unit,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    val searchHits = if (searchQuery.isBlank()) emptyList() else allDocs.filter {
        it.displayName.contains(searchQuery.trim(), ignoreCase = true)
    }.take(5)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
    Column(
        modifier = Modifier.fillMaxSize(),
    ) {
        // Bold crimson header with rounded bottom corners matching PaperX reference
        Surface(
            color = PaperXRed,
            shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "PaperX",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = PaperXWhite,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        color = PaperXWhite.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            text = "OFFLINE",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = PaperXWhite,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                PaperXSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    placeholder = "Search PDF files…",
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (searchQuery.isNotBlank()) {
                item {
                    Text(
                        text = if (searchHits.isEmpty()) "No matching PDFs in your library" else "Search Results (${searchHits.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(searchHits.size) { idx ->
                    val doc = searchHits[idx]
                    HomeDocRow(doc = doc, onClick = { onOpenDoc(doc) })
                }
            }

            // 2×4 Compact Pastel Tool Grid (76dp height) — Scan to PDF in #1 prominent position
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PastelToolCard(
                        title = "Scan to PDF",
                        icon = Icons.Rounded.DocumentScanner,
                        backgroundColor = if (isDark) TileCyanBgDark else TileCyanBg,
                        iconTint = TileCyanIcon,
                        onClick = onScan,
                        height = 76.dp,
                        iconSize = 28.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_scan_to_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    PastelToolCard(
                        title = "Read PDF",
                        icon = Icons.AutoMirrored.Rounded.MenuBook,
                        backgroundColor = if (isDark) TileRoseBgDark else TileRoseBg,
                        iconTint = TileRoseIcon,
                        onClick = onReadPdf,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_read_pdf",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PastelToolCard(
                        title = "Merge PDF",
                        icon = Icons.Rounded.Merge,
                        backgroundColor = if (isDark) TileBlueBgDark else TileBlueBg,
                        iconTint = TileBlueIcon,
                        onClick = onMerge,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_merge_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    PastelToolCard(
                        title = "Split PDF",
                        icon = Icons.AutoMirrored.Rounded.CallSplit,
                        backgroundColor = if (isDark) TileGreenBgDark else TileGreenBg,
                        iconTint = TileGreenIcon,
                        onClick = onSplit,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_split_pdf",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PastelToolCard(
                        title = "Compress PDF",
                        icon = Icons.Rounded.Compress,
                        backgroundColor = if (isDark) TileAmberBgDark else TileAmberBg,
                        iconTint = TileAmberIcon,
                        onClick = onCompress,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_compress_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    PastelToolCard(
                        title = "Image to PDF",
                        icon = Icons.Rounded.Image,
                        backgroundColor = if (isDark) TileLavenderBgDark else TileLavenderBg,
                        iconTint = TileLavenderIcon,
                        onClick = onImageToPdf,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_image_to_pdf",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PastelToolCard(
                        title = "Rotate PDF",
                        icon = Icons.AutoMirrored.Rounded.RotateRight,
                        backgroundColor = if (isDark) TileSkyBgDark else TileSkyBg,
                        iconTint = TileSkyIcon,
                        onClick = onRotate,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_rotate_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    PastelToolCard(
                        title = "Reorder Pages",
                        icon = Icons.Rounded.AutoAwesomeMotion,
                        backgroundColor = if (isDark) TileMintBgDark else TileMintBg,
                        iconTint = TileMintIcon,
                        onClick = onReorder,
                        height = 76.dp,
                        iconSize = 26.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "tool_reorder_pages",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Compact Quick Tools Row (all 4 fit cleanly above the fold)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quick Tools",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(onClick = onSeeAllTools)
                            .padding(horizontal = 8.dp)
                            .testTag("see_all_tools_btn"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "See All",
                            style = MaterialTheme.typography.labelLarge,
                            color = PaperXRed,
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "See all PDF tools",
                            tint = PaperXRed,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuickToolTile(
                        title = "Edit\nPDF",
                        icon = Icons.Rounded.Edit,
                        iconTint = PaperXRed,
                        onClick = onEditPdf,
                        height = 68.dp,
                        iconSize = 22.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "quick_edit_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        title = "Sign\nPDF",
                        icon = Icons.Rounded.Draw,
                        iconTint = TileBlueIcon,
                        onClick = onSignPdf,
                        height = 68.dp,
                        iconSize = 22.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "quick_sign_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        title = "Protect\nPDF",
                        icon = Icons.Rounded.Lock,
                        iconTint = TileAmberIcon,
                        onClick = onProtectPdf,
                        height = 68.dp,
                        iconSize = 22.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "quick_protect_pdf",
                        modifier = Modifier.weight(1f),
                    )
                    QuickToolTile(
                        title = "Delete\nPages",
                        icon = Icons.Rounded.DeleteOutline,
                        iconTint = TileRoseIcon,
                        onClick = onDeletePages,
                        height = 68.dp,
                        iconSize = 22.dp,
                        verticalPadding = 6.dp,
                        labelGap = 4.dp,
                        cornerRadius = 14.dp,
                        tag = "quick_delete_pages",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Recent PDFs strip if user has opened/imported any documents
            if (recentDocs.isNotEmpty() && searchQuery.isBlank()) {
                item {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.GridView,
                            contentDescription = null,
                            tint = PaperXRed,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Recent Files",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                items(minOf(3, recentDocs.size)) { idx ->
                    val doc = recentDocs[idx]
                    HomeDocRow(doc = doc, onClick = { onOpenDoc(doc) })
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

        // Bottom-right floating circular camera button for instant document scanning
        FloatingActionButton(
            onClick = onScan,
            shape = CircleShape,
            containerColor = PaperXRed,
            contentColor = PaperXWhite,
            elevation = FloatingActionButtonDefaults.elevation(
                defaultElevation = 6.dp,
                pressedElevation = 10.dp,
            ),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 16.dp)
                .size(56.dp)
                .testTag("home_camera_fab"),
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = "Scan document with camera",
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@Composable
private fun HomeDocRow(doc: PdfDocumentEntity, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PdfBadgeIcon(isLocked = doc.isPasswordProtected, size = 40.dp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${FormatUtils.formatFileSize(doc.sizeBytes)} • ${FormatUtils.formatTimestamp(doc.lastOpenedAt.takeIf { it > 0 } ?: doc.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
