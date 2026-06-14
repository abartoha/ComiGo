package com.example.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.media.AudioManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ComicBook
import com.example.data.ScanReport
import com.example.data.ComicDatabase
import com.example.data.ComicRepository
import com.example.ui.theme.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

sealed interface ReaderUiState {
    object Closed : ReaderUiState
    object Loading : ReaderUiState
    data class Active(
        val comic: ComicBook,
        val pages: List<String>,
        val currentPage: Int,
        val isUiVisible: Boolean // For distraction-free full screen toggle
    ) : ReaderUiState
    data class Error(val message: String) : ReaderUiState
}

class ComicViewModel(application: Application) : AndroidViewModel(application) {
    
    private val db = ComicDatabase.getDatabase(application)
    private val repository = ComicRepository(application, db.dao)

    // Shelf / UI states
    private val _comics = MutableStateFlow<List<ComicBook>>(emptyList())
    val comics: StateFlow<List<ComicBook>> = _comics.asStateFlow()

    private val _isLibraryScanning = MutableStateFlow(false)
    val isLibraryScanning: StateFlow<Boolean> = _isLibraryScanning.asStateFlow()

    private val _longOperationMessage = MutableStateFlow<String?>(null)
    val longOperationMessage: StateFlow<String?> = _longOperationMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _loadingProgress = MutableStateFlow<Int?>(null)
    val loadingProgress: StateFlow<Int?> = _loadingProgress.asStateFlow()

    private val _scanProgress = MutableStateFlow<Int?>(null)
    val scanProgress: StateFlow<Int?> = _scanProgress.asStateFlow()

    private val _activeScanReport = MutableStateFlow<ScanReport?>(null)
    val activeScanReport: StateFlow<ScanReport?> = _activeScanReport.asStateFlow()

    private val _scannedFolderUri = MutableStateFlow<String?>(null)
    val scannedFolderUri: StateFlow<String?> = _scannedFolderUri.asStateFlow()

    fun clearActiveScanReport() {
        _activeScanReport.value = null
    }

    // Active Reader UX state
    private val _readerState = MutableStateFlow<ReaderUiState>(ReaderUiState.Closed)
    val readerState: StateFlow<ReaderUiState> = _readerState.asStateFlow()

    // Persistent Settings states
    private val _pageTurnMode = MutableStateFlow(PageTurnMode.BOTH)
    val pageTurnMode: StateFlow<PageTurnMode> = _pageTurnMode.asStateFlow()

    private val _readerMode = MutableStateFlow(ReaderMode.STANDARD)
    val readerMode: StateFlow<ReaderMode> = _readerMode.asStateFlow()

    private val _appTheme = MutableStateFlow(ComicTheme.MINIMAL_DARK)
    val appTheme: StateFlow<ComicTheme> = _appTheme.asStateFlow()

    private val _appFont = MutableStateFlow(ReaderFont.SANS_SERIF)
    val appFont: StateFlow<ReaderFont> = _appFont.asStateFlow()

    private val _appAnimationsEnabled = MutableStateFlow(false)
    val appAnimationsEnabled: StateFlow<Boolean> = _appAnimationsEnabled.asStateFlow()

    private val _keepScreenAwakeDuringReading = MutableStateFlow(true)
    val keepScreenAwakeDuringReading: StateFlow<Boolean> = _keepScreenAwakeDuringReading.asStateFlow()

    private val _readerProgressMode = MutableStateFlow(ReaderProgressMode.SCRUB_BAR)
    val readerProgressMode: StateFlow<ReaderProgressMode> = _readerProgressMode.asStateFlow()

    private val _doublePageMode = MutableStateFlow(false)
    val doublePageMode: StateFlow<Boolean> = _doublePageMode.asStateFlow()

    private val _isolateCoverPage = MutableStateFlow(true)
    val isolateCoverPage: StateFlow<Boolean> = _isolateCoverPage.asStateFlow()

    private val _doublePageGutter = MutableStateFlow(0f)
    val doublePageGutter: StateFlow<Float> = _doublePageGutter.asStateFlow()

    private val _hideAnimatedBookmark = MutableStateFlow(false)
    val hideAnimatedBookmark: StateFlow<Boolean> = _hideAnimatedBookmark.asStateFlow()

    private val _webtoonSnapToPage = MutableStateFlow(false)
    val webtoonSnapToPage: StateFlow<Boolean> = _webtoonSnapToPage.asStateFlow()

    private val _pageTransitionMode = MutableStateFlow(PageTransitionMode.SLIDE)
    val pageTransitionMode: StateFlow<PageTransitionMode> = _pageTransitionMode.asStateFlow()

    private val _refreshTrigger = MutableStateFlow(0)
    val refreshTrigger: StateFlow<Int> = _refreshTrigger.asStateFlow()

