package com.example.ui

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.model.PdfDocumentEntity
import com.example.data.model.SavedSignatureEntity
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.CompressionLevel
import com.example.data.prefs.PdfPageSize
import com.example.data.prefs.UserPreferences
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repo.DocumentRepository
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
        viewModelScope.launch { repository.toggleFavorite(doc) }
    }

    fun renameDocument(doc: PdfDocumentEntity, newName: String) {
        viewModelScope.launch {
            repository.rename(doc, newName)
            postMessage("Renamed successfully")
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
            repository.delete(doc)
            postMessage("Deleted ${doc.displayName}")
        }
    }

    fun deleteSignature(sig: SavedSignatureEntity) {
        viewModelScope.launch {
            repository.deleteSignature(sig)
            postMessage("Signature removed")
        }
    }

    fun saveSignature(name: String, pngFile: File) {
        viewModelScope.launch {
            repository.saveSignature(name, pngFile)
            postMessage("Signature saved")
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepository.setThemeMode(mode) }
    }

    fun setDefaultCompression(level: CompressionLevel) {
        viewModelScope.launch { prefsRepository.setDefaultCompression(level) }
    }

    fun setDefaultPageSize(size: PdfPageSize) {
        viewModelScope.launch { prefsRepository.setDefaultPageSize(size) }
    }

    fun setReaderDarkMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepository.setReaderDarkMode(enabled) }
    }

    fun clearCache(onDone: (Long) -> Unit) {
        viewModelScope.launch {
            val cleared = repository.clearCache()
            onDone(cleared)
            postMessage("Temporary cache cleared")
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
