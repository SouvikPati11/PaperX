package com.paperx.pdfeditor.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paperx.pdfeditor.BuildConfig
import com.paperx.pdfeditor.data.prefs.AppThemeMode
import com.paperx.pdfeditor.data.prefs.CompressionLevel
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.prefs.UserPreferences
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.ui.components.PaperXTopBar
import com.paperx.pdfeditor.ui.theme.PaperXRed
import com.paperx.pdfeditor.util.FormatUtils

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    repository: DocumentRepository,
    signatureCount: Int,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectCompression: (CompressionLevel) -> Unit,
    onSelectPageSize: (PdfPageSize) -> Unit,
    onClearCache: ((Long) -> Unit) -> Unit,
    onOpenSignatures: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDataSafety: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCompressionDialog by remember { mutableStateOf(false) }
    var showPageSizeDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        cacheBytes = repository.computeCacheSizeBytes()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        PaperXTopBar(title = "Settings")

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionLabel("Preferences") }
            item {
                SettingsCard {
                    SettingsRow(Icons.Rounded.Palette, "Appearance", preferences.themeMode.label) {
                        showThemeDialog = true
                    }
                    HorizontalDivider()
                    SettingsRow(Icons.Rounded.Compress, "Default Compression", preferences.defaultCompression.label) {
                        showCompressionDialog = true
                    }
                    HorizontalDivider()
                    SettingsRow(Icons.Rounded.Description, "Default Page Size", preferences.defaultPageSize.label) {
                        showPageSizeDialog = true
                    }
                }
            }

            item { SectionLabel("Tools & Storage") }
            item {
                SettingsCard {
                    SettingsRow(Icons.Rounded.Draw, "Saved Signatures", "$signatureCount saved") {
                        onOpenSignatures()
                    }
                    HorizontalDivider()
                    SettingsRow(
                        Icons.Rounded.CleaningServices,
                        "Clear Temporary Cache",
                        FormatUtils.formatFileSize(cacheBytes),
                    ) {
                        onClearCache { cacheBytes = 0L }
                    }
                }
            }

            item { SectionLabel("Privacy & Compliance") }
            item {
                SettingsCard {
                    SettingsRow(
                        Icons.Rounded.Policy,
                        "Privacy Policy",
                        "100% offline • No data collected",
                        tag = "settings_privacy_row",
                    ) { onOpenPrivacy() }
                    HorizontalDivider()
                    SettingsRow(
                        Icons.Rounded.Shield,
                        "Data Safety Declaration",
                        "Google Play summary",
                        tag = "settings_data_safety_row",
                    ) { onOpenDataSafety() }
                    HorizontalDivider()
                    SettingsRow(
                        Icons.Rounded.Gavel,
                        "Open-Source Licenses",
                        "Apache 2.0 • MIT • BSD",
                        tag = "settings_licenses_row",
                    ) { onOpenLicenses() }
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "PaperX v${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = PaperXRed,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "No Internet permission • No Ads • No Tracking",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showThemeDialog) {
        SingleChoiceDialog(
            title = "Appearance",
            options = AppThemeMode.entries.map { it to it.label },
            selected = preferences.themeMode,
            onDismiss = { showThemeDialog = false },
            onSelect = {
                onSelectTheme(it)
                showThemeDialog = false
            },
        )
    }

    if (showCompressionDialog) {
        SingleChoiceDialog(
            title = "Default Compression",
            options = CompressionLevel.entries.map { it to "${it.label} — ${it.description}" },
            selected = preferences.defaultCompression,
            onDismiss = { showCompressionDialog = false },
            onSelect = {
                onSelectCompression(it)
                showCompressionDialog = false
            },
        )
    }

    if (showPageSizeDialog) {
        SingleChoiceDialog(
            title = "Default Page Size",
            options = PdfPageSize.entries.map { it to it.label },
            selected = preferences.defaultPageSize,
            onDismiss = { showPageSizeDialog = false },
            onSelect = {
                onSelectPageSize(it)
                showPageSizeDialog = false
            },
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        color = PaperXRed,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp),
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String = "settings_${title.lowercase().replace(' ', '_')}",
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PaperXRed)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun <T> SingleChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) },
                            colors = RadioButtonDefaults.colors(selectedColor = PaperXRed),
                        )
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
