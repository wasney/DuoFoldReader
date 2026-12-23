package com.duofold.reader.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.duofold.reader.cloud.DriveAuthState
import com.duofold.reader.cloud.DriveFileItem
import com.duofold.reader.cloud.GoogleDriveManager
import com.duofold.reader.data.LibraryRepository
import com.duofold.reader.engine.BookEngineFactory
import com.duofold.reader.engine.ReaderDocument
import com.duofold.reader.engine.RenderedPage
import com.duofold.reader.model.BookFormat
import com.duofold.reader.model.BookSource
import com.duofold.reader.model.FoldPostureState
import com.duofold.reader.model.LibraryBook
import com.duofold.reader.model.OnlineBookItem
import com.duofold.reader.model.PageTurnStyle
import com.duofold.reader.model.ReaderFontFamily
import com.duofold.reader.model.ReaderPreferences
import com.duofold.reader.model.ReaderTheme
import com.duofold.reader.model.ReadingDirection
import com.duofold.reader.model.TocEntry
import com.duofold.reader.opds.MangaChapterItem
import com.duofold.reader.opds.MangaDexRepository
import com.duofold.reader.opds.MangaSeriesItem
import com.duofold.reader.opds.OnlineCatalogSource
import com.duofold.reader.opds.OpdsCatalogConfig
import com.duofold.reader.opds.OpdsEntry
import com.duofold.reader.opds.OpdsFeedPage
import com.duofold.reader.opds.OpdsRepository
import com.duofold.reader.opds.PublicLibraryRepository
import com.duofold.reader.util.AppUpdateManager
import com.duofold.reader.util.GitHubReleaseInfo
import com.duofold.reader.util.UpdateCheckResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

class DuoFoldViewModel(application: Application) : AndroidViewModel(application) {

    val libraryRepo = LibraryRepository(application)
    val driveManager = GoogleDriveManager(application)
    private val publicLibraryRepo = PublicLibraryRepository()
    private val mangaDexRepo = MangaDexRepository()
    private val opdsRepo = OpdsRepository(application)

    val libraryBooks: StateFlow<List<LibraryBook>> = libraryRepo.observeLibrary()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val driveAuthState: StateFlow<DriveAuthState> = driveManager.authState

    private val _foldState = MutableStateFlow(FoldPostureState())
    val foldState: StateFlow<FoldPostureState> = _foldState.asStateFlow()

    private val prefsStore = application.getSharedPreferences("duofold_reader_prefs", Context.MODE_PRIVATE)

    var preferences by mutableStateOf(loadPreferences())
        private set

    var showReaderTutorial by mutableStateOf(!prefsStore.getBoolean("seen_reader_tutorial", false))
        private set

    // App Updater State (GitHub Releases)
    var isCheckingUpdate by mutableStateOf(false)
        private set
    var updateStatusText by mutableStateOf<String?>(null)
        private set
    var availableUpdateRelease by mutableStateOf<GitHubReleaseInfo?>(null)
        private set

    // Active Reader State
    var activeBook by mutableStateOf<LibraryBook?>(null)
        private set
    private var activeDocument: ReaderDocument? = null
    var currentPage by mutableIntStateOf(0)
        private set
    var totalPages by mutableIntStateOf(1)
        private set
    var tocEntries by mutableStateOf<List<TocEntry>>(emptyList())
        private set
    var isBookLoading by mutableStateOf(false)
        private set
    var readerError by mutableStateOf<String?>(null)
        private set

    private val pageCache = LruCache<Int, RenderedPage>(16)
    private val loadedPageTrigger = mutableStateMapOf<Int, RenderedPage>()

    // Online Discover State
    var selectedCatalog by mutableStateOf(OnlineCatalogSource.MANGADEX)
        private set
    var discoverQuery by mutableStateOf("")
    var discoverTopic by mutableStateOf("")
        private set
    var discoverResults by mutableStateOf<List<OnlineBookItem>>(emptyList())
        private set
    var isDiscoverLoading by mutableStateOf(false)
        private set
    var discoverError by mutableStateOf<String?>(null)
        private set
    val downloadProgressMap = mutableStateMapOf<String, Float>()

