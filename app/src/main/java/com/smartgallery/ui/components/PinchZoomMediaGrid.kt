package com.smartgallery.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.PhotoAlbum
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.smartgallery.data.local.entity.MediaFileEntity
import java.io.File

/**
 * FR-1.1: Smooth 120Hz LazyVerticalGrid with Pinch-to-Zoom column count transitions (2 to 6 columns).
 */
@Composable
fun PinchZoomMediaGrid(
    mediaItems: List<MediaFileEntity>,
    columns: Int,
    highlightedFileHash: String?,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var cumulativeZoom by remember { mutableFloatStateOf(1f) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(columns) {
                detectTransformGestures { _, _, zoom, _ ->
                    cumulativeZoom *= zoom
                    if (cumulativeZoom > 1.28f && columns > 2) {
                        onColumnsChanged(columns - 1)
                        cumulativeZoom = 1f
                    } else if (cumulativeZoom < 0.78f && columns < 6) {
                        onColumnsChanged(columns + 1)
                        cumulativeZoom = 1f
                    }
                }
            }
            .testTag("pinch_zoom_media_grid")
    ) {
        if (mediaItems.isEmpty()) {
            EmptyGalleryState()
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns.coerceIn(2, 6)),
                contentPadding = PaddingValues(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = mediaItems,
                    key = { it.fileHash }
                ) { item ->
                    MediaGridCell(
                        media = item,
                        compactMode = columns >= 5,
                        isHighlighted = item.fileHash == highlightedFileHash,
                        onClick = { onMediaClick(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaGridCell(
    media: MediaFileEntity,
    compactMode: Boolean,
    isHighlighted: Boolean,
    onClick: () -> Unit
) {
    val file = remember(media.filePath) { File(media.filePath) }
    val borderColor by animateColorAsState(
        targetValue = if (isHighlighted) Color(0xFF06B6D4) else Color.Transparent,
        label = "highlightBorder"
    )

    val placeholderGradient = remember(media.fileHash) {
        if (media.is2dIllustration == 1) {
            Brush.linearGradient(
                listOf(Color(0xFF311042), Color(0xFF4F46E5), Color(0xFF0F172A))
            )
        } else {
            Brush.linearGradient(
                listOf(Color(0xFF0F2942), Color(0xFF1E3A8A), Color(0xFF111827))
            )
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(placeholderGradient)
            .then(
                if (isHighlighted) {
                    Modifier.border(3.dp, borderColor, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .testTag("media_cell_${media.fileHash}")
    ) {
        if (file.exists()) {
            AsyncImage(
                model = file,
                contentDescription = file.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Top-left Domain & Format Badges
        if (!compactMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = if (media.is2dIllustration == 1) "2D ART" else "3D / COS",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (media.is2dIllustration == 1) Color(0xFFF472B6) else Color(0xFF38BDF8),
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }

                if (media.mimeType.contains("heic") || media.mimeType.contains("avif")) {
                    Surface(
                        color = Color(0xFF06B6D4).copy(alpha = 0.85f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "10-BIT",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Top-right Motion Photo & Favorite icons
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (media.isMotionPhoto == 1) {
                Icon(
                    imageVector = Icons.Default.MotionPhotosOn,
                    contentDescription = "Samsung Motion Photo",
                    tint = Color(0xFFFBBF24),
                    modifier = Modifier.size(16.dp)
                )
            }
            if (media.isFavorite == 1) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = "Favorite",
                    tint = Color(0xFFF43F5E),
                    modifier = Modifier.size(16.dp)
                )
            }
            if (media.isPrivate == 1) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "In Vault",
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Bottom gradient bar with filename and xxHash64 prefix
        if (!compactMode) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                        )
                    )
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "xxh64:${media.fileHash.take(10)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9CA3AF)
                )
            }
        }
    }
}

@Composable
private fun EmptyGalleryState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.PhotoAlbum,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(56.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "No Media Matching Current Filter",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Sync device MediaStore or adjust your search / folder selection.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
