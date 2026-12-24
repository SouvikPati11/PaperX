package com.paperx.pdfeditor.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.ExportQuality
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.ui.OperationFeedback
import com.paperx.pdfeditor.ui.components.PaperXEmptyState
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

@Composable
fun ImageToPdfScreen(
    defaultPageSize: PdfPageSize,
    repository: DocumentRepository,
    onSetBusy: (String?) -> Unit,
    onComplete: (OperationFeedback) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickedUris = remember { mutableStateListOf<Uri>() }
    var pageSize by remember { mutableStateOf(defaultPageSize) }
    var exportQuality by remember { mutableStateOf(ExportQuality.HIGH_QUALITY) }
    var outputName by remember {
        mutableStateOf(repository.generateDefaultPdfName("PaperX_Images").removeSuffix(".pdf"))
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30),
    ) { uris ->
        pickedUris.addAll(uris)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "Image to PDF", onBack = onBack)

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Selected Photos (${pickedUris.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    OutlinedButton(
                        onClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.height(48.dp).testTag("img_pdf_pick_btn"),
                    ) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Images")
                    }
                }
            }

            item {
                Text("Page Size", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PdfPageSize.entries.forEach { size ->
                        val active = size == pageSize
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (active) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { pageSize = size },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text(
                                    text = size.label,
                                    color = if (active) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Text("Export Quality", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportQuality.entries.forEach { q ->
                        val active = q == exportQuality
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (active) PaperXRed else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { exportQuality = q }
                                .testTag("img_pdf_quality_${q.name.lowercase()}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = q.label,
                                    color = if (active) PaperXWhite else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output file name") },
                    suffix = { Text(".pdf") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (pickedUris.isEmpty()) {
                item {
                    PaperXEmptyState(
                        icon = Icons.Rounded.AddPhotoAlternate,
                        title = "No images selected",
                        subtitle = "Uses Android's zero-permission Photo Picker. Pick photos to combine into a PDF offline.",
                        primaryButtonLabel = "Choose Photos",
                        onPrimaryClick = {
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                    )
                }
            } else {
                itemsIndexed(pickedUris, key = { idx, uri -> "${uri}_$idx" }) { idx, uri ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Image(
                                painter = rememberAsyncImagePainter(model = uri),
                                contentDescription = "Selected photo ${idx + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Page ${idx + 1}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val u = pickedUris.removeAt(idx)
                                        pickedUris.add(idx - 1, u)
                                    }
                                },
                                enabled = idx > 0,
                            ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up") }
                            IconButton(
                                onClick = {
                                    if (idx < pickedUris.lastIndex) {
                                        val u = pickedUris.removeAt(idx)
                                        pickedUris.add(idx + 1, u)
                                    }
                                },
                                enabled = idx < pickedUris.lastIndex,
                            ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down") }
                            IconButton(onClick = { pickedUris.removeAt(idx) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove image")
                            }
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val snapshot = pickedUris.toList()
                    scope.launch {
                        onSetBusy("Converting ${snapshot.size} images to PDF…")
                        val copiedFiles = mutableListOf<File>()
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                snapshot.forEachIndexed { idx, uri ->
                                    val tmp = File(repository.tempDir, "img2pdf_${idx}_${System.currentTimeMillis()}.jpg")
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        FileOutputStream(tmp).use { output -> input.copyTo(output) }
                                    } ?: error("Could not read image ${idx + 1}")
                                    copiedFiles.add(tmp)
                                }
                            }
                            val out = repository.allocateOutputFile(outputName)
                            PdfBoxProcessor.imagesToPdf(
                                imageFiles = copiedFiles,
                                pageSize = pageSize,
                                output = out,
                                applyQuality = exportQuality.jpegQuality,
                                maxDimension = exportQuality.maxDimension,
                            ).getOrThrow()
                        }
                        copiedFiles.forEach { it.delete() }
                        onSetBusy(null)
                        result.onSuccess { pdfFile ->
                            val saved = repository.registerFile(pdfFile, pdfFile.name, openNow = true)
                            onComplete(
                                OperationFeedback(
                                    title = "PDF Created!",
                                    summary = "${saved.displayName} • ${saved.pageCount} pages • ${FormatUtils.formatFileSize(saved.sizeBytes)}",
                                    document = saved,
                                ),
                            )
                        }.onFailure { err ->
                            onPostMessage(err.message ?: "Conversion failed.")
                        }
                    }
                },
                enabled = pickedUris.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .height(52.dp)
                    .testTag("img_pdf_create_btn"),
            ) {
                Text("Create PDF (${pickedUris.size})")
            }
        }
    }
}
