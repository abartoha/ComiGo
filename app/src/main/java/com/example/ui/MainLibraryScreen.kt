package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.ComicBook
import com.example.data.ScanReport
import com.example.ui.theme.*
import java.io.File
import java.io.FileOutputStream
import java.io.FileInputStream
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MainLibraryScreen(
    viewModel: ComicViewModel,
    onComicSelected: (ComicBook, Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val comics by viewModel.comics.collectAsState()
    val isScanning by viewModel.isLibraryScanning.collectAsState()
    val longOpMsg by viewModel.longOperationMessage.collectAsState()
    val scanProgress by viewModel.scanProgress.collectAsState()
    val scanReport by viewModel.activeScanReport.collectAsState()
    val errorMsg by viewModel.errorMessage.collectAsState()
    val context = LocalContext.current

    // Settings States
    val pageTurnMode by viewModel.pageTurnMode.collectAsState()
    val appTheme by viewModel.appTheme.collectAsState()
    val appFont by viewModel.appFont.collectAsState()
    val appAnimationsEnabled by viewModel.appAnimationsEnabled.collectAsState()
    val keepScreenAwakeDuringReading by viewModel.keepScreenAwakeDuringReading.collectAsState()
    val isPermissionGrantedLocal by viewModel.isPermissionGrantedLocal.collectAsState()
    val hideAnimatedBookmark by viewModel.hideAnimatedBookmark.collectAsState()
    val scannedFolderUri by viewModel.scannedFolderUri.collectAsState()

    // Statistics States
    val statsPagesFlipped by viewModel.statsPagesFlipped.collectAsState()
    val statsTimeReadSeconds by viewModel.statsTimeReadSeconds.collectAsState()
    val statsComicsFinished by viewModel.statsComicsFinished.collectAsState()

    var currentTab by remember { mutableStateOf("library") }

    var bookToManage by remember { mutableStateOf<ComicBook?>(null) }
    var bookToDeleteConfirm by remember { mutableStateOf<ComicBook?>(null) }

    val composeScope = rememberCoroutineScope()
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedComicIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    
    androidx.activity.compose.BackHandler(enabled = currentTab != "library" || isSelectionMode) {
        if (currentTab == "stats_analysis") {
            currentTab = "settings"
        } else if (currentTab == "settings") {
            currentTab = "library"
        } else if (isSelectionMode) {
            isSelectionMode = false
            selectedComicIds = emptySet()
        }
    }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }

    var showDetailsDialogForBook by remember { mutableStateOf<ComicBook?>(null) }
    var showShareMenuForBook by remember { mutableStateOf<ComicBook?>(null) }
    var isSharingProcessingDir by remember { mutableStateOf(false) }

    // Dialog state helpers
    var manageTagsInput by remember { mutableStateOf("") }
    var manageIsFavorite by remember { mutableStateOf(false) }
    var manageIsCompleted by remember { mutableStateOf(false) }

    // Main Shelf Filters
    var activeProgressFilter by remember { mutableStateOf("All") } // "All", "Unread", "In Progress", "Completed"
    var activeTagFilter by remember { mutableStateOf("All") } // "All", "Favorites", or specific Tag strings
    var searchQuery by remember { mutableStateOf("") }
    var activeSortOption by remember { mutableStateOf("Name A-Z") } // "Name A-Z", "Name Z-A", "Recently Read", "Size", "Pages"

    LaunchedEffect(Unit) {
        viewModel.updatePermissionStatus(context)
    }

    // SAF Selection channels
    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { viewModel.importSingleComic(it) }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { viewModel.importFolder(it) }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.setPermissionGrantedPref(context, isGranted)
    }

    val onAllowAccess = {
        folderPicker.launch(null)
    }

    // Prepare self-generating shelves tag listing from imported library DB
    val uniqueShelvesTags = remember(comics) {
        val tagsSet = mutableSetOf<String>()
        comics.forEach { book ->
            book.tags.split(",").forEach { t ->
                val tr = t.trim()
                if (tr.isNotEmpty()) {
                    tagsSet.add(tr)
                }
            }
        }
        tagsSet.toList().sorted()
    }

    // Perform database filtering dynamically on thread for optimal rendering
    val filteredComicsByState = remember(comics, activeProgressFilter) {
        when (activeProgressFilter) {
            "Unread" -> comics.filter { it.currentPage == 0 && !it.isCompleted }
            "In Progress" -> comics.filter { it.currentPage > 0 && !it.isCompleted }
            "Completed" -> comics.filter { it.isCompleted }
            else -> comics
        }
    }

    val filteredComicsForGrid = remember(filteredComicsByState, activeTagFilter, searchQuery, activeSortOption) {
        var list = when (activeTagFilter) {
            "All" -> filteredComicsByState
            "Favorites" -> filteredComicsByState.filter { it.isFavorite }
            else -> filteredComicsByState.filter { book ->
                book.tags.split(",").map { it.trim().lowercase() }.contains(activeTagFilter.lowercase())
            }
        }

        // 1. Filter by Search Query
        if (searchQuery.isNotEmpty()) {
            val query = searchQuery.lowercase().trim()
            list = list.filter { it.name.lowercase().contains(query) }
        }

        // 2. Sort according to active selection
        when (activeSortOption) {
            "Name A-Z" -> list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
            "Name Z-A" -> list.sortedWith(compareByDescending(String.CASE_INSENSITIVE_ORDER) { it.name })
            "Recently Read" -> list.sortedByDescending { it.lastReadTime }
            "Size" -> list.sortedByDescending { it.size }
            "Pages" -> list.sortedByDescending { it.totalPages }
            else -> list
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (isSelectionMode) {
                        Text(
                            text = "Selected (${selectedComicIds.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    } else {
                        Column(
                            modifier = Modifier.padding(start = 8.dp, top = 8.dp)
                        ) {
                            Text(
                                text = "COMIC VAULT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.5.sp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (currentTab == "library") "My Library Shelf" else "Settings & Insights",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                actions = {
                    if (currentTab == "library") {
                        if (isSelectionMode) {
                            IconButton(
                                onClick = {
                                    val allIds = filteredComicsForGrid.map { it.id }.toSet()
                                    selectedComicIds = if (selectedComicIds.size == allIds.size) emptySet() else allIds
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Select All",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    if (selectedComicIds.isNotEmpty()) {
                                        showDeleteConfirmDialog = true
                                    }
                                },
                                modifier = Modifier.size(44.dp),
                                enabled = selectedComicIds.isNotEmpty()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete Selected",
                                    tint = if (selectedComicIds.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = {
                                    isSelectionMode = false
                                    selectedComicIds = emptySet()
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Exit Selection Mode",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                        } else {
                            IconButton(
                                onClick = { isSelectionMode = true },
                                modifier = Modifier
                                    .testTag("action_selection_mode")
                                    .size(44.dp)
                                    .background(MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Select Multiple",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = { filePicker.launch(arrayOf("*/*")) },
                                modifier = Modifier
                                    .testTag("action_import_file")
                                    .size(44.dp)
                                    .background(MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = "Import Comic File",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = { folderPicker.launch(null) },
                                modifier = Modifier
                                    .testTag("action_import_folder")
                                    .size(44.dp)
                                    .background(MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Map Library Folder",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Library navigation
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { currentTab = "library" }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Home,
                            contentDescription = "Library Drawer",
                            tint = if (currentTab == "library") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "My Shelf",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTab == "library") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Global Bookmarks page navigation
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { currentTab = "bookmarks" }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Global Bookmarks",
                            tint = if (currentTab == "bookmarks") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Bookmarks",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTab == "bookmarks") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Settings & Stats Navigation
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { currentTab = "settings" }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Dashboard Insights Settings",
                            tint = if (currentTab == "settings") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Dashboard",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (currentTab == "settings") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            if (currentTab == "library") {
                if (comics.isEmpty()) {
                    EmptyStateView(
                        isPermissionGranted = isPermissionGrantedLocal,
                        onPickFile = { filePicker.launch(arrayOf("*/*")) },
                        onPickFolder = { folderPicker.launch(null) },
                        onAllowAccess = onAllowAccess
                    )
                } else {
                    // Display filters and books grid
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Modern Search Bar Row
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        "Search comics by title...",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Search,
                                        contentDescription = "Search icon",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                trailingIcon = {
                                    if (searchQuery.isNotEmpty()) {
                                        IconButton(
                                            onClick = { searchQuery = "" },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Clear,
                                                contentDescription = "Clear search",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(24.dp),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                                    unfocusedBorderColor = Color.Transparent
                                ),
                                textStyle = MaterialTheme.typography.bodyMedium
                            )

                            // 1-Click Refresh / Dynamic Re-scan Folder
                            if (!scannedFolderUri.isNullOrEmpty()) {
                                val folderUri = remember(scannedFolderUri) { Uri.parse(scannedFolderUri!!) }
                                IconButton(
                                    onClick = { viewModel.importFolder(folderUri) },
                                    modifier = Modifier
                                        .testTag("action_quick_scan_refresh")
                                        .size(44.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f),
                                            shape = RoundedCornerShape(22.dp)
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = "Sync scanned folder",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        // Horizontal Tag/Progress Filters
                        ShelfFilterBar(
                            activeProgress = activeProgressFilter,
                            onChangeProgress = { activeProgressFilter = it },
                            activeTag = activeTagFilter,
                            onChangeTag = { activeTagFilter = it },
                            uniqueTags = uniqueShelvesTags
                        )

                        // Line Sort Pills
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Sort By:",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                modifier = Modifier.padding(end = 4.dp)
                            )
                            listOf("Name A-Z", "Name Z-A", "Recently Read", "Size", "Pages").forEach { mode ->
                                val isSelected = activeSortOption == mode
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.clickable { activeSortOption = mode }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = when(mode) {
                                                "Name A-Z" -> Icons.Default.KeyboardArrowUp
                                                "Name Z-A" -> Icons.Default.KeyboardArrowDown
                                                "Recently Read" -> Icons.Default.PlayArrow
                                                "Size" -> Icons.Default.Info
                                                else -> Icons.Default.Menu
                                            },
                                            contentDescription = mode,
                                            tint = if (isSelected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(10.dp)
                                        )
                                        Text(
                                            text = mode,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSelected) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        LibraryGridView(
                            comics = filteredComicsForGrid,
                            isSelectionMode = isSelectionMode,
                            selectedComicIds = selectedComicIds,
                            onToggleSelection = { id ->
                                selectedComicIds = if (selectedComicIds.contains(id)) {
                                    selectedComicIds - id
                                } else {
                                    selectedComicIds + id
                                }
                            },
                            onComicClick = { onComicSelected(it, null) },
                            onComicLongClick = { comic ->
                                manageTagsInput = comic.tags
                                manageIsFavorite = comic.isFavorite
                                manageIsCompleted = comic.isCompleted
                                bookToManage = comic
                            }
                        )
                    }
                }
            } else if (currentTab == "bookmarks") {
                GlobalBookmarksView(
                    viewModel = viewModel,
                    onBookmarkSelected = onComicSelected
                )
            } else if (currentTab == "settings") {
                SettingsView(
                    scannedFolderUri = scannedFolderUri,
                    pageTurnMode = pageTurnMode,
                    appTheme = appTheme,
                    appFont = appFont,
                    appAnimationsEnabled = appAnimationsEnabled,
                    keepScreenAwakeDuringReading = keepScreenAwakeDuringReading,
                    hideAnimatedBookmark = hideAnimatedBookmark,
                    isPermissionGranted = isPermissionGrantedLocal,
                    statsPagesFlipped = statsPagesFlipped,
                    statsTimeReadSeconds = statsTimeReadSeconds,
                    statsComicsFinished = statsComicsFinished,
                    recentlyReadComics = comics.filter { it.lastReadTime > 0 }.sortedByDescending { it.lastReadTime },
                    onComicQuickLaunch = { onComicSelected(it, null) },
                    onSetPageTurnMode = { viewModel.setPageTurnMode(it) },
                    onSetAppTheme = { viewModel.setAppTheme(it) },
                    onSetAppFont = { viewModel.setAppFont(it) },
                    onSetAppAnimationsEnabled = { viewModel.setAppAnimationsEnabled(it) },
                    onSetKeepScreenAwakeDuringReading = { viewModel.setKeepScreenAwakeDuringReading(it) },
                    onSetHideAnimatedBookmark = { viewModel.setHideAnimatedBookmark(it) },
                    onNavigateToStatsAnalysis = { currentTab = "stats_analysis" },
                    onAllowAccess = onAllowAccess,
                    onClearLibrary = { viewModel.clearAllLibraryData() },
                    onClearCache = { viewModel.cleanExtractionCache() }
                )
            } else if (currentTab == "stats_analysis") {
                StatsAnalysisView(
                    viewModel = viewModel,
                    animationsEnabled = appAnimationsEnabled,
                    onBack = { currentTab = "settings" }
                )
            }

            // Extraction Scanner HUD Loader
            AnimatedVisibility(
                visible = isScanning,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .padding(bottom = 32.dp)
                        .widthIn(max = 300.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Extracting library files...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Modern Centered Glassmorphic Loading HUD Spinner
            longOpMsg?.let { statusText ->
                AlertDialog(
                    onDismissRequest = {}, // Rigid state locks interactions for durability
                    confirmButton = {},
                    dismissButton = null,
                    containerColor = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    title = null,
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.size(52.dp)
                            ) {
                                if (scanProgress != null) {
                                    CircularProgressIndicator(
                                        progress = (scanProgress ?: 0).toFloat() / 100f,
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 3.5.dp,
                                        modifier = Modifier.matchParentSize()
                                    )
                                    Text(
                                        text = "${scanProgress}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                )
            }

            // Comprehensive Recursive Folder Scan Report Dialog
            scanReport?.let { report ->
                AlertDialog(
                    onDismissRequest = { viewModel.clearActiveScanReport() },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.clearActiveScanReport() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Dismiss", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = "Scan Report",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Library Scan Report",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    },
                    text = {
                        androidx.compose.foundation.lazy.LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = "Directory Details",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = "Name: ${report.directoryName}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "URI: ${report.directoryUri}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            item {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                                    ),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "Scan Summary",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Total files analyzed:", style = MaterialTheme.typography.bodyMedium)
                                            Text("${report.totalEntitiesFound}", fontWeight = FontWeight.Bold)
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Comics matched (.cbz/.cbr...):", style = MaterialTheme.typography.bodyMedium)
                                            Text("${report.totalComicsMatched}", fontWeight = FontWeight.Bold)
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Already in shelf:", style = MaterialTheme.typography.bodyMedium)
                                            Text("${report.alreadyExistingCount}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Newly scanned & added:", style = MaterialTheme.typography.bodyMedium)
                                            Text("${report.newlyImportedCount}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }

                            if (report.newlyImportedNames.isNotEmpty()) {
                                item {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Scanned New (${report.newlyImportedNames.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                        report.newlyImportedNames.forEach { name ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = "Imported successfully",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (report.failedImports.isNotEmpty()) {
                                item {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "Failed to copy/parse (${report.failedImports.size})",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.padding(bottom = 4.dp)
                                        )
                                        report.failedImports.forEach { name ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 3.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Warning,
                                                    contentDescription = "Failed import",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                )
            }

            // Robust Error Information Alert Dialog
            errorMsg?.let { errorText ->
                AlertDialog(
                    onDismissRequest = { viewModel.dismissErrorMessage() },
                    confirmButton = {
                        Button(
                            onClick = { viewModel.dismissErrorMessage() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("OK", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    },
                    containerColor = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = "Error warning symbol", tint = MaterialTheme.colorScheme.error)
                            Text("Process Interrupted", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    },
                    text = {
                        Text(
                            text = errorText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                )
            }

            // 1. DETAILED VAULT PANEL OPTIONS DIALOG
            bookToManage?.let { comic ->
                AlertDialog(
                    onDismissRequest = { bookToManage = null },
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = {
                        Text(
                            text = "Shelving & Book Options",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Card(
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier.size(width = 50.dp, height = 70.dp)
                                ) {
                                    if (comic.coverPath != null && File(comic.coverPath).exists()) {
                                        AsyncImage(
                                            model = File(comic.coverPath),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = comic.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${comic.totalPages} pages • Progress: Page ${comic.currentPage + 1}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                            // STAR RED COLOR FAVORITES SWITCH
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { manageIsFavorite = !manageIsFavorite }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.Star,
                                        contentDescription = null,
                                        tint = if (manageIsFavorite) Color(0xFFFFD700) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text("Add to Starred Column", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                                Switch(
                                    checked = manageIsFavorite,
                                    onCheckedChange = { manageIsFavorite = it },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFFFD700))
                                )
                            }

                            // SERIES FINISHED TOGGLE SWITCH
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { manageIsCompleted = !manageIsCompleted }
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (manageIsCompleted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text("Mark as 100% Completed", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                                Switch(
                                    checked = manageIsCompleted,
                                    onCheckedChange = { manageIsCompleted = it }
                                )
                            }

                            // CUSTOM TAGS SHELVES TEXT BOX
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "SHELF CATEGORIES TAGS (COMMA SEPARATED)",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                OutlinedTextField(
                                    value = manageTagsInput,
                                    onValueChange = { manageTagsInput = it },
                                    placeholder = { Text("e.g. Manga, Indie, Shonen") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    textStyle = LocalTextStyle.current.copy(fontSize = 13.sp)
                                )

                                // Fast Recommendations Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("Manga", "Marvel", "DC Comics", "Indie", "Later", "Shorts").forEach { quickTag ->
                                        val lowercaseTags = manageTagsInput.split(",").map { it.trim().lowercase() }
                                        val contains = lowercaseTags.contains(quickTag.lowercase())
                                        AssistChip(
                                            onClick = {
                                                if (contains) {
                                                    // Remove tag
                                                    val filtered = manageTagsInput.split(",")
                                                        .map { it.trim() }
                                                        .filter { !it.equals(quickTag, ignoreCase = true) }
                                                    manageTagsInput = filtered.joinToString(", ")
                                                } else {
                                                    // Append tag
                                                    manageTagsInput = if (manageTagsInput.trim().isEmpty()) {
                                                        quickTag
                                                    } else {
                                                        "${manageTagsInput.trim()}, $quickTag"
                                                    }
                                                }
                                            },
                                            label = { Text(quickTag, fontSize = 11.sp) },
                                            colors = AssistChipDefaults.assistChipColors(
                                                containerColor = if (contains) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                            )
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                            // ROW OF THREE SIDE-BY-SIDE BUTTONS
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 1. DETAILED INFO BUTTON
                                Button(
                                    onClick = {
                                        showDetailsDialogForBook = comic
                                        bookToManage = null
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Details", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // 2. SHARE ARCHIVE BUTTON
                                Button(
                                    onClick = {
                                        showShareMenuForBook = comic
                                        bookToManage = null
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Share", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }

                                // 3. DELETE BUTTON
                                Button(
                                    onClick = {
                                        bookToDeleteConfirm = comic
                                        bookToManage = null
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                                    ),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.updateComicTagsAndStatus(
                                    comic = comic,
                                    tags = manageTagsInput,
                                    isFavorite = manageIsFavorite,
                                    isCompleted = manageIsCompleted
                                )
                                bookToManage = null
                            }
                        ) {
                            Text("Save Tags")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { bookToManage = null }) {
                            Text("Cancel")
                        }
                    }
                )
            }

            // 2. DELETE VERIFY SLIDE MODAL
            bookToDeleteConfirm?.let { comic ->
                AlertDialog(
                    onDismissRequest = { bookToDeleteConfirm = null },
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = { Text("Delete This Book?", fontWeight = FontWeight.Bold) },
                    text = { Text("Are you sure you want to permanently delete '${comic.name}' and clean all bookmarks and highlights?") },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.deleteComic(comic)
                                bookToDeleteConfirm = null
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Confirm Delete", color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { bookToDeleteConfirm = null }) {
                            Text("Keep Book")
                        }
                    }
                )
            }

            // 3. BOOK DETAILS OVERLAY
            showDetailsDialogForBook?.let { comic ->
                AlertDialog(
                    onDismissRequest = { showDetailsDialogForBook = null },
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Technical Info Details", fontWeight = FontWeight.Bold)
                        }
                    },
                    text = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Property specifications and local filesystem parameters:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            
                            val dec = java.text.DecimalFormat("#.#")
                            val sizeInMb = comic.size.toDouble() / (1024 * 1024)
                            val sizeText = "${dec.format(sizeInMb)} MB (${comic.size} bytes)"

                            val formatter = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            val dateText = formatter.format(java.util.Date(comic.lastReadTime))

                            listOf(
                                "Title/Name" to comic.name,
                                "File Size" to sizeText,
                                "Total Extractable Pages" to "${comic.totalPages} pages",
                                "Last Opened/Read" to dateText,
                                "Filesystem Key Path" to comic.uriString,
                                "Is Starred / Favorited" to if (comic.isFavorite) "Yes True" else "No False",
                                "Completed Status" to if (comic.isCompleted) "Completed (100%)" else "In Progress"
                            ).forEach { (label, value) ->
                                Column {
                                    Text(label.uppercase(), fontSize = 9.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                    Text(value, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 2.dp))
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(onClick = { showDetailsDialogForBook = null }) {
                            Text("Dismiss Info")
                        }
                    }
                )
            }

            // 4. BOOK SHARE FORMAT CHOOSER
            showShareMenuForBook?.let { comic ->
                AlertDialog(
                    onDismissRequest = { showShareMenuForBook = null },
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = { Text("Compile & Share Book", fontWeight = FontWeight.Bold) },
                    text = { Text("Compile and export '${comic.name}' archive pages using choice lossless render format:") },
                    confirmButton = {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = {
                                    showShareMenuForBook = null
                                    isSharingProcessingDir = true
                                    composeScope.launch {
                                        val sharedFile = compileComicToPdf(context, comic)
                                        isSharingProcessingDir = false
                                        if (sharedFile != null && sharedFile.exists()) {
                                            val authority = "com.example.fileprovider"
                                            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, sharedFile)
                                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "application/pdf"
                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                putExtra(android.content.Intent.EXTRA_SUBJECT, sharedFile.name)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(android.content.Intent.createChooser(intent, "Share Book as PDF"))
                                        } else {
                                            Toast.makeText(context, "Drafting PDF compile failed.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Compile as Lossless PDF File")
                            }
                            
                            Button(
                                onClick = {
                                    showShareMenuForBook = null
                                    isSharingProcessingDir = true
                                    composeScope.launch {
                                        val sharedFile = compileComicToZip(context, comic)
                                        isSharingProcessingDir = false
                                        if (sharedFile != null && sharedFile.exists()) {
                                            val authority = "com.example.fileprovider"
                                            val uri = androidx.core.content.FileProvider.getUriForFile(context, authority, sharedFile)
                                            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "application/zip"
                                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                                putExtra(android.content.Intent.EXTRA_SUBJECT, sharedFile.name)
                                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(android.content.Intent.createChooser(intent, "Share Book as ZIP Bundle"))
                                        } else {
                                            Toast.makeText(context, "Packing ZIP failed.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Compile as Standard ZIP Bundle")
                            }

                            TextButton(
                                onClick = { showShareMenuForBook = null },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cancel")
                            }
                        }
                    },
                    dismissButton = null
                )
            }

            // 5. SHARING BACKGROUND PROCESS LOADER HUD
            if (isSharingProcessingDir) {
                AlertDialog(
                    onDismissRequest = {},
                    confirmButton = {},
                    dismissButton = null,
                    containerColor = MaterialTheme.colorScheme.surface,
                    text = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                            Text("Compiling lossless document output parameters. This can take a moment for large files...", fontSize = 13.sp)
                        }
                    }
                )
            }

            // 6. MULTISELECT DELETE CONFIRM DIALOG
            if (showDeleteConfirmDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteConfirmDialog = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                    title = { Text("Delete Selected Books?", fontWeight = FontWeight.Bold) },
                    text = { Text("Are you sure you want to permanently delete these ${selectedComicIds.size} selected books and wipe their cache/progress details?") },
                    confirmButton = {
                        Button(
                            onClick = {
                                composeScope.launch {
                                    val idsToDelete = selectedComicIds.toList()
                                    selectedComicIds = emptySet()
                                    isSelectionMode = false
                                    showDeleteConfirmDialog = false
                                    
                                    idsToDelete.forEach { id ->
                                        val target = comics.find { it.id == id }
                                        if (target != null) {
                                            viewModel.deleteComic(target)
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Confirm Delete All", color = Color.White)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteConfirmDialog = false }) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
    }
}

// CAPSULE CHIPS HORIZONTAL ROW FOR EASY FILTERING
@Composable
fun ShelfFilterBar(
    activeProgress: String,
    onChangeProgress: (String) -> Unit,
    activeTag: String,
    onChangeTag: (String) -> Unit,
    uniqueTags: List<String>
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Line A: Reading progress state capsules
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("All Progress", "Unread", "In Progress", "Completed").forEach { filter ->
                val display = filter.split(" ").last()
                val isSelected = (activeProgress == display || (filter == "All Progress" && activeProgress == "All"))
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.clickable {
                        onChangeProgress(if (filter == "All Progress") "All" else display)
                    }
                ) {
                    Text(
                        text = filter,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        }

        // Line B: Self generating customizable tag shelf tags
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val fullTagsList = remember(uniqueTags) {
                listOf("All Shelf Categories", "Favorites") + uniqueTags
            }

            fullTagsList.forEach { tagItem ->
                val backendFilter = when (tagItem) {
                    "All Shelf Categories" -> "All"
                    "Favorites" -> "Favorites"
                    else -> tagItem
                }
                val isSelected = (activeTag == backendFilter)

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.clickable {
                        onChangeTag(backendFilter)
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (tagItem == "Favorites") {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                        } else if (tagItem == "All Shelf Categories") {
                            Icon(
                                imageVector = Icons.Default.Home,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(11.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Text(
                            text = tagItem.split(" ").last(),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun EmptyStateView(
    isPermissionGranted: Boolean,
    onPickFile: () -> Unit,
    onPickFolder: () -> Unit,
    onAllowAccess: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        // High-fidelity permission / import card matching tailwind mockup
        if (!isPermissionGranted) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp, top = 8.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(28.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Storage Access Required",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Grant permission to browse and read .cbr and .cbz files from your device storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onAllowAccess,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Allow Access",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 32.dp, horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "Comic Vault Active",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "The vault scanner is active. Tap the button below to parse individual CBZ archives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
        }

        // Action selection row
        Button(
            onClick = onPickFile,
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 28.dp),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
            contentPadding = PaddingValues(vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                Text("Open Individual Comic File", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            }
        }

        // Preview empty state indicators
        Text(
            text = "SCANNER SHELVE SYSTEM",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp, start = 4.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            repeat(2) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f), RoundedCornerShape(20.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(48.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .height(14.dp)
                            .fillMaxWidth(0.75f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Box(
                        modifier = Modifier
                            .height(10.dp)
                            .fillMaxWidth(0.5f)
                            .clip(RoundedCornerShape(5.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsView(
    scannedFolderUri: String?,
    pageTurnMode: PageTurnMode,
    appTheme: ComicTheme,
    appFont: ReaderFont,
    appAnimationsEnabled: Boolean,
    keepScreenAwakeDuringReading: Boolean,
    hideAnimatedBookmark: Boolean,
    isPermissionGranted: Boolean,
    statsPagesFlipped: Int,
    statsTimeReadSeconds: Long,
    statsComicsFinished: Int,
    recentlyReadComics: List<ComicBook>,
    onComicQuickLaunch: (ComicBook) -> Unit,
    onSetPageTurnMode: (PageTurnMode) -> Unit,
    onSetAppTheme: (ComicTheme) -> Unit,
    onSetAppFont: (ReaderFont) -> Unit,
    onSetAppAnimationsEnabled: (Boolean) -> Unit,
    onSetKeepScreenAwakeDuringReading: (Boolean) -> Unit,
    onSetHideAnimatedBookmark: (Boolean) -> Unit,
    onNavigateToStatsAnalysis: () -> Unit,
    onAllowAccess: () -> Unit,
    onClearLibrary: () -> Unit,
    onClearCache: () -> Unit
) {
    var showResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        // 1. STATS DASHBOARD SUMMARY CARD PANEL
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "READING METRICS & STATISTICS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            val totalMins = statsTimeReadSeconds / 60
                            val valStr = if (totalMins < 60) {
                                "$totalMins mins"
                            } else {
                                "${totalMins / 60}h ${totalMins % 60}m"
                            }
                            Text(
                                text = valStr,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Total Time Spent",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f))
                                .clickable { onNavigateToStatsAnalysis() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Advanced Stats Details",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Pages turned
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Column {
                                Text(
                                    text = "$statsPagesFlipped pages",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Pages Flipped",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }

                        // Comics completed
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                            Column {
                                Text(
                                    text = "$statsComicsFinished books",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Series Finished",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. RECENTLY VIEWED FILES HISTORY (ACTIVITY LOG)
        if (recentlyReadComics.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "RECENTLY READ ACTIVITY LOG",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        recentlyReadComics.take(5).forEach { comic ->
                            val formattedTime = remember(comic.lastReadTime) {
                                try {
                                    val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
                                    sdf.format(Date(comic.lastReadTime))
                                } catch (e: Exception) {
                                    ""
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onComicQuickLaunch(comic) }
                                    .padding(8.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Card(
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier.size(width = 32.dp, height = 46.dp)
                                ) {
                                    if (comic.coverPath != null && File(comic.coverPath).exists()) {
                                        AsyncImage(
                                            model = File(comic.coverPath),
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = comic.name,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Page ${comic.currentPage + 1} of ${comic.totalPages} • Opened $formattedTime",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        fontSize = 10.sp
                                    )
                                }

                                Text(
                                    text = ">",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 16.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. GESTURES DIRECT SELECTION CARD
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "PAGE TURNING GESTURES",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PageTurnMode.values().forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetPageTurnMode(mode) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.displayName,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when (mode) {
                                        PageTurnMode.BOTH -> "Swipe horizontally OR tap left/right margins"
                                        PageTurnMode.SWIPE_ONLY -> "Standard book slide gestures only, disables margin taps"
                                        PageTurnMode.TAP_ONLY -> "Turning by tapping left/right bounds only"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            RadioButton(
                                selected = (pageTurnMode == mode),
                                onClick = { onSetPageTurnMode(mode) },
                                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            }
        }

        // 3.5 APP INTERACTIVE ANIMATIONS
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "APP ANIMATIONS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetAppAnimationsEnabled(!appAnimationsEnabled) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Interactive UI Animations",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Toggle animated badges, bookmarks, and playful transitions across the app. Disable to save battery.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = appAnimationsEnabled,
                        onCheckedChange = { onSetAppAnimationsEnabled(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }

        // 3.6 DISPLAY SLEEP CONTRACT
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "SCREEN SLEEP BEHAVIOR",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetKeepScreenAwakeDuringReading(!keepScreenAwakeDuringReading) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Prevent Screen Sleep (Keep Awake)",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Keep the device screen on during active reading mode. Turn off to allow the screen to sleep normally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = keepScreenAwakeDuringReading,
                        onCheckedChange = { onSetKeepScreenAwakeDuringReading(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }

        // 3.7 READER VISUAL PREFERENCES
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "READER CORNER BOOKMARK",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSetHideAnimatedBookmark(!hideAnimatedBookmark) }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hide Corner Bookmark Ribbon",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Hides the playful animated bookmark ribbon in the secondary header during reading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hideAnimatedBookmark,
                        onCheckedChange = { onSetHideAnimatedBookmark(it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }

        // 4. THEME DESIGN ROW SELECTORS
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "READER INTERFACE THEME",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ComicTheme.values().forEach { theme ->
                    val isSelected = (appTheme == theme)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = theme.surface),
                        border = BorderStroke(
                            2.dp,
                            if (isSelected) theme.primary else Color.Transparent
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .width(160.dp)
                            .clickable { onSetAppTheme(theme) }
                    ) {
                        Column(
                            modifier = Modifier
                                .padding(12.dp)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalAlignment = Alignment.Start
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(theme.background)
                                        .border(1.dp, theme.primary, RoundedCornerShape(12.dp))
                                )
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(theme.primary)
                                )
                            }
                            Text(
                                text = theme.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = theme.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 5. FONTS OPTIONS ROW
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "INTERFACE FONTS PREFERENCE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ReaderFont.values().forEach { font ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSetAppFont(font) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = font.displayName,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Preview Text: The Quick Brown Comic Fox",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = when (font) {
                                        ReaderFont.SANS_SERIF -> androidx.compose.ui.text.font.FontFamily.SansSerif
                                        ReaderFont.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                                        ReaderFont.MONOSPACE -> androidx.compose.ui.text.font.FontFamily.Monospace
                                        ReaderFont.CURSIVE -> androidx.compose.ui.text.font.FontFamily.Cursive
                                        ReaderFont.CONDENSED -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.NORMAL))
                                        ReaderFont.LIGHT -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL))
                                        ReaderFont.MEDIUM -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL))
                                        ReaderFont.CASUAL -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("casual", android.graphics.Typeface.NORMAL))
                                        ReaderFont.SERIF_MONO -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("serif-monospace", android.graphics.Typeface.NORMAL))
                                        ReaderFont.SLATE_BOLD -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD))
                                        ReaderFont.GEORGIA_LIKE -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("georgia", android.graphics.Typeface.NORMAL))
                                        ReaderFont.TIMES_LIKE -> androidx.compose.ui.text.font.FontFamily(android.graphics.Typeface.create("times", android.graphics.Typeface.NORMAL))
                                    }
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            RadioButton(
                                selected = (appFont == font),
                                onClick = { onSetAppFont(font) },
                                colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }
            }
        }

        // 6. STORAGE ACCESS MAINTENANCE
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "STORAGE & SHELF MAINTENANCE",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Library Folder Path",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val displayPath = remember(scannedFolderUri) {
                                if (scannedFolderUri != null) {
                                    try {
                                        val decoded = java.net.URLDecoder.decode(scannedFolderUri, "UTF-8")
                                        val suffix = decoded.substringAfter("tree/")
                                        if (suffix.isNotEmpty()) {
                                            suffix.replace("primary:", "Internal Storage / ").replace(":", " / ")
                                        } else {
                                            decoded
                                        }
                                    } catch (e: Exception) {
                                        scannedFolderUri
                                    }
                                } else {
                                    if (isPermissionGranted) "Configured & Active" else "Pending Configuration"
                                }
                            }
                            Text(
                                text = displayPath,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isPermissionGranted || scannedFolderUri != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Button(
                            onClick = onAllowAccess,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (scannedFolderUri != null) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.primary,
                                contentColor = if (scannedFolderUri != null) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(
                                text = if (scannedFolderUri != null) "Change Folder" else "Choose Folder",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Clean Extraction Cache",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Purge extracted chapter images to free up storage space. Your bookmarks and favorites remain completely intact.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Button(
                            onClick = onClearCache,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.secondary,
                                contentColor = MaterialTheme.colorScheme.onSecondary
                            )
                        ) {
                            Text("Clean Cache", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reset Comic Books Shelf",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Completely clear metadata logs, bookmarks, and scanned library caches.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(16.dp))
                        Button(
                            onClick = { showResetDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF2B8B5), contentColor = Color.Black)
                        ) {
                            Text("Reset Shelf", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "APPLICATION CREDITS",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Crafted with ♥ by Google AI Studio's AI Coding Agent",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Powering smooth rendering, local extraction caches, smart offline detection, and custom e-ink themes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Version 2.4.0 (AI-Generated Enterprise Edition)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Reset Comic Books Shelf?", fontWeight = FontWeight.Bold) },
            text = { Text("This will permanently clear all bookmarks, cover arts, and shelf lists files records.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearLibrary()
                        showResetDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFF2B8B5))
                ) {
                    Text("Clear All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun LibraryGridView(
    comics: List<ComicBook>,
    isSelectionMode: Boolean,
    selectedComicIds: Set<Long>,
    onToggleSelection: (Long) -> Unit,
    onComicClick: (ComicBook) -> Unit,
    onComicLongClick: (ComicBook) -> Unit
) {
    // Separate recently read vs all imported books to show a beautiful hero
    val recentlyRead = remember(comics) {
        comics.filter { it.lastReadTime > 0 && it.currentPage > 0 }.sortedByDescending { it.lastReadTime }.take(3)
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 110.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (!isSelectionMode && recentlyRead.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.padding(bottom = 12.dp)) {
                    Text(
                        text = "RECENT IN-PROGRESS PROGRESS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        recentlyRead.forEach { book ->
                            RecentBookCard(
                                comic = book,
                                onClick = { onComicClick(book) },
                                onLongClick = { onComicLongClick(book) }
                            )
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = "MY SHELF DATABASE BOOKS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (comics.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "No matches found matching these filters.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(comics, key = { it.id }) { book ->
                val isSelected = selectedComicIds.contains(book.id)
                ComicShelfItem(
                    comic = book,
                    isSelectionMode = isSelectionMode,
                    isSelected = isSelected,
                    onClick = {
                        if (isSelectionMode) {
                            onToggleSelection(book.id)
                        } else {
                            onComicClick(book)
                        }
                    },
                    onLongClick = {
                        if (isSelectionMode) {
                            onToggleSelection(book.id)
                        } else {
                            onComicLongClick(book)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentBookCard(
    comic: ComicBook,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val progress = if (comic.totalPages > 0) {
        if (comic.isCompleted || comic.currentPage >= comic.totalPages - 1) 1.0f
        else comic.currentPage.toFloat() / comic.totalPages
    } else 0f
    val progressPercent = (progress * 100).toInt()

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .width(240.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier
                    .size(width = 60.dp, height = 85.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                if (comic.coverPath != null && File(comic.coverPath).exists()) {
                    AsyncImage(
                        model = File(comic.coverPath),
                        contentDescription = "Cover of ${comic.name}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (LocalThemeColors.current == ComicTheme.CUTE_PAWS) {
                            Text("🐶", fontSize = 28.sp)
                        } else {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = comic.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurface,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (comic.isFavorite) {
                        Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(12.dp), tint = Color(0xFFFFD700))
                    }
                }
                
                Text(
                    text = "${comic.currentPage + 1} / ${comic.totalPages} pages",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(4.dp))

                Column {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "$progressPercent% complete",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicShelfItem(
    comic: ComicBook,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        horizontalAlignment = Alignment.Start
    ) {
        // Book cover aspect ratio (~1:1.41 standard comic proportion)
        Card(
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
                .aspectRatio(0.70f)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (comic.coverPath != null && File(comic.coverPath).exists()) {
                    AsyncImage(
                        model = File(comic.coverPath),
                        contentDescription = "Cover Image",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (LocalThemeColors.current == ComicTheme.CUTE_PAWS) {
                                Text("🐱", fontSize = 36.sp)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                            Text(
                                text = comic.name.take(3).uppercase(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Tiny top bar icons for Favorites or Completed status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (comic.isFavorite) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (LocalThemeColors.current == ComicTheme.CUTE_PAWS) {
                                Text("💖", fontSize = 14.sp)
                            } else {
                                Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFFFD700))
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (comic.isCompleted) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.6f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (LocalThemeColors.current == ComicTheme.CUTE_PAWS) {
                                Text("🐾", fontSize = 14.sp)
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFF81C784))
                            }
                        }
                    }
                }

                // Small progress bar at bottom of card
                if (comic.currentPage > 0 || comic.isCompleted) {
                    val progress = if (comic.totalPages > 0) {
                        if (comic.isCompleted || comic.currentPage >= comic.totalPages - 1) 1.0f
                        else comic.currentPage.toFloat() / comic.totalPages
                    } else 0f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                            .padding(vertical = 2.dp)
                            .align(Alignment.BottomCenter)
                    ) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = Color.Transparent
                        )
                    }
                }

                if (isSelectionMode) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                else Color.Black.copy(alpha = 0.15f)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(6.dp)
                                .size(24.dp)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary 
                                    else Color.White.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .align(Alignment.TopEnd),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = comic.name,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 2,
            color = MaterialTheme.colorScheme.onSurface,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        val metaText = remember(comic) {
            if (comic.totalPages > 0) {
                "${comic.totalPages} pages"
            } else {
                val dec = DecimalFormat("#.#")
                val sizeInMb = comic.size.toDouble() / (1024 * 1024)
                "${dec.format(sizeInMb)} MB"
            }
        }

        Text(
            text = metaText,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

suspend fun compileComicToPdf(context: android.content.Context, comic: ComicBook): File? = withContext(Dispatchers.IO) {
    try {
        val db = com.example.data.ComicDatabase.getDatabase(context)
        val tempRepo = com.example.data.ComicRepository(context, db.dao)
        val pages = tempRepo.prepareComicForReading(comic)
        if (pages.isEmpty()) return@withContext null
        
        val pdfFile = File(context.cacheDir, "${comic.name.replace(" ", "_").replace("/", "_")}.pdf")
        if (pdfFile.exists()) pdfFile.delete()
        
        val pdfDocument = android.graphics.pdf.PdfDocument()
        try {
            for ((index, pagePath) in pages.withIndex()) {
                val bitmap = android.graphics.BitmapFactory.decodeFile(pagePath) ?: continue
                val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(bitmap.width, bitmap.height, index + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawBitmap(bitmap, 0f, 0f, null)
                pdfDocument.finishPage(page)
                bitmap.recycle()
            }
            FileOutputStream(pdfFile).use { fos ->
                pdfDocument.writeTo(fos)
            }
            pdfFile
        } catch (e: Exception) {
            android.util.Log.e("PdfExport", "Error compiling PDF", e)
            null
        } finally {
            pdfDocument.close()
        }
    } catch (e: Exception) {
        android.util.Log.e("PdfExport", "Error preparing pages for PDF compile", e)
        null
    }
}

suspend fun compileComicToZip(context: android.content.Context, comic: ComicBook): File? = withContext(Dispatchers.IO) {
    try {
        val db = com.example.data.ComicDatabase.getDatabase(context)
        val tempRepo = com.example.data.ComicRepository(context, db.dao)
        val pages = tempRepo.prepareComicForReading(comic)
        if (pages.isEmpty()) return@withContext null

        val zipFile = File(context.cacheDir, "${comic.name.replace(" ", "_").replace("/", "_")}.zip")
        if (zipFile.exists()) zipFile.delete()

        try {
            java.util.zip.ZipOutputStream(FileOutputStream(zipFile)).use { zos ->
                for (pagePath in pages) {
                    val file = File(pagePath)
                    if (file.exists()) {
                        FileInputStream(file).use { fis ->
                            zos.putNextEntry(java.util.zip.ZipEntry(file.name))
                            fis.copyTo(zos)
                            zos.closeEntry()
                        }
                    }
                }
            }
            zipFile
        } catch (e: Exception) {
            android.util.Log.e("ZipExport", "Error compiling ZIP", e)
            null
        }
    } catch (e: Exception) {
        android.util.Log.e("ZipExport", "Error preparing pages for ZIP compile", e)
        null
    }
}

@Composable
fun GlobalBookmarksView(
    viewModel: ComicViewModel,
    onBookmarkSelected: (ComicBook, Int) -> Unit
) {
    val globalBookmarks by viewModel.globalBookmarks.collectAsState(initial = emptyList())
    val globalNotes by viewModel.globalStickyNotes.collectAsState(initial = emptyList())
    var selectedLocalTab by remember { mutableStateOf(0) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (selectedLocalTab == 0) Icons.Default.Star else Icons.Default.List,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "Vault & Highlights",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        TabRow(
            selectedTabIndex = selectedLocalTab,
            modifier = Modifier.padding(bottom = 16.dp)
        ) {
            Tab(
                selected = selectedLocalTab == 0,
                onClick = { selectedLocalTab = 0 },
                text = { Text("Bookmarks (${globalBookmarks.size})", fontWeight = FontWeight.Bold) }
            )
            Tab(
                selected = selectedLocalTab == 1,
                onClick = { selectedLocalTab = 1 },
                text = { Text("Sticky Notes (${globalNotes.size})", fontWeight = FontWeight.Bold) }
            )
        }

        if (selectedLocalTab == 0) {
            if (globalBookmarks.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "⭐",
                            fontSize = 54.sp
                        )
                        Text(
                            text = "No saved bookmarks found.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Open a digital book and tap the corner ribbon or star icon to save specific pages here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.widthIn(max = 280.dp)
                        )
                    }
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    globalBookmarks.forEach { item ->
                        item {
                            val comic = item.comic
                            val pageIndex = item.pageIndex

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onBookmarkSelected(comic, pageIndex)
                                    },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Card(
                                            modifier = Modifier
                                                .size(width = 46.dp, height = 64.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        ) {
                                            val cover = comic.coverPath
                                            if (cover != null && File(cover).exists()) {
                                                coil.compose.AsyncImage(
                                                    model = File(cover),
                                                    contentDescription = null,
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = comic.name.take(2).uppercase(),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = comic.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .background(
                                                            color = MaterialTheme.colorScheme.primaryContainer,
                                                            shape = RoundedCornerShape(4.dp)
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "Page ${pageIndex + 1}",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                                    )
                                                }
                                                Text(
                                                    text = "Total ${comic.totalPages} pages",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            viewModel.removeBookmarkForBook(comic.id, pageIndex)
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove Bookmark",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (globalNotes.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "📌",
                            fontSize = 54.sp
                        )
                        Text(
                            text = "No saved sticky notes found.",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Create curved sticky notes while reading a digital book by pressing 📌 inside the reader.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.widthIn(max = 280.dp)
                        )
                    }
                }
            } else {
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    globalNotes.forEach { item ->
                        item {
                            val comic = item.comic
                            val note = item.stickyNote

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onBookmarkSelected(comic, note.pageIndex)
                                    },
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = try { Color(android.graphics.Color.parseColor(note.colorHex)).copy(alpha = 0.15f) } catch (e: Exception) { MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) }
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    try { Color(android.graphics.Color.parseColor(note.colorHex)).copy(alpha = 0.5f) } catch (e: Exception) { MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f) }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Card(
                                            modifier = Modifier
                                                .size(width = 46.dp, height = 64.dp)
                                                .clip(RoundedCornerShape(6.dp)),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        ) {
                                            val cover = comic.coverPath
                                            if (cover != null && File(cover).exists()) {
                                                coil.compose.AsyncImage(
                                                    model = File(cover),
                                                    contentDescription = null,
                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = comic.name.take(2).uppercase(),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = comic.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = note.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .background(
                                                            color = try { Color(android.graphics.Color.parseColor(note.colorHex)) } catch (e: Exception) { MaterialTheme.colorScheme.primaryContainer },
                                                            shape = RoundedCornerShape(4.dp)
                                                        )
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "Page ${note.pageIndex + 1}",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.Black
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            viewModel.removeStickyNoteForBook(comic.id, note.id)
                                        },
                                        modifier = Modifier.size(44.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Remove Sticky Note",
                                            tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DeprecatedGlobalBookmarksView(
    viewModel: ComicViewModel,
    onBookmarkSelected: (ComicBook, Int) -> Unit
) {
    val globalBookmarks by viewModel.globalBookmarks.collectAsState(initial = emptyList())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Star,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = "My Bookmarks",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
        }

        Text(
            text = "Directly jump to any previously saved bookmark across your library catalog.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.padding(bottom = 16.dp)
        )

        if (globalBookmarks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "⭐",
                        fontSize = 54.sp
                    )
                    Text(
                        text = "No saved bookmarks found.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Open a digital book and tap the corner ribbon or star icon to save specific pages here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.widthIn(max = 280.dp)
                    )
                }
            }
        } else {
            androidx.compose.foundation.lazy.LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                globalBookmarks.forEach { item ->
                    item {
                        val comic = item.comic
                        val pageIndex = item.pageIndex

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    // Jump directly to that page!
                                    onBookmarkSelected(comic, pageIndex)
                                },
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            ),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Cover thumbnail
                                    Card(
                                        modifier = Modifier
                                            .size(width = 46.dp, height = 64.dp)
                                            .clip(RoundedCornerShape(6.dp)),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                    ) {
                                        val cover = comic.coverPath
                                        if (cover != null && File(cover).exists()) {
                                            coil.compose.AsyncImage(
                                                model = File(cover),
                                                contentDescription = null,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = comic.name.take(2).uppercase(),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = comic.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(4.dp)
                                                )
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = "Page ${pageIndex + 1}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                        }
                                        Text(
                                            text = "Total ${comic.totalPages} pages",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    }
                                }
                            }

                            IconButton(
                                onClick = {
                                    viewModel.removeBookmarkForBook(comic.id, pageIndex)
                                },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove Bookmark",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
}

