package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoAwesomeMotion
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Merge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.ui.components.PaperXTopBar
import com.example.ui.components.PastelToolCard
import com.example.ui.theme.TileAmberBg
import com.example.ui.theme.TileAmberBgDark
import com.example.ui.theme.TileAmberIcon
import com.example.ui.theme.TileBlueBg
import com.example.ui.theme.TileBlueBgDark
import com.example.ui.theme.TileBlueIcon
import com.example.ui.theme.TileCyanBg
import com.example.ui.theme.TileCyanBgDark
import com.example.ui.theme.TileCyanIcon
import com.example.ui.theme.TileGreenBg
import com.example.ui.theme.TileGreenBgDark
import com.example.ui.theme.TileGreenIcon
import com.example.ui.theme.TileLavenderBg
import com.example.ui.theme.TileLavenderBgDark
import com.example.ui.theme.TileLavenderIcon
import com.example.ui.theme.TileMintBg
import com.example.ui.theme.TileMintBgDark
import com.example.ui.theme.TileMintIcon
import com.example.ui.theme.TileRoseBg
import com.example.ui.theme.TileRoseBgDark
import com.example.ui.theme.TileRoseIcon
import com.example.ui.theme.TileSkyBg
import com.example.ui.theme.TileSkyBgDark
import com.example.ui.theme.TileSkyIcon

private data class ToolTileSpec(
    val title: String,
    val icon: ImageVector,
    val bgLight: Color,
    val bgDark: Color,
    val tint: Color,
    val onClick: () -> Unit,
)

@Composable
fun AllToolsScreen(
    onBack: () -> Unit,
    onMerge: () -> Unit,
    onSplit: () -> Unit,
    onCompress: () -> Unit,
    onRotate: () -> Unit,
    onCrop: () -> Unit,
    onDeletePages: () -> Unit,
    onReorder: () -> Unit,
    onImageToPdf: () -> Unit,
    onScan: () -> Unit,
    onEdit: () -> Unit,
    onSign: () -> Unit,
    onProtect: () -> Unit,
    onWatermark: () -> Unit,
    isDark: Boolean = isSystemInDarkTheme(),
) {
    val tools = listOf(
        ToolTileSpec("Scan to\nPDF", Icons.Rounded.DocumentScanner, TileCyanBg, TileCyanBgDark, TileCyanIcon, onScan),
        ToolTileSpec("Merge\nPDF", Icons.Rounded.Merge, TileRoseBg, TileRoseBgDark, TileRoseIcon, onMerge),
        ToolTileSpec("Split\nPDF", Icons.Rounded.ContentCut, TileBlueBg, TileBlueBgDark, TileBlueIcon, onSplit),
        ToolTileSpec("Compress\nPDF", Icons.Rounded.Compress, TileGreenBg, TileGreenBgDark, TileGreenIcon, onCompress),
        ToolTileSpec("Rotate\nPDF", Icons.AutoMirrored.Rounded.RotateRight, TileAmberBg, TileAmberBgDark, TileAmberIcon, onRotate),
        ToolTileSpec("Crop\nPages", Icons.Rounded.Crop, TileLavenderBg, TileLavenderBgDark, TileLavenderIcon, onCrop),
        ToolTileSpec("Delete\nPages", Icons.Rounded.DeleteOutline, TileRoseBg, TileRoseBgDark, TileRoseIcon, onDeletePages),
        ToolTileSpec("Reorder\nPages", Icons.Rounded.AutoAwesomeMotion, TileMintBg, TileMintBgDark, TileMintIcon, onReorder),
        ToolTileSpec("Image\nto PDF", Icons.Rounded.Image, TileSkyBg, TileSkyBgDark, TileSkyIcon, onImageToPdf),
        ToolTileSpec("Edit\nPDF", Icons.Rounded.Edit, TileRoseBg, TileRoseBgDark, TileRoseIcon, onEdit),
        ToolTileSpec("Watermark\nPDF", Icons.Rounded.BrandingWatermark, TileLavenderBg, TileLavenderBgDark, TileLavenderIcon, onWatermark),
        ToolTileSpec("Sign\nPDF", Icons.Rounded.Draw, TileBlueBg, TileBlueBgDark, TileBlueIcon, onSign),
        ToolTileSpec("Protect\nPDF", Icons.Rounded.Lock, TileAmberBg, TileAmberBgDark, TileAmberIcon, onProtect),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "PDF Tools", onBack = onBack)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 152.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(tools) { spec ->
                PastelToolCard(
                    title = spec.title,
                    icon = spec.icon,
                    backgroundColor = if (isDark) spec.bgDark else spec.bgLight,
                    iconTint = spec.tint,
                    onClick = spec.onClick,
                    height = 116.dp,
                )
            }
        }
    }
}
