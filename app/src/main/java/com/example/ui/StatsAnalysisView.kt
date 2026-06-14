package com.example.ui

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsAnalysisView(
    viewModel: ComicViewModel,
    animationsEnabled: Boolean,
    onBack: () -> Unit
) {
    val statsPagesFlipped by viewModel.statsPagesFlipped.collectAsState()
    val statsTimeReadSeconds by viewModel.statsTimeReadSeconds.collectAsState()
    val statsComicsFinished by viewModel.statsComicsFinished.collectAsState()
    
    val longestReadHighlights = remember { viewModel.getLongestReadHighlights() }
    
    // Find maximum page duration to unlock the Zen Scholar badge
    val maxPageDurationMs = longestReadHighlights.maxOfOrNull { it.second } ?: 0L
    
    /**
     * Gamified Reading Achievements Registry
     * 
     * To register a new reading badge or milestone:
     * 1. Add your achievement unique identifier [id] below.
     * 2. Choose an emoji or vector asset [icon] to visually represent the badge.
     * 3. Define the unlocking evaluation condition under [isUnlocked] using existing or new ViewModel states.
     * 4. Build a descriptive progress indicator string [progressText].
     * 
     * TODO: Maintainers can plug custom rewards or database fields by appending achievements to this list.
     * Example:
     *     AchievementBadge(
     *         id = "night_owl",
     *         title = "Night Owl Reader",
     *         desc = "Read books between 11 PM and 4 AM.",
     *         icon = "🌙",
     *         isUnlocked = statsNightHoursReadSeconds > 300,
     *         progressText = "${statsNightHoursReadSeconds}/300s"
     *     )
     */
    val badges = remember(statsPagesFlipped, statsComicsFinished, maxPageDurationMs) {
        listOf(
            AchievementBadge(
                id = "page_turner",
                title = "Page Turner",
                desc = "Flipped your first verified comic page.",
                icon = "📖",
                isUnlocked = statsPagesFlipped >= 1,
                progressText = "${minOf(statsPagesFlipped, 1)}/1"
            ),
            AchievementBadge(
                id = "avid_reader",
                title = "Avid Reader",
                desc = "Completed reading 10 pages across the library.",
                icon = "🔥",
                isUnlocked = statsPagesFlipped >= 10,
                progressText = "${minOf(statsPagesFlipped, 10)}/10"
            ),
            AchievementBadge(
                id = "bibliophile_legend",
                title = "Bibliophile Legend",
                desc = "Unbelievable progress: 100 pages read!",
                icon = "👑",
                isUnlocked = statsPagesFlipped >= 100,
                progressText = "${minOf(statsPagesFlipped, 100)}/100"
            ),
            AchievementBadge(
                id = "book_finisher",
                title = "Book Finisher",
                desc = "Completed at least 1 book to 100% completion.",
                icon = "🏆",
                isUnlocked = statsComicsFinished >= 1,
                progressText = "${minOf(statsComicsFinished, 1)}/1"
            ),
            AchievementBadge(
                id = "zen_scholar",
                title = "Zen Scholar",
                desc = "Focused deeply on a single page for 60 seconds.",
                icon = "🧠",
                isUnlocked = maxPageDurationMs >= 60000L,
                progressText = if (maxPageDurationMs >= 60000L) "1/1" else "${maxPageDurationMs / 1000}s/60s"
            )
        )
    }

    var selectedBadgeForDetail by remember { mutableStateOf<AchievementBadge?>(null) }
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Reading Analytics",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Settings"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // 1. Brief Intro Banner
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "INSIGHTS & ACHIEVEMENTS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Explore detailed stats about your reading sessions, focused intervals, and page metrics tracked securely offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Metrics grid cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Total Time Spent Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            val totalMins = statsTimeReadSeconds / 60
                            val valStr = if (totalMins < 60) {
                                "$totalMins mins"
                            } else {
                                "${totalMins / 60}h ${totalMins % 60}m"
                            }
                            Text(
                                text = valStr,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "Spent Reading",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }

                    // Pages read Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.List,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "$statsPagesFlipped",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                text = "Verified Pages Read",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            // 3. Books Finished Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Comics Completed",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = "You have finished reading $statsComicsFinished books in full (100% progress)!",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
            }

            // 4. Reading Achievements Gamified Badge Module
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "READING ACHIEVEMENTS & BADGES",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        badges.forEach { badge ->
                            // Bouncing/scaling transition state on click or simply scaled beautifully
                            val pulseScale by animateFloatAsState(
                                targetValue = if (badge.isUnlocked) 1.05f else 0.95f,
                                animationSpec = if (animationsEnabled) {
                                    infiniteRepeatable(
                                        animation = tween(durationMillis = 1500, easing = LinearEasing),
                                        repeatMode = RepeatMode.Reverse
                                    )
                                } else {
                                    snap()
                                },
                                label = "badge_scale_pulse"
                            )
                            
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .graphicsLayer {
                                        if (badge.isUnlocked && animationsEnabled) {
                                            scaleX = pulseScale
                                            scaleY = pulseScale
                                        }
                                    }
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (badge.isUnlocked) {
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.primaryContainer,
                                                    MaterialTheme.colorScheme.surfaceVariant
                                                )
                                            )
                                        } else {
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                                                )
                                            )
                                        }
                                    )
                                    .border(
                                        width = if (badge.isUnlocked) 2.dp else 1.dp,
                                        color = if (badge.isUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        selectedBadgeForDetail = badge
                                    }
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(4.dp)
                                ) {
                                    Text(
                                        text = badge.icon,
                                        fontSize = 26.sp,
                                        modifier = Modifier.graphicsLayer {
                                            alpha = if (badge.isUnlocked) 1f else 0.4f
                                        }
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = badge.title,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (badge.isUnlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                            }
                        }
                    }
                    
                    selectedBadgeForDetail?.let { detail ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(text = detail.icon, fontSize = 32.sp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = detail.title,
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = detail.desc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Status: " + if (detail.isUnlocked) "🏆 Unlocked" else "🔒 Locked",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (detail.isUnlocked) Color(0xFF4CAF50) else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Progress: ${detail.progressText}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Interactive D3.js Charts using WebView
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "INTERACTIVE D3.JS FOCUS VELOCITY CHART",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                    ) {
                        D3VelocityChart(
                            longestReadHighlights = longestReadHighlights,
                            primaryColorHex = String.format("#%06X", 0xFFFFFF and MaterialTheme.colorScheme.primary.value.toInt()),
                            secondaryColorHex = String.format("#%06X", 0xFFFFFF and MaterialTheme.colorScheme.secondary.value.toInt()),
                            textColorHex = String.format("#%06X", 0xFFFFFF and MaterialTheme.colorScheme.onSurface.value.toInt()),
                            bgColorHex = String.format("#%06X", 0xFFFFFF and MaterialTheme.colorScheme.surfaceVariant.value.toInt())
                        )
                    }
                }
            }

            // 6. Focus / Longest Read Pages Title
            item {
                Text(
                    text = "FOCUS METRICS PER PAGE",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (longestReadHighlights.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No Page Metrics Recorded Yet",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Spend at least 5 seconds on any page during reading sessions to record page focus statistics.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(longestReadHighlights) { itemPair ->
                    val key = itemPair.first
                    val durationMs = itemPair.second
                    // Parse key: "${bookName}_page_${pageIndex}"
                    val parts = key.split("_page_")
                    val bookName = parts.getOrNull(0) ?: key
                    val pageIndexStr = parts.getOrNull(1)
                    val pageNum = pageIndexStr?.toIntOrNull()?.let { "Page ${it + 1}" } ?: "Page ?"

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        shape = RoundedCornerShape(12.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = bookName,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = pageNum,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                val seconds = durationMs / 1000
                                val timeText = if (seconds < 60) {
                                    "$seconds secs"
                                } else {
                                    "${seconds / 60}m ${seconds % 60}s"
                                }
                                Text(
                                    text = timeText,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Total Focus Time",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun D3VelocityChart(
    longestReadHighlights: List<Pair<String, Long>>,
    primaryColorHex: String,
    secondaryColorHex: String,
    textColorHex: String,
    bgColorHex: String
) {
    val context = LocalContext.current
    
    // Prepare JSON array safe for standard parsing
    val jsonArray = remember(longestReadHighlights) {
        val arr = JSONArray()
        longestReadHighlights.take(15).forEach { itemPair ->
            val key = itemPair.first
            val durationMs = itemPair.second
            val parts = key.split("_page_")
            val bookName = parts.getOrNull(0) ?: key
            val pageNum = parts.getOrNull(1)?.toIntOrNull()?.let { "Page ${it + 1}" } ?: "Page ?"
            
            val obj = JSONObject()
            obj.put("label", "$bookName ($pageNum)")
            obj.put("value", durationMs / 1000.0) // duration in seconds
            arr.put(obj)
        }
        arr.toString()
    }

    val htmlContent = remember(jsonArray, primaryColorHex, secondaryColorHex, textColorHex, bgColorHex) {
        """
        <!DOCTYPE html>
        <html>
        <head>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no">
            <style>
                body {
                    margin: 0;
                    padding: 8px;
                    background-color: $bgColorHex;
                    color: $textColorHex;
                    font-family: 'Roboto', sans-serif;
                    overflow: hidden;
                }
                #chart-container {
                    width: 100%;
                    height: 220px;
                    display: flex;
                    justify-content: center;
                    align-items: center;
                }
                .bar {
                    fill: $primaryColorHex;
                    rx: 4px;
                    transition: fill 0.2s ease-in-out;
                }
                .bar:hover {
                    fill: $secondaryColorHex;
                }
                .axis-text {
                    fill: $textColorHex;
                    font-size: 10px;
                    opacity: 0.8;
                }
                .grid-line {
                    stroke: $textColorHex;
                    stroke-opacity: 0.15;
                    stroke-dasharray: 2,2;
                }
                .no-data {
                    text-align: center;
                    font-size: 14px;
                    opacity: 0.6;
                    padding: 40px;
                }
            </style>
            <!-- Load D3 with fallbacks to fully local SVG drawing if offline -->
            <script src="https://cdn.jsdelivr.net/npm/d3@7"></script>
        </head>
        <body>
            <div id="chart-container"></div>
            <script>
                const data = $jsonArray;
                const container = document.getElementById('chart-container');
                
                if (!data || data.length === 0) {
                    container.innerHTML = '<div class="no-data">Start reading books to populate the D3.js interactive velocity timeline!</div>';
                } else {
                    try {
                        renderD3Chart();
                    } catch (e) {
                        // Fallback SVG rendering in case CDN isn't reached
                        renderFallbackChart();
                    }
                }

                function renderD3Chart() {
                    const margin = {top: 15, right: 10, bottom: 40, left: 40};
                    const width = container.clientWidth - margin.left - margin.right;
                    const height = 220 - margin.top - margin.bottom;

                    const svg = d3.select("#chart-container")
                        .append("svg")
                        .attr("width", width + margin.left + margin.right)
                        .attr("height", height + margin.top + margin.bottom)
                        .append("g")
                        .attr("transform", "translate(" + margin.left + "," + margin.top + ")");

                    const x = d3.scaleBand()
                        .range([0, width])
                        .domain(data.map(d => d.label))
                        .padding(0.25);

                    const y = d3.scaleLinear()
                        .range([height, 0])
                        .domain([0, d3.max(data, d => d.value) || 10]);

                    // Grids
                    svg.append("g")
                        .attr("class", "grid-line")
                        .call(d3.axisLeft(y)
                            .tickSize(-width)
                            .tickFormat("")
                        );

                    // Bars
                    svg.selectAll(".bar")
                        .data(data)
                        .enter().append("rect")
                        .attr("class", "bar")
                        .attr("x", function(d) { return x(d.label); })
                        .attr("width", x.bandwidth())
                        .attr("y", function(d) { return y(d.value); })
                        .attr("height", function(d) { return height - y(d.value); })
                        .on("click", function(event, d) {
                            alert(d.label + ": " + d.value + " seconds focus");
                        });

                    // X Axis
                    svg.append("g")
                        .attr("transform", "translate(0," + height + ")")
                        .call(d3.axisBottom(x).tickFormat(function(d) { return d.length > 12 ? d.substring(0, 10) + '..' : d; }))
                        .selectAll("text")
                        .attr("class", "axis-text")
                        .style("text-anchor", "end")
                        .attr("dx", "-.8em")
                        .attr("dy", ".15em")
                        .attr("transform", "rotate(-25)");

                    // Y Axis
                    svg.append("g")
                        .call(d3.axisLeft(y).ticks(5))
                        .selectAll("text")
                        .attr("class", "axis-text");
                }

                function renderFallbackChart() {
                    let svgStr = '<svg width="100%" height="220" style="padding-top:10px;">';
                    const maxVal = Math.max(...data.map(function(d) { return d.value; }), 1);
                    const barWidth = Math.floor(80 / data.length);
                    
                    data.forEach(function(d, i) {
                        const h = (d.value / maxVal) * 120;
                        const x = i * (100 / data.length) + 5;
                        const y = 140 - h;
                        svgStr += '<rect x="' + x + '%" y="' + y + '" width="' + barWidth + '%" height="' + h + '" fill="$primaryColorHex" rx="3"></rect>';
                        svgStr += '<text x="' + x + '%" y="155" fill="$textColorHex" font-size="9" opacity="0.8">' + d.label.substring(0, 8) + '..</text>';
                    });
                    svgStr += '</svg>';
                    container.innerHTML = svgStr;
                }
            </script>
        </body>
        </html>
        """.trimIndent()
    }

    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                webViewClient = WebViewClient()
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                }
                loadUrl("about:blank")
            }
        },
        update = { webView ->
            webView.loadDataWithBaseURL("https://localhost", htmlContent, "text/html", "UTF-8", null)
        },
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * Representation model of a single gamified Reading Achievement Badge.
 *
 * @property id The unique string identifier for this badge (e.g., "page_turner").
 * @property title The customer-facing localized display name for this achievement.
 * @property desc A short description detailing the criteria required to unlock this badge.
 * @property icon The visual representation. Currently uses emoji strings, but can be updated to vector resources.
 * @property isUnlocked Flag evaluating if the reader has satisfied the unlock rules.
 * @property progressText Explanatory fraction or ratio depicting progress (e.g., "12/20" or "65s/120s").
 *
 * TODO: To add visual flair, support sound effects or color highlights depending on badge rarity tiers.
 */
data class AchievementBadge(
    val id: String,
    val title: String,
    val desc: String,
    val icon: String,
    val isUnlocked: Boolean,
    val progressText: String
)
