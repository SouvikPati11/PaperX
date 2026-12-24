package com.paperx.pdfeditor.ui.screens

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.PdfBoxProcessor
import com.paperx.pdfeditor.ui.components.PaperXEmptyState
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.theme.InkBlack
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.ui.theme.PaperXWhite
import com.paperx.pdfeditor.util.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SignaturesScreen(
    signatures: List<SavedSignatureEntity>,
    repository: DocumentRepository,
    onDeleteSignature: (SavedSignatureEntity) -> Unit,
    onPostMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var showPad by remember { mutableStateOf(false) }

    Scaffold(
        topBar = { PaperXTopBar(title = "Saved Signatures", onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showPad = true },
                containerColor = PaperXRed,
                contentColor = PaperXWhite,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Create signature")
            }
        },
    ) { innerPadding ->
        if (signatures.isEmpty()) {
            PaperXEmptyState(
                icon = Icons.Rounded.Draw,
                title = "No saved signatures",
                subtitle = "Create a handwritten signature once and stamp it cleanly onto any PDF offline.",
                primaryButtonLabel = "Create Signature",
                onPrimaryClick = { showPad = true },
                modifier = Modifier.padding(innerPadding),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(signatures, key = { it.id }) { sig ->
                    val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = sig.pngPath) {
                        value = withContext(Dispatchers.IO) {
                            runCatching { BitmapFactory.decodeFile(sig.pngPath) }.getOrNull()
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = Color.White,
                                modifier = Modifier.width(120.dp).height(56.dp),
                            ) {
                                val previewBmp = bmp
                                if (previewBmp != null) {
                                    Image(previewBmp.asImageBitmap(), contentDescription = sig.name, contentScale = ContentScale.Fit, modifier = Modifier.padding(4.dp))
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sig.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    FormatUtils.formatTimestamp(sig.createdAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onDeleteSignature(sig) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete signature", tint = PaperXRed)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPad) {
        SignatureStudioDialog(
            savedSignatures = emptyList(),
            onDismiss = { showPad = false },
            onSelectSaved = {},
            onSaveNew = { name, strokes, colorArgb, strokeWidthPx ->
                showPad = false
                scope.launch {
                    val file = File(repository.signaturesDir, "sig_${System.currentTimeMillis()}.png")
                    val saveRes = withContext(Dispatchers.IO) {
                        runCatching {
                            val bmp = renderHighResSignatureBitmap(
                                strokes = strokes,
                                colorArgb = colorArgb,
                                strokeWidthPx = strokeWidthPx,
                            )
                            try {
                                PdfBoxProcessor.writeBitmapAsPng(bmp, file)
                            } finally {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                            repository.saveSignature(name, file)
                        }
                    }
                    saveRes.onSuccess {
                        onPostMessage("Saved signature \"$name\"")
                    }.onFailure { err ->
                        runCatching { file.delete() }
                        onPostMessage(err.message ?: "Failed to save signature.")
                    }
                }
            },
        )
    }
}
