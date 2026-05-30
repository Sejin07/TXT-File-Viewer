package com.example.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.Book
import com.example.data.Folder
import com.example.data.LibraryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface FileFilter {
    object All : FileFilter
    object Uncategorized : FileFilter
    data class SelectedFolder(val folder: Folder) : FileFilter
}

enum class ReadingTheme {
    LIGHT, SEPIA, GREEN, NIGHT
}

enum class ReadingMode {
    PAGED, SCROLL
}

class LibraryViewModel(private val repository: LibraryRepository) : ViewModel() {

    // Folders
    val folders: StateFlow<List<Folder>> = repository.allFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Active Category Filter
    private val _currentFilter = MutableStateFlow<FileFilter>(FileFilter.All)
    val currentFilter: StateFlow<FileFilter> = _currentFilter.asStateFlow()

    // Filtered Books List
    @OptIn(ExperimentalCoroutinesApi::class)
    val books: StateFlow<List<Book>> = _currentFilter.flatMapLatest { filter ->
        when (filter) {
            is FileFilter.All -> repository.allBooks
            is FileFilter.Uncategorized -> repository.getUncategorizedBooks()
            is FileFilter.SelectedFolder -> repository.getBooksByFolder(filter.folder.id)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Reading State
    var activeBook by mutableStateOf<Book?>(null)
        private set

    var activeBookContent by mutableStateOf("")
        private set

    // Reader Preferences
    var readingTheme by mutableStateOf(ReadingTheme.LIGHT)
        private set

    var readingMode by mutableStateOf(ReadingMode.PAGED)
        private set

    var readingFontSize by mutableStateOf(18f) // sp
        private set

    var activeBookPage by mutableStateOf(0)
        private set

    val pageSize = 1000 // characters per page

    fun setFilter(filter: FileFilter) {
        _currentFilter.value = filter
    }

    // Folders Actions
    fun createFolder(name: String) {
        viewModelScope.launch {
            if (name.isNotBlank()) {
                repository.insertFolder(name.trim())
            }
        }
    }

    fun deleteFolder(folder: Folder) {
        viewModelScope.launch {
            repository.deleteFolder(folder)
            // Reset filter to All if deleted folder was active
            val current = _currentFilter.value
            if (current is FileFilter.SelectedFolder && current.folder.id == folder.id) {
                _currentFilter.value = FileFilter.All
            }
        }
    }

    // Books Actions
    fun importBook(context: Context, uri: Uri, customTitle: String?, folderId: Int?, onSuccess: () -> Unit = {}, onFailure: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.importBook(context, uri, customTitle, folderId)
            if (result.isSuccess) {
                onSuccess()
            } else {
                onFailure(result.exceptionOrNull()?.message ?: "Import Error")
            }
        }
    }

    suspend fun stageTempFile(context: Context, uri: Uri): java.io.File? {
        val result = repository.stageTempFile(context, uri)
        return result.getOrNull()
    }

    fun importBookFromTemp(context: Context, tempFile: java.io.File, customTitle: String, folderId: Int?, onSuccess: () -> Unit = {}, onFailure: (String) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.importBookFromTempFile(context, tempFile, customTitle, folderId)
            if (result.isSuccess) {
                onSuccess()
            } else {
                onFailure(result.exceptionOrNull()?.message ?: "Import Error")
            }
        }
    }

    fun moveBook(bookId: Int, folderId: Int?) {
        viewModelScope.launch {
            repository.moveBookToFolder(bookId, folderId)
            // If currently viewing active book, update its local instance in VM
            activeBook?.let {
                if (it.id == bookId) {
                    activeBook = it.copy(folderId = folderId)
                }
            }
        }
    }

    fun deleteBook(context: Context, book: Book) {
        viewModelScope.launch {
            if (activeBook?.id == book.id) {
                closeReader()
            }
            repository.deleteBook(context, book)
        }
    }

    // Reader Actions
    fun openBook(context: Context, book: Book) {
        viewModelScope.launch {
            val content = repository.loadBookContent(context, book)
            activeBook = book
            activeBookContent = content
            // Restore last reading position
            val savedCharPos = book.lastReadPosition
            activeBookPage = (savedCharPos / pageSize).coerceIn(0, totalPagesForContent(content) - 1)
        }
    }

    fun closeReader() {
        val book = activeBook
        if (book != null) {
            val charPos = activeBookPage * pageSize
            viewModelScope.launch {
                repository.updateProgress(book.id, charPos)
            }
        }
        activeBook = null
        activeBookContent = ""
        activeBookPage = 0
    }

    fun setPage(pageIndex: Int) {
        val total = totalPagesForContent(activeBookContent)
        val validPage = pageIndex.coerceIn(0, maxOf(0, total - 1))
        activeBookPage = validPage
        
        // Auto-save progress
        saveCurrentProgress()
    }

    fun setPageUi(pageIndex: Int) {
        val total = totalPagesForContent(activeBookContent)
        val validPage = pageIndex.coerceIn(0, maxOf(0, total - 1))
        activeBookPage = validPage
        
        val book = activeBook ?: return
        val charPos = activeBookPage * pageSize
        activeBook = book.copy(lastReadPosition = charPos, lastReadTime = System.currentTimeMillis())
    }

    fun nextPage() {
        val total = totalPagesForContent(activeBookContent)
        if (activeBookPage < total - 1) {
            setPage(activeBookPage + 1)
        }
    }

    fun prevPage() {
        if (activeBookPage > 0) {
            setPage(activeBookPage - 1)
        }
    }

    fun changeReadingTheme(theme: ReadingTheme) {
        readingTheme = theme
    }

    fun changeReadingMode(mode: ReadingMode) {
        readingMode = mode
    }

    fun increaseFontSize() {
        if (readingFontSize < 32f) {
            readingFontSize += 2f
        }
    }

    fun decreaseFontSize() {
        if (readingFontSize > 12f) {
            readingFontSize -= 2f
        }
    }

    fun saveCurrentProgress() {
        val book = activeBook ?: return
        val page = activeBookPage
        viewModelScope.launch {
            val charPos = page * pageSize
            repository.updateProgress(book.id, charPos)
            // Update active book reference with new position to reflect progress immediately in UI list if still matching
            if (activeBook?.id == book.id) {
                activeBook = book.copy(lastReadPosition = charPos, lastReadTime = System.currentTimeMillis())
            }
        }
    }

    fun totalPagesForContent(content: String): Int {
        if (content.isEmpty()) return 1
        val len = content.length
        return (len + pageSize - 1) / pageSize
    }

    fun getCurrentPageText(): String {
        val content = activeBookContent
        if (content.isEmpty()) return ""
        val start = (activeBookPage * pageSize).coerceIn(0, content.length)
        val end = ((activeBookPage + 1) * pageSize).coerceIn(0, content.length)
        return content.substring(start, end)
    }

    fun getProgressPercentage(): Float {
        val book = activeBook ?: return 0f
        if (activeBookContent.isEmpty()) return 0f
        val currentPos = activeBookPage * pageSize
        val total = activeBookContent.length
        return if (total > 0) {
            (currentPos.toFloat() / total.toFloat() * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }
    }
}

class LibraryViewModelFactory(private val repository: LibraryRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(LibraryViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return LibraryViewModel(repository) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
