package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "books",
    indices = [Index(value = ["folderId"])]
)
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val title: String,
    val fileName: String, // local file name under filesDir/library_books/
    val folderId: Int?, // if null, it belongs to "Uncategorized"
    val fileSize: Long,
    val charCount: Int,
    val lastReadPosition: Int = 0, // last character position read
    val lastReadTime: Long = System.currentTimeMillis()
) {
    val progressPercentage: Float
        get() = if (charCount > 0) {
            (lastReadPosition.toFloat() / charCount.toFloat() * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }
}
