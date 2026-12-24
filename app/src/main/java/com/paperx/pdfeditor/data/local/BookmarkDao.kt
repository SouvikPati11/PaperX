package com.paperx.pdfeditor.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.paperx.pdfeditor.data.model.BookmarkEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM pdf_bookmarks WHERE documentId = :docId ORDER BY pageIndex ASC")
    fun getBookmarksForDocument(docId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM pdf_bookmarks WHERE documentId = :docId AND pageIndex = :pageIndex LIMIT 1")
    suspend fun find(docId: Long, pageIndex: Int): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM pdf_bookmarks WHERE documentId = :docId AND pageIndex = :pageIndex")
    suspend fun deleteByPage(docId: Long, pageIndex: Int)

    @Query("DELETE FROM pdf_bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}
