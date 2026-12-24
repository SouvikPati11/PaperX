package com.paperx.pdfeditor.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class CompressionLevel(val label: String, val jpegQuality: Int, val maxDimension: Int, val description: String) {
    LOW("High Quality", 86, 2600, "Minimal quality loss, gentle size reduction"),
    MEDIUM("Balanced", 66, 1800, "Good visual clarity and smaller file size"),
    HIGH("Smaller File", 42, 1200, "Smallest file size, reduces image resolution"),
}

enum class PdfPageSize(val label: String, val widthPt: Float, val heightPt: Float) {
    A4("A4", 595f, 842f),
    LETTER("Letter", 612f, 792f),
    FIT("Fit Image", 0f, 0f),
}

data class UserPreferences(
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    val defaultCompression: CompressionLevel = CompressionLevel.MEDIUM,
    val defaultPageSize: PdfPageSize = PdfPageSize.FIT,
    val readerDarkMode: Boolean = false,
    val privacyAccepted: Boolean = false,
)

private val Context.paperXDataStore: DataStore<Preferences> by preferencesDataStore(name = "paperx_prefs")

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEFAULT_COMPRESSION = stringPreferencesKey("default_compression")
        val DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val READER_DARK_MODE = booleanPreferencesKey("reader_dark_mode")
        val PRIVACY_ACCEPTED = booleanPreferencesKey("privacy_accepted")
    }

    val preferences: Flow<UserPreferences> = context.paperXDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { AppThemeMode.valueOf(it) }.getOrNull() }
                ?: AppThemeMode.LIGHT,
            defaultCompression = prefs[Keys.DEFAULT_COMPRESSION]?.let { runCatching { CompressionLevel.valueOf(it) }.getOrNull() }
                ?: CompressionLevel.MEDIUM,
            defaultPageSize = prefs[Keys.DEFAULT_PAGE_SIZE]?.let { runCatching { PdfPageSize.valueOf(it) }.getOrNull() }
                ?: PdfPageSize.FIT,
            readerDarkMode = prefs[Keys.READER_DARK_MODE] ?: false,
            privacyAccepted = prefs[Keys.PRIVACY_ACCEPTED] ?: false,
        )
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.paperXDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultCompression(level: CompressionLevel) {
        context.paperXDataStore.edit { it[Keys.DEFAULT_COMPRESSION] = level.name }
    }

    suspend fun setDefaultPageSize(size: PdfPageSize) {
        context.paperXDataStore.edit { it[Keys.DEFAULT_PAGE_SIZE] = size.name }
    }

    suspend fun setReaderDarkMode(enabled: Boolean) {
        context.paperXDataStore.edit { it[Keys.READER_DARK_MODE] = enabled }
    }

    suspend fun setPrivacyAccepted(accepted: Boolean) {
        context.paperXDataStore.edit { it[Keys.PRIVACY_ACCEPTED] = accepted }
    }
}
