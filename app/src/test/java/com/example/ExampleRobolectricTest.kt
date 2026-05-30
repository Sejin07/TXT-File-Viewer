package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.Book
import com.example.data.Folder
import com.example.data.LibraryRepository
import com.example.ui.LibraryViewModel
import com.example.ui.ReadingTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  private lateinit var db: AppDatabase
  private lateinit var repository: LibraryRepository
  private lateinit var viewModel: LibraryViewModel
  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    db = androidx.room.Room.inMemoryDatabaseBuilder(
        context,
        AppDatabase::class.java
    )
    .allowMainThreadQueries()
    .setQueryExecutor { it.run() }
    .setTransactionExecutor { it.run() }
    .build()
    repository = LibraryRepository(db.libraryDao())
    viewModel = LibraryViewModel(repository)
  }

  @After
  fun tearDown() {
    db.close()
  }

  @Test
  fun read_string_from_context() {
    val appName = context.getString(R.string.app_name)
    assertEquals("텍스트 도서관", appName)
  }

  @Test
  fun launch_main_activity() {
    val controller = Robolectric.buildActivity(MainActivity::class.java)
    val activity = controller.setup().get()
    assertNotNull(activity)
  }

  @Test
  fun test_folder_and_book_operations() = runTest {
    // Start background collectors so our shareIn/stateIn flows remain warm and get database updates triggered on database threads
    val foldersJob = launch {
        viewModel.folders.collect {}
    }
    val booksJob = launch {
        viewModel.books.collect {}
    }

    try {
        // 1. Initially lists are empty
        var currentFolders = viewModel.folders.value
        var currentBooks = viewModel.books.value
        assertTrue(currentFolders.isEmpty())
        assertTrue(currentBooks.isEmpty())

        // 2. Create folders
        viewModel.createFolder("Novels")
        viewModel.createFolder("Studies")

        // Robolectric runs on single thread. Let's wait/yield to make sure DB insert completes
        var attempts = 0
        while (viewModel.folders.value.size < 2 && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }
        
        currentFolders = viewModel.folders.value
        assertEquals(2, currentFolders.size)
        val firstFolder = currentFolders.find { it.name == "Novels" }
        assertNotNull(firstFolder)

        // 3. Stage and Import a mock file
        val testFile = File(context.cacheDir, "test_book.txt")
        testFile.writeText("Line 1 from book.\nLine 2 text content is long enough to fill the pages. Let's make it some longer characters to cover more than one page. " + "a".repeat(1200))
        
        val importRes = repository.importBookFromTempFile(
            context = context,
            tempFile = testFile,
            customTitle = "The Great Gatts",
            folderId = firstFolder!!.id
        )
        assertTrue("Import failed: ${importRes.exceptionOrNull()?.message}", importRes.isSuccess)

        attempts = 0
        while (viewModel.books.value.isEmpty() && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }

        currentBooks = viewModel.books.value
        assertEquals(1, currentBooks.size)
        val book = currentBooks[0]
        assertEquals("The Great Gatts", book.title)
        assertEquals(firstFolder.id, book.folderId)
        assertTrue(book.charCount > 1200)

        // 4. Open Book and reader flow
        viewModel.openBook(context, book)
        
        // wait for book to load flow
        attempts = 0
        while (viewModel.activeBook == null && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }

        assertNotNull(viewModel.activeBook)
        assertEquals("The Great Gatts", viewModel.activeBook?.title)
        assertTrue(viewModel.activeBookContent.isNotEmpty())

        // Test paging
        val totalPages = viewModel.totalPagesForContent(viewModel.activeBookContent)
        assertTrue("Total pages should be at least 2", totalPages >= 2)
        assertEquals(0, viewModel.activeBookPage)

        // Next page
        viewModel.nextPage()
        assertEquals(1, viewModel.activeBookPage)

        // Check reading theme change
        viewModel.changeReadingTheme(ReadingTheme.SEPIA)
        assertEquals(ReadingTheme.SEPIA, viewModel.readingTheme)

        // Check font sizing limits
        while (viewModel.readingFontSize < 32f) {
            viewModel.increaseFontSize()
        }
        viewModel.increaseFontSize() // should cap at 32f
        assertEquals(32f, viewModel.readingFontSize)

        while (viewModel.readingFontSize > 12f) {
            viewModel.decreaseFontSize()
        }
        viewModel.decreaseFontSize() // should cap at 12f
        assertEquals(12f, viewModel.readingFontSize)

        // Move to next page and check saving
        viewModel.setPage(1)
        assertEquals(1, viewModel.activeBookPage)
        viewModel.saveCurrentProgress()

        // Delete folder - books in folder should be uncategorized (folderId = null)
        repository.deleteFolder(firstFolder)
        attempts = 0
        while (viewModel.folders.value.size > 1 && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }
        assertEquals(1, viewModel.folders.value.size)

        attempts = 0
        while (viewModel.books.value.isNotEmpty() && viewModel.books.value[0].folderId != null && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }
        assertEquals(null, viewModel.books.value[0].folderId)

        // Delete Book
        viewModel.deleteBook(context, viewModel.books.value[0])
        attempts = 0
        while (viewModel.books.value.isNotEmpty() && attempts < 20) {
            attempts++
            ShadowLooper.idleMainLooper()
            kotlinx.coroutines.delay(100)
        }
        assertTrue(viewModel.books.value.isEmpty())
        assertNull(viewModel.activeBook)
    } finally {
        foldersJob.cancel()
        booksJob.cancel()
    }
  }
}


