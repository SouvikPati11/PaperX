package com.paperx.pdfeditor.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import com.paperx.pdfeditor.data.model.SavedSignatureEntity
import com.paperx.pdfeditor.data.prefs.AppThemeMode
import com.paperx.pdfeditor.data.prefs.CompressionLevel
import com.paperx.pdfeditor.data.prefs.PdfPageSize
import com.paperx.pdfeditor.data.prefs.UserPreferences
import com.paperx.pdfeditor.data.prefs.UserPreferencesRepository
import com.paperx.pdfeditor.data.repo.DocumentRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class OperationFeedback(
    val title: String,
    val summary: String,
    val document: PdfDocumentEntity,
)

enum class FileFilterTab(val label: String) {
    ALL("All"),
    RECENT("Recent"),
    FAVORITES("Favorites"),
}

enum class FileSortOrder(val label: String) {
    NEWEST("Newest first"),
    NAME_ASC("Name (A–Z)"),
    SIZE_DESC("Largest first"),
}

class PaperXViewModel(
    val repository: DocumentRepository,
    val prefsRepository: UserPreferencesRepository,
) : ViewModel() {

    val allDocuments: StateFlow<List<PdfDocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDocuments: StateFlow<List<PdfDocumentEntity>> = repository.recentDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteDocuments: StateFlow<List<PdfDocumentEntity>> = repository.favoriteDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val savedSignatures: StateFlow<List<SavedSignatureEntity>> = repository.savedSignatures
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val preferences: StateFlow<UserPreferences> = prefsRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTab = MutableStateFlow(FileFilterTab.ALL)
    val selectedTab: StateFlow<FileFilterTab> = _selectedTab.asStateFlow()

    private val _sortOrder = MutableStateFlow(FileSortOrder.NEWEST)
    val sortOrder: StateFlow<FileSortOrder> = _sortOrder.asStateFlow()

    private val _busyMessage = MutableStateFlow<String?>(null)
    val busyMessage: StateFlow<String?> = _busyMessage.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _operationFeedback = MutableStateFlow<OperationFeedback?>(null)
    val operationFeedback: StateFlow<OperationFeedback?> = _operationFeedback.asStateFlow()

    fun setSearchQuery(query: String) { _searchQuery.value = query }
    fun setSelectedTab(tab: FileFilterTab) { _selectedTab.value = tab }
    fun setSortOrder(order: FileSortOrder) { _sortOrder.value = order }
    fun setBusy(message: String?) { _busyMessage.value = message }
    fun postMessage(message: String) { _snackbarMessage.value = message }
    fun clearMessage() { _snackbarMessage.value = null }
    fun showFeedback(feedback: OperationFeedback) { _operationFeedback.value = feedback }
    fun dismissFeedback() { _operationFeedback.value = null }

    fun importPdf(uri: Uri, onImported: ((PdfDocumentEntity) -> Unit)? = null) {
        viewModelScope.launch {
            setBusy("Importing PDF…")
            val result = repository.importFromUri(uri)
            setBusy(null)
            result.onSuccess { doc ->
                if (onImported != null) {
                    onImported(doc)
                } else {
                    postMessage("Imported ${doc.displayName}")
                }
            }.onFailure { err ->
                postMessage(err.message ?: "Failed to import PDF.")
            }
        }
    }

    fun toggleFavorite(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            runCatching { repository.toggleFavorite(doc) }
                .onFailure { postMessage(it.message ?: "Failed to update favorite.") }
        }
    }

    fun renameDocument(doc: PdfDocumentEntity, newName: String) {
        viewModelScope.launch {
            runCatching { repository.rename(doc, newName) }
                .onSuccess { postMessage("Renamed successfully") }
                .onFailure { postMessage(it.message ?: "Failed to rename document.") }
        }
    }

    fun duplicateDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            setBusy("Duplicating…")
            val result = repository.duplicate(doc)
            setBusy(null)
            result.onSuccess { postMessage("Created copy: ${it.displayName}") }
                .onFailure { postMessage(it.message ?: "Failed to duplicate.") }
        }
    }

    fun deleteDocument(doc: PdfDocumentEntity) {
        viewModelScope.launch {
            runCatching { repository.delete(doc) }
                .onSuccess { postMessage("Deleted ${doc.displayName}") }
                .onFailure { postMessage(it.message ?: "Failed to delete document.") }
        }
    }

    fun deleteSignature(sig: SavedSignatureEntity) {
        viewModelScope.launch {
            runCatching { repository.deleteSignature(sig) }
                .onSuccess { postMessage("Signature removed") }
                .onFailure { postMessage(it.message ?: "Failed to remove signature.") }
        }
    }

    fun saveSignature(name: String, pngFile: File) {
        viewModelScope.launch {
            runCatching { repository.saveSignature(name, pngFile) }
                .onSuccess { postMessage("Signature saved") }
                .onFailure { postMessage(it.message ?: "Failed to save signature.") }
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch {
            runCatching { prefsRepository.setThemeMode(mode) }
                .onFailure { postMessage(it.message ?: "Failed to save theme setting.") }
        }
    }

    fun setDefaultCompression(level: CompressionLevel) {
        viewModelScope.launch {
            runCatching { prefsRepository.setDefaultCompression(level) }
                .onFailure { postMessage(it.message ?: "Failed to save compression setting.") }
        }
    }

    fun setDefaultPageSize(size: PdfPageSize) {
        viewModelScope.launch {
            runCatching { prefsRepository.setDefaultPageSize(size) }
                .onFailure { postMessage(it.message ?: "Failed to save page size setting.") }
        }
    }

    fun setReaderDarkMode(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { prefsRepository.setReaderDarkMode(enabled) }
                .onFailure { postMessage(it.message ?: "Failed to save reader setting.") }
        }
    }

    fun clearCache(onDone: (Long) -> Unit) {
        viewModelScope.launch {
            runCatching { repository.clearCache() }
                .onSuccess { cleared ->
                    onDone(cleared)
                    postMessage("Temporary cache cleared")
                }
                .onFailure { err ->
                    onDone(0L)
                    postMessage(err.message ?: "Failed to clear temporary cache.")
                }
        }
    }

    fun filteredDocuments(
        source: List<PdfDocumentEntity>,
        query: String,
        sort: FileSortOrder,
    ): List<PdfDocumentEntity> {
        val q = query.trim()
        val matched = if (q.isEmpty()) source else source.filter {
            it.displayName.contains(q, ignoreCase = true)
        }
        return when (sort) {
            FileSortOrder.NEWEST -> matched.sortedByDescending { maxOf(it.createdAt, it.lastOpenedAt) }
            FileSortOrder.NAME_ASC -> matched.sortedBy { it.displayName.lowercase() }
            FileSortOrder.SIZE_DESC -> matched.sortedByDescending { it.sizeBytes }
        }
    }

    class Factory(
        private val repository: DocumentRepository,
        private val prefsRepository: UserPreferencesRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PaperXViewModel(repository, prefsRepository) as T
        }
    }
}