    // MangaDex State
    var mangaResults by mutableStateOf<List<MangaSeriesItem>>(emptyList())
        private set
    var selectedMangaSeries by mutableStateOf<MangaSeriesItem?>(null)
        private set
    var mangaChapters by mutableStateOf<List<MangaChapterItem>>(emptyList())
        private set
    var isChaptersLoading by mutableStateOf(false)
        private set
    var chaptersError by mutableStateOf<String?>(null)
        private set

    // Custom OPDS Catalog State (Komga, Kavita, Suwayomi, Calibre-Web)
    var opdsCatalogs by mutableStateOf(opdsRepo.loadCatalogs())
        private set
    var activeOpdsConfig by mutableStateOf<OpdsCatalogConfig?>(null)
        private set
    var opdsNavStack by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    var opdsCurrentPage by mutableStateOf<OpdsFeedPage?>(null)
        private set
    var isOpdsLoading by mutableStateOf(false)
        private set
    var opdsError by mutableStateOf<String?>(null)
        private set

    // Google Drive Browser State
    var driveFolderStack by mutableStateOf(listOf("root" to "My Drive"))
        private set
    var driveFiles by mutableStateOf<List<DriveFileItem>>(emptyList())
        private set
    var isDriveLoading by mutableStateOf(false)
        private set
    var driveError by mutableStateOf<String?>(null)
        private set
    var driveSearchQuery by mutableStateOf("")

    var statusBanner by mutableStateOf<String?>(null)
        private set

    init {
        searchOnlineCatalog("", "")
    }

    private fun loadPreferences(): ReaderPreferences {
        val themeName = prefsStore.getString("theme", ReaderTheme.WARM_PAPER.name)
        val theme = runCatching { ReaderTheme.valueOf(themeName!!) }
            .getOrDefault(ReaderTheme.WARM_PAPER)
        val fontName = prefsStore.getString("fontFamily", ReaderFontFamily.SERIF.name)
        val fontFamily = runCatching { ReaderFontFamily.valueOf(fontName!!) }
            .getOrDefault(ReaderFontFamily.SERIF)
        val turnName = prefsStore.getString("pageTurnStyle", PageTurnStyle.CURL_3D.name)
        val pageTurnStyle = runCatching { PageTurnStyle.valueOf(turnName!!) }
            .getOrDefault(PageTurnStyle.CURL_3D)
        return ReaderPreferences(
            theme = theme,
            fontSizeSp = prefsStore.getFloat("fontSizeSp", 18f),
            lineHeightMultiplier = prefsStore.getFloat("lineHeightMultiplier", 1.5f),
            fontFamily = fontFamily,
            twoPageSpreadWhenUnfolded = prefsStore.getBoolean("twoPageSpreadWhenUnfolded", true),
            pageTurnStyle = pageTurnStyle,
            autoShowCoverOnOuterDisplay = prefsStore.getBoolean("autoShowCoverOnOuterDisplay", false),
            autoCheckUpdates = prefsStore.getBoolean("autoCheckUpdates", true),
            includeBetaUpdates = prefsStore.getBoolean("includeBetaUpdates", false)
        )
    }

    private fun savePreferences(p: ReaderPreferences) {
        prefsStore.edit()
            .putString("theme", p.theme.name)
            .putFloat("fontSizeSp", p.fontSizeSp)
            .putFloat("lineHeightMultiplier", p.lineHeightMultiplier)
            .putString("fontFamily", p.fontFamily.name)
            .putBoolean("twoPageSpreadWhenUnfolded", p.twoPageSpreadWhenUnfolded)
            .putString("pageTurnStyle", p.pageTurnStyle.name)
            .putBoolean("autoShowCoverOnOuterDisplay", p.autoShowCoverOnOuterDisplay)
            .putBoolean("autoCheckUpdates", p.autoCheckUpdates)
            .putBoolean("includeBetaUpdates", p.includeBetaUpdates)
            .apply()
    }

