package com.duofold.reader.ui.discover

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.duofold.reader.model.FoldPostureState
import com.duofold.reader.model.OnlineBookItem
import com.duofold.reader.opds.MangaChapterItem
import com.duofold.reader.opds.MangaSeriesItem
import com.duofold.reader.opds.OnlineCatalogSource
import com.duofold.reader.opds.OpdsCatalogConfig
import com.duofold.reader.opds.OpdsEntry
import com.duofold.reader.opds.OpdsFeedPage
import okhttp3.Credentials

private val gutenbergTopics = listOf(
    "Popular" to "",
    "Sci-Fi" to "science fiction",
    "Mystery" to "mystery",
    "Fantasy" to "fantasy",
    "Adventure" to "adventure",
    "History" to "history"
)

private val mangaDexTopics = listOf(
    "Latest" to "",
    "Shounen" to "shounen",
    "Seinen" to "seinen",
    "Shoujo" to "shoujo",
    "Josei" to "josei"
)

private val archiveComicTopics = listOf(
    "Popular" to "",
    "Golden Age" to "golden_age",
    "Manga" to "manga",
    "Sci-Fi" to "scifi",
    "Graphic Novels" to "graphic_novels"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    selectedSource: OnlineCatalogSource,
    query: String,
    activeTopic: String,
    results: List<OnlineBookItem>,
    isLoading: Boolean,
    error: String?,
    downloadProgressMap: Map<String, Float>,
    foldState: FoldPostureState,
    // MangaDex
    mangaResults: List<MangaSeriesItem>,
    selectedMangaSeries: MangaSeriesItem?,
    mangaChapters: List<MangaChapterItem>,
    isChaptersLoading: Boolean,
    chaptersError: String?,
    onOpenMangaSeries: (MangaSeriesItem) -> Unit,
    onCloseMangaSeries: () -> Unit,
    onDownloadMangaChapter: (MangaSeriesItem, MangaChapterItem) -> Unit,
    // Custom OPDS
    opdsCatalogs: List<OpdsCatalogConfig>,
    activeOpdsConfig: OpdsCatalogConfig?,
    opdsNavStack: List<Pair<String, String>>,
    opdsCurrentPage: OpdsFeedPage?,
    isOpdsLoading: Boolean,
    opdsError: String?,
    onAddOpdsCatalog: (String, String, String, String, Boolean) -> Unit,
    onRemoveOpdsCatalog: (String) -> Unit,
    onOpenOpdsCatalog: (OpdsCatalogConfig) -> Unit,
    onNavigateOpdsFeed: (String, String) -> Unit,
    onLoadMoreOpdsEntries: () -> Unit,
    onNavigateOpdsUp: () -> Unit,
    onDownloadOpdsEntry: (OpdsEntry) -> Unit,
    // Shared
    onSelectSource: (OnlineCatalogSource) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: (String, String) -> Unit,
    onDownloadAndOpen: (OnlineBookItem) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddOpdsDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = selectedSource == OnlineCatalogSource.CUSTOM_OPDS && activeOpdsConfig != null) {
        onNavigateOpdsUp()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Discover",
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = selectedSource.subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Source selector
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(OnlineCatalogSource.entries) { source ->
                FilterChip(
                    selected = selectedSource == source,
                    onClick = { onSelectSource(source) },
                    label = { Text(source.displayName, maxLines = 1, softWrap = false) }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (selectedSource == OnlineCatalogSource.CUSTOM_OPDS) {
            OpdsSection(
                catalogs = opdsCatalogs,
                activeConfig = activeOpdsConfig,
                navStack = opdsNavStack,
                currentPage = opdsCurrentPage,
                query = query,
                isLoading = isOpdsLoading,
                error = opdsError,
                downloadProgressMap = downloadProgressMap,
                foldState = foldState,
                onQueryChange = onQueryChange,
                onSearch = { onSearch(query, "") },
                onShowAddDialog = { showAddOpdsDialog = true },
                onRemoveCatalog = onRemoveOpdsCatalog,
                onOpenCatalog = onOpenOpdsCatalog,
                onNavigateFeed = onNavigateOpdsFeed,
                onLoadMore = onLoadMoreOpdsEntries,
                onNavigateUp = onNavigateOpdsUp,
                onDownloadEntry = onDownloadOpdsEntry
            )
        } else {
            // Search bar
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    val hint = when (selectedSource) {
                        OnlineCatalogSource.MANGADEX -> "Search manga titles..."
                        OnlineCatalogSource.INTERNET_ARCHIVE_COMICS -> "Search comics or manga..."
                        else -> "Search free books or authors..."
                    }
                    Text(hint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                trailingIcon = {
                    IconButton(onClick = { onSearch(query, activeTopic) }) {
                        Icon(Icons.Default.Search, contentDescription = "Search")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query, activeTopic) }),
                modifier = Modifier.fillMaxWidth()
            )

            // Quick topic chips per source
            val chips = when (selectedSource) {
                OnlineCatalogSource.MANGADEX -> mangaDexTopics
                OnlineCatalogSource.INTERNET_ARCHIVE_COMICS -> archiveComicTopics
                OnlineCatalogSource.GUTENDEX -> gutenbergTopics
                else -> emptyList()
            }
            if (chips.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(chips) { (label, topic) ->
                        FilterChip(
                            selected = activeTopic == topic && query.isBlank(),
                            onClick = { onSearch("", topic) },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when {
                isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(modifier = Modifier.height(10.dp))
                            Text("Fetching from ${selectedSource.displayName}...")
                        }
                    }
                }
                error != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, color = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = { onSearch(query, activeTopic) }) {
                                Text("Retry")
                            }
                        }
                    }
                }
                selectedSource == OnlineCatalogSource.MANGADEX -> {
                    if (mangaResults.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No manga found. Try another search term.")
                        }
                    } else {
                        val cols = if (foldState.isUnfolded) 2 else 1
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(cols),
                            contentPadding = PaddingValues(bottom = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(mangaResults, key = { it.id }) { series ->
                                MangaSeriesCard(
                                    series = series,
                                    onClick = { onOpenMangaSeries(series) }
                                )
                            }
                        }
                    }
                }
                results.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No books found. Try another search term.")
                    }
                }
                else -> {
                    val cols = if (foldState.isUnfolded) 2 else 1
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(results, key = { it.id }) { item ->
                            OnlineBookCard(
                                item = item,
                                progress = downloadProgressMap[item.id],
                                onDownload = { onDownloadAndOpen(item) }
                            )
                        }
                    }
                }
            }
        }
    }

    // MangaDex Chapter Picker Sheet
    if (selectedMangaSeries != null) {
        ModalBottomSheet(onDismissRequest = onCloseMangaSeries) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(64.dp)
                            .height(92.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        if (selectedMangaSeries.coverThumbUrl != null) {
                            AsyncImage(
                                model = selectedMangaSeries.coverThumbUrl,
                                contentDescription = selectedMangaSeries.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedMangaSeries.title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = selectedMangaSeries.author,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (selectedMangaSeries.status.isNotBlank() || selectedMangaSeries.year != null) {
                            Text(
                                text = listOfNotNull(
                                    selectedMangaSeries.status.takeIf { it.isNotBlank() },
                                    selectedMangaSeries.year?.toString()
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (selectedMangaSeries.description.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = selectedMangaSeries.description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(8.dp))
                Text("Chapters (Opens Right-to-Left)", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))

                when {
                    isChaptersLoading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                    chaptersError != null -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(chaptersError, color = MaterialTheme.colorScheme.error)
                        }
                    }
                    mangaChapters.isEmpty() -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No directly readable chapters found for this series.")
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(320.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 18.dp)
                        ) {
                            items(mangaChapters, key = { it.id }) { chapter ->
                                val progress = downloadProgressMap[chapter.id]
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = chapter.displayLabel,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontSize = 14.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val meta = listOfNotNull(
                                                    "${chapter.pages} pages",
                                                    chapter.language.uppercase(),
                                                    chapter.scanlationGroup.takeIf { it.isNotBlank() }
                                                ).joinToString(" • ")
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            if (progress == null) {
                                                Button(
                                                    onClick = { onDownloadMangaChapter(selectedMangaSeries, chapter) },
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                    shape = RoundedCornerShape(10.dp)
                                                ) {
                                                    Text("Read", fontSize = 12.sp)
                                                }
                                            }
                                        }
                                        if (progress != null) {
                                            Spacer(modifier = Modifier.height(8.dp))
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(4.dp)
                                                    .clip(RoundedCornerShape(2.dp))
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

    if (showAddOpdsDialog) {
        AddOpdsServerDialog(
            onDismiss = { showAddOpdsDialog = false },
            onAdd = { name, url, user, pass, rtl ->
                onAddOpdsCatalog(name, url, user, pass, rtl)
                showAddOpdsDialog = false
            }
        )
    }
}

@Composable
private fun MangaSeriesCard(
    series: MangaSeriesItem,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(68.dp)
                    .height(100.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (series.coverThumbUrl != null) {
                    AsyncImage(
                        model = series.coverThumbUrl,
                        contentDescription = series.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = series.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = series.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val info = listOfNotNull(
                    series.status.takeIf { it.isNotBlank() },
                    series.tags.take(2).joinToString(", ").takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (info.isNotBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = info,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Chapters", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun OpdsSection(
    catalogs: List<OpdsCatalogConfig>,
    activeConfig: OpdsCatalogConfig?,
    navStack: List<Pair<String, String>>,
    currentPage: OpdsFeedPage?,
    query: String,
    isLoading: Boolean,
    error: String?,
    downloadProgressMap: Map<String, Float>,
    foldState: FoldPostureState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onShowAddDialog: () -> Unit,
    onRemoveCatalog: (String) -> Unit,
    onOpenCatalog: (OpdsCatalogConfig) -> Unit,
    onNavigateFeed: (String, String) -> Unit,
    onLoadMore: () -> Unit,
    onNavigateUp: () -> Unit,
    onDownloadEntry: (OpdsEntry) -> Unit
) {
    if (activeConfig == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Saved OPDS Servers", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = onShowAddDialog,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add Server", maxLines = 1, softWrap = false)
                }
            }

            if (catalogs.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Connect Your Comic & Manga Servers", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = "Add any OPDS 1.x catalog to stream comics, manga, and e-books directly into DuoFold Reader:\n" +
                                "• Komga — http://<host>:25600/opds/v1.2/catalog\n" +
                                "• Kavita — http://<host>:5000/api/opds/<api-key>\n" +
                                "• Suwayomi-Server — http://<host>:4567/api/v1/opds (use Mihon/Foldchiyomi extensions via your PC/NAS)\n" +
                                "• Calibre-Web — http://<host>:8083/opds",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                catalogs.forEach { cfg ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenCatalog(cfg) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cfg.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = cfg.baseUrl,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (cfg.defaultRtl) {
                                    Text("Opens Right-to-Left (Manga)", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { onRemoveCatalog(cfg.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    } else {
        // Active OPDS server browser
        Column(modifier = Modifier.fillMaxSize()) {
            if (!currentPage?.searchTemplateUrl.isNullOrBlank()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search ${activeConfig.name}...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        IconButton(onClick = onSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                IconButton(onClick = onNavigateUp) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = navStack.joinToString(" / ") { it.first },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            when {
                isLoading && currentPage == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                error != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(error, color = MaterialTheme.colorScheme.error)
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = onNavigateUp) { Text("Back") }
                        }
                    }
                }
                currentPage == null || currentPage.entries.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No entries in this OPDS catalog feed.")
                    }
                }
                else -> {
                    val cols = if (foldState.isUnfolded) 2 else 1
                    val authHeader = if (activeConfig.username.isNotBlank()) {
                        Credentials.basic(activeConfig.username, activeConfig.password)
                    } else null
                    val context = LocalContext.current

                    LazyVerticalGrid(
                        columns = GridCells.Fixed(cols),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(currentPage.entries, key = { it.id }) { entry ->
                            val progress = downloadProgressMap[entry.id]
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (entry.hasAcquisition) {
                                            onDownloadEntry(entry)
                                        } else if (!entry.navigationUrl.isNullOrBlank()) {
                                            onNavigateFeed(entry.title, entry.navigationUrl)
                                        }
                                    }
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (entry.coverUrl != null) {
                                            val req = remember(entry.coverUrl, authHeader) {
                                                ImageRequest.Builder(context)
                                                    .data(entry.coverUrl)
                                                    .apply {
                                                        if (authHeader != null) {
                                                            addHeader("Authorization", authHeader)
                                                        }
                                                    }
                                                    .crossfade(true)
                                                    .build()
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .width(54.dp)
                                                    .height(78.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surface)
                                            ) {
                                                AsyncImage(
                                                    model = req,
                                                    contentDescription = entry.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                        } else {
                                            Icon(
                                                imageVector = if (entry.hasAcquisition) Icons.AutoMirrored.Filled.MenuBook else Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontSize = 14.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (entry.author.isNotBlank()) {
                                                Text(
                                                    text = entry.author,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (entry.hasAcquisition && entry.acquisitionFormat != null) {
                                                Text(
                                                    text = entry.acquisitionFormat.uppercase(),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }
                                        if (entry.hasAcquisition && progress == null) {
                                            Icon(Icons.Default.CloudDownload, contentDescription = "Download", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    if (progress != null) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { progress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (currentPage.nextUrl != null) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !isLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                        ) {
                            Text(if (isLoading) "Loading..." else "Load More")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddOpdsServerDialog(
    onDismiss: () -> Unit,
    onAdd: (name: String, url: String, user: String, pass: String, defaultRtl: Boolean) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var defaultRtl by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add OPDS Server") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Quick-fill preset:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Komga"
                            url = "http://192.168.1.100:25600/opds/v1.2/catalog"
                            defaultRtl = false
                        },
                        label = { Text("Komga") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Kavita"
                            url = "http://192.168.1.100:5000/api/opds/YOUR_API_KEY"
                            defaultRtl = false
                        },
                        label = { Text("Kavita") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Suwayomi"
                            url = "http://192.168.1.100:4567/api/v1/opds"
                            defaultRtl = true
                        },
                        label = { Text("Suwayomi") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            name = "Calibre-Web"
                            url = "http://192.168.1.100:8083/opds"
                            defaultRtl = false
                        },
                        label = { Text("Calibre-Web") }
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Server Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("OPDS Feed URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password (optional)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Read Right-to-Left (Manga)", fontSize = 13.sp)
                    Switch(checked = defaultRtl, onCheckedChange = { defaultRtl = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(name, url, username, password, defaultRtl) }) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun OnlineBookCard(
    item: OnlineBookItem,
    progress: Float?,
    onDownload: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(66.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (item.coverUrl != null) {
                    AsyncImage(
                        model = item.coverUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.format,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                if (progress != null) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )
                } else {
                    Button(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Download & Read", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
