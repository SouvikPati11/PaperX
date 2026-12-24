package com.paperx.pdfeditor.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.theme.PaperXRed

private data class InfoSection(val heading: String, val body: String)

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val sections = listOf(
        InfoSection(
            "100% Offline by Design",
            "PaperX performs every PDF operation—reading, searching, merging, splitting, compressing, scanning, cropping, rotating, annotating, signing, and password encryption—strictly on your device. PaperX does not request the Android INTERNET permission and cannot transmit your documents anywhere.",
        ),
        InfoSection(
            "Data Collection & Analytics",
            "PaperX collects zero personal information, zero usage telemetry, zero crash reports, and zero advertising identifiers. There are no user accounts, cloud servers, subscriptions, or third-party ad/analytics SDKs included in this app.",
        ),
        InfoSection(
            "Permissions Used",
            "• CAMERA (optional): Requested only when you open Scan to PDF to photograph paper documents. You can decline camera access and still import images using Android's system Photo Picker.\n• Storage: Zero broad storage permissions are declared. PaperX uses Android's zero-permission Storage Access Framework (OpenDocument / CreateDocument) and Photo Picker.",
        ),
        InfoSection(
            "Local Storage, Passwords & Temporary Cache",
            "Imported PDFs, saved handwritten signatures, bookmarks, document metadata (local Room database), and app preferences (DataStore) are stored inside PaperX's sandboxed app-private storage. Passwords entered to lock or unlock PDFs are never saved, logged, or transmitted.\n\nWhen you unlock a password-protected PDF to read or print it, PaperX writes a temporary decrypted copy in its private cache directory (not exposed via FileProvider). That copy is deleted when you close the reader, and any stale copy left after a crash or force-stop is automatically deleted the next time PaperX starts.",
        ),
        InfoSection(
            "Backups & Device Transfer",
            "PaperX explicitly excludes your PDFs, saved signatures, local database, and preferences from Android Cloud Backup and device-to-device transfer. Temporary cache directories are also excluded by Android.",
        ),
        InfoSection(
            "Deleting Your Data",
            "You can delete individual PDFs, remove saved signatures, or clear temporary caches inside PaperX at any time. Uninstalling PaperX or clearing app storage permanently removes all app-private files.",
        ),
    )
    LegalListScaffold(title = "Privacy Policy", effectiveNote = "Last updated: December 2026", sections = sections, onBack = onBack)
}

@Composable
fun DataSafetyScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val sections = listOf(
        InfoSection("Data Collected", "None. PaperX does not collect any user data, files, photos, identifiers, or diagnostics off your device."),
        InfoSection("Data Shared", "None. PaperX has no backend, analytics, or advertising SDKs and does not share data with any third party."),
        InfoSection("Network Access", "Disabled. android.permission.INTERNET is not declared in AndroidManifest.xml."),
        InfoSection("On-Device Storage & Temporary Decryption", "PDFs, signatures, metadata, and preferences remain inside Android's sandboxed app-private storage until you explicitly export or share them. Unlocking a password-protected PDF creates a temporary decrypted cache copy (excluded from FileProvider) that is deleted on reader exit and swept on app startup. PDF password protection uses AES-128 encryption via Apache 2.0 PDFBox-Android."),
        InfoSection("Backups & Device Transfer", "User PDFs, signatures, the local database, and DataStore preferences are excluded from Android Cloud Backup and device-to-device transfer."),
        InfoSection("User Deletion Controls", "Users can delete documents, signatures, and cache inside the app, or clear all data via Android App Settings / uninstall."),
    )
    LegalListScaffold(title = "Data Safety Summary", effectiveNote = "Matches Google Play Console Data Safety Form", sections = sections, onBack = onBack)
}

@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val sections = listOf(
        InfoSection("PDFBox-Android (v2.0.27.0)", "License: Apache License 2.0\nCopyright © Tom Roush & Apache Software Foundation\nProvides offline PDF creation, merging, splitting, text search, image compression, annotations, and encryption."),
        InfoSection("Bouncy Castle (transitive via PDFBox-Android)", "License: Bouncy Castle License (MIT-style)\nProvides AES cryptographic primitives for password-protected PDF documents."),
        InfoSection("AndroidX / Jetpack Compose / Material 3 / Room / DataStore / Navigation", "License: Apache License 2.0\nCopyright © The Android Open Source Project."),
        InfoSection("CameraX (Core, Camera2, Lifecycle, View)", "License: Apache License 2.0\nCopyright © The Android Open Source Project."),
        InfoSection("Coil Compose", "License: Apache License 2.0\nCopyright © Coil Contributors."),
        InfoSection("Kotlin Coroutines", "License: Apache License 2.0\nCopyright © JetBrains s.r.o."),
        InfoSection("Plus Jakarta Sans & Inter Fonts", "License: SIL Open Font License 1.1\nBundled locally inside app resources for offline typography."),
    )
    LegalListScaffold(title = "Open-Source Licenses", effectiveNote = "All dependencies verified permissive", sections = sections, onBack = onBack)
}

@Composable
private fun LegalListScaffold(
    title: String,
    effectiveNote: String,
    sections: List<InfoSection>,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = title, onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = effectiveNote,
                    style = MaterialTheme.typography.labelLarge,
                    color = PaperXRed,
                )
            }
            items(sections) { sec ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = sec.heading,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = sec.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
