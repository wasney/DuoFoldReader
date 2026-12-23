package com.duofold.reader

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntRect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.area.WindowAreaController
import androidx.window.core.ExperimentalWindowApi
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.duofold.reader.display.CoverDisplayManager
import com.duofold.reader.ui.DuoFoldViewModel
import com.duofold.reader.ui.discover.DiscoverScreen
import com.duofold.reader.ui.drive.DriveScreen
import com.duofold.reader.ui.library.LibraryScreen
import com.duofold.reader.ui.reader.ReaderScreen
import com.duofold.reader.ui.settings.ReaderSettingsSheet
import com.duofold.reader.ui.theme.DuoFoldReaderTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private enum class MainTab(val label: String) {
    LIBRARY("Library"),
    DRIVE("Google Drive"),
    DISCOVER("Free Books")
}

class MainActivity : ComponentActivity() {

    private val viewModel: DuoFoldViewModel by viewModels()
    private lateinit var coverDisplayManager: CoverDisplayManager

    @OptIn(ExperimentalWindowApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        coverDisplayManager = CoverDisplayManager(this)
        handleIncomingIntent(intent)

        // Observe Fold Posture (Hinge / Unfolded state)
        lifecycleScope.launch(Dispatchers.Main) {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity)
                    .collect { layoutInfo ->
                        val fold = layoutInfo.displayFeatures.filterIsInstance<FoldingFeature>().firstOrNull()
                        val wideScreen = resources.configuration.screenWidthDp >= 580
                        val unfolded = fold != null || wideScreen
                        val bounds = fold?.bounds?.let {
                            IntRect(it.left, it.top, it.right, it.bottom)
                        } ?: IntRect.Zero
                        viewModel.updateFoldState { current ->
                            current.copy(
                                isUnfolded = unfolded,
                                isHalfOpened = fold?.state == FoldingFeature.State.HALF_OPENED,
                                isVerticalHinge = fold?.orientation == FoldingFeature.Orientation.VERTICAL,
                                hingeBounds = bounds
                            )
                        }
                    }
            }
        }

        // Observe Rear / Outer Cover Display capability
        lifecycleScope.launch(Dispatchers.Main) {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                runCatching {
                    WindowAreaController.getOrCreate().windowAreaInfos.collect { infos ->
                        coverDisplayManager.updateWindowAreaInfos(infos)
                    }
                }
            }
        }

        setContent {
            val libraryBooks by viewModel.libraryBooks.collectAsState()
            val foldState by viewModel.foldState.collectAsState()
            val driveAuth by viewModel.driveAuthState.collectAsState()
            val isOuterPresenting by coverDisplayManager.isPresenting.collectAsState()
            val outerStatus by coverDisplayManager.statusMessage.collectAsState()

            val activeBook = viewModel.activeBook
            val snackbarHostState = remember { SnackbarHostState() }
            var currentTab by rememberSaveable { mutableStateOf(MainTab.LIBRARY) }
            var showHomeSettingsSheet by remember { mutableStateOf(false) }

            val filePickerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    viewModel.importLocalUri(uri, openImmediately = true)
                }
            }

            // Sync outer cover display whenever book or page changes
            LaunchedEffect(activeBook, viewModel.currentPage, viewModel.totalPages) {
                coverDisplayManager.updateBookState(
                    book = activeBook,
                    currentPage = viewModel.currentPage,
                    totalPages = viewModel.totalPages
                )
            }

            // Auto-show cover on outer display when opening a book unfolded (if enabled in Settings)
            LaunchedEffect(activeBook?.id, viewModel.preferences.autoShowCoverOnOuterDisplay, foldState.isUnfolded) {
                if (activeBook != null && viewModel.preferences.autoShowCoverOnOuterDisplay && foldState.isUnfolded && !isOuterPresenting) {
                    coverDisplayManager.startCoverPresentation()
                }
            }

            LaunchedEffect(viewModel.statusBanner) {
                viewModel.statusBanner?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearBanner()
                }
            }

            DuoFoldReaderTheme(darkTheme = true) {
                if (activeBook != null) {
                    ReaderScreen(
                        book = activeBook,
                        currentPage = viewModel.currentPage,
                        totalPages = viewModel.totalPages,
                        tocEntries = viewModel.tocEntries,
                        isLoading = viewModel.isBookLoading,
                        error = viewModel.readerError,
                        foldState = foldState,
                        isOuterCoverPresenting = isOuterPresenting,
                        outerCoverStatus = outerStatus,
                        preferences = viewModel.preferences,
                        showTutorial = viewModel.showReaderTutorial,
                        onDismissTutorial = { viewModel.dismissReaderTutorial() },
                        onReplayTutorial = { viewModel.replayReaderTutorial() },
                        pageProvider = { idx -> viewModel.getPage(idx) },
                        onPageChange = { viewModel.goToPage(it) },
                        onUpdatePreferences = { viewModel.updatePreferences(it) },
                        onToggleOuterCoverDisplay = { coverDisplayManager.toggleCoverPresentation() },
                        onCloseReader = {
                            coverDisplayManager.stopCoverPresentation()
                            viewModel.closeBook()
                        }
                    )
                } else {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = currentTab == MainTab.LIBRARY,
                                    onClick = { currentTab = MainTab.LIBRARY },
                                    icon = { Icon(Icons.Default.AutoStories, contentDescription = null) },
                                    label = { Text(MainTab.LIBRARY.label) }
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.DRIVE,
                                    onClick = { currentTab = MainTab.DRIVE },
                                    icon = { Icon(Icons.Default.Cloud, contentDescription = null) },
                                    label = { Text(MainTab.DRIVE.label) }
                                )
                                NavigationBarItem(
                                    selected = currentTab == MainTab.DISCOVER,
                                    onClick = { currentTab = MainTab.DISCOVER },
                                    icon = { Icon(Icons.Default.Public, contentDescription = null) },
                                    label = { Text(MainTab.DISCOVER.label) }
                                )
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            Crossfade(targetState = currentTab, label = "main_tabs") { tab ->
                                when (tab) {
                                    MainTab.LIBRARY -> LibraryScreen(
                                        books = libraryBooks,
                                        foldState = foldState,
                                        onOpenLocalPicker = {
                                            filePickerLauncher.launch(
                                                arrayOf(
                                                    "application/epub+zip",
                                                    "application/pdf",
                                                    "application/vnd.comicbook+zip",
                                                    "application/vnd.comicbook-rar",
                                                    "application/x-cbz",
                                                    "application/x-cbr",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        onOpenBook = { viewModel.openBook(it) },
                                        onDeleteBook = { viewModel.deleteBook(it) },
                                        onGoToDiscover = { currentTab = MainTab.DISCOVER },
                                        onOpenSettings = { showHomeSettingsSheet = true }
                                    )

                                    MainTab.DRIVE -> DriveScreen(
                                        authState = driveAuth,
                                        folderStack = viewModel.driveFolderStack,
                                        files = viewModel.driveFiles,
                                        searchQuery = viewModel.driveSearchQuery,
                                        isLoading = viewModel.isDriveLoading,
                                        error = viewModel.driveError,
                                        downloadProgressMap = viewModel.downloadProgressMap,
                                        onSignInWithPkce = { viewModel.driveManager.signInWithPkce(it) },
                                        onSetManualToken = { viewModel.setManualDriveToken(it) },
                                        onSignOut = { viewModel.driveManager.signOut() },
                                        onSearchQueryChange = { viewModel.driveSearchQuery = it },
                                        onRefreshFolder = { viewModel.loadDriveFolder() },
                                        onOpenFolder = { viewModel.loadDriveFolder(it.id, it.name) },
                                        onNavigateUp = { viewModel.navigateDriveUp() },
                                        onDownloadAndOpen = { viewModel.downloadDriveFileAndOpen(it) }
                                    )

                                    MainTab.DISCOVER -> DiscoverScreen(
                                        selectedSource = viewModel.selectedCatalog,
                                        query = viewModel.discoverQuery,
                                        results = viewModel.discoverResults,
                                        isLoading = viewModel.isDiscoverLoading,
                                        error = viewModel.discoverError,
                                        downloadProgressMap = viewModel.downloadProgressMap,
                                        foldState = foldState,
                                        onSelectSource = { viewModel.selectOnlineCatalog(it) },
                                        onQueryChange = { viewModel.discoverQuery = it },
                                        onSearch = { q, topic -> viewModel.searchOnlineCatalog(q, topic) },
                                        onDownloadAndOpen = { viewModel.downloadAndOpenOnlineBook(it) }
                                    )
                                }
                            }
                        }
                    }

                    if (showHomeSettingsSheet) {
                        ReaderSettingsSheet(
                            preferences = viewModel.preferences,
                            onUpdatePreferences = { viewModel.updatePreferences(it) },
                            onReplayTutorial = { viewModel.replayReaderTutorial() },
                            onDismiss = { showHomeSettingsSheet = false }
                        )
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val wideScreen = newConfig.screenWidthDp >= 580
        viewModel.updateFoldState { it.copy(isUnfolded = wideScreen || it.hingeBounds.width > 0) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "com.duofold.reader") {
            viewModel.handleOAuthRedirect(data)
        } else if (intent.action == Intent.ACTION_VIEW) {
            viewModel.importLocalUri(data, openImmediately = true)
        }
    }
}
