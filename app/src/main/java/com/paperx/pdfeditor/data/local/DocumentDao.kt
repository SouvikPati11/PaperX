package com.paperx.pdfeditor.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.paperx.pdfeditor.data.model.PdfDocumentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DocumentDao {
    @Query("SELECT * FROM pdf_documents ORDER BY createdAt DESC")
    fun getAllDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC")
    fun getRecentDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE isFavorite = 1 ORDER BY createdAt DESC")
    fun getFavoriteDocuments(): Flow<List<PdfDocumentEntity>>

    @Query("SELECT * FROM pdf_documents WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PdfDocumentEntity?

    @Query("SELECT * FROM pdf_documents WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<PdfDocumentEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(doc: PdfDocumentEntity): Long

    @Update
    suspend fun update(doc: PdfDocumentEntity)

    @Delete
    suspend fun delete(doc: PdfDocumentEntity)

    @Query("UPDATE pdf_documents SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE pdf_documents SET lastOpenedAt = :timestamp WHERE id = :id")
    suspend fun markOpened(id: Long, timestamp: Long)

    @Query("UPDATE pdf_documents SET displayName = :newName WHERE id = :id")
    suspend fun rename(id: Long, newName: String)

    @Query("SELECT COUNT(*) FROM pdf_documents")
    suspend fun count(): Int
}
