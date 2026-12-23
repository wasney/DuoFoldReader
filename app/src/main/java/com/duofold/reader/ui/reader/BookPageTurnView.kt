package com.duofold.reader.ui.reader

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duofold.reader.engine.ParagraphStyle
import com.duofold.reader.engine.RenderedPage
import com.duofold.reader.model.PageTurnStyle
import com.duofold.reader.model.ReaderFontFamily
import com.duofold.reader.model.ReaderPreferences
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Interactive 3D Book Spread & Single-Page Turn Engine.
 *
 * - In Two-Page Spread mode (unfolded Fold 7 / Fold 8), renders Left Page | Spine/Hinge | Right Page.
 * - Dragging or tapping turns pages with perspective rotation around the spine, dynamic cast shadows,
 *   and specular curl highlights.
 */
@Composable
fun BookPageTurnView(
    bookTitle: String,
    currentPage: Int,
    totalPages: Int,
    isSpreadMode: Boolean,
    hingeWidthDp: Dp,
    preferences: ReaderPreferences,
    pageProvider: (Int) -> RenderedPage?,
    onPageChange: (Int) -> Unit,
    onCenterTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val step = if (isSpreadMode) 2 else 1
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    // Progress of active page turn:
    //  0f -> resting
    //  0f..-1f -> turning forward (next)
    //  0f..+1f -> turning backward (prev)
    val turnProgress = remember { Animatable(0f) }
    var dragDirection by remember { mutableIntStateOf(0) } // -1 forward, +1 backward, 0 none
    var isDragging by remember { mutableFloatStateOf(0f) }

    // Reset animation state if page jumps externally (e.g. TOC)
    LaunchedEffect(currentPage, isSpreadMode) {
        if (!turnProgress.isRunning && isDragging == 0f) {
            turnProgress.snapTo(0f)
            dragDirection = 0
        }
    }

    fun animateTurn(direction: Int) {
        if (direction > 0 && currentPage + step >= totalPages) return
        if (direction < 0 && currentPage <= 0) return
        scope.launch {
            dragDirection = if (direction > 0) -1 else 1
            val target = if (direction > 0) -1f else 1f
            turnProgress.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
            val nextPage = if (direction > 0) {
                (currentPage + step).coerceAtMost((totalPages - 1).coerceAtLeast(0))
            } else {
                (currentPage - step).coerceAtLeast(0)
            }
            onPageChange(nextPage)
            turnProgress.snapTo(0f)
            dragDirection = 0
        }
    }

    val theme = preferences.theme

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
            .pointerInput(currentPage, totalPages, isSpreadMode) {
                detectTapGestures(
                    onTap = { offset ->
                        val width = size.width.toFloat()
                        when {
                            offset.x < width * 0.25f -> animateTurn(-1)
                            offset.x > width * 0.75f -> animateTurn(+1)
                            else -> onCenterTap()
                        }
                    }
                )
            }
            .pointerInput(currentPage, totalPages, isSpreadMode) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        isDragging = 1f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        val width = size.width.coerceAtLeast(1).toFloat()
                        val delta = dragAmount / (width * 0.55f)
                        val proposed = (turnProgress.value + delta).coerceIn(-1f, 1f)
                        // Prevent turning past start or end
                        val clamped = when {
                            proposed < 0f && currentPage + step >= totalPages -> 0f
                            proposed > 0f && currentPage <= 0 -> 0f
                            else -> proposed
                        }
                        dragDirection = when {
                            clamped < -0.005f -> -1
                            clamped > 0.005f -> 1
                            else -> 0
                        }
                        scope.launch { turnProgress.snapTo(clamped) }
                    },
                    onDragEnd = {
                        isDragging = 0f
                        val current = turnProgress.value
                        scope.launch {
                            when {
                                current < -0.25f && currentPage + step < totalPages -> {
                                    turnProgress.animateTo(
                                        -1f,
                                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                    onPageChange((currentPage + step).coerceAtMost(totalPages - 1))
                                }
                                current > 0.25f && currentPage > 0 -> {
                                    turnProgress.animateTo(
                                        1f,
                                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                                    )
                                    onPageChange((currentPage - step).coerceAtLeast(0))
                                }
                                else -> {
                                    turnProgress.animateTo(
                                        0f,
                                        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium)
                                    )
                                }
                            }
                            turnProgress.snapTo(0f)
                            dragDirection = 0
                        }
                    },
                    onDragCancel = {
                        isDragging = 0f
                        scope.launch {
                            turnProgress.animateTo(0f)
                            dragDirection = 0
                        }
                    }
                )
            }
    ) {
        val progress = turnProgress.value
        val absProgress = abs(progress)

        if (isSpreadMode) {
            // TWO-PAGE BOOK SPREAD (Unfolded Fold 7 / Fold 8)
            val effectiveHinge = hingeWidthDp.coerceAtLeast(8.dp)
            val leftPageIdx = currentPage
            val rightPageIdx = currentPage + 1
            val nextLeftIdx = currentPage + 2
            val nextRightIdx = currentPage + 3
            val prevLeftIdx = (currentPage - 2).coerceAtLeast(0)
            val prevRightIdx = (currentPage - 1).coerceAtLeast(0)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                // Base spread layer
                Row(modifier = Modifier.fillMaxSize()) {
                    // Left half
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                            .background(theme.pageSurface)
                    ) {
                        val shownLeftIdx = if (progress > 0f && currentPage > 0) prevLeftIdx else leftPageIdx
                        PageContentRenderer(
                            page = pageProvider(shownLeftIdx),
                            pageNumber = shownLeftIdx + 1,
                            totalPages = totalPages,
                            bookTitle = bookTitle,
                            isLeftPage = true,
                            preferences = preferences
                        )
                        // Spine shadow on right edge of left page
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(22.dp)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = if (theme.isDark) 0.35f else 0.10f))
                                    )
                                )
                        )
                    }

                    // Physical Hinge / Spine Gutter
                    Box(
                        modifier = Modifier
                            .width(effectiveHinge)
                            .fillMaxHeight()
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        theme.spineColor.copy(alpha = 0.6f),
                                        theme.spineColor,
                                        theme.spineColor.copy(alpha = 0.6f)
                                    )
                                )
                            )
                    )

                    // Right half
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                            .background(theme.pageSurface)
                    ) {
                        val shownRightIdx = if (progress < 0f && rightPageIdx + 1 < totalPages) nextRightIdx else rightPageIdx
                        if (shownRightIdx < totalPages) {
                            PageContentRenderer(
                                page = pageProvider(shownRightIdx),
                                pageNumber = shownRightIdx + 1,
                                totalPages = totalPages,
                                bookTitle = bookTitle,
                                isLeftPage = false,
                                preferences = preferences
                            )
                        }
                        // Spine shadow on left edge of right page
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(22.dp)
                                .fillMaxHeight()
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(Color.Black.copy(alpha = if (theme.isDark) 0.35f else 0.10f), Color.Transparent)
                                    )
                                )
                        )
                    }
                }

                // 3D Turning Leaf Overlay
                if (absProgress > 0.001f && preferences.pageTurnStyle == PageTurnStyle.CURL_3D) {
                    val halfWidthFraction = 0.49f
                    if (progress < 0f) {
                        // Turning forward: Right page flips around left spine (0 -> -180 deg)
                        val angle = progress * 180f // 0 to -180
                        val isFrontVisible = angle > -90f
                        Row(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.weight(1f))
                            Spacer(modifier = Modifier.width(effectiveHinge))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .graphicsLayer {
                                        cameraDistance = 26f * density
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        rotationY = angle
                                    }
                                    .clip(RoundedCornerShape(topEnd = 12.dp, bottomEnd = 12.dp))
                                    .background(theme.pageSurface)
                                    .drawWithContent {
                                        drawContent()
                                        // Dynamic curl shading
                                        val shade = (absProgress * 0.25f).coerceIn(0f, 0.25f)
                                        drawRect(Color.Black.copy(alpha = shade))
                                    }
                            ) {
                                if (isFrontVisible) {
                                    if (rightPageIdx < totalPages) {
                                        PageContentRenderer(
                                            page = pageProvider(rightPageIdx),
                                            pageNumber = rightPageIdx + 1,
                                            totalPages = totalPages,
                                            bookTitle = bookTitle,
                                            isLeftPage = false,
                                            preferences = preferences
                                        )
                                    }
                                } else {
                                    // Back of turning page is the next left page (mirrored horizontally because rotationY < -90)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { scaleX = -1f }
                                    ) {
                                        if (nextLeftIdx < totalPages) {
                                            PageContentRenderer(
                                                page = pageProvider(nextLeftIdx),
                                                pageNumber = nextLeftIdx + 1,
                                                totalPages = totalPages,
                                                bookTitle = bookTitle,
                                                isLeftPage = true,
                                                preferences = preferences
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Turning backward: Left page flips around right spine (0 -> +180 deg)
                        val angle = progress * 180f // 0 to +180
                        val isFrontVisible = angle < 90f
                        Row(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .graphicsLayer {
                                        cameraDistance = 26f * density
                                        transformOrigin = TransformOrigin(1f, 0.5f)
                                        rotationY = angle
                                    }
                                    .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                                    .background(theme.pageSurface)
                                    .drawWithContent {
                                        drawContent()
                                        val shade = (absProgress * 0.25f).coerceIn(0f, 0.25f)
                                        drawRect(Color.Black.copy(alpha = shade))
                                    }
                            ) {
                                if (isFrontVisible) {
                                    PageContentRenderer(
                                        page = pageProvider(leftPageIdx),
                                        pageNumber = leftPageIdx + 1,
                                        totalPages = totalPages,
                                        bookTitle = bookTitle,
                                        isLeftPage = true,
                                        preferences = preferences
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .graphicsLayer { scaleX = -1f }
                                    ) {
                                        PageContentRenderer(
                                            page = pageProvider(prevRightIdx),
                                            pageNumber = prevRightIdx + 1,
                                            totalPages = totalPages,
                                            bookTitle = bookTitle,
                                            isLeftPage = false,
                                            preferences = preferences
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(effectiveHinge))
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            // SINGLE-PAGE MODE (Folded Cover Display or Portrait Preference)
            val targetIdx = when {
                progress < 0f && currentPage + 1 < totalPages -> currentPage + 1
                progress > 0f && currentPage > 0 -> currentPage - 1
                else -> currentPage
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                // Underlying page
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(theme.pageSurface)
                ) {
                    PageContentRenderer(
                        page = pageProvider(if (progress < 0f) targetIdx else currentPage),
                        pageNumber = (if (progress < 0f) targetIdx else currentPage) + 1,
                        totalPages = totalPages,
                        bookTitle = bookTitle,
                        isLeftPage = false,
                        preferences = preferences
                    )
                }

                // Active turning page
                if (absProgress > 0.001f) {
                    val isCurl = preferences.pageTurnStyle == PageTurnStyle.CURL_3D
                    val widthPx = with(LocalDensity.current) { this@BoxWithConstraints.maxWidth.toPx() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                if (isCurl) {
                                    cameraDistance = 24f * density
                                    if (progress < 0f) {
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        rotationY = progress * 110f
                                    } else {
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        rotationY = -(1f - progress) * 110f
                                    }
                                    alpha = (1f - absProgress * 0.35f).coerceIn(0f, 1f)
                                } else {
                                    translationX = if (progress < 0f) {
                                        progress * widthPx
                                    } else {
                                        -(1f - progress) * widthPx
                                    }
                                }
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(theme.pageSurface)
                            .drawWithContent {
                                drawContent()
                                val edgeAlpha = (absProgress * 0.22f).coerceIn(0f, 0.22f)
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        listOf(Color.Black.copy(alpha = edgeAlpha), Color.Transparent)
                                    ),
                                    topLeft = Offset.Zero
                                )
                            }
                    ) {
                        val leafIdx = if (progress < 0f) currentPage else targetIdx
                        PageContentRenderer(
                            page = pageProvider(leafIdx),
                            pageNumber = leafIdx + 1,
                            totalPages = totalPages,
                            bookTitle = bookTitle,
                            isLeftPage = false,
                            preferences = preferences
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PageContentRenderer(
    page: RenderedPage?,
    pageNumber: Int,
    totalPages: Int,
    bookTitle: String,
    isLeftPage: Boolean,
    preferences: ReaderPreferences
) {
    val theme = preferences.theme
    val fontFamily = when (preferences.fontFamily) {
        ReaderFontFamily.SERIF -> FontFamily.Serif
        ReaderFontFamily.SANS -> FontFamily.SansSerif
        ReaderFontFamily.MONO -> FontFamily.Monospace
    }

    when (page) {
        is RenderedPage.ImagePage -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (theme.isDark) Color(0xFF0A0A0C) else theme.pageSurface)
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                if (page.bitmap != null) {
                    Image(
                        bitmap = page.bitmap.asImageBitmap(),
                        contentDescription = page.label,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "Unable to render page $pageNumber",
                        color = theme.secondaryText,
                        fontSize = 14.sp
                    )
                }
                Text(
                    text = "$pageNumber / $totalPages",
                    color = theme.secondaryText.copy(alpha = 0.75f),
                    fontSize = 11.sp,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 4.dp)
                )
            }
        }

        is RenderedPage.TextPage -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Running header (Book title on left page, Chapter on right page)
                Text(
                    text = if (isLeftPage) bookTitle else page.chapterTitle,
                    color = theme.secondaryText,
                    fontSize = 11.sp,
                    fontFamily = fontFamily,
                    maxLines = 1,
                    textAlign = if (isLeftPage) TextAlign.Start else TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Body text
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    page.paragraphs.forEach { para ->
                        when (para.style) {
                            ParagraphStyle.CHAPTER_TITLE -> {
                                Text(
                                    text = para.text,
                                    color = theme.textColor,
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (preferences.fontSizeSp + 6f).sp,
                                    lineHeight = ((preferences.fontSizeSp + 6f) * 1.25f).sp,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                            ParagraphStyle.HEADING -> {
                                Text(
                                    text = para.text,
                                    color = theme.textColor,
                                    fontFamily = fontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = (preferences.fontSizeSp + 2.5f).sp,
                                    lineHeight = ((preferences.fontSizeSp + 2.5f) * 1.3f).sp,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                            ParagraphStyle.QUOTE -> {
                                Text(
                                    text = para.text,
                                    color = theme.secondaryText,
                                    fontFamily = fontFamily,
                                    fontStyle = FontStyle.Italic,
                                    fontSize = preferences.fontSizeSp.sp,
                                    lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp,
                                    modifier = Modifier.padding(start = 14.dp, end = 8.dp)
                                )
                            }
                            ParagraphStyle.BODY -> {
                                Text(
                                    text = para.text,
                                    color = theme.textColor,
                                    fontFamily = fontFamily,
                                    fontSize = preferences.fontSizeSp.sp,
                                    lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Page footer
                Text(
                    text = "$pageNumber of $totalPages",
                    color = theme.secondaryText,
                    fontSize = 11.sp,
                    fontFamily = fontFamily,
                    textAlign = if (isLeftPage) TextAlign.Start else TextAlign.End,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        else -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "",
                    color = theme.secondaryText
                )
            }
        }
    }
}
