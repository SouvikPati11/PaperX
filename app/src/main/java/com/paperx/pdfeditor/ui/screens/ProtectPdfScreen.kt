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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
fun ProtectPdfScreen(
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
    var selectedDoc by remember(preselectedDocId, availableDocs) {
        mutableStateOf(availableDocs.firstOrNull { it.id == preselectedDocId } ?: availableDocs.firstOrNull())
    }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val isUnlockMode = selectedDoc?.isPasswordProtected == true

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = if (isUnlockMode) "Unlock PDF" else "Protect PDF", onBack = onBack)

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
                    Text("Select PDF", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedButton(onClick = onImportPdf, modifier = Modifier.height(48.dp)) { Text("Import") }
                }
            }

            if (availableDocs.isEmpty()) {
                item {
                    Text(
                        "Import a PDF to encrypt it with a password or unlock a protected file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(availableDocs, key = { it.id }) { doc ->
                    val active = selectedDoc?.id == doc.id
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                selectedDoc = doc
                                password = ""
                                confirmPassword = ""
                                errorText = null
                            },
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            PdfBadgeIcon(isLocked = doc.isPasswordProtected, size = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${if (doc.isPasswordProtected) "Password Protected" else "Unlocked"} • ${FormatUtils.formatFileSize(doc.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            RadioButton(
                                selected = active,
                                onClick = { selectedDoc = doc; errorText = null },
                                colors = RadioButtonDefaults.colors(selectedColor = PaperXRed),
                            )
                        }
                    }
                }
            }

            if (selectedDoc != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (isUnlockMode) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = PaperXRed,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (isUnlockMode) "Enter Current Password to Unlock" else "Set AES-128 Encryption Password",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it; errorText = null },
                                label = { Text(if (isUnlockMode) "Current password" else "New password (min 4 chars)") },
                                singleLine = true,
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = "Toggle password visibility",
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("protect_password_input"),
                            )
                            if (!isUnlockMode) {
                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; errorText = null },
                                    label = { Text("Confirm password") },
                                    singleLine = true,
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    modifier = Modifier.fillMaxWidth().testTag("protect_confirm_input"),
                                )
                            }
                            if (errorText != null) {
                                Text(
                                    text = errorText!!,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Text(
                                text = "Passwords are processed strictly on-device and never stored or transmitted. Remember your password—PaperX cannot recover lost passwords.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = {
                    val doc = selectedDoc ?: return@Button
                    if (!isUnlockMode) {
                        if (password.length < 4) {
                            errorText = "Password must be at least 4 characters."
                            return@Button
                        }
                        if (password != confirmPassword) {
                            errorText = "Passwords do not match."
                            return@Button
                        }
                    } else if (password.isEmpty()) {
                        errorText = "Enter the current password."
                        return@Button
                    }
                    scope.launch {
                        onSetBusy(if (isUnlockMode) "Unlocking PDF…" else "Encrypting PDF…")
                        val stem = doc.displayName.removeSuffix(".pdf")
                        val out = repository.allocateOutputFile(
                            if (isUnlockMode) "${stem}_unlocked.pdf" else "${stem}_protected.pdf",
                        )
                        val res = if (isUnlockMode) {
                            PdfBoxProcessor.removePassword(File(doc.filePath), password, out)
                        } else {
                            PdfBoxProcessor.protectWithPassword(File(doc.filePath), password, out)
                        }
                        onSetBusy(null)
                        res.onSuccess { file ->
                            val saved = repository.registerFile(file, file.name, openNow = true)
                            onComplete(
                                OperationFeedback(
                                    title = if (isUnlockMode) "PDF Unlocked!" else "PDF Protected!",
                                    summary = "${saved.displayName} saved safely in My Files.",
                                    document = saved,
                                ),
                            )
                        }.onFailure { err ->
                            out.delete()
                            errorText = err.message ?: if (isUnlockMode) "Incorrect password." else "Encryption failed."
                            onPostMessage(errorText!!)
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
                    .testTag("protect_execute_btn"),
            ) {
                Text(if (isUnlockMode) "Remove Password" else "Protect PDF")
            }
        }
    }
}
