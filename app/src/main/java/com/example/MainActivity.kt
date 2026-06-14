package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.ComicReaderScreen
import com.example.ui.ComicViewModel
import com.example.ui.MainLibraryScreen
import com.example.ui.ReaderUiState
import com.example.ui.theme.*

class MainActivity : ComponentActivity() {

    // Permission launcher to satisfy permission-handling on start
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            Toast.makeText(this, "Storage access granted! You can now read local files.", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Permission denied. Select mapped folder instead.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Check and ask for access permission on startup for legacy devices
        checkAndRequestStoragePermission()

        setContent {
            val viewModel: ComicViewModel = viewModel()
            val theme by viewModel.appTheme.collectAsState()
            val font by viewModel.appFont.collectAsState()
            val readerState by viewModel.readerState.collectAsState()

            // Automatically hide device status and gesture/navigation bar when reading
            val view = androidx.compose.ui.platform.LocalView.current
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val controller = remember(window) {
                    androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                }
                LaunchedEffect(readerState) {
                    if (readerState is ReaderUiState.Active) {
                        controller.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                        controller.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    } else {
                        controller.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
                    }
                }
            }

            MyApplicationTheme(theme = theme, font = font) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0) // Handle custom edge to edge perfectly
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(if (readerState is ReaderUiState.Active) androidx.compose.foundation.layout.PaddingValues(0.dp) else innerPadding)
                    ) {
                        val currentScreenType = remember(readerState) {
                            when (readerState) {
                                is ReaderUiState.Closed -> 0
                                is ReaderUiState.Loading -> 1
                                is ReaderUiState.Active -> 2
                                is ReaderUiState.Error -> 3
                            }
                        }
                        AnimatedContent(
                            targetState = currentScreenType,
                            transitionSpec = {
                                fadeIn() togetherWith fadeOut()
                            },
                            label = "screen_routing_navigation"
                        ) { screenType ->
                            when (screenType) {
                                0 -> {
                                    MainLibraryScreen(
                                        viewModel = viewModel,
                                        onComicSelected = { comic, startPage -> viewModel.openComic(comic, startPage) },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                1 -> {
                                    val progress by viewModel.loadingProgress.collectAsState()
                                    ReaderLoadingView(progress = progress)
                                }
                                2 -> {
                                    val activeState = readerState as? ReaderUiState.Active
                                    if (activeState != null) {
                                        ComicReaderScreen(
                                            state = activeState,
                                            viewModel = viewModel,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                3 -> {
                                    val errorState = readerState as? ReaderUiState.Error
                                    val errorMsg = errorState?.message ?: "Unknown Error"
                                    ReaderErrorView(
                                        message = errorMsg,
                                        onBack = { viewModel.closeReader() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkAndRequestStoragePermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            val permission = Manifest.permission.READ_EXTERNAL_STORAGE
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(permission)
            }
        }
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
}

@Composable
fun ReaderLoadingView(progress: Int?) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (progress != null) {
                CircularProgressIndicator(
                    progress = { progress.toFloat() / 100f },
                    color = MintNeon,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(72.dp)
                )
                Text(
                    text = "$progress%",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold
                )
            } else {
                CircularProgressIndicator(
                    color = MintNeon,
                    strokeWidth = 4.dp,
                    modifier = Modifier.size(72.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
        Text(
            text = "EXTRACTING ARCHIVE",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            letterSpacing = 3.sp
        )
        Text(
            text = "Inflating images and pages...",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

@Composable
fun ReaderErrorView(message: String, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Obsidian)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = AccentOrange,
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Parsing failed",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(modifier = Modifier.height(36.dp))
        Button(
            onClick = onBack,
            colors = ButtonDefaults.buttonColors(containerColor = Charcoal),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.widthIn(min = 200.dp)
        ) {
            Text(
                text = "Back to Shelf",
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
        }
    }
}
