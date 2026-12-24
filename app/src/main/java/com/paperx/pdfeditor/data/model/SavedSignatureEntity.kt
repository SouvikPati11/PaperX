package com.paperx.pdfeditor.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "saved_signatures")
data class SavedSignatureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val pngPath: String,
    val createdAt: Long = System.currentTimeMillis(),
)