    val globalBookmarks: Flow<List<GlobalBookmarkItem>> = combine(_comics, _refreshTrigger) { comicsList, _ ->
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        val list = mutableListOf<GlobalBookmarkItem>()
        for (book in comicsList) {
            val bKey = "bookmarks_for_${book.id}"
            val bSet = prefs.getStringSet(bKey, emptySet()) ?: emptySet()
            val pages = bSet.mapNotNull { it.toIntOrNull() }.sorted()
            for (page in pages) {
                list.add(GlobalBookmarkItem(book, page))
            }
        }
        list
    }

    val globalStickyNotes: Flow<List<GlobalStickyNoteItem>> = combine(_comics, _refreshTrigger) { comicsList, _ ->
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        val list = mutableListOf<GlobalStickyNoteItem>()
        for (book in comicsList) {
            val snKey = "sticky_notes_for_${book.id}"
            val snSet = prefs.getStringSet(snKey, emptySet()) ?: emptySet()
            val notes = snSet.mapNotNull { StickyNote.fromSerializedString(it) }.sortedBy { it.pageIndex }
            for (note in notes) {
                list.add(GlobalStickyNoteItem(book, note))
            }
        }
        list
    }

    // Eye strain and Dim override values
    private val _dimAlpha = MutableStateFlow(0f)
    val dimAlpha: StateFlow<Float> = _dimAlpha.asStateFlow()

    private val _shieldAlpha = MutableStateFlow(0f)
    val shieldAlpha: StateFlow<Float> = _shieldAlpha.asStateFlow()

    // Live list of bookmarks for the active comic
    private val _activeBookmarks = MutableStateFlow<Set<Int>>(emptySet())
    val activeBookmarks: StateFlow<Set<Int>> = _activeBookmarks.asStateFlow()

    // Live list of snapshots for the active comic
    private val _activeSnapshots = MutableStateFlow<List<Snapshot>>(emptyList())
    val activeSnapshots: StateFlow<List<Snapshot>> = _activeSnapshots.asStateFlow()

    // Live list of sticky notes for the active comic
    private val _activeStickyNotes = MutableStateFlow<List<StickyNote>>(emptyList())
    val activeStickyNotes: StateFlow<List<StickyNote>> = _activeStickyNotes.asStateFlow()

    // Live Reading Statistics logs
    private val _statsPagesFlipped = MutableStateFlow(0)
    val statsPagesFlipped: StateFlow<Int> = _statsPagesFlipped.asStateFlow()

    private val _statsTimeReadSeconds = MutableStateFlow(0L)
    val statsTimeReadSeconds: StateFlow<Long> = _statsTimeReadSeconds.asStateFlow()

    private val _statsComicsFinished = MutableStateFlow(0)
    val statsComicsFinished: StateFlow<Int> = _statsComicsFinished.asStateFlow()

    private var sessionStartTime: Long = 0L
    private var lastPageSeenTime: Long = 0L
    private var currentSessionAccumulatedSeconds: Long = 0L
    private var lastVisiblePages: List<Int> = emptyList()

    private val _isPermissionGrantedLocal = MutableStateFlow(false)
    val isPermissionGrantedLocal: StateFlow<Boolean> = _isPermissionGrantedLocal.asStateFlow()

