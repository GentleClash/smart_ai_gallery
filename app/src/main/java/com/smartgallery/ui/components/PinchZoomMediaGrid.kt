package com.smartgallery.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

private const val MILLIS_PER_DAY = 86_400_000L
private const val THUMBNAIL_SIZE_PX = 384

private sealed class GridEntry {
    data class DateHeader(val label: String, val key: String) : GridEntry()
    data class MediaItem(val media: MediaFileEntity) : GridEntry()
}

/**
 * Smooth, photo-first LazyVerticalGrid with:
 * - Multi-touch-only pinch-to-zoom column transitions (2..6 columns)
 * - Long-press to select + glide/drag range multi-select (stable across background syncs & date headers)
 * - Auto-hiding smooth fast scrollbar on the right edge with an attached date pill while scrubbing
 * - Fast integer day-bucket grouping
 * - Fixed-size hash-keyed Coil 3 thumbnails
 * - Hoisted [gridState] support so closing the viewer preserves exact scroll position
 */
@Composable
fun PinchZoomMediaGrid(
    mediaItems: List<MediaFileEntity>,
    columns: Int,
    highlightedFileHash: String?,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit,
    modifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    groupByDate: Boolean = false,
    selectedHashes: Set<String> = emptySet(),
    selectionMode: Boolean = selectedHashes.isNotEmpty(),
    onSelectionChanged: ((Set<String>) -> Unit)? = null,
    onMediaLoadError: ((MediaFileEntity) -> Unit)? = null,
    textMatchSnippets: Map<String, String> = emptyMap(),
    tagPillLabels: Map<String, String> = emptyMap(),
    tagPillPrimaryTags: Map<String, String> = emptyMap(),
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = com.smartgallery.core.tags.TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    topContentPadding: androidx.compose.ui.unit.Dp = 0.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    emptyTitle: String = "No photos or videos yet",
    emptySubtitle: String = "Your media will appear here once storage access is granted.",
    footerContent: (@Composable () -> Unit)? = null
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val viewConfig = LocalViewConfiguration.current
    val edgeZonePx = with(density) { 72.dp.toPx() }
    val maxScrollPx = with(density) { 18.dp.toPx() }
    val longPressTimeoutMs = viewConfig.longPressTimeoutMillis
    val touchSlopPx = viewConfig.touchSlop

    val currentColumns by rememberUpdatedState(columns)
    val currentOnColumnsChanged by rememberUpdatedState(onColumnsChanged)
    val currentOnMediaClick by rememberUpdatedState(onMediaClick)
    val currentSelectedHashes by rememberUpdatedState(selectedHashes)
    val currentSelectionMode by rememberUpdatedState(selectionMode)
    val currentOnSelectionChanged by rememberUpdatedState(onSelectionChanged)
    val currentOnMediaLoadError by rememberUpdatedState(onMediaLoadError)

    var isDragSelecting by remember { mutableStateOf(false) }
    var isDraggingScrollbar by remember { mutableStateOf(false) }
    var dragPointerOffset by remember { mutableStateOf<Offset?>(null) }
    var dragAnchorIndex by remember { mutableStateOf(-1) }
    var dragLastIndex by remember { mutableStateOf(-1) }
    var dragShouldSelect by remember { mutableStateOf(true) }
    var dragInitialSelection by remember { mutableStateOf<Set<String>>(emptySet()) }

    val entries = remember(mediaItems, groupByDate) {
        if (!groupByDate) {
            mediaItems.map { GridEntry.MediaItem(it) }
        } else {
            buildDateGroupedEntries(mediaItems)
        }
    }
    val currentEntries by rememberUpdatedState(entries)

    LaunchedEffect(highlightedFileHash, entries) {
        if (highlightedFileHash == null) return@LaunchedEffect
        val targetIndex = entries.indexOfFirst {
            it is GridEntry.MediaItem && it.media.fileHash == highlightedFileHash
        }
        if (targetIndex >= 0) {
            gridState.animateScrollToItem(targetIndex)
        }
    }

    // Smooth auto-scroll while glide-selecting near the top or bottom edge
    LaunchedEffect(isDragSelecting) {
        while (isDragSelecting) {
            val pos = dragPointerOffset
            val viewportHeight = gridState.layoutInfo.viewportSize.height.toFloat()
            val liveEntries = currentEntries
            if (pos != null && viewportHeight > 0f && liveEntries.isNotEmpty()) {
                val scrollDelta = when {
                    pos.y < edgeZonePx -> {
                        val intensity = ((edgeZonePx - pos.y) / edgeZonePx).coerceIn(0f, 1f)
                        -maxScrollPx * (0.35f + intensity)
                    }
                    pos.y > viewportHeight - edgeZonePx -> {
                        val intensity = ((pos.y - (viewportHeight - edgeZonePx)) / edgeZonePx).coerceIn(0f, 1f)
                        maxScrollPx * (0.35f + intensity)
                    }
                    else -> 0f
                }
                if (scrollDelta != 0f) {
                    gridState.scrollBy(scrollDelta)
                    val hit = findMediaEntryIndexAt(gridState, liveEntries, pos)
                    if (hit != null && hit != dragLastIndex && dragAnchorIndex >= 0) {
                        dragLastIndex = hit
                        currentOnSelectionChanged?.invoke(
                            computeRangeSelection(liveEntries, dragInitialSelection, dragAnchorIndex, hit, dragShouldSelect)
                        )
                    }
                }
            }
            delay(16L)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Grid container (handles pinch-to-zoom + rock-solid long-press & glide multi-select)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val downPos = down.position
                        var pinchZoom = 1f
                        var isPinching = false
                        var movedPastSlop = false
                        var becameMultiTouch = false
                        var longPressTriggered = false

                        // Wait for long-press timeout while keeping a single finger steady
                        if (currentOnSelectionChanged != null && !isDraggingScrollbar) {
                            val earlyExit = withTimeoutOrNull(longPressTimeoutMs) {
                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val pressedCount = event.changes.count { it.pressed }
                                    if (pressedCount == 0) {
                                        return@withTimeoutOrNull true
                                    }
                                    if (pressedCount >= 2) {
                                        becameMultiTouch = true
                                        return@withTimeoutOrNull true
                                    }
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                                    if ((change.position - downPos).getDistance() > touchSlopPx) {
                                        movedPastSlop = true
                                        return@withTimeoutOrNull true
                                    }
                                }
                            }

                            if (earlyExit == null && !isDraggingScrollbar) {
                                val liveEntries = currentEntries
                                val hitIndex = findMediaEntryIndexAt(gridState, liveEntries, downPos)
                                val hitEntry = hitIndex?.let { liveEntries.getOrNull(it) as? GridEntry.MediaItem }
                                if (hitIndex != null && hitEntry != null) {
                                    longPressTriggered = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val base = currentSelectedHashes
                                    val shouldSelect = hitEntry.media.fileHash !in base
                                    dragInitialSelection = base
                                    dragShouldSelect = shouldSelect
                                    dragAnchorIndex = hitIndex
                                    dragLastIndex = hitIndex
                                    dragPointerOffset = downPos
                                    isDragSelecting = true
                                    currentOnSelectionChanged?.invoke(
                                        computeRangeSelection(liveEntries, base, hitIndex, hitIndex, shouldSelect)
                                    )
                                }
                            }
                        }

                        if (longPressTriggered) {
                            // Glide-select mode: consume all moves + final UP so child clickable won't fire!
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                    val pressed = event.changes.firstOrNull { it.pressed }
                                    event.changes.forEach { it.consume() }
                                    if (pressed == null) break

                                    dragPointerOffset = pressed.position
                                    val liveEntries = currentEntries
                                    val hitIndex = findMediaEntryIndexAt(gridState, liveEntries, pressed.position)
                                    if (hitIndex != null && hitIndex != dragLastIndex && dragAnchorIndex >= 0) {
                                        dragLastIndex = hitIndex
                                        currentOnSelectionChanged?.invoke(
                                            computeRangeSelection(
                                                liveEntries,
                                                dragInitialSelection,
                                                dragAnchorIndex,
                                                hitIndex,
                                                dragShouldSelect
                                            )
                                        )
                                    }
                                }
                            } finally {
                                isDragSelecting = false
                                dragPointerOffset = null
                                dragAnchorIndex = -1
                                dragLastIndex = -1
                            }
                            return@awaitEachGesture
                        }

                        // Otherwise continue tracking in case the user starts a 2-finger pinch-to-zoom
                        if (becameMultiTouch || movedPastSlop) {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val activePointers = event.changes.count { it.pressed }
                                if (activePointers == 0) break
                                if (activePointers >= 2) {
                                    isPinching = true
                                    val zoomChange = event.calculateZoom()
                                    if (zoomChange != 1f) {
                                        pinchZoom *= zoomChange
                                        val cols = currentColumns
                                        if (pinchZoom > 1.28f && cols > 2) {
                                            currentOnColumnsChanged(cols - 1)
                                            pinchZoom = 1f
                                        } else if (pinchZoom < 0.78f && cols < 6) {
                                            currentOnColumnsChanged(cols + 1)
                                            pinchZoom = 1f
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (isPinching) {
                                    pinchZoom = 1f
                                    isPinching = false
                                }
                            }
                        }
                    }
                }
                .testTag("pinch_zoom_media_grid")
        ) {
            if (mediaItems.isEmpty()) {
                EmptyGalleryState(title = emptyTitle, subtitle = emptySubtitle)
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    userScrollEnabled = !isDragSelecting && !isDraggingScrollbar,
                    columns = GridCells.Fixed(columns.coerceIn(2, 6)),
                    contentPadding = PaddingValues(top = topContentPadding, bottom = bottomContentPadding),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = entries,
                        key = { entry ->
                            when (entry) {
                                is GridEntry.DateHeader -> entry.key
                                is GridEntry.MediaItem -> entry.media.fileHash
                            }
                        },
                        span = { entry ->
                            when (entry) {
                                is GridEntry.DateHeader -> GridItemSpan(maxLineSpan)
                                is GridEntry.MediaItem -> GridItemSpan(1)
                            }
                        },
                        contentType = { entry ->
                            when (entry) {
                                is GridEntry.DateHeader -> "date_header"
                                is GridEntry.MediaItem -> "media_cell"
                            }
                        }
                    ) { entry ->
                        when (entry) {
                            is GridEntry.DateHeader -> {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
                                )
                            }
                            is GridEntry.MediaItem -> {
                                val isSelected = entry.media.fileHash in currentSelectedHashes
                                MediaGridCell(
                                    media = entry.media,
                                    isHighlighted = entry.media.fileHash == highlightedFileHash,
                                    selectionMode = currentSelectionMode,
                                    isSelected = isSelected,
                                    textMatchSnippet = textMatchSnippets[entry.media.fileHash],
                                    tagPillLabel = tagPillLabels[entry.media.fileHash],
                                    tagPillPrimaryTag = tagPillPrimaryTags[entry.media.fileHash],
                                    perTagColors = perTagColors,
                                    defaultTagColorKey = defaultTagColorKey,
                                    showSnippetLabel = currentColumns <= 3,
                                    onClick = {
                                        if (currentSelectionMode && currentOnSelectionChanged != null) {
                                            val next = if (isSelected) {
                                                currentSelectedHashes - entry.media.fileHash
                                            } else {
                                                currentSelectedHashes + entry.media.fileHash
                                            }
                                            currentOnSelectionChanged?.invoke(next)
                                        } else {
                                            currentOnMediaClick(entry.media)
                                        }
                                    },
                                    onLoadError = if (currentOnMediaLoadError != null) {
                                        { currentOnMediaLoadError?.invoke(entry.media) }
                                    } else {
                                        null
                                    }
                                )
                            }
                        }
                    }
                    if (footerContent != null) {
                        item(
                            key = "grid_footer",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "grid_footer"
                        ) {
                            footerContent()
                        }
                    }
                }
            }
        }

        // Smooth auto-hiding fast scrollbar + attached date pill (sibling outside grid gestures!)
        if (entries.size > 15 && !isDragSelecting) {
            FastDateScrollbar(
                gridState = gridState,
                entries = entries,
                onDraggingChanged = { isDraggingScrollbar = it },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(top = topContentPadding, bottom = bottomContentPadding)
            )
        }
    }
}