    fun checkForUpdates(manual: Boolean) {
        if (isCheckingUpdate) return
        viewModelScope.launch {
            isCheckingUpdate = true
            updateStatusText = "Checking GitHub Releases..."
            val includeBeta = preferences.includeBetaUpdates
            when (val result = AppUpdateManager.checkForUpdate(includeBeta)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    val rel = result.release
                    availableUpdateRelease = rel
                    val sizeText = if (rel.apkExpectedSize > 0L) " (${AppUpdateManager.formatBytes(rel.apkExpectedSize)})" else ""
                    updateStatusText = "Update available: ${rel.tagName}$sizeText"
                }
                is UpdateCheckResult.UpToDate -> {
                    val suffix = if (result.latestTag != null) " (Latest: ${result.latestTag})" else ""
                    updateStatusText = "Up to date on v${result.currentVersion}$suffix."
                    if (manual) {
                        statusBanner = "DuoFold Reader is up to date."
                    }
                }
                is UpdateCheckResult.Error -> {
                    updateStatusText = if (manual) "Update check failed: ${result.message}" else null
                    if (manual) {
                        statusBanner = result.message
                    }
                }
            }
            isCheckingUpdate = false
        }
    }

    fun dismissUpdateDialog() {
        availableUpdateRelease = null
    }

    fun dismissReaderTutorial() {
        showReaderTutorial = false
        prefsStore.edit().putBoolean("seen_reader_tutorial", true).apply()
    }

    fun replayReaderTutorial() {
        showReaderTutorial = true
        prefsStore.edit().putBoolean("seen_reader_tutorial", false).apply()
    }

    fun clearBanner() {
        statusBanner = null
    }

    fun updateFoldState(transform: (FoldPostureState) -> FoldPostureState) {
        _foldState.value = transform(_foldState.value)
    }

    fun updatePreferences(transform: (ReaderPreferences) -> ReaderPreferences) {
        val oldFont = preferences.fontSizeSp
        val updated = transform(preferences)
        preferences = updated
        savePreferences(updated)
        if (updated.fontSizeSp != oldFont && activeBook?.format == BookFormat.EPUB) {
            repaginateActiveEpub()
        }
    }

    fun setActiveBookReadingDirection(direction: ReadingDirection) {
        val book = activeBook ?: return
        activeBook = book.copy(readingDirection = direction)
        viewModelScope.launch {
            libraryRepo.updateReadingDirection(book.id, direction)
        }
    }

    private fun repaginateActiveEpub() {
        val doc = activeDocument ?: return
        val charsPerPage = computeCharsPerPage(preferences.fontSizeSp)
        doc.repaginate(charsPerPage)
        totalPages = doc.pageCount
        tocEntries = doc.tableOfContents
        currentPage = currentPage.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        pageCache.evictAll()
        loadedPageTrigger.clear()
        prefetchAround(currentPage)
    }

    private fun computeCharsPerPage(fontSizeSp: Float): Int {
        val scale = 18f / fontSizeSp.coerceIn(12f, 28f)
        return (1350 * scale).toInt().coerceIn(550, 2400)
    }

    fun importLocalUri(uri: Uri, openImmediately: Boolean = true) {
        viewModelScope.launch {
            libraryRepo.importLocalUri(uri)
                .onSuccess { book ->
                    statusBanner = "Added \"${book.title}\""
                    if (openImmediately) openBook(book)
                }
                .onFailure {
                    statusBanner = it.localizedMessage ?: "Failed to import file"
                }
        }
    }

    fun deleteBook(book: LibraryBook) {
        viewModelScope.launch {
            if (activeBook?.id == book.id) closeBook()
            libraryRepo.deleteBook(book)
        }
    }

    fun openBook(book: LibraryBook) {
        viewModelScope.launch {
            isBookLoading = true
            readerError = null
            activeDocument?.close()
            activeDocument = null
            pageCache.evictAll()
            loadedPageTrigger.clear()

            activeBook = book
            runCatching {
                val doc = BookEngineFactory.openDocument(
                    file = File(book.localPath),
                    format = book.format,
                    charsPerPage = computeCharsPerPage(preferences.fontSizeSp)
                )
                activeDocument = doc
                totalPages = doc.pageCount
                tocEntries = doc.tableOfContents
                currentPage = book.currentPage.coerceIn(0, (doc.pageCount - 1).coerceAtLeast(0))
                libraryRepo.updateProgress(book.id, currentPage, doc.pageCount)
                prefetchAround(currentPage)
            }.onFailure {
                readerError = it.localizedMessage ?: "Unable to open book"
            }
            isBookLoading = false
        }
    }

    fun closeBook() {
        activeDocument?.close()
        activeDocument = null
        activeBook = null
        pageCache.evictAll()
        loadedPageTrigger.clear()
    }

    fun goToPage(page: Int) {
        val clamped = page.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        currentPage = clamped
        prefetchAround(clamped)
        activeBook?.let { book ->
            viewModelScope.launch {
                libraryRepo.updateProgress(book.id, clamped, totalPages)
            }
        }
    }

    fun getPage(index: Int): RenderedPage? {
        if (index < 0 || index >= totalPages) return null
        loadedPageTrigger[index]?.let { return it }
        pageCache.get(index)?.let { return it }
        prefetchAround(index)
        return null
    }

    private fun prefetchAround(centerIndex: Int) {
        val doc = activeDocument ?: return
        val range = (centerIndex - 1)..(centerIndex + 3)
        for (idx in range) {
            if (idx in 0 until doc.pageCount && pageCache.get(idx) == null && !loadedPageTrigger.containsKey(idx)) {
                viewModelScope.launch {
                    runCatching { doc.loadPage(idx) }.onSuccess { rendered ->
                        pageCache.put(idx, rendered)
                        loadedPageTrigger[idx] = rendered
                    }
                }
            }
        }
    }

    // --- Online Free Book, Comic & Manga Catalogs ---

    fun selectOnlineCatalog(source: OnlineCatalogSource) {
        selectedCatalog = source
        discoverTopic = ""
        discoverError = null
        if (source == OnlineCatalogSource.CUSTOM_OPDS) {
            opdsCatalogs = opdsRepo.loadCatalogs()
            return
        }
        searchOnlineCatalog(discoverQuery, "")
    }

    fun searchOnlineCatalog(query: String, topic: String = "") {
        discoverQuery = query
        discoverTopic = topic
        when (selectedCatalog) {
            OnlineCatalogSource.MANGADEX -> searchMangaDex(query, topic)
            OnlineCatalogSource.CUSTOM_OPDS -> {
                val cfg = activeOpdsConfig
                val tpl = opdsCurrentPage?.searchTemplateUrl
                if (cfg != null && !tpl.isNullOrBlank() && query.isNotBlank()) {
                    val url = tpl.replace("{searchTerms}", Uri.encode(query.trim()))
                    navigateOpdsFeed("Search: ${query.trim()}", url)
                }
            }
            else -> {
                viewModelScope.launch {
                    isDiscoverLoading = true
                    discoverError = null
                    publicLibraryRepo.searchCatalog(selectedCatalog, query, topic)
                        .onSuccess { discoverResults = it }
                        .onFailure { discoverError = it.localizedMessage ?: "Failed to load catalog" }
                    isDiscoverLoading = false
                }
            }
        }
    }

    fun downloadAndOpenOnlineBook(item: OnlineBookItem, openAfter: Boolean = true) {
        val dir = if (selectedCatalog == OnlineCatalogSource.INTERNET_ARCHIVE_COMICS && discoverTopic == "manga") {
            ReadingDirection.RIGHT_TO_LEFT
        } else {
            ReadingDirection.LEFT_TO_RIGHT
        }
        viewModelScope.launch {
            downloadProgressMap[item.id] = 0.05f
            publicLibraryRepo.downloadBook(item, libraryRepo.booksDir) { progress ->
                downloadProgressMap[item.id] = progress
            }.onSuccess { (file, ext) ->
                val book = libraryRepo.importOnlineBook(item, file, ext, readingDirection = dir)
                downloadProgressMap.remove(item.id)
                statusBanner = "Downloaded \"${book.title}\""
                if (openAfter) openBook(book)
            }.onFailure {
                downloadProgressMap.remove(item.id)
                statusBanner = it.localizedMessage ?: "Download failed"
            }
        }
    }

    // --- MangaDex ---

    fun searchMangaDex(query: String, demographic: String = "") {
        discoverQuery = query
        discoverTopic = demographic
        viewModelScope.launch {
            isDiscoverLoading = true
            discoverError = null
            mangaDexRepo.searchManga(query, demographic)
                .onSuccess { mangaResults = it }
                .onFailure { discoverError = it.localizedMessage ?: "Failed to load MangaDex" }
            isDiscoverLoading = false
        }
    }

    fun openMangaSeries(series: MangaSeriesItem) {
        selectedMangaSeries = series
        mangaChapters = emptyList()
        chaptersError = null
        viewModelScope.launch {
            isChaptersLoading = true
            mangaDexRepo.fetchChapters(series.id)
                .onSuccess { mangaChapters = it }
                .onFailure { chaptersError = it.localizedMessage ?: "Failed to load chapters" }
            isChaptersLoading = false
        }
    }

    fun closeMangaSeries() {
        selectedMangaSeries = null
        mangaChapters = emptyList()
        chaptersError = null
    }

    fun downloadAndOpenMangaChapter(series: MangaSeriesItem, chapter: MangaChapterItem) {
        viewModelScope.launch {
            downloadProgressMap[chapter.id] = 0.04f
            mangaDexRepo.downloadChapterAsCbz(
                series = series,
                chapter = chapter,
                booksDir = libraryRepo.booksDir,
                coversDir = libraryRepo.coversDir
            ) { p ->
                downloadProgressMap[chapter.id] = p
            }.onSuccess { (cbzFile, coverFile) ->
                val chLabel = chapter.displayLabel
                val book = libraryRepo.importLocalFile(
                    file = cbzFile,
                    format = BookFormat.CBZ,
                    source = BookSource.MANGADEX,
                    remoteId = "mangadex_ch_${chapter.id}",
                    fallbackTitle = "${series.title} — $chLabel",
                    fallbackAuthor = series.author,
                    description = series.description,
                    readingDirection = ReadingDirection.RIGHT_TO_LEFT,
                    overrideCoverFile = coverFile
                )
                downloadProgressMap.remove(chapter.id)
                statusBanner = "Downloaded \"${book.title}\""
                closeMangaSeries()
                openBook(book)
            }.onFailure {
                downloadProgressMap.remove(chapter.id)
                statusBanner = it.localizedMessage ?: "Chapter download failed"
            }
        }
    }

    // --- Custom OPDS Catalogs (Komga / Kavita / Suwayomi / Calibre-Web) ---

    fun addOpdsCatalog(
        name: String,
        baseUrl: String,
        username: String,
        password: String,
        defaultRtl: Boolean
    ) {
        val cleanName = name.trim().ifBlank { "OPDS Server" }
        val cleanUrl = baseUrl.trim()
        if (cleanUrl.isBlank()) {
            statusBanner = "Please enter an OPDS feed URL."
            return
        }
        opdsCatalogs = opdsRepo.addCatalog(
            OpdsCatalogConfig(
                name = cleanName,
                baseUrl = cleanUrl,
                username = username.trim(),
                password = password,
                defaultRtl = defaultRtl
            )
        )
        statusBanner = "Added \"$cleanName\""
    }

    fun removeOpdsCatalog(id: String) {
        if (activeOpdsConfig?.id == id) {
            closeOpdsCatalog()
        }
        opdsCatalogs = opdsRepo.removeCatalog(id)
    }

    fun openOpdsCatalog(config: OpdsCatalogConfig) {
        activeOpdsConfig = config
        opdsNavStack = listOf(config.name to config.baseUrl)
        loadOpdsUrl(config, config.baseUrl)
    }

    fun navigateOpdsFeed(title: String, url: String) {
        val config = activeOpdsConfig ?: return
        opdsNavStack = opdsNavStack + (title to url)
        loadOpdsUrl(config, url)
    }

    fun loadMoreOpdsEntries() {
        val config = activeOpdsConfig ?: return
        val nextUrl = opdsCurrentPage?.nextUrl ?: return
        viewModelScope.launch {
            isOpdsLoading = true
            opdsRepo.fetchFeed(nextUrl, config.username, config.password)
                .onSuccess { nextPage ->
                    val existing = opdsCurrentPage
                    opdsCurrentPage = if (existing != null) {
                        existing.copy(
                            entries = existing.entries + nextPage.entries,
                            nextUrl = nextPage.nextUrl
                        )
                    } else {
                        nextPage
                    }
                }
                .onFailure { opdsError = it.localizedMessage ?: "Failed to load more entries" }
            isOpdsLoading = false
        }
    }

    fun navigateOpdsUp(): Boolean {
        val config = activeOpdsConfig ?: return false
        if (opdsNavStack.size <= 1) {
            closeOpdsCatalog()
            return true
        }
        val popped = opdsNavStack.dropLast(1)
        opdsNavStack = popped
        loadOpdsUrl(config, popped.last().second)
        return true
    }

    fun closeOpdsCatalog() {
        activeOpdsConfig = null
        opdsNavStack = emptyList()
        opdsCurrentPage = null
        opdsError = null
        isOpdsLoading = false
    }

    private fun loadOpdsUrl(config: OpdsCatalogConfig, url: String) {
        viewModelScope.launch {
            isOpdsLoading = true
            opdsError = null
            opdsRepo.fetchFeed(url, config.username, config.password)
                .onSuccess { page -> opdsCurrentPage = page }
                .onFailure { opdsError = it.localizedMessage ?: "Failed to load OPDS feed" }
            isOpdsLoading = false
        }
    }

    fun downloadAndOpenOpdsEntry(entry: OpdsEntry) {
        val config = activeOpdsConfig ?: return
        viewModelScope.launch {
            downloadProgressMap[entry.id] = 0.05f
            opdsRepo.downloadAcquisition(entry, config, libraryRepo.booksDir) { p ->
                downloadProgressMap[entry.id] = p
            }.onSuccess { (file, ext) ->
                val format = BookFormat.fromFileName("file.$ext") ?: BookFormat.CBZ
                val book = libraryRepo.importLocalFile(
                    file = file,
                    format = format,
                    source = BookSource.OPDS,
                    remoteId = "opds_${config.id}_${entry.id}",
                    fallbackTitle = entry.title,
                    fallbackAuthor = entry.author.ifBlank { config.name },
                    description = entry.summary,
                    readingDirection = if (config.defaultRtl) ReadingDirection.RIGHT_TO_LEFT else ReadingDirection.LEFT_TO_RIGHT
                )
                downloadProgressMap.remove(entry.id)
                statusBanner = "Imported \"${book.title}\""
                openBook(book)
            }.onFailure {
                downloadProgressMap.remove(entry.id)
                statusBanner = it.localizedMessage ?: "OPDS download failed"
            }
        }
    }

    // --- Google Drive ---

    fun handleOAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            val handled = driveManager.handleAuthRedirect(uri)
            if (handled && driveManager.authState.value.isSignedIn) {
                loadDriveFolder("root", "My Drive", resetStack = true)
            }
        }
    }

    fun setManualDriveToken(token: String) {
        viewModelScope.launch {
            driveManager.setManualAccessToken(token)
            if (driveManager.authState.value.isSignedIn) {
                loadDriveFolder("root", "My Drive", resetStack = true)
            }
        }
    }

    fun loadDriveFolder(folderId: String = driveFolderStack.last().first, folderName: String? = null, resetStack: Boolean = false) {
        viewModelScope.launch {
            isDriveLoading = true
            driveError = null
            if (resetStack) {
                driveFolderStack = listOf(folderId to (folderName ?: "My Drive"))
            } else if (folderName != null && driveFolderStack.last().first != folderId) {
                driveFolderStack = driveFolderStack + (folderId to folderName)
            }
            driveManager.listBookFiles(folderId = folderId, searchQuery = driveSearchQuery)
                .onSuccess { driveFiles = it }
                .onFailure { driveError = it.localizedMessage ?: "Failed to load Google Drive" }
            isDriveLoading = false
        }
    }

    fun navigateDriveUp(): Boolean {
        if (driveFolderStack.size <= 1) return false
        val newStack = driveFolderStack.dropLast(1)
        driveFolderStack = newStack
        loadDriveFolder(newStack.last().first)
        return true
    }

    fun downloadDriveFileAndOpen(item: DriveFileItem) {
        val format = BookFormat.fromFileName(item.name) ?: run {
            statusBanner = "Unsupported file type: ${item.name}"
            return
        }
        viewModelScope.launch {
            downloadProgressMap[item.id] = 0.05f
            val dest = File(libraryRepo.booksDir, "drive_${item.id}_${item.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
            driveManager.downloadFile(item.id, dest) { p ->
                downloadProgressMap[item.id] = p
            }.onSuccess { file ->
                val book = libraryRepo.importLocalFile(
                    file = file,
                    format = format,
                    source = BookSource.GOOGLE_DRIVE,
                    remoteId = "gdrive_${item.id}",
                    fallbackTitle = item.name.substringBeforeLast('.')
                )
                downloadProgressMap.remove(item.id)
                statusBanner = "Imported \"${book.title}\" from Drive"
                openBook(book)
            }.onFailure {
                downloadProgressMap.remove(item.id)
                statusBanner = it.localizedMessage ?: "Drive download failed"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeDocument?.close()
    }
}