    init {
        // Load settings immediately on initialization
        val prefs = application.getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        
        val savedModeStr = prefs.getString("page_turn_mode", PageTurnMode.BOTH.name) ?: PageTurnMode.BOTH.name
        _pageTurnMode.value = try { PageTurnMode.valueOf(savedModeStr) } catch (e: Exception) { PageTurnMode.BOTH }

        val savedReaderModeStr = prefs.getString("reader_mode", ReaderMode.STANDARD.name) ?: ReaderMode.STANDARD.name
        _readerMode.value = try { ReaderMode.valueOf(savedReaderModeStr) } catch (e: Exception) { ReaderMode.STANDARD }

        val savedThemeStr = prefs.getString("app_theme", ComicTheme.MINIMAL_DARK.name) ?: ComicTheme.MINIMAL_DARK.name
        _appTheme.value = try { ComicTheme.valueOf(savedThemeStr) } catch (e: Exception) { ComicTheme.MINIMAL_DARK }

        val savedFontStr = prefs.getString("app_font", ReaderFont.SANS_SERIF.name) ?: ReaderFont.SANS_SERIF.name
        _appFont.value = try { ReaderFont.valueOf(savedFontStr) } catch (e: Exception) { ReaderFont.SANS_SERIF }

        _appAnimationsEnabled.value = prefs.getBoolean("app_animations_enabled", false)
        _keepScreenAwakeDuringReading.value = prefs.getBoolean("keep_screen_awake_during_reading", true)

        val savedProgressModeStr = prefs.getString("reader_progress_mode", ReaderProgressMode.SCRUB_BAR.name) ?: ReaderProgressMode.SCRUB_BAR.name
        _readerProgressMode.value = try { ReaderProgressMode.valueOf(savedProgressModeStr) } catch (e: Exception) { ReaderProgressMode.SCRUB_BAR }

        _hideAnimatedBookmark.value = prefs.getBoolean("hide_animated_bookmark", false)
        _webtoonSnapToPage.value = prefs.getBoolean("webtoon_snap_to_page", false)
        _doublePageMode.value = prefs.getBoolean("double_page_mode", false)
        _isolateCoverPage.value = prefs.getBoolean("isolate_cover_page", true)
        _doublePageGutter.value = prefs.getFloat("double_page_gutter", 0f)

        val savedTransitionStr = prefs.getString("page_transition_mode", PageTransitionMode.SLIDE.name) ?: PageTransitionMode.SLIDE.name
        _pageTransitionMode.value = try { PageTransitionMode.valueOf(savedTransitionStr) } catch (e: Exception) { PageTransitionMode.SLIDE }

        _dimAlpha.value = prefs.getFloat("dim_alpha", 0f)
        _shieldAlpha.value = prefs.getFloat("shield_alpha", 0f)

        // Load cached statistics logs
        _statsPagesFlipped.value = prefs.getInt("stats_pages_flipped", 0)
        _statsTimeReadSeconds.value = prefs.getLong("stats_time_read_seconds", 0L)
        _statsComicsFinished.value = prefs.getInt("stats_comics_finished", 0)

        updatePermissionStatus(application)

        viewModelScope.launch {
            // Observe changes in database and push to UI
            repository.allComics.collectLatest { list ->
                _comics.value = list
                updatePermissionStatus(application)
            }
        }

        // Auto loading library from local storage at startup if folder uri exists
        val lastFolderStr = prefs.getString("last_scanned_folder_uri", null)
        _scannedFolderUri.value = lastFolderStr
        if (!lastFolderStr.isNullOrEmpty()) {
            viewModelScope.launch {
                _isLibraryScanning.value = true
                _scanProgress.value = 0
                _longOperationMessage.value = "Auto-loading library files: 0%"
                try {
                    val report = repository.scanFolderForComics(Uri.parse(lastFolderStr)) { loaded, total, name ->
                        val percentage = if (total > 0) (loaded * 100) / total else 0
                        _scanProgress.value = percentage
                        _longOperationMessage.value = "Processing $name... ($percentage% completed, $loaded/$total)"
                    }
                    _activeScanReport.value = report
                } catch (e: Exception) {
                    Log.e("ComicViewModel", "Error auto-scanning saved library", e)
                } finally {
                    _isLibraryScanning.value = false
                    _scanProgress.value = null
                    _longOperationMessage.value = null
                }
            }
        }
    }

    /**
     * Re-evaluates whether storage or SAF access is granted/acknowledged,
     * merging standard Android runtime storage checks with folder mapping persistence.
     */
    fun updatePermissionStatus(context: android.content.Context) {
        val granted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val prefs = context.getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            prefs.getBoolean("permission_granted_preference", false) || comics.value.isNotEmpty()
        } else {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        _isPermissionGrantedLocal.value = granted
    }

    fun setPermissionGrantedPref(context: android.content.Context, granted: Boolean) {
        val prefs = context.getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("permission_granted_preference", granted).apply()
        _isPermissionGrantedLocal.value = granted
    }

    fun setPageTurnMode(mode: PageTurnMode) {
        _pageTurnMode.value = mode
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("page_turn_mode", mode.name).apply()
    }

    fun setAppTheme(theme: ComicTheme) {
        _appTheme.value = theme
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("app_theme", theme.name).apply()
    }

    fun setAppFont(font: ReaderFont) {
        _appFont.value = font
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("app_font", font.name).apply()
    }

    fun setAppAnimationsEnabled(enabled: Boolean) {
        _appAnimationsEnabled.value = enabled
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("app_animations_enabled", enabled).apply()
    }

    fun setKeepScreenAwakeDuringReading(enabled: Boolean) {
        _keepScreenAwakeDuringReading.value = enabled
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("keep_screen_awake_during_reading", enabled).apply()
    }

    fun setReaderProgressMode(mode: ReaderProgressMode) {
        _readerProgressMode.value = mode
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("reader_progress_mode", mode.name).apply()
    }

    fun setHideAnimatedBookmark(hide: Boolean) {
        _hideAnimatedBookmark.value = hide
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("hide_animated_bookmark", hide).apply()
    }

    fun setWebtoonSnapToPage(enabled: Boolean) {
        _webtoonSnapToPage.value = enabled
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("webtoon_snap_to_page", enabled).apply()
    }

