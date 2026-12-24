package com.smartgallery.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Precision
import com.smartgallery.data.local.entity.MediaFileEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val MILLIS_PER_DAY = 86_400_000L
private const val THUMBNAIL_SIZE_PX = 384

private sealed class GridEntry {
    data class DateHeader(val label: String, val key: String) : GridEntry()
    data class MediaItem(val media: MediaFileEntity) : GridEntry()
}

/**
 * Smooth, photo-first LazyVerticalGrid with:
 * - Multi-touch-only pinch-to-zoom column transitions (2..6 columns)
 * - Fast integer day-bucket grouping (formats only unique date headers)
 * - Fixed-size hash-keyed Coil 3 thumbnails for stutter-free column changes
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
    emptyTitle: String = "No photos or videos yet",
    emptySubtitle: String = "Your media will appear here once storage access is granted."
) {
    val currentColumns by rememberUpdatedState(columns)
    val currentOnColumnsChanged by rememberUpdatedState(onColumnsChanged)
    val currentOnMediaClick by rememberUpdatedState(onMediaClick)

    val entries = remember(mediaItems, groupByDate) {
        if (!groupByDate) {
            mediaItems.map { GridEntry.MediaItem(it) }
        } else {
            buildDateGroupedEntries(mediaItems)
        }
    }

    LaunchedEffect(highlightedFileHash, entries) {
        if (highlightedFileHash == null) return@LaunchedEffect
        val targetIndex = entries.indexOfFirst {
            it is GridEntry.MediaItem && it.media.fileHash == highlightedFileHash
        }
        if (targetIndex >= 0) {
            gridState.animateScrollToItem(targetIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var pinchZoom = 1f
                    var isPinching = false
                    do {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val activePointers = event.changes.count { it.pressed }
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
                    } while (event.changes.any { it.pressed })
                }
            }
            .testTag("pinch_zoom_media_grid")
    ) {
        if (mediaItems.isEmpty()) {
            EmptyGalleryState(title = emptyTitle, subtitle = emptySubtitle)
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(columns.coerceIn(2, 6)),
                contentPadding = PaddingValues(bottom = 12.dp),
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
                            MediaGridCell(
                                media = entry.media,
                                isHighlighted = entry.media.fileHash == highlightedFileHash,
                                onClick = { currentOnMediaClick(entry.media) }
                            )
                        }
                    }
                }
            }
        }
    }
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
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val isVideo = media.mimeType.startsWith("video/", ignoreCase = true)
    val imageRequest = remember(media.fileHash, media.filePath) {
        ImageRequest.Builder(context)
            .data(File(media.filePath))
            .size(THUMBNAIL_SIZE_PX, THUMBNAIL_SIZE_PX)
            .memoryCacheKey(media.fileHash)
            .diskCacheKey(media.fileHash)
            .precision(Precision.INEXACT)
            .build()
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(
                if (isHighlighted) {
                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .testTag("media_cell_${media.fileHash}")
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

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
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp),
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
