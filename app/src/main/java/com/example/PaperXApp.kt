package com.example

import android.app.Application
import com.example.data.local.PaperXDatabase
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.repo.DocumentRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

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

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        container = AppContainer(this)
    }
}
