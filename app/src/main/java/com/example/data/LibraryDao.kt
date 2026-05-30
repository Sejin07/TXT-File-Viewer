package com.example.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface LibraryDao {
    // Folders
    @Query("SELECT * FROM folders ORDER BY name ASC")
    fun getAllFolders(): Flow<List<Folder>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFolder(folder: Folder): Long

    @Delete
    suspend fun deleteFolder(folder: Folder)

    @Query("UPDATE books SET folderId = NULL WHERE folderId = :folderId")
    suspend fun clearFolderIdFromBooks(folderId: Int)

    // Books
    @Query("SELECT * FROM books ORDER BY lastReadTime DESC")
    fun getAllBooks(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE folderId = :folderId ORDER BY lastReadTime DESC")
    fun getBooksByFolder(folderId: Int): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE folderId IS NULL ORDER BY lastReadTime DESC")
    fun getUncategorizedBooks(): Flow<List<Book>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Int): Book?

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun getBookByIdFlow(bookId: Int): Flow<Book?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBook(book: Book): Long

    @Update
    suspend fun updateBook(book: Book)

    @Delete
    suspend fun deleteBook(book: Book)

    @Query("UPDATE books SET lastReadPosition = :position, lastReadTime = :time WHERE id = :bookId")
    suspend fun updateReadingProgress(bookId: Int, position: Int, time: Long = System.currentTimeMillis())

    @Query("UPDATE books SET folderId = :folderId WHERE id = :bookId")
    suspend fun moveBookToFolder(bookId: Int, folderId: Int?)
}
