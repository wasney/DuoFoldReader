package com.duofold.reader.ui.reader

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhonelinkSetup
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.duofold.reader.display.CoverPresentationContent
import com.duofold.reader.engine.RenderedPage
import com.duofold.reader.model.FoldPostureState
import com.duofold.reader.model.LibraryBook
import com.duofold.reader.model.ReaderPreferences
import com.duofold.reader.model.ReadingDirection
import com.duofold.reader.model.TocEntry
import com.duofold.reader.ui.settings.ReaderSettingsSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    book: LibraryBook,
    currentPage: Int,
    totalPages: Int,
    tocEntries: List<TocEntry>,
    isLoading: Boolean,
    error: String?,
    foldState: FoldPostureState,
    isOuterCoverPresenting: Boolean,
    outerCoverStatus: String,
    preferences: ReaderPreferences,
    showTutorial: Boolean,
    onDismissTutorial: () -> Unit,
    onReplayTutorial: () -> Unit,
    isCheckingUpdate: Boolean,
    updateStatusText: String?,
    onCheckForUpdates: () -> Unit,
    pageProvider: (Int) -> RenderedPage?,
    onPageChange: (Int) -> Unit,
    onUpdatePreferences: ((ReaderPreferences) -> ReaderPreferences) -> Unit,
    onChangeReadingDirection: (ReadingDirection) -> Unit,
    onToggleOuterCoverDisplay: () -> Unit,
    onCloseReader: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isRightToLeft = book.readingDirection == ReadingDirection.RIGHT_TO_LEFT

    // System back closes the book and returns to the library instead of exiting the app
    BackHandler(enabled = true) {
        if (showTutorial) {
            onDismissTutorial()
        } else {
            onCloseReader()
        }
    }

    var showHud by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showCoverPreviewDialog by remember { mutableStateOf(false) }

    val isSpread = foldState.isUnfolded && preferences.twoPageSpreadWhenUnfolded
    // Only use physical hinge width when vertical; in landscape (horizontal hinge) bounds.width spans the full screen!
    val hingeWidthDp = with(LocalDensity.current) {
        if (foldState.isVerticalHinge && foldState.hingeBounds.width > 0) {
            foldState.hingeBounds.width.toDp().coerceIn(10.dp, 36.dp)
        } else {
            14.dp
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        when {
            isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(preferences.theme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Opening \"${book.title}\"...", color = preferences.theme.textColor)
                    }
                }
            }
            error != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(preferences.theme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(error, color = MaterialTheme.colorScheme.error)
                        Spacer(modifier = Modifier.height(12.dp))
                        Surface(
                            onClick = onCloseReader,
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                "Back to Library",
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
            else -> {
                BookPageTurnView(
                    bookTitle = book.title,
                    currentPage = currentPage,
                    totalPages = totalPages,
                    isSpreadMode = isSpread,
                    hingeWidthDp = hingeWidthDp,
                    preferences = preferences,
                    pageProvider = pageProvider,
                    onPageChange = onPageChange,
                    onCenterTap = { showHud = !showHud },
                    isRightToLeft = isRightToLeft
                )
            }
        }

        // First-launch Reader Controls Tutorial Overlay
        AnimatedVisibility(
            visible = showTutorial && !isLoading && error == null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            ReaderTutorialOverlay(
                isRightToLeft = isRightToLeft,
                onDismiss = onDismissTutorial
            )
        }

        // Top Floating Glassmorphic HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1A1613).copy(alpha = 0.94f),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCloseReader) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Library",
                            tint = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = book.title,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = outerCoverStatus,
                            color = if (isOuterCoverPresenting) Color(0xFFD9A66C) else Color(0xFFB3AAA0),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Compact LTR / RTL toggle pill
                    Surface(
                        onClick = {
                            val next = if (isRightToLeft) ReadingDirection.LEFT_TO_RIGHT else ReadingDirection.RIGHT_TO_LEFT
                            onChangeReadingDirection(next)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isRightToLeft) Color(0xFFD9A66C) else Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Text(
                            text = book.readingDirection.shortLabel,
                            color = if (isRightToLeft) Color(0xFF23170D) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Outer Cover Display Toggle
                    Surface(
                        onClick = onToggleOuterCoverDisplay,
                        shape = RoundedCornerShape(10.dp),
                        color = if (isOuterCoverPresenting) Color(0xFFD9A66C) else Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.padding(end = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.PhonelinkSetup,
                                contentDescription = "Outer Cover Display",
                                tint = if (isOuterCoverPresenting) Color(0xFF23170D) else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            if (foldState.isUnfolded) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isOuterCoverPresenting) "Cover On" else "Outer Cover",
                                    color = if (isOuterCoverPresenting) Color(0xFF23170D) else Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    IconButton(onClick = { showCoverPreviewDialog = true }) {
                        Icon(
                            Icons.Default.Visibility,
                            contentDescription = "Preview Outer Cover",
                            tint = Color(0xFFD9A66C)
                        )
                    }

                    if (tocEntries.isNotEmpty()) {
                        IconButton(onClick = { showTocSheet = true }) {
                            Icon(
                                Icons.AutoMirrored.Filled.FormatListBulleted,
                                contentDescription = "Chapters",
                                tint = Color.White
                            )
                        }
                    }

                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(
                            Icons.Default.Tune,
                            contentDescription = "Appearance & Settings",
                            tint = Color.White
                        )
                    }
                }
            }
        }

        // Bottom Page Scrubber HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF1A1613).copy(alpha = 0.94f),
                tonalElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Page ${currentPage + 1} of $totalPages" + if (isRightToLeft) " • RTL Manga" else "",
                            color = Color.White,
                            fontSize = 12.sp
                        )
                        val pct = if (totalPages <= 1) 100 else ((currentPage + 1) * 100 / totalPages)
                        Text(
                            text = "$pct%",
                            color = Color(0xFFD9A66C),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (totalPages > 1) {
                        Slider(
                            value = currentPage.toFloat(),
                            onValueChange = { onPageChange(it.toInt()) },
                            valueRange = 0f..(totalPages - 1).toFloat()
                        )
                    }
                }
            }
        }
    }

    // Table of Contents Sheet
    if (showTocSheet) {
        ModalBottomSheet(onDismissRequest = { showTocSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text("Table of Contents", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(modifier = Modifier.height(340.dp)) {
                    items(tocEntries) { entry ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onPageChange(entry.pageIndex)
                                    showTocSheet = false
                                    showHud = false
                                }
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "p. ${entry.pageIndex + 1}",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Shared Typography, Theme, RTL & Foldable Settings Sheet
    if (showSettingsSheet) {
        ReaderSettingsSheet(
            preferences = preferences,
            onUpdatePreferences = onUpdatePreferences,
            onReplayTutorial = onReplayTutorial,
            activeReadingDirection = book.readingDirection,
            onChangeReadingDirection = onChangeReadingDirection,
            isCheckingUpdate = isCheckingUpdate,
            updateStatusText = updateStatusText,
            onCheckForUpdates = onCheckForUpdates,
            onDismiss = { showSettingsSheet = false }
        )
    }

    // Outer Cover Display Live Preview Dialog
    if (showCoverPreviewDialog) {
        Dialog(onDismissRequest = { showCoverPreviewDialog = false }) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF14110E),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.55f)
                    .border(2.dp, Color(0xFF3E352D), RoundedCornerShape(24.dp))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    CoverPresentationContent(
                        book = book,
                        currentPage = currentPage,
                        totalPages = totalPages
                    )
                    IconButton(
                        onClick = { showCoverPreviewDialog = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTutorialOverlay(
    isRightToLeft: Boolean,
    onDismiss: () -> Unit
) {
    val leftLabel = if (isRightToLeft) "Tap Left\nNext Page (RTL)" else "Tap Left\nPrevious Page"
    val rightLabel = if (isRightToLeft) "Tap Right\nPrevious Page" else "Tap Right\nNext Page"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 48.dp)
        ) {
            // Left tap zone
            Column(
                modifier = Modifier
                    .weight(0.27f)
                    .fillMaxHeight()
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = Color(0xFFD9A66C), modifier = Modifier.size(34.dp))
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = leftLabel,
                    color = Color.White,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Center / Spine tap zone
            Column(
                modifier = Modifier
                    .weight(0.46f)
                    .fillMaxHeight()
                    .border(1.5.dp, Color(0xFFD9A66C).copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                    .background(Color(0xFFD9A66C).copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.TouchApp, contentDescription = null, tint = Color(0xFFD9A66C), modifier = Modifier.size(36.dp))
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Tap Center / Spine",
                    color = Color(0xFFD9A66C),
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Show or hide menu, LTR/RTL toggle, settings, chapters & outer cover display",
                    color = Color.White,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Swipe horizontally anytime for 3D page curl",
                    color = Color(0xFFBDB4AA),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(18.dp))
                Button(onClick = onDismiss, shape = RoundedCornerShape(12.dp)) {
                    Text("Got it")
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Right tap zone
            Column(
                modifier = Modifier
                    .weight(0.27f)
                    .fillMaxHeight()
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(14.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFFD9A66C), modifier = Modifier.size(34.dp))
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = rightLabel,
                    color = Color.White,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
