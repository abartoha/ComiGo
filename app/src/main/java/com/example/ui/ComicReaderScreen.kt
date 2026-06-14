package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Size
import com.example.data.ComicBook
import com.example.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@androidx.compose.runtime.Composable
fun rememberPhysicsFlingBehavior(): androidx.compose.foundation.gestures.FlingBehavior {
    val decaySpec = rememberSplineBasedDecay<Float>()
    return androidx.compose.runtime.remember(decaySpec) {
        object : androidx.compose.foundation.gestures.FlingBehavior {
            override suspend fun androidx.compose.foundation.gestures.ScrollScope.performFling(initialVelocity: Float): Float {
                var velocityLeft = initialVelocity
                if (Math.abs(initialVelocity) > 1f) {
                    var lastValue = 0f
                    androidx.compose.animation.core.AnimationState(
                        initialValue = 0f,
                        initialVelocity = initialVelocity
                    ).animateDecay(decaySpec) {
                        val delta = value - lastValue
                        val consumed = scrollBy(delta)
                        lastValue = value
                        velocityLeft = velocity
                        if (Math.abs(consumed - delta) > 0.5f) {
                            cancelAnimation()
                        }
                    }
                }
                return velocityLeft
            }
        }
    }
}

fun formatLogicalPageProgress(
    visiblePages: List<Int>,
    logicalPageRanges: List<IntRange>,
    totalLogicalPages: Int
): String {
    if (logicalPageRanges.isEmpty() || totalLogicalPages <= 0) return "0 / 0"
    val ranges = visiblePages.mapNotNull { logicalPageRanges.getOrNull(it) }
    if (ranges.isEmpty()) {
        val fallback = (visiblePages.firstOrNull() ?: 0) + 1
        return "$fallback / $totalLogicalPages"
    }
    
    val minLogical = ranges.minOf { it.first }
    val maxLogical = ranges.maxOf { it.last }
    
    return if (minLogical == maxLogical) {
        "$minLogical / $totalLogicalPages"
    } else {
        "$minLogical-$maxLogical / $totalLogicalPages"
    }
}

fun formatLogicalProgressLabel(
    visiblePages: List<Int>,
    logicalPageRanges: List<IntRange>,
    totalLogicalPages: Int
): String {
    if (logicalPageRanges.isEmpty() || totalLogicalPages <= 0) return "Progress: 0 of 0"
    val ranges = visiblePages.mapNotNull { logicalPageRanges.getOrNull(it) }
    if (ranges.isEmpty()) {
        val fallback = (visiblePages.firstOrNull() ?: 0) + 1
        return "Progress: $fallback of $totalLogicalPages"
    }
    
    val minLogical = ranges.minOf { it.first }
    val maxLogical = ranges.maxOf { it.last }
    
    return if (minLogical == maxLogical) {
        "Progress: $minLogical of $totalLogicalPages"
    } else {
        "Progress: $minLogical-$maxLogical of $totalLogicalPages"
    }
}

data class PageSpread(
    val spreadIndex: Int,
    val pages: List<ComicPageInfo>
)

data class ComicPageInfo(
    val pageIndex: Int,
    val path: String,
    val aspectRatio: Float
)

fun generateSpreads(
    pages: List<String>,
    pageAspectRatios: Map<String, Float>,
    doublePageMode: Boolean,
    isolateCoverPage: Boolean
): List<PageSpread> {
    if (!doublePageMode) {
        return pages.mapIndexed { index, path ->
            PageSpread(
                spreadIndex = index,
                pages = listOf(ComicPageInfo(index, path, pageAspectRatios[path] ?: 0.7f))
            )
        }
    }

    val spreads = mutableListOf<PageSpread>()
    var i = 0
    val total = pages.size

    // Rule 1: Cover-page isolation support
    if (isolateCoverPage && total > 0) {
        val path = pages[0]
        val ratio = pageAspectRatios[path] ?: 0.7f
        spreads.add(
            PageSpread(
                spreadIndex = spreads.size,
                pages = listOf(ComicPageInfo(0, path, ratio))
            )
        )
        i = 1
    }

    while (i < total) {
        val path1 = pages[i]
        val ratio1 = pageAspectRatios[path1] ?: 0.7f
        val isWide1 = ratio1 >= 1.0f

        // Wide pages must never be paired with another page and should occupy the full spread by themselves.
        if (isWide1) {
            spreads.add(
                PageSpread(
                    spreadIndex = spreads.size,
                    pages = listOf(ComicPageInfo(i, path1, ratio1))
                )
            )
            i++
            continue
        }

        if (i + 1 < total) {
            val path2 = pages[i + 1]
            val ratio2 = pageAspectRatios[path2] ?: 0.7f
            val isWide2 = ratio2 >= 1.0f

            if (isWide2) {
                // Since page 2 is wide, we cannot pair it. We must render page 1 alone, then let page 2 be its own spread!
                spreads.add(
                    PageSpread(
                        spreadIndex = spreads.size,
                        pages = listOf(ComicPageInfo(i, path1, ratio1))
                    )
                )
                i++
            } else {
                // Both pages are portrait/normal. Pair them!
                spreads.add(
                    PageSpread(
                        spreadIndex = spreads.size,
                        pages = listOf(
                            ComicPageInfo(i, path1, ratio1),
                            ComicPageInfo(i + 1, path2, ratio2)
                        )
                    )
                )
                i += 2
            }
        } else {
            // Last remaining single page
            spreads.add(
                PageSpread(
                    spreadIndex = spreads.size,
                    pages = listOf(ComicPageInfo(i, path1, ratio1))
                )
            )
            i++
        }
    }

    return spreads
}