    fun setPageTransitionMode(mode: PageTransitionMode) {
        _pageTransitionMode.value = mode
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("page_transition_mode", mode.name).apply()
    }

    fun setDoublePageMode(enabled: Boolean) {
        _doublePageMode.value = enabled
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("double_page_mode", enabled).apply()
    }

    fun setIsolateCoverPage(isolate: Boolean) {
        _isolateCoverPage.value = isolate
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putBoolean("isolate_cover_page", isolate).apply()
    }

    fun setDoublePageGutter(gutter: Float) {
        _doublePageGutter.value = gutter
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putFloat("double_page_gutter", gutter).apply()
    }

    fun removeBookmarkForBook(comicId: Long, pageIndex: Int) {
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        val bKey = "bookmarks_for_$comicId"
        val bSet = prefs.getStringSet(bKey, emptySet()) ?: emptySet()
        val updated = bSet.toMutableSet()
        updated.remove(pageIndex.toString())
        prefs.edit().putStringSet(bKey, updated).apply()
        
        // Also update active session bookmarks if they are reading the active comic!
        val current = _readerState.value
        if (current is ReaderUiState.Active && current.comic.id == comicId) {
            _activeBookmarks.value = updated.mapNotNull { it.toIntOrNull() }.toSet()
        }
        
        _refreshTrigger.value += 1
    }

    /**
     * Completely resets library cache, deletes books metadata database records,
     * resets permission acknowledge preferences to start from a blank clean state.
     */
    fun clearAllLibraryData() {
        viewModelScope.launch {
            _isLibraryScanning.value = true
            _longOperationMessage.value = "Purging library shelf and cache..."
            try {
                // Clear DB items
                for (comic in _comics.value) {
                    repository.deleteComic(comic)
                    deleteComicLocalData(comic.id)
                }
                repository.cleanReadingDirectory()
                
                // Clear permissions configurations
                val context = getApplication<Application>()
                val prefs = context.getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit()
                    .remove("permission_granted_preference")
                    .remove("last_scanned_folder_uri")
                    .apply()
                _scannedFolderUri.value = null
                _isPermissionGrantedLocal.value = false
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error resetting data", e)
                _errorMessage.value = "Reset failed: ${e.localizedMessage}"
                playErrorSound()
            } finally {
                _isLibraryScanning.value = false
                _longOperationMessage.value = null
            }
        }
    }

    /**
     * Frees up phone memory by cleaning only the extracted cache files
     * while retaining all book lists, bookmarks, and favorite files.
     */
    fun cleanExtractionCache() {
        viewModelScope.launch {
            _isLibraryScanning.value = true
            _longOperationMessage.value = "Clearing temporary reading cache..."
            try {
                repository.cleanReadingDirectory()
                _errorMessage.value = "Temporary extraction cache cleared successfully!"
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error purging extraction cache", e)
                _errorMessage.value = "Failed to clear temp cache: ${e.localizedMessage}"
            } finally {
                _isLibraryScanning.value = false
                _longOperationMessage.value = null
            }
        }
    }


