package com.paperx.pdfeditor

import android.app.Application
import com.paperx.pdfeditor.data.local.PaperXDatabase
import com.paperx.pdfeditor.data.prefs.UserPreferencesRepository
import com.paperx.pdfeditor.data.repo.DocumentRepository
import com.paperx.pdfeditor.pdf.ImageFilterPipeline
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    val database: PaperXDatabase by lazy { PaperXDatabase.getInstance(app) }
    val documentRepository: DocumentRepository by lazy {
        DocumentRepository(
            context = app,
            documentDao = database.documentDao(),
            bookmarkDao = database.bookmarkDao(),
            signatureDao = database.signatureDao(),
        )
    }
    val preferencesRepository: UserPreferencesRepository by lazy {
        UserPreferencesRepository(app)
    }
}

class PaperXApp : Application() {
    lateinit var container: AppContainer
        private set

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ImageFilterPipeline.configureDeviceMemoryProfile(applicationContext)
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
        startupScope.launch {
            runCatching { container.documentRepository.cleanupStaleTempFiles(removeAllUnlocked = true) }
        }
    }
}
