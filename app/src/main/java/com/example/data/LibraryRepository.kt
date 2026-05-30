package com.example.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.UUID

class LibraryRepository(private val dao: LibraryDao) {

    val allFolders: Flow<List<Folder>> = dao.getAllFolders()
    val allBooks: Flow<List<Book>> = dao.getAllBooks()

    fun getBooksByFolder(folderId: Int): Flow<List<Book>> = dao.getBooksByFolder(folderId)
    fun getUncategorizedBooks(): Flow<List<Book>> = dao.getUncategorizedBooks()
    fun getBookByIdFlow(bookId: Int): Flow<Book?> = dao.getBookByIdFlow(bookId)

    suspend fun insertFolder(name: String) = withContext(Dispatchers.IO) {
        dao.insertFolder(Folder(name = name))
    }

    suspend fun deleteFolder(folder: Folder) = withContext(Dispatchers.IO) {
        // Clear folderId from associated books first
        dao.clearFolderIdFromBooks(folder.id)
        dao.deleteFolder(folder)
    }

    suspend fun importBook(context: Context, uri: Uri, customTitle: String?, folderId: Int?): Result<Book> = withContext(Dispatchers.IO) {
        try {
            val contentResolver = context.contentResolver
            val title = customTitle ?: getFileNameFromUri(context, uri) ?: "Untitled.txt"
            
            val booksDir = File(context.filesDir, "library_books")
            if (!booksDir.exists()) {
                booksDir.mkdirs()
            }

            val uniqueFileName = "book_${UUID.randomUUID()}.txt"
            val targetFile = File(booksDir, uniqueFileName)

            var fileSize = 0L
            contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(targetFile).use { outputStream ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        outputStream.write(buffer, 0, bytesRead)
                        fileSize += bytesRead
                    }
                }
            }

            var charCount = 0
            if (targetFile.exists()) {
                val text = readTextWithFallback(targetFile)
                charCount = text.length
            } else {
                return@withContext Result.failure(Exception("Failed to copy file to internal storage"))
            }

            val newBook = Book(
                title = title,
                fileName = uniqueFileName,
                folderId = folderId,
                fileSize = fileSize,
                charCount = charCount
            )
            val insertedId = dao.insertBook(newBook)
            val savedBook = newBook.copy(id = insertedId.toInt())

            Result.success(savedBook)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    suspend fun loadBookContent(context: Context, book: Book): String = withContext(Dispatchers.IO) {
        try {
            val booksDir = File(context.filesDir, "library_books")
            val targetFile = File(booksDir, book.fileName)
            if (targetFile.exists()) {
                readTextWithFallback(targetFile)
            } else {
                ""
            }
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }

    suspend fun updateProgress(bookId: Int, position: Int) = withContext(Dispatchers.IO) {
        dao.updateReadingProgress(bookId, position)
    }

    suspend fun moveBookToFolder(bookId: Int, folderId: Int?) = withContext(Dispatchers.IO) {
        dao.moveBookToFolder(bookId, folderId)
    }

    suspend fun deleteBook(context: Context, book: Book) = withContext(Dispatchers.IO) {
        try {
            val booksDir = File(context.filesDir, "library_books")
            val targetFile = File(booksDir, book.fileName)
            if (targetFile.exists()) {
                targetFile.delete()
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        dao.deleteBook(book)
    }

    private fun getFileNameFromUri(context: Context, uri: Uri): String? {
        var name: String? = null
        if (uri.scheme == "content") {
            val cursor = context.contentResolver.query(uri, null, null, null, null)
            cursor?.use {
                if (it.moveToFirst()) {
                    val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index != -1) {
                        name = it.getString(index)
                    }
                }
            }
        }
        if (name == null) {
            name = uri.path
            val cut = name?.lastIndexOf('/') ?: -1
            if (cut != -1) {
                name = name?.substring(cut + 1)
            }
        }
        return name
    }

    suspend fun stageTempFile(context: Context, uri: Uri): Result<File> = withContext(Dispatchers.IO) {
        try {
            val cacheDir = context.cacheDir
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }
            val tempFile = File.createTempFile("import_", ".txt", cacheDir)
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                FileOutputStream(tempFile).use { outputStream ->
                    val buffer = ByteArray(8192)
                    var bytesRead: Int
                    while (inputStream.read(buffer).also { bytesRead = it } != -1) {
                        outputStream.write(buffer, 0, bytesRead)
                    }
                }
            }
            Result.success(tempFile)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    suspend fun importBookFromTempFile(context: Context, tempFile: File, customTitle: String, folderId: Int?): Result<Book> = withContext(Dispatchers.IO) {
        try {
            val booksDir = File(context.filesDir, "library_books")
            if (!booksDir.exists()) {
                booksDir.mkdirs()
            }

            val uniqueFileName = "book_${UUID.randomUUID()}.txt"
            val targetFile = File(booksDir, uniqueFileName)

            val fileSize = tempFile.length()
            if (tempFile.renameTo(targetFile)) {
                // Succeeded rename
            } else {
                // Fallback to copy bytes
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }

            var charCount = 0
            if (targetFile.exists()) {
                val text = readTextWithFallback(targetFile)
                charCount = text.length
            } else {
                return@withContext Result.failure(Exception("Failed to copy file to internal storage"))
            }

            val newBook = Book(
                title = customTitle,
                fileName = uniqueFileName,
                folderId = folderId,
                fileSize = fileSize,
                charCount = charCount
            )
            val insertedId = dao.insertBook(newBook)
            val savedBook = newBook.copy(id = insertedId.toInt())

            Result.success(savedBook)
        } catch (e: Exception) {
            e.printStackTrace()
            Result.failure(e)
        }
    }

    private fun readTextWithFallback(file: File): String {
        return try {
            val bytes = file.readBytes()
            // Try decoding with strict UTF-8 first
            try {
                val decoder = Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                val charBuffer = decoder.decode(ByteBuffer.wrap(bytes))
                charBuffer.toString()
            } catch (e: Exception) {
                // Succeeded reading bytes but UTF-8 strict decoding failed -> Try EUC-KR (MS949)
                try {
                    val eucKrCharset = Charset.forName("EUC-KR")
                    val decoder = eucKrCharset.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPLACE)
                        .onUnmappableCharacter(CodingErrorAction.REPLACE)
                    val charBuffer = decoder.decode(ByteBuffer.wrap(bytes))
                    charBuffer.toString()
                } catch (e2: Exception) {
                    // Fallback to standard lenient UTF-8
                    file.readText()
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            ""
        }
    }
}