    /**
     * Imports a single file chosen via SAF file picker.
     */
    fun importSingleComic(uri: Uri) {
        viewModelScope.launch {
            _isLibraryScanning.value = true
            _longOperationMessage.value = "Importing comic file..."
            try {
                var fileName = "Unknown Comic"
                var size = 0L
                getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (cursor.moveToFirst()) {
                        if (nameIndex != -1) fileName = cursor.getString(nameIndex)
                        if (sizeIndex != -1) size = cursor.getLong(sizeIndex)
                    }
                }
                val imported = repository.importSingleComic(uri, fileName, size)
                if (imported == null) {
                    _errorMessage.value = "Failed to copy or scan comic archive."
                    playErrorSound()
                } else {
                    setPermissionGrantedPref(getApplication(), true)
                }
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error picking comic file", e)
                _errorMessage.value = "Import failed: ${e.localizedMessage}"
                playErrorSound()
            } finally {
                _isLibraryScanning.value = false
                _longOperationMessage.value = null
            }
        }
    }

    /**
     * Imports all CBR/CBZ files in a selected storage folder.
     */
    fun importFolder(treeUri: Uri) {
        viewModelScope.launch {
            _isLibraryScanning.value = true
            _scanProgress.value = 0
            _longOperationMessage.value = "Scanning folder: 0%"
            try {
                // Clear existing database entries first to avoid stale entries/metadata from other folders
                for (comic in _comics.value) {
                    repository.deleteComic(comic)
                    deleteComicLocalData(comic.id)
                }
                repository.cleanReadingDirectory()

                // Store the tree URI so we can auto-scan on startup
                val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit().putString("last_scanned_folder_uri", treeUri.toString()).apply()
                _scannedFolderUri.value = treeUri.toString()

                val report = repository.scanFolderForComics(treeUri) { loaded, total, name ->
                    val percentage = if (total > 0) (loaded * 100) / total else 0
                    _scanProgress.value = percentage
                    _longOperationMessage.value = "Importing $name... ($percentage% completed, $loaded/$total)"
                }
                _activeScanReport.value = report
                setPermissionGrantedPref(getApplication(), true)
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error scanning folder Uri", e)
                _errorMessage.value = "Folder scan failed: ${e.localizedMessage}"
                playErrorSound()
            } finally {
                _isLibraryScanning.value = false
                _scanProgress.value = null
                _longOperationMessage.value = null
            }
        }
    }

    /**
     * Prepares pages and opens the reader for a specified book.
     */
    fun openComic(comic: ComicBook, startPage: Int? = null) {
        viewModelScope.launch {
            _readerState.value = ReaderUiState.Loading
            _loadingProgress.value = 0
            _longOperationMessage.value = "Extracting pages to reading cache..."
            try {
                // Update timestamp for Recently Read
                val startReadingBook = comic.copy(lastReadTime = System.currentTimeMillis())
                repository.updateComic(startReadingBook)

                val pages = repository.prepareComicForReading(startReadingBook) { pct ->
                    _loadingProgress.value = pct
                }
                
                if (pages.isNotEmpty()) {
                    // Update session tracking variables
                    sessionStartTime = System.currentTimeMillis()
                    lastPageSeenTime = System.currentTimeMillis()
                    currentSessionAccumulatedSeconds = 0L

                    // Load bookmarks and snapshots for this comic book
                    val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
                    
                    // Bookmarks
                    val bKey = "bookmarks_for_${comic.id}"
                    val bSet = prefs.getStringSet(bKey, emptySet()) ?: emptySet()
                    _activeBookmarks.value = bSet.mapNotNull { it.toIntOrNull() }.toSet()

                    // Snapshots
                    val sKey = "snapshots_for_${comic.id}"
                    val sSet = prefs.getStringSet(sKey, emptySet()) ?: emptySet()
                    _activeSnapshots.value = sSet.mapNotNull { Snapshot.fromSerializedString(it) }.sortedBy { it.pageIndex }

                    // Sticky Notes
                    val snKey = "sticky_notes_for_${comic.id}"
                    val snSet = prefs.getStringSet(snKey, emptySet()) ?: emptySet()
                    _activeStickyNotes.value = snSet.mapNotNull { StickyNote.fromSerializedString(it) }.sortedBy { it.pageIndex }

                    // Restore read progress (page index) safely bounded to total pages
                    val restoredPage = if (startPage != null) {
                        if (startPage in pages.indices) startPage else 0
                    } else {
                        if (startReadingBook.currentPage in pages.indices) startReadingBook.currentPage else 0
                    }
                    _readerState.value = ReaderUiState.Active(
                        comic = startReadingBook,
                        pages = pages,
                        currentPage = restoredPage,
                        isUiVisible = true // Always display bars on startup, they hide on tap
                    )
                } else {
                    _readerState.value = ReaderUiState.Error("No readable image pages found inside this archive.")
                    playErrorSound()
                }
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error launching reader", e)
                _readerState.value = ReaderUiState.Error("Failed to parse archive: ${e.localizedMessage}")
                playErrorSound()
            } finally {
                _longOperationMessage.value = null
                _loadingProgress.value = null
            }
        }
    }

    /**
     * Saves user's reading page progress in real-time.
     */
    fun updatePageProgress(index: Int, visiblePages: List<Int> = emptyList()) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            if (index in current.pages.indices) {
                val lastPage = current.currentPage
                _readerState.value = current.copy(currentPage = index)
                
                // Track reading duration on the pages they just exited
                val now = System.currentTimeMillis()
                if (lastPageSeenTime > 0) {
                    val durationMs = now - lastPageSeenTime
                    val cappedDurationMs = minOf(durationMs, 180000L) // Cap at 3 minutes (180,000 ms)
                    
                    val pagesToLog = if (lastVisiblePages.isNotEmpty()) lastVisiblePages else listOf(lastPage)
                    pagesToLog.forEach { pageIdx ->
                        logPageUsage(current.comic.name, pageIdx, cappedDurationMs)
                    }
                    currentSessionAccumulatedSeconds += (cappedDurationMs / 1000L)
                    
                    // Increment page read flipped count only if stayed >= 5 seconds
                    if (cappedDurationMs >= 5000L) {
                        incrementPagesFlipped(pagesToLog.size)
                    }
                }
                lastPageSeenTime = now
                lastVisiblePages = visiblePages

                viewModelScope.launch {
                    val isLastPage = (index == current.pages.size - 1) && (current.pages.size > 0)
                    val wasCompletedAlready = current.comic.isCompleted
                    val shouldBeCompleted = wasCompletedAlready || isLastPage
                    
                    val updatedComic = current.comic.copy(
                        currentPage = index,
                        isCompleted = shouldBeCompleted
                    )
                    repository.updateComic(updatedComic)
                    
                    if (shouldBeCompleted && !wasCompletedAlready) {
                        incrementComicsFinished()
                    }
                }
            }
        }
    }

    /**
     * Toggles distraction-free reader overlay bars.
     */
    fun toggleReaderControls() {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            _readerState.value = current.copy(isUiVisible = !current.isUiVisible)
        }
    }

    /**
     * Closes comic reader and cleans temporary caches.
     */
    fun closeReader() {
        viewModelScope.launch {
            val current = _readerState.value
            if (current is ReaderUiState.Active) {
                val now = System.currentTimeMillis()
                if (lastPageSeenTime > 0) {
                    val durationMs = now - lastPageSeenTime
                    val cappedDurationMs = minOf(durationMs, 180000L) // Cap at 3 minutes (180,000 ms)
                    
                    val pagesToLog = if (lastVisiblePages.isNotEmpty()) lastVisiblePages else listOf(current.currentPage)
                    pagesToLog.forEach { pageIdx ->
                        logPageUsage(current.comic.name, pageIdx, cappedDurationMs)
                    }
                    currentSessionAccumulatedSeconds += (cappedDurationMs / 1000L)
                    
                    if (cappedDurationMs >= 5000L) {
                        incrementPagesFlipped(pagesToLog.size)
                    }
                }
            }
            lastPageSeenTime = 0L
            lastVisiblePages = emptyList()

            _readerState.value = ReaderUiState.Closed
            _loadingProgress.value = null
            repository.cleanReadingDirectory()
            saveSessionTime()
        }
    }

    /**
     * Deletes a comic permanently from library shelf.
     */
    fun deleteComic(comic: ComicBook) {
        viewModelScope.launch {
            _longOperationMessage.value = "Deleting ${comic.name}..."
            try {
                repository.deleteComic(comic)
                deleteComicLocalData(comic.id)
                _refreshTrigger.value += 1
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error deleting comic", e)
                _errorMessage.value = "Failed to delete book: ${e.localizedMessage}"
                playErrorSound()
            } finally {
                _longOperationMessage.value = null
            }
        }
    }

    fun deleteComicLocalData(comicId: Long) {
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit()
            .remove("bookmarks_for_$comicId")
            .remove("snapshots_for_$comicId")
            .remove("sticky_notes_for_$comicId")
            .apply()
    }

    // --- ADDITIONAL CUSTOM READ FEATURES ---

    fun setReaderMode(mode: ReaderMode) {
        _readerMode.value = mode
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putString("reader_mode", mode.name).apply()
    }

    fun setDimAlpha(alpha: Float) {
        _dimAlpha.value = alpha
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putFloat("dim_alpha", alpha).apply()
    }

    fun setShieldAlpha(alpha: Float) {
        _shieldAlpha.value = alpha
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putFloat("shield_alpha", alpha).apply()
    }

    /**
     * Toggles a bookmark state on/off for the given page index of the active comic.
     */
    fun toggleBookmarkForActiveBook(pageIndex: Int) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val updated = _activeBookmarks.value.toMutableSet()
            if (updated.contains(pageIndex)) {
                updated.remove(pageIndex)
            } else {
                updated.add(pageIndex)
            }
            _activeBookmarks.value = updated

            // Persist to SharedPreferences
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            val bKey = "bookmarks_for_$comicId"
            prefs.edit().putStringSet(bKey, updated.map { it.toString() }.toSet()).apply()
            
            // Sync home screen global bookmarks lists
            _refreshTrigger.value += 1
        }
    }

    /**
     * Adds a note snapshot at the current page index.
     */
    fun addSnapshotForActiveBook(pageIndex: Int, note: String) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val newSnapshot = Snapshot(pageIndex, System.currentTimeMillis(), note.trim())
            val updated = _activeSnapshots.value.toMutableList()
            
            // Remove any existing snapshot on this page index to avoid duplicates, then add new
            updated.removeAll { it.pageIndex == pageIndex }
            updated.add(newSnapshot)
            updated.sortBy { it.pageIndex }
            _activeSnapshots.value = updated

            // Persist
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            val sKey = "snapshots_for_$comicId"
            prefs.edit().putStringSet(sKey, updated.map { it.toSerializedString() }.toSet()).apply()
        }
    }

    /**
     * Deletes a saved note snapshot.
     */
    fun deleteSnapshotForActiveBook(snapshot: Snapshot) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val updated = _activeSnapshots.value.toMutableList()
            updated.removeAll { it.pageIndex == snapshot.pageIndex }
            _activeSnapshots.value = updated

            // Persist
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            val sKey = "snapshots_for_$comicId"
            prefs.edit().putStringSet(sKey, updated.map { it.toSerializedString() }.toSet()).apply()
        }
    }

    /**
     * Adds a custom resizable / draggable sticky notes.
     */
    fun addStickyNoteForActiveBook(pageIndex: Int, text: String, x: Float, y: Float, w: Float, h: Float, font: String, color: String) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val newNote = StickyNote(
                id = java.util.UUID.randomUUID().toString(),
                pageIndex = pageIndex,
                text = text.trim(),
                xFraction = x.coerceIn(0f, 1f),
                yFraction = y.coerceIn(0f, 1f),
                widthFraction = w.coerceIn(0.1f, 0.9f),
                heightFraction = h.coerceIn(0.05f, 0.9f),
                fontName = font,
                colorHex = color
            )
            val updated = _activeStickyNotes.value.toMutableList()
            updated.add(newNote)
            _activeStickyNotes.value = updated

            // Persist
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            val snKey = "sticky_notes_for_$comicId"
            prefs.edit().putStringSet(snKey, updated.map { it.toSerializedString() }.toSet()).apply()
        }
    }

    /**
     * Updates an existing sticky note configuration (text, font, color, bounds).
     */
    fun updateStickyNoteForActiveBook(note: StickyNote) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val updated = _activeStickyNotes.value.toMutableList()
            val idx = updated.indexOfFirst { it.id == note.id }
            if (idx != -1) {
                updated[idx] = note
                _activeStickyNotes.value = updated

                // Persist
                val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
                val snKey = "sticky_notes_for_$comicId"
                prefs.edit().putStringSet(snKey, updated.map { it.toSerializedString() }.toSet()).apply()
            }
        }
    }

    /**
     * Deletes a loaded sticky note by ID.
     */
    fun deleteStickyNoteForActiveBook(noteId: String) {
        val current = _readerState.value
        if (current is ReaderUiState.Active) {
            val comicId = current.comic.id
            val updated = _activeStickyNotes.value.toMutableList()
            updated.removeAll { it.id == noteId }
            _activeStickyNotes.value = updated

            // Persist
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            val snKey = "sticky_notes_for_$comicId"
            prefs.edit().putStringSet(snKey, updated.map { it.toSerializedString() }.toSet()).apply()
            _refreshTrigger.value += 1
        }
    }

    fun removeStickyNoteForBook(comicId: Long, noteId: String) {
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        val snKey = "sticky_notes_for_$comicId"
        val snSet = prefs.getStringSet(snKey, emptySet()) ?: emptySet()
        val updated = snSet.mapNotNull { StickyNote.fromSerializedString(it) }.toMutableList()
        updated.removeAll { it.id == noteId }
        prefs.edit().putStringSet(snKey, updated.map { it.toSerializedString() }.toSet()).apply()
        _refreshTrigger.value += 1
        
        // Also if active, sync state
        val current = _readerState.value
        if (current is ReaderUiState.Active && current.comic.id == comicId) {
            _activeStickyNotes.value = updated
        }
    }

    /**
     * Updates comic tags and status filters (isFavorite, isCompleted) inside database.
     */
    fun updateComicTagsAndStatus(comic: ComicBook, tags: String, isFavorite: Boolean, isCompleted: Boolean) {
        viewModelScope.launch {
            _longOperationMessage.value = "Updating shelf labels..."
            try {
                val updated = comic.copy(
                    tags = tags.trim(),
                    isFavorite = isFavorite,
                    isCompleted = isCompleted
                )
                repository.updateComic(updated)

                // If a comic is marked as completed just now, bump the statistic!
                if (isCompleted && !comic.isCompleted) {
                    incrementComicsFinished()
                }
            } catch (e: Exception) {
                Log.e("ComicViewModel", "Error updating tags", e)
                _errorMessage.value = "Failed to update labels: ${e.localizedMessage}"
                playErrorSound()
            } finally {
                _longOperationMessage.value = null
            }
        }
    }

    /**
     * Dismisses the active full error popups.
     */
    fun dismissErrorMessage() {
        _errorMessage.value = null
    }

    /**
     * Plays the default system feedback notification sound,
     * fallback to standard ToneGenerator beep on error.
     */
    fun playErrorSound() {
        try {
            val context = getApplication<Application>()
            val notification = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val r = RingtoneManager.getRingtone(context, notification)
            if (r != null) {
                r.play()
            } else {
                throw Exception("Ringtone is null")
            }
        } catch (e: Exception) {
            try {
                // Double pip beep
                val toneG = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100)
                toneG.startTone(ToneGenerator.TONE_CDMA_PIP, 200)
            } catch (ex: Exception) {
                Log.e("ComicViewModel", "Error playing backup tone", ex)
            }
        }
    }

    // --- STATISTICS RECORDING UTILITIES ---

    private fun incrementPagesFlipped(count: Int = 1) {
        val newCount = _statsPagesFlipped.value + count
        _statsPagesFlipped.value = newCount
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putInt("stats_pages_flipped", newCount).apply()
    }

    private fun incrementComicsFinished() {
        val newCount = _statsComicsFinished.value + 1
        _statsComicsFinished.value = newCount
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
        prefs.edit().putInt("stats_comics_finished", newCount).apply()
    }

    private fun saveSessionTime() {
        if (currentSessionAccumulatedSeconds > 0L) {
            val totalSeconds = _statsTimeReadSeconds.value + currentSessionAccumulatedSeconds
            _statsTimeReadSeconds.value = totalSeconds
            val prefs = getApplication<Application>().getSharedPreferences("comic_reader_prefs", android.content.Context.MODE_PRIVATE)
            prefs.edit().putLong("stats_time_read_seconds", totalSeconds).apply()
            
            currentSessionAccumulatedSeconds = 0L // reset
        }
        sessionStartTime = 0L // reset
    }

    fun logPageUsage(bookName: String, pageIndex: Int, durationMs: Long) {
        if (durationMs <= 0 || bookName.isEmpty()) return
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_page_timings", android.content.Context.MODE_PRIVATE)
        val key = "${bookName}_page_${pageIndex}"
        val existing = prefs.getLong(key, 0L)
        prefs.edit().putLong(key, existing + durationMs).apply()
    }

    fun getLongestReadHighlights(): List<Pair<String, Long>> {
        val prefs = getApplication<Application>().getSharedPreferences("comic_reader_page_timings", android.content.Context.MODE_PRIVATE)
        val allEntries = prefs.all
        return allEntries.mapNotNull { (key, value) ->
            try {
                if (value is Long) {
                    key to value
                } else if (value is Int) {
                    key to value.toLong()
                } else {
                    null
                }
            } catch (e: Exception) {
                null
            }
        }.sortedByDescending { it.second }
    }
}

