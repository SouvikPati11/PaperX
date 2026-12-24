package com.paperx.pdfeditor.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.pdf.SharePdfQuality
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.ShareExportUtils
import java.io.File

/**
 * Reusable PDF share quality picker dialog.
 *
 * Generates a separate optimized copy in the app's `cacheDir/shared/` folder at the chosen
 * quality (High / Medium / Low) without modifying or overwriting the original saved PDF.
 * Displays the actual generated file size before launching Android's native share sheet.
 */
@Composable
fun ShareQualityDialog(
    sourceFile: File,
    displayName: String,
    isPasswordProtected: Boolean = false,
    password: String? = null,
    onDismiss: () -> Unit,
    onShared: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val originalBytes = remember(sourceFile) { sourceFile.length() }
    var selectedQuality by remember { mutableStateOf(SharePdfQuality.HIGH) }
    val generatedFiles = remember(sourceFile) { mutableStateMapOf<SharePdfQuality, File>() }
    var isPreparing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var launchedShare by remember { mutableStateOf(false) }

    // Clean up any temp files created by this dialog if the user cancels before sharing.
    DisposableEffect(sourceFile) {
        onDispose {
            if (!launchedShare) {
                generatedFiles.values.forEach { f -> runCatching { f.delete() } }
            }
        }
    }

    val canOptimize = !isPasswordProtected || !password.isNullOrEmpty()

    LaunchedEffect(selectedQuality, sourceFile, canOptimize) {
        errorMessage = null
        if (!canOptimize) return@LaunchedEffect
        val existing = generatedFiles[selectedQuality]
        if (existing != null && existing.exists() && existing.length() > 0L) return@LaunchedEffect
        isPreparing = true
        val tmpOut = ShareExportUtils.createTempShareFile(
            context = context,
            displayName = displayName,
            suffix = selectedQuality.name.lowercase(),
        )
        val res = PdfBoxProcessor.exportPdfForSharing(
            input = sourceFile,
            quality = selectedQuality,
            output = tmpOut,
            password = password,
        )
        isPreparing = false
        res.onSuccess { out ->
            generatedFiles[selectedQuality] = out
        }.onFailure { err ->
            runCatching { tmpOut.delete() }
            errorMessage = err.message ?: "Failed to prepare PDF copy."
        }
    }

    val activeFile = if (canOptimize) generatedFiles[selectedQuality] else sourceFile
    val activeSizeBytes = activeFile?.takeIf { it.exists() }?.length()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Share PDF Quality",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$displayName • Original: ${FormatUtils.formatFileSize(originalBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (!canOptimize) {
                    Text(
                        text = "This PDF is password protected, so it will be shared as-is to keep encryption intact.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    SharePdfQuality.entries.forEach { q ->
                        val selected = q == selectedQuality
                        val cachedBytes = generatedFiles[q]?.takeIf { it.exists() }?.length()
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) PaperXRed.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) PaperXRed else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedQuality = q }
                                .testTag("share_quality_${q.name.lowercase()}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { selectedQuality = q },
                                    colors = RadioButtonDefaults.colors(selectedColor = PaperXRed),
                                )
                                Spacer(Modifier.width(4.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = q.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                        )
                                        if (cachedBytes != null) {
                                            Text(
                                                text = FormatUtils.formatFileSize(cachedBytes),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) PaperXRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = q.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    // Status / generated size summary
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        when {
                            isPreparing -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(
                                        color = PaperXRed,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Preparing ${selectedQuality.label} copy…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            errorMessage != null -> {
                                Text(
                                    text = errorMessage!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            activeSizeBytes != null -> {
                                val deltaPct = if (originalBytes > 0L) {
                                    (((originalBytes - activeSizeBytes).toFloat() / originalBytes.toFloat()) * 100f).toInt()
                                } else 0
                                val label = if (deltaPct > 2) {
                                    "Ready: ${FormatUtils.formatFileSize(activeSizeBytes)} (-$deltaPct%)"
                                } else {
                                    "Ready: ${FormatUtils.formatFileSize(activeSizeBytes)}"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperXRed,
                                    modifier = Modifier.testTag("share_quality_size_label"),
                                )
                            }
                        }
                    }
                    Text(
                        text = "Creates a separate temporary copy — your saved PDF is never modified.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val fileToShare = activeFile ?: return@Button
                    if (!fileToShare.exists()) return@Button
                    launchedShare = true
                    // Clean up unused quality copies created during this dialog session.
                    generatedFiles.values.forEach { f ->
                        if (f.absolutePath != fileToShare.absolutePath) {
                            runCatching { f.delete() }
                        }
                    }
                    ShareExportUtils.sharePdf(context, fileToShare, displayName)
                    onShared?.invoke()
                    onDismiss()
                },
                enabled = !isPreparing && activeFile != null && activeFile.exists(),
                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                modifier = Modifier.testTag("share_quality_confirm_btn"),
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", color = PaperXWhite)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("share_quality_cancel_btn"),
            ) {
                Text("Cancel")
            }
        },
    )
}
