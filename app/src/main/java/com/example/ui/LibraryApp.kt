package com.example.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import androidx.compose.animation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.Book
import com.example.data.Folder
import java.text.SimpleDateFormat
import java.util.*

// Reader specific color presets for comfort
private val ReaderBgLight = Color(0xFFFBFBFD)
private val ReaderTextLight = Color(0xFF262626)

private val ReaderBgSepia = Color(0xFFFAF1DF)
private val ReaderTextSepia = Color(0xFF5E4534)

private val ReaderBgGreen = Color(0xFFE4EFE3)
private val ReaderTextGreen = Color(0xFF1E381A)

private val ReaderBgNight = Color(0xFF151515)
private val ReaderTextNight = Color(0xFFE0E0E0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryApp(viewModel: LibraryViewModel, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val books by viewModel.books.collectAsStateWithLifecycle()
    val activeFilter by viewModel.currentFilter.collectAsStateWithLifecycle()

    val activeBook = viewModel.activeBook

    var showAddFolderDialog by remember { mutableStateOf(false) }
    var folderNameInput by remember { mutableStateOf("") }

    val coroutineScope = rememberCoroutineScope()
    var stagedTempFile by remember { mutableStateOf<java.io.File?>(null) }

    var showImportBookDialog by remember { mutableStateOf(false) }
    var importTitleInput by remember { mutableStateOf("") }
    var importFolderIdSelect by remember { mutableStateOf<Int?>(null) }
    var selectedFileUri by remember { mutableStateOf<android.net.Uri?>(null) }

    var showMoveBookDialog by remember { mutableStateOf<Book?>(null) }
    var isSystemInDarkTheme = false // Controlled via state inside reader/App

    // File Picker Launcher
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            selectedFileUri = uri
            Toast.makeText(context, "파일 분석 중...", Toast.LENGTH_SHORT).show()
            // Extract file name as default title
            try {
                var displayName: String? = null
                if (uri.scheme == "content") {
                    val cursor = context.contentResolver.query(uri, null, null, null, null)
                    cursor?.use {
                        if (it.moveToFirst()) {
                            val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (index != -1) displayName = it.getString(index)
                        }
                    }
                }
                if (displayName == null) {
                    displayName = uri.path?.substringAfterLast('/') ?: "book.txt"
                }
                val dotIdx = displayName.lastIndexOf('.')
                importTitleInput = if (dotIdx != -1) displayName.substring(0, dotIdx) else displayName
            } catch (e: Exception) {
                importTitleInput = "새 서적"
            }
            
            // Stage template file immediately while we have active permission
            coroutineScope.launch {
                val tempFile = viewModel.stageTempFile(context, uri)
                if (tempFile != null) {
                    stagedTempFile = tempFile
                    showImportBookDialog = true
                } else {
                    Toast.makeText(context, "파일 불러오기 실패", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Screen switching: If there is an active book, overlay the focused full-screen viewer
            if (activeBook != null) {
                ReaderScreen(
                    viewModel = viewModel,
                    book = activeBook,
                    onBack = { viewModel.closeReader() }
                )
            } else {
                LibraryDashboard(
                    folders = folders,
                    books = books,
                    activeFilter = activeFilter,
                    onFilterChange = { viewModel.setFilter(it) },
                    onAddFolderClick = { showAddFolderDialog = true },
                    onDeleteFolderClick = { viewModel.deleteFolder(it) },
                    onImportBookClick = {
                        // Launch document selection
                        filePickerLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream", "*/*"))
                    },
                    onMoveBookClick = { showMoveBookDialog = it },
                    onDeleteBookClick = { viewModel.deleteBook(context, it) },
                    onBookClick = { viewModel.openBook(context, it) }
                )
            }

            // Dialogs
            if (showAddFolderDialog) {
                AlertDialog(
                    onDismissRequest = {
                        showAddFolderDialog = false
                        folderNameInput = ""
                    },
                    title = { Text("새 폴더 추가", fontWeight = FontWeight.Bold) },
                    text = {
                        OutlinedTextField(
                            value = folderNameInput,
                            onValueChange = { folderNameInput = it },
                            label = { Text("폴더 이름") },
                            placeholder = { Text("예: 소설, 기술 서적") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("folder_name_input")
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (folderNameInput.isNotBlank()) {
                                    viewModel.createFolder(folderNameInput)
                                    Toast.makeText(context, "폴더가 생성되었습니다.", Toast.LENGTH_SHORT).show()
                                    showAddFolderDialog = false
                                    folderNameInput = ""
                                } else {
                                    Toast.makeText(context, "폴더 이름을 입력해주세요.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("folder_confirm_button")
                        ) {
                            Text("생성")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showAddFolderDialog = false
                                folderNameInput = ""
                            },
                            modifier = Modifier.testTag("folder_dismiss_button")
                        ) {
                            Text("취소")
                        }
                    }
                )
            }

            if (showImportBookDialog && stagedTempFile != null) {
                AlertDialog(
                    onDismissRequest = {
                        showImportBookDialog = false
                        importTitleInput = ""
                        selectedFileUri = null
                        stagedTempFile?.delete()
                        stagedTempFile = null
                    },
                    title = { Text("도서 추가", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "선택한 txt 파일을 도서관에 등록합니다. 도서명과 저장 카테고리를 설정해주세요.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            OutlinedTextField(
                                value = importTitleInput,
                                onValueChange = { importTitleInput = it },
                                label = { Text("도서 제목") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("import_title_input")
                            )

                            Text(
                                text = "분류 폴더 선택",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )

                            // Folder drop-down selector
                            var expanded by remember { mutableStateOf(false) }
                            val activeFolderText = if (importFolderIdSelect == null) {
                                "미분류 (기본)"
                            } else {
                                folders.find { it.id == importFolderIdSelect }?.name ?: "미분류 (기본)"
                            }

                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { expanded = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("folder_picker_trigger")
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(activeFolderText)
                                        Icon(Icons.Default.ArrowDropDown, contentDescription = "폴더 리스트 열기")
                                    }
                                }

                                DropdownMenu(
                                    expanded = expanded,
                                    onDismissRequest = { expanded = false },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("미분류 (기본)") },
                                        onClick = {
                                            importFolderIdSelect = null
                                            expanded = false
                                        },
                                        modifier = Modifier.testTag("import_folder_uncategorized")
                                    )
                                    folders.forEach { folder ->
                                        DropdownMenuItem(
                                            text = { Text(folder.name) },
                                            onClick = {
                                                importFolderIdSelect = folder.id
                                                expanded = false
                                            },
                                            modifier = Modifier.testTag("import_folder_${folder.id}")
                                        )
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                val tempFile = stagedTempFile
                                if (tempFile != null) {
                                    val finalTitle = if (importTitleInput.isNotBlank()) importTitleInput else "무제 도서"
                                    viewModel.importBookFromTemp(
                                        context = context,
                                        tempFile = tempFile,
                                        customTitle = finalTitle,
                                        folderId = importFolderIdSelect,
                                        onSuccess = {
                                            Toast.makeText(context, "'$finalTitle' 도서가 라이브러리에 등록되었습니다.", Toast.LENGTH_LONG).show()
                                            showImportBookDialog = false
                                            importTitleInput = ""
                                            importFolderIdSelect = null
                                            selectedFileUri = null
                                            stagedTempFile = null
                                        },
                                        onFailure = { err ->
                                            Toast.makeText(context, "가져오기 실패: $err", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            },
                            modifier = Modifier.testTag("import_confirm_button")
                        ) {
                            Text("도서관에 등록")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                showImportBookDialog = false
                                importTitleInput = ""
                                selectedFileUri = null
                                stagedTempFile?.delete()
                                stagedTempFile = null
                            },
                            modifier = Modifier.testTag("import_dismiss_button")
                        ) {
                            Text("취소")
                        }
                    }
                )
            }

            if (showMoveBookDialog != null) {
                val book = showMoveBookDialog!!
                AlertDialog(
                    onDismissRequest = { showMoveBookDialog = null },
                    title = { Text("폴더 이동 및 정리", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "'${book.title}' 파일을 이동할 폴더를 선택하세요.",
                                style = MaterialTheme.typography.bodyMedium
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            // List of all folders and Uncategorized
                            Surface(
                                border = ButtonDefaults.outlinedButtonBorder(enabled = true),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                LazyColumn(modifier = Modifier.heightIn(max = 240.dp)) {
                                    item {
                                        ListItem(
                                            headlineContent = { Text("미분류 (기본)", fontWeight = FontWeight.SemiBold) },
                                            leadingContent = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.outline) },
                                            modifier = Modifier
                                                .clickable {
                                                    viewModel.moveBook(book.id, null)
                                                    Toast.makeText(context, "미분류로 이동되었습니다.", Toast.LENGTH_SHORT).show()
                                                    showMoveBookDialog = null
                                                }
                                                .testTag("move_to_uncategorized")
                                        )
                                        HorizontalDivider()
                                    }

                                    items(folders) { folder ->
                                        ListItem(
                                            headlineContent = { Text(folder.name) },
                                            leadingContent = { Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                            trailingContent = {
                                                if (book.folderId == folder.id) {
                                                    Icon(Icons.Default.Check, contentDescription = "현재 폴더", tint = MaterialTheme.colorScheme.secondary)
                                                }
                                            },
                                            modifier = Modifier
                                                .clickable {
                                                    viewModel.moveBook(book.id, folder.id)
                                                    Toast.makeText(context, "'${folder.name}' 폴더로 이동되었습니다.", Toast.LENGTH_SHORT).show()
                                                    showMoveBookDialog = null
                                                }
                                                .testTag("move_to_folder_${folder.id}")
                                        )
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = {
                        TextButton(
                            onClick = { showMoveBookDialog = null },
                            modifier = Modifier.testTag("move_close_button")
                        ) {
                            Text("닫기")
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun RecentlyReadSection(
    book: Book,
    onBookClick: (Book) -> Unit
) {
    val pageSize = 1000
    val currentPage = (book.lastReadPosition / pageSize) + 1
    val totalPages = if (book.charCount > 0) {
        (book.charCount + pageSize - 1) / pageSize
    } else {
        1
    }
    val formattedProgress = String.format(Locale.getDefault(), "%.1f%%", book.progressPercentage)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Text(
                text = "최근 읽은 문서",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "자동 저장됨",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onBookClick(book) }
                .testTag("recently_read_card"),
            shape = RoundedCornerShape(24.dp), // rounded-3xl from design
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Book cover/spine illustration matching purple #381E72 from specifications
                Box(
                    modifier = Modifier
                        .size(56.dp, 72.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF381E72)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "📄",
                        fontSize = 28.sp
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "텍스트 파일 | ${(book.fileSize / 1024)} KB",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    LinearProgressIndicator(
                        progress = { book.progressPercentage / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.outline
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$formattedProgress 읽음",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                        )
                        Text(
                            text = "${currentPage.coerceAtMost(totalPages)} / $totalPages 페이지",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryDashboard(
    folders: List<Folder>,
    books: List<Book>,
    activeFilter: FileFilter,
    onFilterChange: (FileFilter) -> Unit,
    onAddFolderClick: () -> Unit,
    onDeleteFolderClick: (Folder) -> Unit,
    onImportBookClick: () -> Unit,
    onMoveBookClick: (Book) -> Unit,
    onDeleteBookClick: (Book) -> Unit,
    onBookClick: (Book) -> Unit
) {
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize()) {
        // App header with stylized library theme banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            Color.Transparent
                        )
                    )
                )
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Text(
                        text = "스마트 텍스트 도서관",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "언제 어디서나 편리한 텍스트 뷰어 & 책장 정리",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = "도서관 아이콘",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        // Folder Chips scrolling row
        Text(
            text = "분류 책장",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.primary
        )

        ScrollableTabRow(
            selectedTabIndex = when (activeFilter) {
                is FileFilter.All -> 0
                is FileFilter.Uncategorized -> 1
                is FileFilter.SelectedFolder -> {
                    val idx = folders.indexOf(activeFilter.folder)
                    if (idx != -1) idx + 2 else 0
                }
            },
            edgePadding = 20.dp,
            divider = {},
            indicator = {},
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
                .testTag("folder_tab_row")
        ) {
            // All filter chip
            Tab(
                selected = activeFilter is FileFilter.All,
                onClick = { onFilterChange(FileFilter.All) },
                modifier = Modifier.padding(bottom = 6.dp).testTag("filter_all")
            ) {
                FilterChip(
                    selected = activeFilter is FileFilter.All,
                    onClick = { onFilterChange(FileFilter.All) },
                    label = { Text("전체 도서") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Uncategorized filter chip
            Tab(
                selected = activeFilter is FileFilter.Uncategorized,
                onClick = { onFilterChange(FileFilter.Uncategorized) },
                modifier = Modifier.padding(bottom = 6.dp).testTag("filter_uncategorized")
            ) {
                FilterChip(
                    selected = activeFilter is FileFilter.Uncategorized,
                    onClick = { onFilterChange(FileFilter.Uncategorized) },
                    label = { Text("미분류") },
                    leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // User-created folder chips
            folders.forEach { folder ->
                val isSelected = activeFilter is FileFilter.SelectedFolder && activeFilter.folder.id == folder.id
                Tab(
                    selected = isSelected,
                    onClick = { onFilterChange(FileFilter.SelectedFolder(folder)) },
                    modifier = Modifier.padding(bottom = 6.dp).testTag("filter_folder_${folder.id}")
                ) {
                    var showFolderMenu by remember { mutableStateOf(false) }

                    Box {
                        FilterChip(
                            selected = isSelected,
                            onClick = { onFilterChange(FileFilter.SelectedFolder(folder)) },
                            label = { Text(folder.name) },
                            leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            trailingIcon = {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "폴더 삭제",
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clickable { showFolderMenu = true }
                                )
                            },
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        // Dropdown for folder deletion/rename
                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("책장(폴더) 삭제") },
                                onClick = {
                                    showFolderMenu = false
                                    onDeleteFolderClick(folder)
                                    Toast.makeText(context, "'${folder.name}' 책장이 삭제되었습니다. (도서는 보존)", Toast.LENGTH_SHORT).show()
                                },
                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                modifier = Modifier.testTag("delete_folder_opt_${folder.id}")
                            )
                        }
                    }
                }
            }

            // Add Folder button chip
            Tab(
                selected = false,
                onClick = onAddFolderClick,
                modifier = Modifier.padding(bottom = 6.dp).testTag("add_folder_tab")
            ) {
                AssistChip(
                    onClick = onAddFolderClick,
                    label = { Text("폴더 추가", color = MaterialTheme.colorScheme.primary) },
                    leadingIcon = { Icon(Icons.Default.Add, contentDescription = "추가", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }

        // Elegant Dark: Recently Read Section (only when All filter is active and books exist)
        val recentlyReadBook = if (activeFilter is FileFilter.All) books.firstOrNull() else null
        if (recentlyReadBook != null) {
            RecentlyReadSection(book = recentlyReadBook, onBookClick = onBookClick)
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Section header for files listing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val countText = "총 ${books.size}권"
            Text(
                text = "도서 리스트",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = countText,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }

        // Books list/grid content layout
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (books.isEmpty()) {
                // Symmetrical beautiful Empty State
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.MenuBook,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(36.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "여기가 비어 있습니다",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    Text(
                        text = if (activeFilter is FileFilter.SelectedFolder) {
                            "'${activeFilter.folder.name}' 책장에 등록된 txt 도서가 없습니다. 도서를 이동시키거나 우측 하단의 [+] 버튼으로 도서를 가져오십시오."
                        } else {
                            "도서관에 책 정보가 없습니다.\n우측 하단의 [+] 버튼을 눌러 모바일 디바이스에 들어있는 .txt 도서 파일을 읽어보세요."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                }
            } else {
                // Interactive Card list
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 160.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 80.dp, top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(books, key = { it.id }) { book ->
                        BookShelfCard(
                            book = book,
                            onBookClick = onBookClick,
                            onMoveBookClick = onMoveBookClick,
                            onDeleteBookClick = onDeleteBookClick
                        )
                    }
                }
            }

            // Beautiful FAB to select and import text file
            FloatingActionButton(
                onClick = onImportBookClick,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("import_book_fab")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "도서 가져오기")
                    Text("도서 추가", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
fun BookShelfCard(
    book: Book,
    onBookClick: (Book) -> Unit,
    onMoveBookClick: (Book) -> Unit,
    onDeleteBookClick: (Book) -> Unit
) {
    var expandedMenu by remember { mutableStateOf(false) }
    val formattedProgress = String.format(Locale.getDefault(), "%.1f%%", book.progressPercentage)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(190.dp)
            .testTag("book_card_${book.id}")
            .clickable { onBookClick(book) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Card Top with Book Spine Illustration/Metadata
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Book graphical aesthetic spine
                Box(
                    modifier = Modifier
                        .size(36.dp, 48.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primaryContainer
                                )
                            )
                        )
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Book,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Dropdown Options Menu
                Box {
                    IconButton(
                        onClick = { expandedMenu = true },
                        modifier = Modifier
                            .size(24.dp)
                            .testTag("book_menu_trigger_${book.id}")
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = "도서 세부 메뉴",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = expandedMenu,
                        onDismissRequest = { expandedMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("다른 폴더로 이동/정리") },
                            onClick = {
                                expandedMenu = false
                                onMoveBookClick(book)
                            },
                            leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                            modifier = Modifier.testTag("move_book_opt_${book.id}")
                        )
                        DropdownMenuItem(
                            text = { Text("이 도서 삭제", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                expandedMenu = false
                                onDeleteBookClick(book)
                            },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            modifier = Modifier.testTag("delete_book_opt_${book.id}")
                        )
                    }
                }
            }

            // Card Center: Text details
            Column(modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 8.dp)) {
                Text(
                    text = book.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                
                Spacer(modifier = Modifier.height(2.dp))
                
                // Show approximate size in KB
                val fileKb = book.fileSize / 1024
                Text(
                    text = "${fileKb}KB | 약 ${book.charCount}자",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Card Bottom: Reading Progress indicator & slider representation
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "진도 $formattedProgress",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    
                    val dateStr = SimpleDateFormat("MM.dd", Locale.getDefault()).format(Date(book.lastReadTime))
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                LinearProgressIndicator(
                    progress = { book.progressPercentage / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (book.progressPercentage >= 100f) Color(0xFF4CAF50) else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
        }
    }
}

@Composable
fun ReaderScreen(
    viewModel: LibraryViewModel,
    book: Book,
    onBack: () -> Unit
) {
    val progressPercent = viewModel.getProgressPercentage()
    val totalPages = viewModel.totalPagesForContent(viewModel.activeBookContent)
    val currentPage = viewModel.activeBookPage
    val currentPageText = viewModel.getCurrentPageText()

    val currentTheme = viewModel.readingTheme
    val fontSize = viewModel.readingFontSize
    val currentMode = viewModel.readingMode

    // Select color scheme based on user preference
    val (schemeBg, schemeText) = when (currentTheme) {
        ReadingTheme.LIGHT -> Pair(ReaderBgLight, ReaderTextLight)
        ReadingTheme.SEPIA -> Pair(ReaderBgSepia, ReaderTextSepia)
        ReadingTheme.GREEN -> Pair(ReaderBgGreen, ReaderTextGreen)
        ReadingTheme.NIGHT -> Pair(ReaderBgNight, ReaderTextNight)
    }

    // Modal quick settings toggler
    var showQuickSettings by remember { mutableStateOf(false) }
    var draggingValue by remember { mutableStateOf<Float?>(null) }

    // Dynamic HUD state
    var showBars by remember { mutableStateOf(true) }
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var dragAccumulator by remember { mutableStateOf(0f) }

    val coroutineScope = rememberCoroutineScope()

    // 1. Inactivity timer to automatically hide bars
    LaunchedEffect(showBars, lastInteractionTime) {
        if (showBars) {
            kotlinx.coroutines.delay(4000) // hide after 4 seconds of inactivity
            showBars = false
        }
    }

    // 2. Scroll controller & states for continuous scroll mode
    val lazyListState = rememberLazyListState(initialFirstVisibleItemIndex = currentPage)

    // Synchronize Scroll index -> ViewModel page index (Scroll Mode -> VM page)
    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.firstVisibleItemIndex }
            .collect { index ->
                if (viewModel.readingMode == ReadingMode.SCROLL && index != viewModel.activeBookPage) {
                    viewModel.setPageUi(index)
                }
            }
    }

    // Synchronize ViewModel page index -> Scroll index (VM page / Page Mode -> Scroll position)
    LaunchedEffect(currentPage, viewModel.readingMode) {
        if (viewModel.readingMode == ReadingMode.PAGED) {
            lazyListState.scrollToItem(currentPage)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(schemeBg)
            .testTag("reader_root")
    ) {
        // 1. Reading Context Layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(currentMode) {
                    if (currentMode == ReadingMode.PAGED) {
                        detectHorizontalDragGestures(
                            onDragStart = { dragAccumulator = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                dragAccumulator += dragAmount
                            },
                            onDragEnd = {
                                if (dragAccumulator < -80f) {
                                    viewModel.nextPage()
                                } else if (dragAccumulator > 80f) {
                                    viewModel.prevPage()
                                }
                            }
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            showBars = !showBars
                            lastInteractionTime = System.currentTimeMillis()
                        }
                    )
                }
        ) {
            if (currentMode == ReadingMode.PAGED) {
                // PAGE MODE: single page view
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(top = 64.dp, bottom = 80.dp, start = 24.dp, end = 24.dp)
                ) {
                    if (currentPageText.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "불러올 본문 내용이 비어있습니다.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = schemeText.copy(alpha = 0.5f)
                            )
                        }
                    } else {
                        Text(
                            text = currentPageText,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.55f).sp,
                            color = schemeText,
                            fontFamily = FontFamily.SansSerif,
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("book_text_view")
                        )
                    }
                }
            } else {
                // SCROLL MODE: scrollable LazyColumn of all pages
                LazyColumn(
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(top = 72.dp, bottom = 96.dp, start = 24.dp, end = 24.dp)
                ) {
                    items(totalPages) { pageIndex ->
                        val textChunk = if (viewModel.activeBookContent.isEmpty()) {
                            ""
                        } else {
                            val start = (pageIndex * viewModel.pageSize).coerceIn(0, viewModel.activeBookContent.length)
                            val end = ((pageIndex + 1) * viewModel.pageSize).coerceIn(0, viewModel.activeBookContent.length)
                            viewModel.activeBookContent.substring(start, end)
                        }
                        Text(
                            text = textChunk,
                            fontSize = fontSize.sp,
                            lineHeight = (fontSize * 1.55f).sp,
                            color = schemeText,
                            fontFamily = FontFamily.SansSerif,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 28.dp)
                        )
                    }
                }
            }
        }

        // 2. Immersive Top Navigation Bar (Animated)
        AnimatedVisibility(
            visible = showBars,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = schemeBg.copy(alpha = 0.96f),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .statusBarsPadding()
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("reader_back_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "책장으로 돌아가기",
                                    tint = schemeText
                                )
                            }

                            Text(
                                text = book.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = schemeText,
                                modifier = Modifier.padding(start = 4.dp)
                            )
                        }

                        // Reader UI Configurations Toggle
                        Row {
                            IconButton(
                                onClick = { 
                                    showQuickSettings = !showQuickSettings 
                                    lastInteractionTime = System.currentTimeMillis()
                                },
                                modifier = Modifier.testTag("reader_settings_toggle")
                            ) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = "뷰어 환경설정",
                                    tint = schemeText
                                )
                            }
                        }
                    }
                    
                    HorizontalDivider(color = schemeText.copy(alpha = 0.1f))

                    // Sub-Preferences Toolbar (Expandable inside header)
                    AnimatedVisibility(
                        visible = showQuickSettings,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Surface(
                            color = schemeBg,
                            tonalElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                // Font Size controls
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "글자 크기",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = schemeText
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        FilledIconButton(
                                            onClick = { 
                                                viewModel.decreaseFontSize() 
                                                lastInteractionTime = System.currentTimeMillis()
                                            },
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = schemeText.copy(alpha = 0.1f),
                                                contentColor = schemeText
                                            ),
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("font_dec_button")
                                        ) {
                                            Text("A-", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }

                                        Text(
                                            text = "${fontSize.toInt()}sp",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = schemeText,
                                            modifier = Modifier.widthIn(min = 40.dp),
                                            textAlign = TextAlign.Center
                                        )

                                        FilledIconButton(
                                            onClick = { 
                                                viewModel.increaseFontSize() 
                                                lastInteractionTime = System.currentTimeMillis()
                                            },
                                            colors = IconButtonDefaults.filledIconButtonColors(
                                                containerColor = schemeText.copy(alpha = 0.1f),
                                                contentColor = schemeText
                                            ),
                                            modifier = Modifier
                                                .size(36.dp)
                                                .testTag("font_inc_button")
                                        ) {
                                            Text("A+", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        }
                                    }
                                }

                                // Viewer Themes controls
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "뷰어 테마",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = schemeText
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ReadingThemeButton(
                                            name = "밝게",
                                            theme = ReadingTheme.LIGHT,
                                            current = currentTheme,
                                            labelBg = ReaderBgLight,
                                            labelText = ReaderTextLight,
                                            border = Color.DarkGray,
                                            onClick = { 
                                                viewModel.changeReadingTheme(ReadingTheme.LIGHT) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )

                                        ReadingThemeButton(
                                            name = "세피아",
                                            theme = ReadingTheme.SEPIA,
                                            current = currentTheme,
                                            labelBg = ReaderBgSepia,
                                            labelText = ReaderTextSepia,
                                            border = Color(0xFFC4AB99),
                                            onClick = { 
                                                viewModel.changeReadingTheme(ReadingTheme.SEPIA) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )

                                        ReadingThemeButton(
                                            name = "녹색",
                                            theme = ReadingTheme.GREEN,
                                            current = currentTheme,
                                            labelBg = ReaderBgGreen,
                                            labelText = ReaderTextGreen,
                                            border = Color(0xFF9BBB98),
                                            onClick = { 
                                                viewModel.changeReadingTheme(ReadingTheme.GREEN) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )

                                        ReadingThemeButton(
                                            name = "야간",
                                            theme = ReadingTheme.NIGHT,
                                            current = currentTheme,
                                            labelBg = ReaderBgNight,
                                            labelText = ReaderTextNight,
                                            border = Color(0xFF333333),
                                            onClick = { 
                                                viewModel.changeReadingTheme(ReadingTheme.NIGHT) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )
                                    }
                                }

                                // Reading Mode (Page Mode vs Continuous Scroll Mode)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "넘김 방식",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = schemeText
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ReadingModeButton(
                                            name = "페이지",
                                            mode = ReadingMode.PAGED,
                                            current = currentMode,
                                            labelBg = schemeText.copy(alpha = 0.05f),
                                            labelText = schemeText,
                                            border = schemeText.copy(alpha = 0.4f),
                                            onClick = { 
                                                viewModel.changeReadingMode(ReadingMode.PAGED) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )

                                        ReadingModeButton(
                                            name = "스크롤",
                                            mode = ReadingMode.SCROLL,
                                            current = currentMode,
                                            labelBg = schemeText.copy(alpha = 0.05f),
                                            labelText = schemeText,
                                            border = schemeText.copy(alpha = 0.4f),
                                            onClick = { 
                                                viewModel.changeReadingMode(ReadingMode.SCROLL) 
                                                lastInteractionTime = System.currentTimeMillis()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Immersive Bottom Actions/Progress Controller Bar (Animated)
        AnimatedVisibility(
            visible = showBars,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = schemeBg.copy(alpha = 0.96f),
                tonalElevation = 4.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    // Slider for seeking pages
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "이전",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = schemeText.copy(alpha = 0.6f)
                        )

                        val sliderValue = draggingValue ?: (if (totalPages > 1) currentPage.toFloat() / (totalPages - 1) else 0f)

                        Slider(
                            value = sliderValue,
                            onValueChange = {
                                draggingValue = it
                                lastInteractionTime = System.currentTimeMillis()
                            },
                            onValueChangeFinished = {
                                if (totalPages > 1) {
                                    val target = (sliderValue * (totalPages - 1)).toInt().coerceIn(0, totalPages - 1)
                                    if (viewModel.readingMode == ReadingMode.SCROLL) {
                                        coroutineScope.launch {
                                            lazyListState.scrollToItem(target)
                                        }
                                    } else {
                                        viewModel.setPage(target)
                                    }
                                }
                                draggingValue = null
                                lastInteractionTime = System.currentTimeMillis()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_progress_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = schemeText,
                                activeTrackColor = schemeText,
                                inactiveTrackColor = schemeText.copy(alpha = 0.2f)
                            )
                        )

                        Text(
                            text = "다음",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = schemeText.copy(alpha = 0.6f)
                        )
                    }

                    // Interactive Pagination & Progress indication Labels
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Prev Page button (or scroll up)
                        FilledIconButton(
                            onClick = { 
                                if (viewModel.readingMode == ReadingMode.SCROLL) {
                                    coroutineScope.launch {
                                        if (currentPage > 0) lazyListState.animateScrollToItem(currentPage - 1)
                                    }
                                } else {
                                    viewModel.prevPage() 
                                }
                                lastInteractionTime = System.currentTimeMillis()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = schemeText.copy(alpha = 0.08f),
                                contentColor = schemeText
                            ),
                            enabled = currentPage > 0,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("prev_page_button")
                        ) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "이전 페이지")
                        }

                        // Progress Page Label Representation
                        val displayPage = if (draggingValue != null && totalPages > 1) {
                            (draggingValue!! * (totalPages - 1)).toInt().coerceIn(0, totalPages - 1)
                        } else {
                            currentPage
                        }
                        val displayPercent = if (totalPages > 1) {
                            (displayPage.toFloat() / (totalPages - 1) * 100f).coerceIn(0f, 100f)
                        } else {
                            0f
                        }
                        val progressLabel = String.format(Locale.getDefault(), "Page %d / %d (%.1f%%)", displayPage + 1, totalPages, displayPercent)
                        Text(
                            text = progressLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = schemeText,
                            modifier = Modifier.testTag("progress_indicator_text")
                        )

                        // Next Page button (or scroll down)
                        FilledIconButton(
                            onClick = { 
                                if (viewModel.readingMode == ReadingMode.SCROLL) {
                                    coroutineScope.launch {
                                        if (currentPage < totalPages - 1) lazyListState.animateScrollToItem(currentPage + 1)
                                    }
                                } else {
                                    viewModel.nextPage() 
                                }
                                lastInteractionTime = System.currentTimeMillis()
                            },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = schemeText.copy(alpha = 0.08f),
                                contentColor = schemeText
                            ),
                            enabled = currentPage < totalPages - 1,
                            modifier = Modifier
                                .size(44.dp)
                                .testTag("next_page_button")
                        ) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "다음 페이지")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReadingModeButton(
    name: String,
    mode: ReadingMode,
    current: ReadingMode,
    labelBg: Color,
    labelText: Color,
    border: Color,
    onClick: () -> Unit
) {
    val isSelected = mode == current
    ElevatedCard(
        modifier = Modifier
            .padding(1.dp)
            .height(34.dp)
            .then(
                if (isSelected) Modifier.border(2.dp, border, RoundedCornerShape(8.dp)) else Modifier
            )
            .clickable { onClick() }
            .testTag("mode_btn_${mode.name.lowercase()}"),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = if (isSelected) labelText.copy(alpha = 0.15f) else labelBg
        ),
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (isSelected) 4.dp else 1.dp
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name,
                color = labelText,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal
            )
        }
    }
}

@Composable
fun ReadingThemeButton(
    name: String,
    theme: ReadingTheme,
    current: ReadingTheme,
    labelBg: Color,
    labelText: Color,
    border: Color,
    onClick: () -> Unit
) {
    val isSelected = theme == current
    ElevatedCard(
        modifier = Modifier
            .padding(1.dp)
            .height(34.dp)
            .then(
                if (isSelected) Modifier.border(2.dp, border, RoundedCornerShape(8.dp)) else Modifier
            )
            .clickable { onClick() }
            .testTag("theme_btn_${theme.name.lowercase()}"),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = labelBg),
        elevation = CardDefaults.elevatedCardElevation(
            defaultElevation = if (isSelected) 4.dp else 1.dp
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = name,
                color = labelText,
                fontSize = 12.sp,
                fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Normal
            )
        }
    }
}