// Inline serializable Snapshot definition
data class Snapshot(val pageIndex: Int, val timestamp: Long, val note: String) {
    fun toSerializedString(): String {
        return "$pageIndex::$timestamp::${note.replace("::", " ")}"
    }
    companion object {
        fun fromSerializedString(str: String): Snapshot? {
            val parts = str.split("::")
            if (parts.size >= 2) {
                val pageIndex = parts[0].toIntOrNull() ?: return null
                val timestamp = parts[1].toLongOrNull() ?: return null
                val note = if (parts.size >= 3) parts[2] else ""
                return Snapshot(pageIndex, timestamp, note)
            }
            return null
        }
    }
}

/**
 * Interactive curved and serializable StickyNote configurations.
 */
data class StickyNote(
    val id: String = java.util.UUID.randomUUID().toString(),
    val pageIndex: Int,
    val text: String,
    val xFraction: Float = 0.3f,
    val yFraction: Float = 0.3f,
    val widthFraction: Float = 0.4f,
    val heightFraction: Float = 0.2f,
    val fontName: String = "Serif", // Serif, Monospace, SansSerif, Cursive
    val colorHex: String = "#FFF59D" // Pastel Yellow
) {
    fun toSerializedString(): String {
        val obj = org.json.JSONObject()
        obj.put("id", id)
        obj.put("pageIndex", pageIndex)
        obj.put("text", text)
        obj.put("xFraction", xFraction.toDouble())
        obj.put("yFraction", yFraction.toDouble())
        obj.put("widthFraction", widthFraction.toDouble())
        obj.put("heightFraction", heightFraction.toDouble())
        obj.put("fontName", fontName)
        obj.put("colorHex", colorHex)
        return obj.toString()
    }

    companion object {
        fun fromSerializedString(str: String): StickyNote? {
            return try {
                val obj = org.json.JSONObject(str)
                StickyNote(
                    id = obj.optString("id", java.util.UUID.randomUUID().toString()),
                    pageIndex = obj.getInt("pageIndex"),
                    text = obj.getString("text"),
                    xFraction = obj.optDouble("xFraction", 0.3).toFloat(),
                    yFraction = obj.optDouble("yFraction", 0.3).toFloat(),
                    widthFraction = obj.optDouble("widthFraction", 0.4).toFloat(),
                    heightFraction = obj.optDouble("heightFraction", 0.2).toFloat(),
                    fontName = obj.optString("fontName", "Serif"),
                    colorHex = obj.optString("colorHex", "#FFF59D")
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * Bridge payload mapping bookmarks globally.
 */
data class GlobalBookmarkItem(
    val comic: ComicBook,
    val pageIndex: Int
)

data class GlobalStickyNoteItem(
    val comic: ComicBook,
    val stickyNote: StickyNote
)