fun formatProgressLabel(activePageIndex: Int, totalPages: Int): String {
    return "Progress: ${activePageIndex + 1} of $totalPages"
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ComicReaderScreen(
    state: ReaderUiState.Active,
    viewModel: ComicViewModel,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    
    androidx.activity.compose.BackHandler {
        viewModel.closeReader()
    }
    
    val context = androidx.compose.ui.platform.LocalContext.current
    val keepScreenAwakeDuringReading by viewModel.keepScreenAwakeDuringReading.collectAsState()
    
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    
    androidx.compose.runtime.LaunchedEffect(state.isUiVisible) {
        if (!state.isUiVisible) {
            focusManager.clearFocus()
        }
    }
    
    androidx.compose.runtime.DisposableEffect(keepScreenAwakeDuringReading) {
        val activity = context as? android.app.Activity
        if (keepScreenAwakeDuringReading && activity != null) {
            activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (activity != null) {
                activity.window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    
    // Core Layout and paging modes
    val readerMode by viewModel.readerMode.collectAsState()
    val pageTurnMode by viewModel.pageTurnMode.collectAsState()
    val appAnimationsEnabled by viewModel.appAnimationsEnabled.collectAsState()
    val readerProgressMode by viewModel.readerProgressMode.collectAsState()
    val pageTransitionMode by viewModel.pageTransitionMode.collectAsState()
    
    // Screen Overlays (Dimming & Ambient Protection Filter)
    val dimAlpha by viewModel.dimAlpha.collectAsState()
    val shieldAlpha by viewModel.shieldAlpha.collectAsState()
    
    // Saved Bookmarks & Highlights Lists
    val activeBookmarks by viewModel.activeBookmarks.collectAsState()
    val activeStickyNotes by viewModel.activeStickyNotes.collectAsState()

    // Interactive state helpers
    var activePageScale by remember { mutableStateOf(1f) }
    var showAdjustmentsDialog by remember { mutableStateOf(false) }
    var showBookmarksDrawer by remember { mutableStateOf(false) }
    var scrubbingActiveSpreadIndex by remember { mutableStateOf<Int?>(null) }

    val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

    // Caching for seamless webtoon and custom modes aspect calculations using SnapshotStateMap
    val pageAspectRatios = remember(state.pages) {
        androidx.compose.runtime.mutableStateMapOf<String, Float>()
    }

    LaunchedEffect(state.pages) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val tempMap = mutableMapOf<String, Float>()
            state.pages.forEach { path ->
                if (!pageAspectRatios.containsKey(path)) {
                    val options = android.graphics.BitmapFactory.Options().apply {
                        inJustDecodeBounds = true
                    }
                    android.graphics.BitmapFactory.decodeFile(path, options)
                    if (options.outWidth > 0 && options.outHeight > 0) {
                        tempMap[path] = options.outWidth.toFloat() / options.outHeight.toFloat()
                    }
                }
            }
            if (tempMap.isNotEmpty()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    pageAspectRatios.putAll(tempMap)
                }
            }
        }
    }

    val doublePageMode by viewModel.doublePageMode.collectAsState()
    val isolateCoverPage by viewModel.isolateCoverPage.collectAsState()
    val doublePageGutter by viewModel.doublePageGutter.collectAsState()

    // Generate Spreads dynamically based on pages, loaded aspect ratios (using size to avoid recreation), and double-page configurations
    val spreads = remember(state.pages, pageAspectRatios.size, doublePageMode, isolateCoverPage) {
        generateSpreads(state.pages, pageAspectRatios, doublePageMode, isolateCoverPage)
    }

    // Map physical page indexes to logical pages (wide landscape spreads count as 2 pages)
    val logicalPageRanges = remember(state.pages, pageAspectRatios.size) {
        val list = mutableListOf<IntRange>()
        var currentLogicalIndex = 1
        state.pages.forEach { path ->
            val ratio = pageAspectRatios[path] ?: 0.7f
            val isWide = ratio >= 1.0f
            if (isWide) {
                list.add(currentLogicalIndex..(currentLogicalIndex + 1))
                currentLogicalIndex += 2
            } else {
                list.add(currentLogicalIndex..currentLogicalIndex)
                currentLogicalIndex += 1
            }
        }
        list
    }

    val totalLogicalPages = remember(logicalPageRanges) {
        logicalPageRanges.lastOrNull()?.last ?: state.pages.size
    }

    // Map initial raw page index to matching spread index
    val initialPagerPage = remember(spreads) {
        val indexInSpread = spreads.indexOfFirst { spread ->
            spread.pages.any { it.pageIndex == state.currentPage }
        }
        if (indexInSpread != -1) indexInSpread else 0
    }

    // Standard paginated controllers (mapped to spreads in paginated modes)
    val pagerState = rememberPagerState(
        initialPage = initialPagerPage,
        pageCount = { spreads.size }
    )

    // Continuous scroll webtoon controller
    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = state.currentPage
    )

    // Synchronize active page indices correctly back into state management (spread-aware)
    val activePageIndex = remember(readerMode, pagerState.currentPage, lazyListState.firstVisibleItemIndex, spreads) {
        if (readerMode == ReaderMode.WEBTOON) {
            lazyListState.firstVisibleItemIndex
        } else {
            val spread = spreads.getOrNull(pagerState.currentPage)
            spread?.pages?.firstOrNull()?.pageIndex ?: state.currentPage
        }
    }

    val currentVisiblePagesList = remember(readerMode, pagerState.currentPage, lazyListState.firstVisibleItemIndex, spreads) {
        if (readerMode == ReaderMode.WEBTOON) {
            listOf(lazyListState.firstVisibleItemIndex)
        } else {
            val spread = spreads.getOrNull(pagerState.currentPage)
            spread?.pages?.map { it.pageIndex } ?: listOf(activePageIndex)
        }
    }

    // Track pages currently visible dynamically (allows real-time updates of labels while sliding/scrubbing seek bar, without committing heavy load scrolls)
    val displayVisiblePages = remember(scrubbingActiveSpreadIndex, currentVisiblePagesList, spreads, readerMode, doublePageMode) {
        val scrub = scrubbingActiveSpreadIndex
        if (scrub != null) {
            if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                spreads.getOrNull(scrub)?.pages?.map { it.pageIndex } ?: listOf(activePageIndex)
            } else {
                listOf(scrub)
            }
        } else {
            currentVisiblePagesList
        }
    }

    LaunchedEffect(activePageIndex) {
        if (activePageIndex != state.currentPage && activePageIndex in state.pages.indices) {
            viewModel.updatePageProgress(activePageIndex, currentVisiblePagesList)
        }
    }

    // Synchronize scroll/pager state when reader starts, layout preferences change, or spreads finish loading asynchronously
    LaunchedEffect(readerMode, spreads) {
        if (readerMode == ReaderMode.WEBTOON) {
            if (lazyListState.firstVisibleItemIndex != state.currentPage) {
                lazyListState.scrollToItem(state.currentPage)
            }
        } else {
            val targetSpread = spreads.indexOfFirst { spread ->
                spread.pages.any { it.pageIndex == state.currentPage }
            }
            if (targetSpread in spreads.indices && targetSpread != pagerState.currentPage) {
                pagerState.scrollToPage(targetSpread)
            }
        }
    }

    // Efficient background image preloading for adjacent spreads to guarantee seamless visual transitions
    val activeContext = LocalContext.current
    LaunchedEffect(pagerState.currentPage, spreads) {
        val nextSpreads = listOf(pagerState.currentPage + 1, pagerState.currentPage - 1)
        nextSpreads.forEach { spreadIndex ->
            if (spreadIndex in spreads.indices) {
                spreads[spreadIndex].pages.forEach { pageInfo ->
                    val preloadRequest = ImageRequest.Builder(activeContext)
                        .data(File(pageInfo.path))
                        .size(Size.ORIGINAL)
                        .precision(coil.size.Precision.EXACT)
                        .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
                        .allowHardware(true)
                        .build()
                    coil.Coil.imageLoader(activeContext).enqueue(preloadRequest)
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .drawWithContent {
                // Render original contents first
                drawContent()
                // Layer on black nighttime dim filter
                if (dimAlpha > 0f) {
                    drawRect(Color.Black.copy(alpha = dimAlpha))
                }
                // Layer on comfortable soft-amber strain shielding tint
                if (shieldAlpha > 0f) {
                    drawRect(Color(0xFFFF9800).copy(alpha = shieldAlpha * 0.45f))
                }
            }
    ) {
        if (readerMode == ReaderMode.WEBTOON) {
            val webtoonSnapToPage by viewModel.webtoonSnapToPage.collectAsState()
            val snapFlingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(lazyListState)
            val activeFlingBehavior = if (webtoonSnapToPage) snapFlingBehavior else rememberPhysicsFlingBehavior()

            // Webtoon Scroll Layout
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                flingBehavior = activeFlingBehavior,
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                items(state.pages.size, key = { index -> state.pages[index] }) { pageIndex ->
                    val pagePath = state.pages[pageIndex]
                    val context = LocalContext.current
                    val aspectRatio = pageAspectRatios[pagePath] ?: 0.7f
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspectRatio)
                            .pointerInput(pagePath) {
                                detectTapGestures(
                                    onTap = { viewModel.toggleReaderControls() }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        AsyncImage(
                            model = remember(pagePath) {
                                coil.request.ImageRequest.Builder(context)
                                    .data(File(pagePath))
                                    .size(coil.size.Size.ORIGINAL)
                                    .precision(coil.size.Precision.EXACT)
                                    .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
                                    .allowHardware(true)
                                    .crossfade(true)
                                    .build()
                            },
                            contentDescription = "Webtoon Page $pageIndex",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        } else {
            // Standard and Manga horizontal modes using spread-generation layer
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                userScrollEnabled = (activePageScale == 1f && pageTurnMode != PageTurnMode.TAP_ONLY),
                reverseLayout = (readerMode == ReaderMode.MANGA),
                key = { index -> 
                    val s = spreads.getOrNull(index)
                    s?.pages?.joinToString("_") { it.path } ?: index.toString()
                }
            ) { pageIndex ->
                val hideAnimatedBookmark by viewModel.hideAnimatedBookmark.collectAsState()

                if (pageIndex in spreads.indices) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = ((pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction)
                                val absOffset = kotlin.math.abs(pageOffset)
                                
                                if (pageTransitionMode == PageTransitionMode.FADE) {
                                    translationX = pageOffset * size.width
                                    alpha = 1f - absOffset.coerceIn(0f, 1f)
                                } else {
                                    alpha = 1f
                                    translationX = 0f
                                }
                            }
                    ) {
                        val spread = spreads[pageIndex]
                        val isCurrentPage = pagerState.currentPage == pageIndex
                        
                        ComicReaderSpreadItem(
                            spread = spread,
                            doublePageGutter = doublePageGutter,
                            isCurrentPage = isCurrentPage,
                            pageTurnMode = pageTurnMode,
                            readerMode = readerMode,
                            activeBookmarks = activeBookmarks,
                            activeStickyNotes = activeStickyNotes,
                            onToggleBookmark = { idx -> viewModel.toggleBookmarkForActiveBook(idx) },
                            onUpdateStickyNote = { viewModel.updateStickyNoteForActiveBook(it) },
                            onDeleteStickyNote = { id -> viewModel.deleteStickyNoteForActiveBook(id) },
                            onScaleChanged = { scale ->
                                if (isCurrentPage) {
                                    activePageScale = scale
                                }
                            },
                            onCenterTap = { viewModel.toggleReaderControls() },
                            onLeftTap = {
                                val target = if (readerMode == ReaderMode.MANGA) pagerState.currentPage + 1 else pagerState.currentPage - 1
                                if (target in spreads.indices) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(target)
                                    }
                                }
                            },
                            onRightTap = {
                                val target = if (readerMode == ReaderMode.MANGA) pagerState.currentPage - 1 else pagerState.currentPage + 1
                                if (target in spreads.indices) {
                                    coroutineScope.launch {
                                        pagerState.animateScrollToPage(target)
                                    }
                                }
                            },
                            animationsEnabled = appAnimationsEnabled,
                            hideAnimatedBookmark = hideAnimatedBookmark,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }

        // Distraction-free state page overlay
        AnimatedVisibility(
            visible = !state.isUiVisible && activePageScale == 1f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = formatLogicalPageProgress(displayVisiblePages, logicalPageRanges, totalLogicalPages),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // TOP Immersive Control Bar
        AnimatedVisibility(
            visible = state.isUiVisible,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
                    .statusBarsPadding()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = if (isLandscape) 4.dp else 12.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        IconButton(
                            onClick = { viewModel.closeReader() },
                            modifier = Modifier.testTag("button_back_library")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Return to shelf",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.comic.name,
                                style = if (isLandscape) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Mode: ${readerMode.displayName} • " + formatLogicalProgressLabel(displayVisiblePages, logicalPageRanges, totalLogicalPages),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp
                            )
                        }

                        // Bookmark action in top bar for quick toggling
                        val isBookmarked = activeBookmarks.contains(activePageIndex)
                        IconButton(
                            onClick = { viewModel.toggleBookmarkForActiveBook(activePageIndex) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = "Save Page Bookmark",
                                tint = if (isBookmarked) Color(0xFFFFD700) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            )
                        }

                        // Add Stick Note pushpin action
                        IconButton(
                            onClick = {
                                viewModel.addStickyNoteForActiveBook(
                                    pageIndex = activePageIndex,
                                    text = "Tap me to edit! 📝\n\n- Drag my body to move me.\n- Drag my bottom-right grip to resize.",
                                    x = 0.28f,
                                    y = 0.28f,
                                    w = 0.44f,
                                    h = 0.22f,
                                    font = "Cursive",
                                    color = "#FFF59D"
                                )
                            }
                        ) {
                            Text("📌", fontSize = 20.sp)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            }
        }

        // BOTTOM Immersive Control Bar
        AnimatedVisibility(
            visible = state.isUiVisible,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            ) {
                if (isLandscape && readerProgressMode == ReaderProgressMode.SCRUB_BAR) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = 12.dp,
                                vertical = 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 1. Settings icon
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Display Filters",
                            modifier = Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = false),
                                    onClick = { showAdjustmentsDialog = true }
                                ),
                            tint = MaterialTheme.colorScheme.onSurface
                        )

                        // 2. Bookmarks list drawer trigger
                        Icon(
                            imageVector = Icons.Default.List,
                            contentDescription = "Bookmarks Drawer",
                            modifier = Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = false),
                                    onClick = { showBookmarksDrawer = true }
                                ),
                            tint = MaterialTheme.colorScheme.onSurface
                        )

                        // 3. Page turn gestures trigger
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Configure Gestures",
                            modifier = Modifier
                                .size(24.dp)
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = false),
                                    onClick = {
                                        val nextMode = when (pageTurnMode) {
                                            PageTurnMode.BOTH -> PageTurnMode.SWIPE_ONLY
                                            PageTurnMode.SWIPE_ONLY -> PageTurnMode.TAP_ONLY
                                            PageTurnMode.TAP_ONLY -> PageTurnMode.BOTH
                                        }
                                        viewModel.setPageTurnMode(nextMode)
                                    }
                                ),
                            tint = MaterialTheme.colorScheme.onSurface
                        )

                        // 4. Current page tracker
                        Text(
                            text = if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                                val ranges = displayVisiblePages.mapNotNull { logicalPageRanges.getOrNull(it) }
                                if (ranges.isEmpty()) {
                                    "P.${activePageIndex + 1}"
                                } else {
                                    val minLogical = ranges.minOf { it.first }
                                    val maxLogical = ranges.maxOf { it.last }
                                    if (minLogical == maxLogical) "P.$minLogical" else "P.$minLogical-$maxLogical"
                                }
                            } else {
                                val idx = displayVisiblePages.firstOrNull() ?: activePageIndex
                                val range = logicalPageRanges.getOrNull(idx) ?: (idx + 1..idx + 1)
                                if (range.first == range.last) "P.${range.first}" else "P.${range.first}-${range.last}"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 2.dp)
                        )

                        // 5. Scrubber seek bar (grows to use remaining space)
                        val scrubIndex = if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                            spreads.indexOfFirst { spread -> spread.pages.any { it.pageIndex == activePageIndex } }.coerceAtLeast(0)
                        } else {
                            activePageIndex
                        }
                        val scrubTotal = if (doublePageMode && readerMode != ReaderMode.WEBTOON) spreads.size else state.pages.size

                        TouchResponsiveScrubber(
                            selectedIndex = scrubIndex,
                            totalCount = scrubTotal,
                            animationsEnabled = appAnimationsEnabled,
                            onScrubbing = { tempIndex ->
                                scrubbingActiveSpreadIndex = tempIndex
                            },
                            onValueChange = { targetVal ->
                                coroutineScope.launch {
                                    if (readerMode == ReaderMode.WEBTOON) {
                                        lazyListState.scrollToItem(targetVal)
                                    } else {
                                        if (doublePageMode) {
                                            if (targetVal in spreads.indices) {
                                                pagerState.scrollToPage(targetVal)
                                            }
                                        } else {
                                            if (targetVal in state.pages.indices) {
                                                pagerState.scrollToPage(targetVal)
                                            }
                                        }
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(20.dp)
                                .padding(horizontal = 4.dp)
                        )

                        // 6. Max pages PROGRESS label
                        val percent = if (totalLogicalPages > 0) {
                            val currentIdx = displayVisiblePages.firstOrNull() ?: activePageIndex
                            val currentLogical = logicalPageRanges.getOrNull(currentIdx)?.first ?: (currentIdx + 1)
                            (currentLogical.toFloat() / totalLogicalPages * 100).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        Text(
                            text = "$percent% of $totalLogicalPages",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // 7. Go to numeric input field
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Go",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val currentLogicalPage = remember(displayVisiblePages, logicalPageRanges) {
                                val currentIdx = displayVisiblePages.firstOrNull() ?: activePageIndex
                                logicalPageRanges.getOrNull(currentIdx)?.first ?: (currentIdx + 1)
                            }
                            var inputVal by remember(currentLogicalPage) { mutableStateOf(currentLogicalPage.toString()) }
                            androidx.compose.foundation.text.BasicTextField(
                                value = inputVal,
                                onValueChange = { newValue ->
                                    val filtered = newValue.filter { it.isDigit() }
                                    inputVal = filtered
                                    val pageNum = filtered.toIntOrNull()
                                    if (pageNum != null) {
                                        val coercedPageNum = pageNum.coerceIn(1, totalLogicalPages)
                                        var targetIndex = logicalPageRanges.indexOfFirst { coercedPageNum in it }
                                        if (targetIndex == -1) {
                                            targetIndex = (coercedPageNum - 1).coerceIn(0, state.pages.size - 1)
                                        }
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                lazyListState.scrollToItem(targetIndex)
                                            } else {
                                                if (doublePageMode) {
                                                    val targetSpread = spreads.indexOfFirst { spread ->
                                                        spread.pages.any { it.pageIndex == targetIndex }
                                                    }
                                                    if (targetSpread in spreads.indices) {
                                                        pagerState.scrollToPage(targetSpread)
                                                    }
                                                } else {
                                                    if (targetIndex in state.pages.indices) {
                                                        pagerState.scrollToPage(targetIndex)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                ),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Done
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                    }
                                ),
                                singleLine = true,
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                    .padding(vertical = 1.dp, horizontal = 2.dp),
                                decorationBox = { innerTextField ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = if (isLandscape) 16.dp else 24.dp,
                                vertical = if (isLandscape) 8.dp else 16.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(if (isLandscape) 8.dp else 12.dp)
                    ) {
                        // Page Progress Tracker (Spread-Aware)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                                val ranges = displayVisiblePages.mapNotNull { logicalPageRanges.getOrNull(it) }
                                if (ranges.isEmpty()) {
                                    "PAGE ${activePageIndex + 1}"
                                } else {
                                    val minLogical = ranges.minOf { it.first }
                                    val maxLogical = ranges.maxOf { it.last }
                                    if (minLogical == maxLogical) "PAGE $minLogical" else "PAGES $minLogical-$maxLogical"
                                }
                            } else {
                                val idx = displayVisiblePages.firstOrNull() ?: activePageIndex
                                val range = logicalPageRanges.getOrNull(idx) ?: (idx + 1..idx + 1)
                                if (range.first == range.last) "PAGE ${range.first}" else "PAGES ${range.first}-${range.last}"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            letterSpacing = 0.5.sp
                        )
                        Box(
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            val percent = if (totalLogicalPages > 0) {
                                val currentIdx = displayVisiblePages.firstOrNull() ?: activePageIndex
                                val currentLogical = logicalPageRanges.getOrNull(currentIdx)?.first ?: (currentIdx + 1)
                                (currentLogical.toFloat() / totalLogicalPages * 100).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            Text(
                                text = "$percent%",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Text(
                            text = if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                                "SPREADS ${spreads.size}"
                            } else {
                                "TOTAL $totalLogicalPages"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 0.5.sp
                        )
                    }

                    // Interactive Progress Navigation Center
                    when (readerProgressMode) {
                        ReaderProgressMode.SCRUB_BAR -> {
                            val scrubIndex = if (doublePageMode && readerMode != ReaderMode.WEBTOON) {
                                spreads.indexOfFirst { spread -> spread.pages.any { it.pageIndex == activePageIndex } }.coerceAtLeast(0)
                            } else {
                                activePageIndex
                            }
                            val scrubTotal = if (doublePageMode && readerMode != ReaderMode.WEBTOON) spreads.size else state.pages.size

                            TouchResponsiveScrubber(
                                selectedIndex = scrubIndex,
                                totalCount = scrubTotal,
                                animationsEnabled = appAnimationsEnabled,
                                onScrubbing = { tempIndex ->
                                    scrubbingActiveSpreadIndex = tempIndex
                                },
                                onValueChange = { targetVal ->
                                    coroutineScope.launch {
                                        if (readerMode == ReaderMode.WEBTOON) {
                                            lazyListState.scrollToItem(targetVal)
                                        } else {
                                            if (doublePageMode) {
                                                if (targetVal in spreads.indices) {
                                                    pagerState.scrollToPage(targetVal)
                                                }
                                            } else {
                                                if (targetVal in state.pages.indices) {
                                                    pagerState.scrollToPage(targetVal)
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(if (isLandscape) 24.dp else 36.dp)
                            )
                        }
                        ReaderProgressMode.THUMBNAILS -> {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isLandscape) 72.dp else 86.dp)
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(state.pages.size) { idx ->
                                    val pagePath = state.pages[idx]
                                    val isCurrent = (idx == activePageIndex)
                                    Card(
                                        modifier = Modifier
                                            .width(if (isLandscape) 50.dp else 60.dp)
                                            .fillMaxHeight()
                                            .clickable {
                                                coroutineScope.launch {
                                                    if (readerMode == ReaderMode.WEBTOON) {
                                                        lazyListState.scrollToItem(idx)
                                                    } else {
                                                        if (doublePageMode) {
                                                            val targetSpread = spreads.indexOfFirst { spread ->
                                                                spread.pages.any { it.pageIndex == idx }
                                                            }
                                                            if (targetSpread in spreads.indices) {
                                                                pagerState.scrollToPage(targetSpread)
                                                            }
                                                        } else {
                                                            if (idx in state.pages.indices) {
                                                                pagerState.scrollToPage(idx)
                                                            }
                                                        }
                                                    }
                                                }
                                            },
                                        shape = RoundedCornerShape(8.dp),
                                        border = if (isCurrent) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                        )
                                    ) {
                                        Box(modifier = Modifier.fillMaxSize()) {
                                            coil.compose.AsyncImage(
                                                model = java.io.File(pagePath),
                                                contentDescription = "Thumbnail page ${idx + 1}",
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .background(Color.Black.copy(alpha = 0.6f))
                                                    .fillMaxWidth()
                                                    .padding(vertical = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${idx + 1}",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        ReaderProgressMode.STEPS -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // First
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                lazyListState.scrollToItem(0)
                                            } else {
                                                pagerState.scrollToPage(0)
                                            }
                                        }
                                    },
                                    enabled = activePageIndex > 0,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.KeyboardArrowLeft, contentDescription = "First", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("First", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }

                                // Prev
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                val target = activePageIndex - 1
                                                if (target >= 0) {
                                                    lazyListState.scrollToItem(target)
                                                }
                                            } else {
                                                val targetPage = pagerState.currentPage - 1
                                                if (targetPage >= 0) {
                                                    pagerState.scrollToPage(targetPage)
                                                }
                                            }
                                        }
                                    },
                                    enabled = if (readerMode == ReaderMode.WEBTOON) activePageIndex > 0 else pagerState.currentPage > 0,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.ArrowBack, contentDescription = "Prev", modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text("Prev", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                }

                                // Next
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                val target = activePageIndex + 1
                                                if (target < state.pages.size) {
                                                    lazyListState.scrollToItem(target)
                                                }
                                            } else {
                                                val targetPage = pagerState.currentPage + 1
                                                if (targetPage < spreads.size) {
                                                    pagerState.scrollToPage(targetPage)
                                                }
                                            }
                                        }
                                    },
                                    enabled = if (readerMode == ReaderMode.WEBTOON) activePageIndex < state.pages.size - 1 else pagerState.currentPage < spreads.size - 1,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text("Next", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(imageVector = Icons.Default.ArrowForward, contentDescription = "Next", modifier = Modifier.size(16.dp))
                                }

                                // Last
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                val target = state.pages.size - 1
                                                if (target >= 0) {
                                                    lazyListState.scrollToItem(target)
                                                }
                                            } else {
                                                if (spreads.isNotEmpty()) {
                                                    pagerState.scrollToPage(spreads.size - 1)
                                                }
                                            }
                                        }
                                    },
                                    enabled = if (readerMode == ReaderMode.WEBTOON) activePageIndex < state.pages.size - 1 else pagerState.currentPage < spreads.size - 1,
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(34.dp)
                                ) {
                                    Text("Last", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Icon(imageVector = Icons.Default.KeyboardArrowRight, contentDescription = "Last", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }

                    // Combined Compact Actions Row
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (isLandscape) 2.dp else 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick filter adjustments settings trigger
                        Row(
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = true),
                                    onClick = { showAdjustmentsDialog = true }
                                )
                                .padding(vertical = 4.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Display Filters", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                            if (!isLandscape) {
                                Text("Display", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Highlights list drawer trigger
                        Row(
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = true),
                                    onClick = { showBookmarksDrawer = true }
                                )
                                .padding(vertical = 4.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.List, contentDescription = "Bookmarks Drawer", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                            if (!isLandscape) {
                                Text("Highlights", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Quick Page turn gesture description toggle
                        Row(
                            modifier = Modifier
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = androidx.compose.material3.ripple(bounded = true),
                                    onClick = {
                                        val nextMode = when (pageTurnMode) {
                                            PageTurnMode.BOTH -> PageTurnMode.SWIPE_ONLY
                                            PageTurnMode.SWIPE_ONLY -> PageTurnMode.TAP_ONLY
                                            PageTurnMode.TAP_ONLY -> PageTurnMode.BOTH
                                        }
                                        viewModel.setPageTurnMode(nextMode)
                                    }
                                )
                                .padding(vertical = 4.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Configure Gestures", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
                            if (!isLandscape) {
                                Text("Gestures", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Go to Page Numeric Input (Jump)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Go",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val currentLogicalPage = remember(displayVisiblePages, logicalPageRanges) {
                                val currentIdx = displayVisiblePages.firstOrNull() ?: activePageIndex
                                logicalPageRanges.getOrNull(currentIdx)?.first ?: (currentIdx + 1)
                            }
                            var inputVal by remember(currentLogicalPage) { mutableStateOf(currentLogicalPage.toString()) }
                            androidx.compose.foundation.text.BasicTextField(
                                value = inputVal,
                                onValueChange = { newValue ->
                                    val filtered = newValue.filter { it.isDigit() }
                                    inputVal = filtered
                                    val pageNum = filtered.toIntOrNull()
                                    if (pageNum != null) {
                                        val coercedPageNum = pageNum.coerceIn(1, totalLogicalPages)
                                        var targetIndex = logicalPageRanges.indexOfFirst { coercedPageNum in it }
                                        if (targetIndex == -1) {
                                            targetIndex = (coercedPageNum - 1).coerceIn(0, state.pages.size - 1)
                                        }
                                        coroutineScope.launch {
                                            if (readerMode == ReaderMode.WEBTOON) {
                                                lazyListState.scrollToItem(targetIndex)
                                            } else {
                                                if (doublePageMode) {
                                                    val targetSpread = spreads.indexOfFirst { spread ->
                                                        spread.pages.any { it.pageIndex == targetIndex }
                                                    }
                                                    if (targetSpread in spreads.indices) {
                                                        pagerState.scrollToPage(targetSpread)
                                                    }
                                                } else {
                                                    if (targetIndex in state.pages.indices) {
                                                        pagerState.scrollToPage(targetIndex)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                ),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                                    imeAction = androidx.compose.ui.text.input.ImeAction.Done
                                ),
                                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                    }
                                ),
                                singleLine = true,
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(20.dp)
                                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(4.dp))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                    .padding(vertical = 1.dp, horizontal = 2.dp),
                                decorationBox = { innerTextField ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        innerTextField()
                                    }
                                }
                            )
                        }
                    }
                }
                }
            }
        }

        // DIALOGS & DRAWER PANELS

        // 2. VISUAL PREFERENCES ADJUSTMENT DIALOG
        if (showAdjustmentsDialog) {
            AlertDialog(
                onDismissRequest = { showAdjustmentsDialog = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Display Preferences", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        // Reader Modes Selectors
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "READER DISPLAY MODE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReaderMode.values().forEach { mode ->
                                    val isSel = (readerMode == mode)
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.setReaderMode(mode) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.displayName.split(" ").first(),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Reader Progress Mode Selectors
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "READER PROGRESS NAVIGATION",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ReaderProgressMode.values().forEach { mode ->
                                    val isSel = (readerProgressMode == mode)
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.setReaderProgressMode(mode) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.displayName,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Reader Page Keep Transitions Selection
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "PAGE TRANSITION EFFECT",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PageTransitionMode.values().forEach { trans ->
                                    val isSel = (pageTransitionMode == trans)
                                    Card(
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                                        ),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.setPageTransitionMode(trans) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = trans.displayName,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Screen Sleep Preference
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.setKeepScreenAwakeDuringReading(!keepScreenAwakeDuringReading) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Keep Screen Awake",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Prevent display sleep while reading",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = keepScreenAwakeDuringReading,
                                onCheckedChange = { viewModel.setKeepScreenAwakeDuringReading(it) }
                            )
                        }

                        // Double-Page Options Section (configurable from Display Preferences)
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "DOUBLE-PAGE SPREADS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )

                            // 1. Double Page Mode Switch
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.setDoublePageMode(!doublePageMode) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Double-Page Mode",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Show two pages side-by-side (active in Landscape orientation)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = doublePageMode,
                                    onCheckedChange = { viewModel.setDoublePageMode(it) }
                                )
                            }

                            if (doublePageMode) {
                                // 2. Isolate Cover Page Switch
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.setIsolateCoverPage(!isolateCoverPage) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Isolate Cover Page",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Keep the first page (cover) as a single page spread",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = isolateCoverPage,
                                        onCheckedChange = { viewModel.setIsolateCoverPage(it) }
                                    )
                                }

                                // 3. Double-Page Gutter Spacing Slider
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column {
                                            Text(
                                                "Gutter Spacing",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Separation width between paired pages",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text("${doublePageGutter.toInt()} dp", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Slider(
                                        value = doublePageGutter,
                                        onValueChange = { viewModel.setDoublePageGutter(it) },
                                        valueRange = 0f..24f,
                                        steps = 5,
                                        colors = SliderDefaults.colors(
                                            thumbColor = MaterialTheme.colorScheme.primary,
                                            activeTrackColor = MaterialTheme.colorScheme.primary
                                        )
                                    )
                                }
                            }
                        }

                        // Webtoon Snap Preference (conditional on WEBTOON being chosen)
                        if (readerMode == ReaderMode.WEBTOON) {
                            val webtoonSnapToPage by viewModel.webtoonSnapToPage.collectAsState()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.setWebtoonSnapToPage(!webtoonSnapToPage) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Webtoon Page Snapping",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Snap pages to viewport margins on scroll",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = webtoonSnapToPage,
                                    onCheckedChange = { viewModel.setWebtoonSnapToPage(it) }
                                )
                            }
                        }

                        // Ambient Dimming Override slider
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "NIGHTTIME SHIELD DIMMING",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("${(dimAlpha * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = dimAlpha,
                                onValueChange = { viewModel.setDimAlpha(it) },
                                valueRange = 0f..0.85f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }

                        // Eye Comfort Filter slider
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "EYE STRAIN SHIELD (AMBER)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text("${(shieldAlpha * 100).toInt()}%", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Slider(
                                value = shieldAlpha,
                                onValueChange = { viewModel.setShieldAlpha(it) },
                                valueRange = 0f..0.85f,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showAdjustmentsDialog = false }) {
                        Text("Close")
                    }
                }
            )
        }

        // 3. BOOKMARKS & SNAPSHOTS TAB DRAWER SLIDER CARD
        if (showBookmarksDrawer) {
            var selectedTab by remember { mutableStateOf(0) }
            
            AlertDialog(
                onDismissRequest = { showBookmarksDrawer = false },
                containerColor = MaterialTheme.colorScheme.surface,
                title = { Text("Vault Bookmarks & Highlights", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(if (isLandscape) 200.dp else 380.dp)
                    ) {
                        TabRow(selectedTabIndex = selectedTab) {
                            Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0 },
                                text = { Text("Bookmarks (${activeBookmarks.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            )
                            Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1 },
                                text = { Text("Notes (${activeStickyNotes.size})", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        if (selectedTab == 0) {
                            // Render Bookmarks
                            if (activeBookmarks.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "No bookmarks defined for this book.\nTap the Bookmark Icon to bookmark.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(activeBookmarks.toList().sorted()) { pageIdx ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .clickable {
                                                    coroutineScope.launch {
                                                        if (readerMode == ReaderMode.WEBTOON) {
                                                            lazyListState.scrollToItem(pageIdx)
                                                        } else {
                                                            pagerState.scrollToPage(pageIdx)
                                                        }
                                                    }
                                                    showBookmarksDrawer = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    Icons.Default.Star,
                                                    contentDescription = null,
                                                    tint = Color(0xFFFFD700),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                                Text(
                                                    "Page ${pageIdx + 1}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            IconButton(
                                                modifier = Modifier.size(28.dp),
                                                onClick = { viewModel.toggleBookmarkForActiveBook(pageIdx) }
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Delete Bookmark",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            // Render Sticky Notes
                            if (activeStickyNotes.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "No sticky notes saved for this book.\nTap the pushpin (📌) icon in the top HUD to save.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(activeStickyNotes) { note ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                .clickable {
                                                    coroutineScope.launch {
                                                        if (readerMode == ReaderMode.WEBTOON) {
                                                            lazyListState.scrollToItem(note.pageIndex)
                                                        } else {
                                                            pagerState.scrollToPage(note.pageIndex)
                                                        }
                                                    }
                                                    showBookmarksDrawer = false
                                                }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = "📌",
                                                    fontSize = 18.sp
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        "Page ${note.pageIndex + 1}",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = note.text,
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            IconButton(
                                                modifier = Modifier.size(28.dp),
                                                onClick = { viewModel.deleteStickyNoteForActiveBook(note.id) }
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Delete Sticky Note",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showBookmarksDrawer = false }) {
                        Text("Dismiss")
                    }
                }
            )
        }
    }
}

@Composable
fun CartoonCornerBookmark(
    isBookmarked: Boolean,
    onClick: () -> Unit,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val activeTheme = com.example.ui.theme.LocalThemeColors.current
    
    val infiniteTransition = rememberInfiniteTransition(label = "bookmark_infinite")
    
    // Wave / weave rotation
    val rotZ by if (animationsEnabled) {
        infiniteTransition.animateFloat(
            initialValue = -3f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bookmark_rot"
        )
    } else {
        remember { mutableStateOf(0f) }
    }

    // Soft scale pulse
    val scalePulse by if (animationsEnabled) {
        infiniteTransition.animateFloat(
            initialValue = 0.96f,
            targetValue = 1.04f,
            animationSpec = infiniteRepeatable(
                animation = tween(1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bookmark_scale"
        )
    } else {
        remember { mutableStateOf(1f) }
    }

    // Dynamic height and offset target based on bookmarked status
    val animatedHeight by animateDpAsState(
        targetValue = if (isBookmarked) 90.dp else 45.dp,
        animationSpec = if (animationsEnabled) {
            spring(
                dampingRatio = Spring.DampingRatioHighBouncy,
                stiffness = Spring.StiffnessLow
            )
        } else {
            snap()
        },
        label = "bookmark_depth"
    )

    Box(
        modifier = modifier
            .width(55.dp)
            .height(animatedHeight)
            .graphicsLayer {
                rotationZ = rotZ
                scaleX = scalePulse
                scaleY = scalePulse
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.TopCenter
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height

            // Cute bear ears for animals theme
            if (activeTheme == com.example.ui.theme.ComicTheme.CUTE_PAWS) {
                // Left Ear
                drawCircle(
                    color = Color(0xFFD7CCC8), 
                    radius = 12.dp.toPx(),
                    center = Offset(10.dp.toPx(), 4.dp.toPx())
                )
                drawCircle(
                    color = Color(0xFFFFCDD2), 
                    radius = 6.dp.toPx(),
                    center = Offset(10.dp.toPx(), 4.dp.toPx())
                )
                // Right Ear
                drawCircle(
                    color = Color(0xFFD7CCC8), 
                    radius = 12.dp.toPx(),
                    center = Offset(w - 10.dp.toPx(), 4.dp.toPx())
                )
                drawCircle(
                    color = Color(0xFFFFCDD2), 
                    radius = 6.dp.toPx(),
                    center = Offset(w - 10.dp.toPx(), 4.dp.toPx())
                )
            }

            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(0f, 0f)
                lineTo(w, 0f)
                lineTo(w, h)
                // Triangular cutout
                lineTo(w / 2f, h - 22f)
                lineTo(0f, h)
                close()
            }

            // Draw shadow first
            drawPath(
                path = path,
                color = Color.Black.copy(alpha = 0.25f),
                style = androidx.compose.ui.graphics.drawscope.Fill
            )

            // Ribbon main face color
            val faceColor = if (isBookmarked) Color(0xFFFF5252) else Color(0xFFFF9100)
            drawPath(
                path = path,
                color = faceColor,
                style = androidx.compose.ui.graphics.drawscope.Fill
            )

            // Stitch borders/dashes around edges
            val stitchPath = androidx.compose.ui.graphics.Path().apply {
                moveTo(5f, 0f)
                lineTo(5f, h - 5f)
                lineTo(w / 2f, h - 22f - 5f)
                lineTo(w - 5f, h - 5f)
                lineTo(w - 5f, 0f)
            }
            drawPath(
                path = stitchPath,
                color = Color.White.copy(alpha = 0.7f),
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                        floatArrayOf(10f, 10f),
                        0f
                    )
                )
            )

            // Cute cartoon face detailing!
            // Eyes
            val eyeY = h * 0.45f
            val leftEyeX = w * 0.3f
            val rightEyeX = w * 0.7f
            val eyeRadius = 3.dp.toPx()

            if (isBookmarked) {
                // Happy smile arch eyes: ^ ^
                drawArc(
                    color = Color.White,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(leftEyeX - eyeRadius, eyeY - eyeRadius),
                    size = androidx.compose.ui.geometry.Size(eyeRadius * 2, eyeRadius * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
                drawArc(
                    color = Color.White,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(rightEyeX - eyeRadius, eyeY - eyeRadius),
                    size = androidx.compose.ui.geometry.Size(eyeRadius * 2, eyeRadius * 2),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )

                // Happy open mouth: D
                val mouthWidth = 14.dp.toPx()
                val mouthHeight = 10.dp.toPx()
                drawArc(
                    color = Color.White,
                    startAngle = 0f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w / 2f - mouthWidth / 2f, eyeY + 4.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(mouthWidth, mouthHeight),
                    style = androidx.compose.ui.graphics.drawscope.Fill
                )
            } else {
                // Sleeping eyes: - -
                drawLine(
                    color = Color.White.copy(alpha = 0.8f),
                    start = Offset(leftEyeX - eyeRadius, eyeY),
                    end = Offset(leftEyeX + eyeRadius, eyeY),
                    strokeWidth = 2.dp.toPx()
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.8f),
                    start = Offset(rightEyeX - eyeRadius, eyeY),
                    end = Offset(rightEyeX + eyeRadius, eyeY),
                    strokeWidth = 2.dp.toPx()
                )

                // Tiny neutral sleep bubble / whistle mouth: o
                drawCircle(
                    color = Color.White.copy(alpha = 0.8f),
                    radius = 2.dp.toPx(),
                    center = Offset(w / 2f, eyeY + 6.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun InteractiveStickyNote(
    note: StickyNote,
    onUpdate: (StickyNote) -> Unit,
    onDelete: () -> Unit,
    containerWidth: Float,
    containerHeight: Float
) {
    var isSelected by remember { mutableStateOf(false) }
    
    // Convert current fractional settings to local state coordinates
    var localX by remember(note.xFraction, containerWidth) { mutableStateOf(note.xFraction * containerWidth) }
    var localY by remember(note.yFraction, containerHeight) { mutableStateOf(note.yFraction * containerHeight) }
    var localW by remember(note.widthFraction, containerWidth) { mutableStateOf(note.widthFraction * containerWidth) }
    var localH by remember(note.heightFraction, containerHeight) { mutableStateOf(note.heightFraction * containerHeight) }

    // Dialog trigger for inline text modification
    var showEditTextDialog by remember { mutableStateOf(false) }
    var runningTextValue by remember { mutableStateOf(note.text) }

    // Curve bending animation using infinite transition to make the sticky note look alive and curled!
    val infiniteTransition = rememberInfiniteTransition(label = "sticky_infinite")
    val curveAngle by infiniteTransition.animateFloat(
        initialValue = -1.2f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sticky_tilt"
    )

    // Layout configuration
    val noteColor = remember(note.colorHex) { Color(android.graphics.Color.parseColor(note.colorHex)) }
    val chosenFont = remember(note.fontName) {
        when (note.fontName) {
            "Serif" -> androidx.compose.ui.text.font.FontFamily.Serif
            "Monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace
            "SansSerif" -> androidx.compose.ui.text.font.FontFamily.SansSerif
            "Cursive" -> androidx.compose.ui.text.font.FontFamily.Cursive
            else -> androidx.compose.ui.text.font.FontFamily.Default
        }
    }

    // Coerced sizing parameters
    val minW = 100f
    val minH = 80f

    Box(
        modifier = Modifier
            .offset(
                x = with(LocalDensity.current) { (localX).toDp() },
                y = with(LocalDensity.current) { (localY).toDp() }
            )
            .size(
                width = with(LocalDensity.current) { localW.toDp() },
                height = with(LocalDensity.current) { localH.toDp() }
            )
            .graphicsLayer {
                // Lift sticky note curl angles
                rotationZ = curveAngle
            }
            .background(
                color = noteColor,
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
            )
            .border(
                width = if (isSelected) 2.dp else 0.5.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.15f),
                shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
            )
            // Gesture for moving
            .pointerInput(containerWidth, containerHeight, localW, localH) {
                detectDragGestures(
                    onDragStart = { isSelected = true },
                    onDragEnd = {
                        // Persist new fractions
                        val updated = note.copy(
                            xFraction = (localX / containerWidth).coerceIn(0f, 1f),
                            yFraction = (localY / containerHeight).coerceIn(0f, 1f)
                        )
                        onUpdate(updated)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        localX = (localX + dragAmount.x).coerceIn(0f, containerWidth - localW)
                        localY = (localY + dragAmount.y).coerceIn(0f, containerHeight - localH)
                    }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { isSelected = !isSelected }
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Secret upper operations bar, animated slide-up when notes are clicked/highlighted
            AnimatedVisibility(
                visible = isSelected,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.12f))
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Color cycle trigger
                    Text(
                        text = "🎨",
                        modifier = Modifier
                            .clickable {
                                val colors = listOf("#FFF59D", "#FF8A8A", "#80D8FF", "#B9F6CA", "#EA80FC")
                                val nextIndex = (colors.indexOf(note.colorHex) + 1) % colors.size
                                val nextColor = colors[nextIndex]
                                onUpdate(note.copy(colorHex = nextColor))
                            }
                            .padding(2.dp),
                        fontSize = 11.sp
                    )

                    // Font cycle trigger
                    Text(
                        text = "🔠",
                        modifier = Modifier
                            .clickable {
                                val fonts = listOf("Serif", "Monospace", "SansSerif", "Cursive")
                                val nextIndex = (fonts.indexOf(note.fontName) + 1) % fonts.size
                                val nextFont = fonts[nextIndex]
                                onUpdate(note.copy(fontName = nextFont))
                            }
                            .padding(2.dp),
                        fontSize = 11.sp
                    )

                    // Edit text pencil trigger
                    Text(
                        text = "✏️",
                        modifier = Modifier
                            .clickable {
                                runningTextValue = note.text
                                showEditTextDialog = true
                            }
                            .padding(2.dp),
                        fontSize = 11.sp
                    )

                    // Remove trash trigger
                    Text(
                        text = "🗑️",
                        modifier = Modifier
                            .clickable { onDelete() }
                            .padding(2.dp),
                        fontSize = 11.sp
                    )
                }
            }

            // Note body and printed text memo
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                Text(
                    text = note.text,
                    fontFamily = chosenFont,
                    color = Color.Black.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Animated curl aesthetic details at bottom left or right
        Canvas(modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.15f }) {
            // Give paper curve lifted flap looks
            val w = this.size.width
            val h = this.size.height
            val gradient = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.Black),
                startY = h * 0.88f,
                endY = h
            )
            drawRect(brush = gradient)
        }

        // Cute mini diagonal drag-resize grip handle strip at bottom-right edge
        Box(
            modifier = Modifier
                .size(16.dp)
                .align(Alignment.BottomEnd)
                .background(
                    color = Color.Black.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(topStart = 8.dp, bottomEnd = 6.dp)
                )
                .pointerInput(containerWidth, containerHeight, localX, localY) {
                    detectDragGestures(
                        onDragStart = { isSelected = true },
                        onDragEnd = {
                            val updated = note.copy(
                                widthFraction = (localW / containerWidth).coerceIn(0.1f, 1f),
                                heightFraction = (localH / containerHeight).coerceIn(0.05f, 1f)
                            )
                            onUpdate(updated)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            localW = (localW + dragAmount.x).coerceIn(minW, containerWidth - localX)
                            localH = (localH + dragAmount.y).coerceIn(minH, containerHeight - localY)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                drawLine(
                    color = Color.Black.copy(alpha = 0.45f),
                    start = Offset(w * 0.3f, h),
                    end = Offset(w, h * 0.3f),
                    strokeWidth = 1.dp.toPx()
                )
                drawLine(
                    color = Color.Black.copy(alpha = 0.45f),
                    start = Offset(w * 0.6f, h),
                    end = Offset(w, h * 0.6f),
                    strokeWidth = 1.dp.toPx()
                )
            }
        }
    }

    // Modal popup to modify sticky note message text
    if (showEditTextDialog) {
        AlertDialog(
            onDismissRequest = { showEditTextDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("Edit Memo Text", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                OutlinedTextField(
                    value = runningTextValue,
                    onValueChange = { runningTextValue = it },
                    placeholder = { Text("Type something...") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface
                    )
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (runningTextValue.isNotBlank()) {
                            onUpdate(note.copy(text = runningTextValue.trim()))
                        }
                        showEditTextDialog = false
                        isSelected = false
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditTextDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun ComicReaderPageItem(
    pagePath: String,
    pageIndex: Int,
    isCurrentPage: Boolean,
    pageTurnMode: PageTurnMode,
    readerMode: ReaderMode,
    isBookmarked: Boolean,
    activeStickyNotes: List<StickyNote>,
    onToggleBookmark: () -> Unit,
    onUpdateStickyNote: (StickyNote) -> Unit,
    onDeleteStickyNote: (String) -> Unit,
    onScaleChanged: (Float) -> Unit,
    onCenterTap: () -> Unit,
    onLeftTap: () -> Unit,
    onRightTap: () -> Unit,
    animationsEnabled: Boolean = false,
    hideAnimatedBookmark: Boolean = false,
    contentScale: ContentScale = ContentScale.Fit,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    // Reset scale when swiping away
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            scale = 1f
            offset = Offset.Zero
            onScaleChanged(1f)
        }
    }

    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val oldScale = scale
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        onScaleChanged(scale)

        if (scale == 1f) {
            offset = Offset.Zero
        } else {
            val multiplier = if (scale > oldScale) 1.2f else 1.0f
            offset += offsetChange * multiplier
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .transformable(state = transformState)
            .pointerInput(scale, pageTurnMode, readerMode) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        val targetScale = if (scale > 1f) 1f else 2.5f
                        scale = targetScale
                        offset = Offset.Zero
                        onScaleChanged(targetScale)
                    },
                    onTap = { tapOffset ->
                        val screenWidth = size.width
                        val tapFraction = tapOffset.x / screenWidth
                        if (pageTurnMode == PageTurnMode.SWIPE_ONLY) {
                            onCenterTap()
                        } else {
                            if (readerMode == ReaderMode.MANGA) {
                                when {
                                    tapFraction < 0.25f -> onLeftTap()
                                    tapFraction > 0.75f -> onRightTap()
                                    else -> onCenterTap()
                                }
                            } else {
                                when {
                                    tapFraction < 0.25f -> onLeftTap()
                                    tapFraction > 0.75f -> onRightTap()
                                    else -> onCenterTap()
                                }
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val boundX = remember(scale) {
            val maxOverlapX = with(density) { (maxWidth.toPx() * (scale - 1)) / 2 }
            maxOverlapX.coerceAtLeast(0f)
        }
        val boundY = remember(scale) {
            val maxOverlapY = with(density) { (maxHeight.toPx() * (scale - 1)) / 2 }
            maxOverlapY.coerceAtLeast(0f)
        }

        val panX = offset.x.coerceIn(-boundX, boundX)
        val panY = offset.y.coerceIn(-boundY, boundY)

        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }

        val context = LocalContext.current
        val imageRequest = remember(pagePath) {
            ImageRequest.Builder(context)
                .data(File(pagePath))
                .size(Size.ORIGINAL)
                .precision(coil.size.Precision.EXACT)
                .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
                .allowHardware(true)
                .build()
        }

        // Render the physical Comic page image underneath at highest lossless quality
        AsyncImage(
            model = imageRequest,
            contentDescription = "Active Page Content",
            contentScale = contentScale,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = panX,
                    translationY = panY
                )
        )

        // Overlay resizable/draggable curved sticky notes inside the zoomable canvas layer!
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = panX,
                    translationY = panY
                )
        ) {
            activeStickyNotes.forEach { note ->
                key(note.id) {
                    InteractiveStickyNote(
                        note = note,
                        onUpdate = onUpdateStickyNote,
                        onDelete = { onDeleteStickyNote(note.id) },
                        containerWidth = containerWidthPx,
                        containerHeight = containerHeightPx
                    )
                }
            }
        }

        // Pin the cute cartoon corner ribbon bookmark outside the zoom scope for consistent tap interactions!
        if (!hideAnimatedBookmark) {
            CartoonCornerBookmark(
                isBookmarked = isBookmarked,
                onClick = onToggleBookmark,
                animationsEnabled = animationsEnabled,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp, end = 16.dp)
                    .statusBarsPadding()
            )
        }
    }
}

@Composable
fun TouchResponsiveScrubber(
    selectedIndex: Int,
    totalCount: Int,
    animationsEnabled: Boolean,
    onValueChange: (Int) -> Unit,
    onScrubbing: (Int?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (totalCount <= 1) return

    val maxIndex = (totalCount - 1).toFloat()
    
    var scrubbingIndex by remember(selectedIndex) { mutableStateOf<Int?>(null) }
    val displayIndex = scrubbingIndex ?: selectedIndex

    // Smoothed transition for the thumb position
    val smoothedIndex by animateFloatAsState(
        targetValue = displayIndex.toFloat(),
        animationSpec = if (animationsEnabled && scrubbingIndex == null) {
            spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow)
        } else {
            snap()
        },
        label = "scrubber_smooth"
    )

    var isDragging by remember { mutableStateOf(false) }
    val dragScale by animateFloatAsState(
        targetValue = if (isDragging) 1.25f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "scrubber_thumb_scale"
    )

    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val activeTrackColor = MaterialTheme.colorScheme.primary
    val thumbColor = MaterialTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(totalCount) {
                detectTapGestures(
                    onPress = { offset ->
                        isDragging = true
                        val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                        val target = Math.round(fraction * maxIndex).toInt()
                        scrubbingIndex = target
                        onScrubbing(target)
                        tryAwaitRelease()
                        isDragging = false
                        scrubbingIndex = null
                        onScrubbing(null)
                        onValueChange(target)
                    }
                )
            }
            .pointerInput(totalCount) {
                detectHorizontalDragGestures(
                    onDragStart = { 
                        isDragging = true 
                        scrubbingIndex = selectedIndex
                        onScrubbing(selectedIndex)
                    },
                    onDragEnd = { 
                        isDragging = false 
                        val finalIndex = scrubbingIndex ?: selectedIndex
                        scrubbingIndex = null
                        onScrubbing(null)
                        onValueChange(finalIndex)
                    },
                    onDragCancel = { 
                        isDragging = false 
                        scrubbingIndex = null
                        onScrubbing(null)
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        val target = Math.round(fraction * maxIndex).toInt()
                        scrubbingIndex = target
                        onScrubbing(target)
                    }
                )
            }
            .testTag("reader_progress_slider")
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        
        Canvas(modifier = Modifier.fillMaxSize().align(Alignment.Center)) {
            val centerY = size.height / 2f
            val trackHeight = 6.dp.toPx()
            val activeTrackHeight = 8.dp.toPx()
            val thumbRadius = 10.dp.toPx() * dragScale

            // Draw inactive track (entire width)
            drawRoundRect(
                color = trackColor,
                topLeft = androidx.compose.ui.geometry.Offset(0f, centerY - trackHeight / 2f),
                size = androidx.compose.ui.geometry.Size(widthPx, trackHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight / 2f)
            )

            // Draw active track up to the thumb position
            val thumbX = (smoothedIndex / maxIndex) * widthPx
            drawRoundRect(
                color = activeTrackColor,
                topLeft = androidx.compose.ui.geometry.Offset(0f, centerY - activeTrackHeight / 2f),
                size = androidx.compose.ui.geometry.Size(thumbX, activeTrackHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(activeTrackHeight / 2f)
            )

            // Draw periodic ticking points/lines along the track representing pages
            val stepSize = if (totalCount > 10) totalCount / 10 else 1
            for (i in 0 until totalCount step stepSize) {
                val tickX = (i.toFloat() / maxIndex) * widthPx
                drawCircle(
                    color = if (i <= displayIndex) Color.White.copy(alpha = 0.5f) else Color.Black.copy(alpha = 0.2f),
                    radius = 2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(tickX, centerY)
                )
            }

            // Draw glowing outer background for the thumb if dragging
            if (isDragging) {
                drawCircle(
                    color = activeTrackColor.copy(alpha = 0.25f),
                    radius = thumbRadius * 1.6f,
                    center = androidx.compose.ui.geometry.Offset(thumbX, centerY)
                )
            }

            // Draw thumb shadow decoration
            drawCircle(
                color = Color.Black.copy(alpha = 0.15f),
                radius = thumbRadius + 1.dp.toPx(),
                center = androidx.compose.ui.geometry.Offset(thumbX, centerY + 1.dp.toPx())
            )

            // Draw interactive thumb
            drawCircle(
                color = thumbColor,
                radius = thumbRadius,
                center = androidx.compose.ui.geometry.Offset(thumbX, centerY)
            )

            // Draw white center dot inside thumb
            drawCircle(
                color = Color.White,
                radius = thumbRadius * 0.4f,
                center = androidx.compose.ui.geometry.Offset(thumbX, centerY)
            )
        }
    }
}

@Composable
fun ComicReaderSpreadItem(
    spread: PageSpread,
    doublePageGutter: Float,
    isCurrentPage: Boolean,
    pageTurnMode: PageTurnMode,
    readerMode: ReaderMode,
    activeBookmarks: Set<Int>,
    activeStickyNotes: List<StickyNote>,
    onToggleBookmark: (Int) -> Unit,
    onUpdateStickyNote: (StickyNote) -> Unit,
    onDeleteStickyNote: (String) -> Unit,
    onScaleChanged: (Float) -> Unit,
    onCenterTap: () -> Unit,
    onLeftTap: () -> Unit,
    onRightTap: () -> Unit,
    animationsEnabled: Boolean = false,
    hideAnimatedBookmark: Boolean = false,
    modifier: Modifier = Modifier
) {
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    // Reset scale when swiping away
    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage) {
            scale = 1f
            offset = Offset.Zero
            onScaleChanged(1f)
        }
    }

    val transformState = rememberTransformableState { zoomChange, offsetChange, _ ->
        val oldScale = scale
        scale = (scale * zoomChange).coerceIn(1f, 5f)
        onScaleChanged(scale)

        if (scale == 1f) {
            offset = Offset.Zero
        } else {
            val multiplier = if (scale > oldScale) 1.2f else 1.0f
            offset += offsetChange * multiplier
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .transformable(state = transformState)
            .pointerInput(scale, pageTurnMode, readerMode) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        val targetScale = if (scale > 1f) 1f else 2.5f
                        scale = targetScale
                        offset = Offset.Zero
                        onScaleChanged(targetScale)
                    },
                    onTap = { tapOffset ->
                        val screenWidth = size.width
                        val tapFraction = tapOffset.x / screenWidth
                        if (pageTurnMode == PageTurnMode.SWIPE_ONLY) {
                            onCenterTap()
                        } else {
                            if (readerMode == ReaderMode.MANGA) {
                                when {
                                    tapFraction < 0.25f -> onLeftTap()
                                    tapFraction > 0.75f -> onRightTap()
                                    else -> onCenterTap()
                                }
                            } else {
                                when {
                                    tapFraction < 0.25f -> onLeftTap()
                                    tapFraction > 0.75f -> onRightTap()
                                    else -> onCenterTap()
                                }
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val boundX = remember(scale) {
            val maxOverlapX = with(density) { (maxWidth.toPx() * (scale - 1)) / 2 }
            maxOverlapX.coerceAtLeast(0f)
        }
        val boundY = remember(scale) {
            val maxOverlapY = with(density) { (maxHeight.toPx() * (scale - 1)) / 2 }
            maxOverlapY.coerceAtLeast(0f)
        }

        val panX = offset.x.coerceIn(-boundX, boundX)
        val panY = offset.y.coerceIn(-boundY, boundY)

        val containerWidthPx = with(density) { maxWidth.toPx() }
        val containerHeightPx = with(density) { maxHeight.toPx() }

        // Spread content (Single Page or Double Pages side-by-side)
        if (spread.pages.size == 1) {
            val pageInfo = spread.pages[0]
            val isBookmarked = activeBookmarks.contains(pageInfo.pageIndex)
            val pageNotes = activeStickyNotes.filter { it.pageIndex == pageInfo.pageIndex }

            val context = LocalContext.current
            val imageRequest = remember(pageInfo.path) {
                ImageRequest.Builder(context)
                    .data(java.io.File(pageInfo.path))
                    .size(coil.size.Size.ORIGINAL)
                    .precision(coil.size.Precision.EXACT)
                    .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
                    .allowHardware(true)
                    .build()
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = panX,
                        translationY = panY
                    ),
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = imageRequest,
                    contentDescription = "Active Page Content",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                // Overlay resizable/draggable curved sticky notes
                Box(modifier = Modifier.fillMaxSize()) {
                    pageNotes.forEach { note ->
                        key(note.id) {
                            InteractiveStickyNote(
                                note = note,
                                onUpdate = onUpdateStickyNote,
                                onDelete = { onDeleteStickyNote(note.id) },
                                containerWidth = containerWidthPx,
                                containerHeight = containerHeightPx
                            )
                        }
                    }
                }

                // Pin bookmark
                if (!hideAnimatedBookmark) {
                    CartoonCornerBookmark(
                        isBookmarked = isBookmarked,
                        onClick = { onToggleBookmark(pageInfo.pageIndex) },
                        animationsEnabled = animationsEnabled,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 16.dp, end = 16.dp)
                            .statusBarsPadding()
                    )
                }
            }
        } else {
            // Two pages side-by-side (Double page mode)
            val orderedPages = remember(spread.pages, readerMode) {
                if (readerMode == ReaderMode.MANGA) {
                    spread.pages.reversed()
                } else {
                    spread.pages
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = panX,
                        translationY = panY
                    )
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(doublePageGutter.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                orderedPages.forEachIndexed { index, pageInfo ->
                    val isBookmarked = activeBookmarks.contains(pageInfo.pageIndex)
                    val pageNotes = activeStickyNotes.filter { it.pageIndex == pageInfo.pageIndex }
                    val alignment = if (index == 0) Alignment.CenterEnd else Alignment.CenterStart

                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = alignment
                    ) {
                        val imageRatio = pageInfo.aspectRatio
                        val containerRatio = maxWidth.value / maxHeight.value

                        val (actualWidth, actualHeight) = if (imageRatio < containerRatio) {
                            Pair(maxHeight * imageRatio, maxHeight)
                        } else {
                            Pair(maxWidth, maxWidth / imageRatio)
                        }

                        val innerWidthPx = with(density) { actualWidth.toPx() }
                        val innerHeightPx = with(density) { actualHeight.toPx() }

                        val context = LocalContext.current
                        val imageRequest = remember(pageInfo.path) {
                            ImageRequest.Builder(context)
                                .data(java.io.File(pageInfo.path))
                                .size(coil.size.Size.ORIGINAL)
                                .precision(coil.size.Precision.EXACT)
                                .bitmapConfig(android.graphics.Bitmap.Config.ARGB_8888)
                                .allowHardware(true)
                                .build()
                        }

                        Box(
                            modifier = Modifier
                                .width(actualWidth)
                                .height(actualHeight)
                        ) {
                            AsyncImage(
                                model = imageRequest,
                                contentDescription = "Active Page Content",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )

                            // Overlay resizable/draggable curved sticky notes inside this page's boundaries!
                            Box(modifier = Modifier.fillMaxSize()) {
                                pageNotes.forEach { note ->
                                    key(note.id) {
                                        InteractiveStickyNote(
                                            note = note,
                                            onUpdate = onUpdateStickyNote,
                                            onDelete = { onDeleteStickyNote(note.id) },
                                            containerWidth = innerWidthPx,
                                            containerHeight = innerHeightPx
                                        )
                                    }
                                }
                            }

                            // Pin bookmark for this page
                            if (!hideAnimatedBookmark) {
                                CartoonCornerBookmark(
                                    isBookmarked = isBookmarked,
                                    onClick = { onToggleBookmark(pageInfo.pageIndex) },
                                    animationsEnabled = animationsEnabled,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 16.dp, end = 16.dp)
                                        .statusBarsPadding()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
