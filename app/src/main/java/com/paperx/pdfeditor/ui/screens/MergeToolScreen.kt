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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun MergeToolScreen(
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
    val selected = remember { mutableStateListOf<PdfDocumentEntity>() }
    var outputName by remember { mutableStateOf("Merged_Document") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "Merge PDF", onBack = onBack)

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
                    Text(
                        text = "Selected (${selected.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    OutlinedButton(onClick = onImportPdf, modifier = Modifier.height(48.dp)) {
                        Icon(Icons.Rounded.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import PDF")
                    }
                }
            }

            if (selected.isNotEmpty()) {
                itemsIndexed(selected, key = { idx, d -> "sel_${d.id}_$idx" }) { idx, doc ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${idx + 1}.",
                                style = MaterialTheme.typography.titleSmall,
                                color = PaperXRed,
                                modifier = Modifier.padding(end = 8.dp),
                            )
                            Text(
                                text = doc.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val item = selected.removeAt(idx)
                                        selected.add(idx - 1, item)
                                    }
                                },
                                enabled = idx > 0,
                            ) { Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up") }
                            IconButton(
                                onClick = {
                                    if (idx < selected.lastIndex) {
                                        val item = selected.removeAt(idx)
                                        selected.add(idx + 1, item)
                                    }
                                },
                                enabled = idx < selected.lastIndex,
                            ) { Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down") }
                            IconButton(onClick = { selected.removeAt(idx) }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove")
                            }
                        }
                    }
                }

                item {
                    OutlinedTextField(
                        value = outputName,
                        onValueChange = { outputName = it },
                        label = { Text("Output file name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap PDFs to Add (${availableDocs.count { !it.isPasswordProtected }})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            val unlockedDocs = availableDocs.filter { !it.isPasswordProtected }
            if (unlockedDocs.isEmpty()) {
                item {
                    Text(
                        text = "No unlocked PDFs in your library yet. Tap \"Import PDF\" to select files.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
            } else {
                itemsIndexed(unlockedDocs, key = { _, d -> "avail_${d.id}" }) { _, doc ->
                    val isChecked = selected.any { it.id == doc.id }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                if (isChecked) selected.removeAll { it.id == doc.id }
                                else selected.add(doc)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PdfBadgeIcon(size = 38.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${FormatUtils.formatFileSize(doc.sizeBytes)} • ${doc.pageCount} pages",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = {
                                    if (it) selected.add(doc) else selected.removeAll { s -> s.id == doc.id }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = PaperXRed),
                            )
                        }
                    }
                }
            }
        }

        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Button(
                onClick = {
                    val files = selected.map { File(it.filePath) }
                    scope.launch {
                        onSetBusy("Merging ${files.size} PDFs…")
                        val outFile = repository.allocateOutputFile(outputName)
                        val result = PdfBoxProcessor.merge(files, outFile)
                        onSetBusy(null)
                        result.onSuccess { merged ->
                            val entity = repository.registerFile(merged, merged.name, openNow = true)
                            onComplete(
                                OperationFeedback(
                                    title = "PDF Merged!",
                                    summary = "${entity.displayName} • ${entity.pageCount} pages • ${FormatUtils.formatFileSize(entity.sizeBytes)}",
                                    document = entity,
                                ),
                            )
                        }.onFailure { err ->
                            outFile.delete()
                            onPostMessage(err.message ?: "Merge failed.")
                        }
                    }
                },
                enabled = selected.size >= 2,
                colors = ButtonDefaults.buttonColors(containerColor = PaperXRed),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(16.dp)
                    .height(52.dp)
                    .testTag("merge_execute_btn"),
            ) {
                Text("Merge ${selected.size} PDFs")
            }
        }
    }
}
