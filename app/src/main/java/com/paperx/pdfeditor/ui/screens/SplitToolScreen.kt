package com.paperx.pdfeditor.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.ui.OperationFeedback
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.components.PdfBadgeIcon
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.util.FormatUtils
import com.paperx.pdfeditor.util.PageRangeParser
import kotlinx.coroutines.launch
import java.io.File

private enum class SplitMode(val label: String) {
    RANGE("Extract Page Range"),
    EVERY_PAGE("Split Every Page"),
}

@Composable
fun SplitToolScreen(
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
        mutableStateOf(unlockedDocs.firstOrNull { it.id == preselectedDocId } ?: unlockedDocs.firstOrNull())
    }
    var mode by remember { mutableStateOf(SplitMode.RANGE) }
    var rangeText by remember { mutableStateOf("1") }
    var rangeError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "Split PDF", onBack = onBack)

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
                    Text("Source Document", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedButton(onClick = onImportPdf, modifier = Modifier.height(48.dp)) {
                        Text("Import")
                    }
                }
            }
            if (unlockedDocs.isEmpty()) {
                item {
                    Text(
                        "Import an unlocked PDF to split or extract pages.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(unlockedDocs, key = { it.id }) { doc ->
                    val active = selectedDoc?.id == doc.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedDoc = doc
                                rangeError = null
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PdfBadgeIcon(size = 38.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${doc.pageCount} pages • ${FormatUtils.formatFileSize(doc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            RadioButton(
                                selected = active,
                                onClick = { selectedDoc = doc; rangeError = null },
                                colors = RadioButtonDefaults.colors(selectedColor = PaperXRed),
                            )
                        }
                    }
                }
            }

            if (selectedDoc != null) {
                item {
                    Text("Split Mode", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Spacer(modifier = Modifier.height(6.dp))
                    SplitMode.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { mode = option }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = mode == option,
                                onClick = { mode = option },
                                colors = RadioButtonDefaults.colors(selectedColor = PaperXRed),
                            )
                            Text(option.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }

                if (mode == SplitMode.RANGE) {
                    item {
                        val doc = selectedDoc!!
                        OutlinedTextField(
                            value = rangeText,
                            onValueChange = {
                                rangeText = it
                                rangeError = null
                            },
                            label = { Text("Pages (1–${doc.pageCount}, e.g., 1-2, 4)") },
                            isError = rangeError != null,
                            supportingText = rangeError?.let { msg -> { Text(msg) } },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("split_range_input"),
                        )
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val doc = selectedDoc ?: return@Button
                    val src = File(doc.filePath)
                    val stem = doc.displayName.removeSuffix(".pdf")
                    if (mode == SplitMode.RANGE) {
                        when (val parsed = PageRangeParser.parse(rangeText, doc.pageCount)) {
                            is PageRangeParser.ParseResult.Error -> rangeError = parsed.message
                            is PageRangeParser.ParseResult.Success -> {
                                scope.launch {
                                    onSetBusy("Extracting pages…")
                                    val out = repository.allocateOutputFile("${stem}_extracted.pdf")
                                    val res = PdfBoxProcessor.extractPages(src, parsed.zeroBasedPages, out)
                                    onSetBusy(null)
                                    res.onSuccess { file ->
                                        val saved = repository.registerFile(file, file.name, openNow = true)
                                        onComplete(
                                            OperationFeedback(
                                                title = "Pages Extracted!",
                                                summary = "${saved.displayName} • ${saved.pageCount} pages",
                                                document = saved,
                                            ),
                                        )
                                    }.onFailure { err ->
                                        out.delete()
                                        onPostMessage(err.message ?: "Split failed.")
                                    }
                                }
                            }
                        }
                    } else {
                        scope.launch {
                            onSetBusy("Splitting into single pages…")
                            val tempOutDir = File(repository.tempDir, "split_${System.currentTimeMillis()}")
                            val res = PdfBoxProcessor.splitEveryPage(src, tempOutDir, stem)
                            onSetBusy(null)
                            res.onSuccess { files ->
                                var lastDoc: PdfDocumentEntity? = null
                                files.forEach { tmp ->
                                    val dest = repository.allocateOutputFile(tmp.name)
                                    tmp.copyTo(dest, overwrite = true)
                                    tmp.delete()
                                    lastDoc = repository.registerFile(dest, dest.name)
                                }
                                tempOutDir.deleteRecursively()
                                val finalDoc = lastDoc
                                if (finalDoc != null) {
                                    onComplete(
                                        OperationFeedback(
                                            title = "Split Complete!",
                                            summary = "Created ${files.size} separate single-page PDFs in My Files.",
                                            document = finalDoc,
                                        ),
                                    )
                                }
                            }.onFailure { err ->
                                tempOutDir.deleteRecursively()
                                onPostMessage(err.message ?: "Split failed.")
                            }
                        }
                    }
                },
                enabled = selectedDoc != null,
                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .height(52.dp)
                    .testTag("split_execute_btn"),
            ) {
                Text(if (mode == SplitMode.RANGE) "Extract Pages" else "Split All Pages")
            }
        }
    }
}