@Composable
private fun FastDateScrollbar(
    gridState: LazyGridState,
    entries: List<GridEntry>,
    onDraggingChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val thumbHeightDp = 46.dp
    val touchWidthDp = 52.dp
    val touchHeightDp = 64.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }
    val verticalPaddingPx = with(density) { 12.dp.toPx() }
    val touchCenterOffsetPx = with(density) { ((touchHeightDp - thumbHeightDp) / 2).toPx() }

    val currentEntries by rememberUpdatedState(entries)
    val currentOnDraggingChanged by rememberUpdatedState(onDraggingChanged)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var scrollbarVisible by remember { mutableStateOf(false) }

    // Single conflated scroll queue throttled to at most one jump per display frame
    val scrollRequests = remember { Channel<Int>(capacity = Channel.CONFLATED) }
    LaunchedEffect(gridState) {
        for (targetIndex in scrollRequests) {
            if (targetIndex != gridState.firstVisibleItemIndex) {
                gridState.scrollToItem(targetIndex)
            }
            withFrameNanos { }
        }
    }

    // Guarantee parent grid touch input is ALWAYS unlocked if scrollbar leaves composition mid-drag
    DisposableEffect(Unit) {
        onDispose {
            scrollRequests.close()
            currentOnDraggingChanged(false)
        }
    }

    val canScroll by remember {
        derivedStateOf {
            gridState.canScrollForward || gridState.canScrollBackward
        }
    }

    val scrollFraction by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visibleCount = info.visibleItemsInfo.size
            if (total <= visibleCount || total == 0) {
                0f
            } else {
                val maxFirst = (total - visibleCount).coerceAtLeast(1)
                (gridState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
            }
        }
    }
    val currentScrollFraction by rememberUpdatedState(scrollFraction)

    val isScrollInProgress = gridState.isScrollInProgress

    // Show immediately when scrolling/dragging, then fade out gracefully after a short idle pause
    LaunchedEffect(isScrollInProgress, isDragging, canScroll) {
        if (!canScroll && !isDragging) {
            scrollbarVisible = false
            return@LaunchedEffect
        }
        if (isScrollInProgress || isDragging) {
            scrollbarVisible = true
        } else if (scrollbarVisible) {
            delay(1600L)
            scrollbarVisible = false
        }
    }

    val activeFraction = if (isDragging) dragFraction else scrollFraction

    // Cache formatter & day bucket basis so dragging never allocates SimpleDateFormat per pixel
    val dateFormatCache = remember {
        val tz = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val todayDay = (now + tz.getOffset(now)) / MILLIS_PER_DAY
        Triple(SimpleDateFormat("MMM d, yyyy", Locale.getDefault()), tz, todayDay)
    }

    val currentDateLabel = remember(entries, activeFraction, isDragging) {
        if (!isDragging || entries.isEmpty()) {
            ""
        } else {
            val visibleEstimate = gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (entries.size - visibleEstimate).coerceAtLeast(0)
            val targetIdx = (activeFraction * maxFirst).roundToInt().coerceIn(0, entries.lastIndex)
            formatEntryDateLabel(entries, targetIdx, dateFormatCache.first, dateFormatCache.second, dateFormatCache.third)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(216.dp) // Room for floating date pill without clipping
    ) {
        val trackHeightPx = (constraints.maxHeight.toFloat() - thumbHeightPx - verticalPaddingPx * 2f)
            .coerceAtLeast(1f)
        val currentTrackHeightPx by rememberUpdatedState(trackHeightPx)
        val thumbOffsetY = (verticalPaddingPx + activeFraction * trackHeightPx - touchCenterOffsetPx).roundToInt()

        AnimatedVisibility(
            visible = scrollbarVisible || isDragging,
            enter = fadeIn(animationSpec = tween(durationMillis = 220)) +
                slideInHorizontally(animationSpec = tween(durationMillis = 240)) { it / 2 },
            exit = fadeOut(animationSpec = tween(durationMillis = 480)) +
                slideOutHorizontally(animationSpec = tween(durationMillis = 450)) { it / 2 },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset { IntOffset(x = 0, y = thumbOffsetY) }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Attached date pill shown smoothly while scrubbing
                AnimatedVisibility(
                    visible = isDragging && currentDateLabel.isNotEmpty(),
                    enter = fadeIn(animationSpec = tween(180)) + scaleIn(animationSpec = tween(180), initialScale = 0.90f),
                    exit = fadeOut(animationSpec = tween(300)) + scaleOut(animationSpec = tween(260), targetScale = 0.90f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                        shape = RoundedCornerShape(18.dp),
                        tonalElevation = 6.dp,
                        modifier = Modifier.shadow(6.dp, RoundedCornerShape(18.dp))
                    ) {
                        Text(
                            text = currentDateLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }

                // Generous invisible touch target around the slim right-edge thumb handle.
                // Keyed on Unit so background list updates mid-drag NEVER cancel gestures or lock the grid.
                Box(
                    modifier = Modifier
                        .width(touchWidthDp)
                        .height(touchHeightDp)
                        .pointerInput(Unit) {
                            var localDragFraction = 0f
                            try {
                                detectVerticalDragGestures(
                                    onDragStart = {
                                        if (currentEntries.isEmpty()) return@detectVerticalDragGestures
                                        localDragFraction = currentScrollFraction
                                        dragFraction = localDragFraction
                                        isDragging = true
                                        currentOnDraggingChanged(true)
                                    },
                                    onDragEnd = {
                                        isDragging = false
                                        currentOnDraggingChanged(false)
                                    },
                                    onDragCancel = {
                                        isDragging = false
                                        currentOnDraggingChanged(false)
                                    },
                                    onVerticalDrag = { change, dragAmount ->
                                        change.consume()
                                        val liveEntries = currentEntries
                                        if (liveEntries.isEmpty()) return@detectVerticalDragGestures
                                        val safeTrack = currentTrackHeightPx.coerceAtLeast(1f)
                                        localDragFraction = (localDragFraction + dragAmount / safeTrack).coerceIn(0f, 1f)
                                        dragFraction = localDragFraction
                                        val visibleCount = gridState.layoutInfo.visibleItemsInfo.size
                                        val maxFirst = (liveEntries.size - visibleCount).coerceAtLeast(1)
                                        val targetIndex = (localDragFraction * maxFirst)
                                            .roundToInt()
                                            .coerceIn(0, liveEntries.lastIndex)
                                        scrollRequests.trySend(targetIndex)
                                    }
                                )
                            } finally {
                                isDragging = false
                                currentOnDraggingChanged(false)
                            }
                        },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(thumbHeightDp)
                            .shadow(4.dp, RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp))
                            .clip(RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(topStart = 23.dp, bottomStart = 23.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.UnfoldMore,
                            contentDescription = "Scroll timeline",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatEntryDateLabel(
    entries: List<GridEntry>,
    index: Int,
    formatter: SimpleDateFormat,
    tz: TimeZone,
    todayDay: Long
): String {
    val entry = entries.getOrNull(index) ?: return ""
    return when (entry) {
        is GridEntry.DateHeader -> entry.label
        is GridEntry.MediaItem -> {
            val ts = entry.media.dateModified
            val itemDay = (ts + tz.getOffset(ts)) / MILLIS_PER_DAY
            when (itemDay) {
                todayDay -> "Today"
                todayDay - 1L -> "Yesterday"
                else -> formatter.format(Date(ts))
            }
        }
    }
}

private fun findMediaEntryIndexAt(
    gridState: LazyGridState,
    entries: List<GridEntry>,
    position: Offset
): Int? {
    val layoutInfo = gridState.layoutInfo
    val px = position.x.toInt()
    val py = position.y.toInt() - layoutInfo.beforeContentPadding
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null

    val exact = visible.firstOrNull { info ->
        px in info.offset.x until (info.offset.x + info.size.width) &&
            py in info.offset.y until (info.offset.y + info.size.height)
    }
    if (exact != null) {
        val idx = exact.index
        return if (idx in entries.indices && entries[idx] is GridEntry.MediaItem) idx else null
    }

    // Fallback when gliding across a thin 2.dp cell gap: snap to nearest visible MediaItem
    var bestIdx: Int? = null
    var bestDistSq = Long.MAX_VALUE
    for (info in visible) {
        val idx = info.index
        if (idx !in entries.indices || entries[idx] !is GridEntry.MediaItem) continue
        val cx = info.offset.x + info.size.width / 2
        val cy = info.offset.y + info.size.height / 2
        val dx = (px - cx).toLong()
        val dy = (py - cy).toLong()
        if (py in (info.offset.y - 16)..(info.offset.y + info.size.height + 16)) {
            val dSq = dx * dx + dy * dy
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                bestIdx = idx
            }
        }
    }
    return bestIdx
}

private fun computeRangeSelection(
    entries: List<GridEntry>,
    baseSelection: Set<String>,
    anchorIndex: Int,
    currentIndex: Int,
    shouldSelect: Boolean
): Set<String> {
    val start = minOf(anchorIndex, currentIndex).coerceIn(0, entries.lastIndex)
    val end = maxOf(anchorIndex, currentIndex).coerceIn(0, entries.lastIndex)
    val result = baseSelection.toMutableSet()
    for (i in start..end) {
        val entry = entries[i] as? GridEntry.MediaItem ?: continue
        if (shouldSelect) result.add(entry.media.fileHash) else result.remove(entry.media.fileHash)
    }
    return result
}

private fun buildDateGroupedEntries(items: List<MediaFileEntity>): List<GridEntry> {
    if (items.isEmpty()) return emptyList()
    val tz = TimeZone.getDefault()
    val now = System.currentTimeMillis()
    val todayDay = (now + tz.getOffset(now)) / MILLIS_PER_DAY
    val yesterdayDay = todayDay - 1L
    val displayFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())

    val result = ArrayList<GridEntry>(items.size + 64)
    var lastDayBucket = Long.MIN_VALUE
    for (item in items) {
        val ts = item.dateModified
        val dayBucket = (ts + tz.getOffset(ts)) / MILLIS_PER_DAY
        if (dayBucket != lastDayBucket) {
            val label = when (dayBucket) {
                todayDay -> "Today"
                yesterdayDay -> "Yesterday"
                else -> displayFmt.format(Date(ts))
            }
            result.add(GridEntry.DateHeader(label = label, key = "header_$dayBucket"))
            lastDayBucket = dayBucket
        }
        result.add(GridEntry.MediaItem(item))
    }
    return result
}

@Composable
private fun MediaGridCell(
    media: MediaFileEntity,
    isHighlighted: Boolean,
    selectionMode: Boolean,
    isSelected: Boolean,
    textMatchSnippet: String? = null,
    tagPillLabel: String? = null,
    tagPillPrimaryTag: String? = null,
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = com.smartgallery.core.tags.TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    showSnippetLabel: Boolean = true,
    onClick: () -> Unit,
    onLoadError: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val isVideo = media.mimeType.startsWith("video/", ignoreCase = true)
    val cacheKey = media.fileHash
    val imageRequest = remember(cacheKey, media.filePath) {
        ImageRequest.Builder(context)
            .data(File(media.filePath))
            .size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .precision(Precision.INEXACT)
            .build()
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isHighlighted && !selectionMode) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .testTag("media_cell_${media.fileHash}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isSelected) {
                        Modifier
                            .padding(6.dp)
                            .clip(RoundedCornerShape(8.dp))
                    } else {
                        Modifier
                    }
                )
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = if (onLoadError != null) {
                    { onLoadError() }
                } else {
                    null
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.35f)
                    )
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.9f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        } else if (!tagPillLabel.isNullOrBlank()) {
            val endReserve = if (isVideo || media.isMotionPhoto == 1) 28.dp else 4.dp
            TagOverlayPill(
                primaryTagName = tagPillPrimaryTag,
                label = tagPillLabel,
                perTagColors = perTagColors,
                defaultColorKey = defaultTagColorKey,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 4.dp, top = 4.dp, end = endReserve)
            )
        }

        if (isVideo) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        } else if (media.isMotionPhoto == 1) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .padding(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MotionPhotosOn,
                    contentDescription = "Motion Photo",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        if (media.isFavorite == 1 || media.isPrivate == 1) {
            val hasFullTextPill = !selectionMode && showSnippetLabel && !textMatchSnippet.isNullOrBlank()
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = if (hasFullTextPill) 28.dp else 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (media.isFavorite == 1) {
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                            .padding(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Favorite,
                            contentDescription = "Favorite",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
                if (media.isPrivate == 1) {
                    Box(
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                            .padding(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "In Vault",
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }

        if (!selectionMode && !textMatchSnippet.isNullOrBlank()) {
            val alignModifier = if (showSnippetLabel) {
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            } else {
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
            }
            Row(
                modifier = alignModifier
                    .background(Color.Black.copy(alpha = 0.58f), RoundedCornerShape(8.dp))
                    .padding(horizontal = if (showSnippetLabel) 6.dp else 4.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.DocumentScanner,
                    contentDescription = "Text match",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
                if (showSnippetLabel) {
                    Text(
                        text = textMatchSnippet,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGalleryState(
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.PhotoLibrary,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
