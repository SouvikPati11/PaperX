package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.model.BookmarkEntity
import com.example.data.model.PdfDocumentEntity
import com.example.data.model.SavedSignatureEntity

@Database(
    entities = [
        PdfDocumentEntity::class,
        BookmarkEntity::class,
        SavedSignatureEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class PaperXDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun signatureDao(): SignatureDao

    companion object {
        @Volatile
        private var INSTANCE: PaperXDatabase? = null

        fun getInstance(context: Context): PaperXDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PaperXDatabase::class.java,
                    "paperx_db",
                ).build().also { INSTANCE = it }
            }
        }
    }
}
