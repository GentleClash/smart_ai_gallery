package com.smartgallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.smartgallery.data.local.entity.FolderSummary
import java.io.File

@Composable
fun AlbumsGrid(
    folders: List<FolderSummary>,
    gridState: LazyGridState,
    selectedFolders: Set<String>,
    onFolderClick: (FolderSummary) -> Unit,
    onFolderLongClick: (FolderSummary) -> Unit,
    onSelectionChanged: ((Set<String>) -> Unit)? = null,
    enableGlideSelect: Boolean = true,
    topContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    emptyTitle: String = "No albums yet",
    emptySubtitle: String = "Device folders containing photos or videos will show up here."
) {
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val longPressTimeoutMs = viewConfig.longPressTimeoutMillis
    val touchSlopPx = viewConfig.touchSlop
    val currentFolders by androidx.compose.runtime.rememberUpdatedState(folders)
    val currentSelected by androidx.compose.runtime.rememberUpdatedState(selectedFolders)
    val currentOnSelectionChanged by androidx.compose.runtime.rememberUpdatedState(onSelectionChanged)
    var isDragSelecting by remember { mutableStateOf(false) }
    val selectionMode = selectedFolders.isNotEmpty()

    if (folders.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = emptyTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = emptySubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val glideModifier = if (enableGlideSelect && onSelectionChanged != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPos = down.position
                var longPressTriggered = false
                val earlyExit = withTimeoutOrNull(longPressTimeoutMs) {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0 || pressedCount >= 2) return@withTimeoutOrNull true
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        if ((change.position - downPos).getDistance() > touchSlopPx) {
                            return@withTimeoutOrNull true
                        }
                    }
                }
                if (earlyExit == null) {
                    val liveFolders = currentFolders
                    val hitIdx = findFolderIndexAt(gridState, liveFolders.size, downPos)
                    if (hitIdx != null) {
                        longPressTriggered = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val base = currentSelected
                        val shouldSelect = liveFolders[hitIdx].folderName !in base
                        var lastIdx = hitIdx
                        isDragSelecting = true
                        currentOnSelectionChanged?.invoke(
                            computeFolderRangeSelection(liveFolders, base, hitIdx, hitIdx, shouldSelect)
                        )
                        try {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val pressed = event.changes.firstOrNull { it.pressed }
                                event.changes.forEach { it.consume() }
                                if (pressed == null) break
                                val nextIdx = findFolderIndexAt(gridState, currentFolders.size, pressed.position)
                                if (nextIdx != null && nextIdx != lastIdx) {
                                    lastIdx = nextIdx
                                    currentOnSelectionChanged?.invoke(
                                        computeFolderRangeSelection(currentFolders, base, hitIdx, nextIdx, shouldSelect)
                                    )
                                }
                            }
                        } finally {
                            isDragSelecting = false
                        }
                    }
                }
                if (longPressTriggered) return@awaitEachGesture
            }
        }
    } else {
        Modifier
    }

    Box(modifier = Modifier.fillMaxSize().then(glideModifier)) {
        LazyVerticalGrid(
            state = gridState,
            userScrollEnabled = !isDragSelecting,
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topContentPadding,
                bottom = bottomContentPadding
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(folders, key = { it.folderName }) { folder ->
                val coverFile = remember(folder.coverPath) { File(folder.coverPath) }
                val isSelected = folder.folderName in selectedFolders
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (enableGlideSelect && onSelectionChanged != null) {
                                Modifier.clickable { onFolderClick(folder) }
                            } else {
                                Modifier.combinedClickable(
                                    onClick = { onFolderClick(folder) },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onFolderLongClick(folder)
                                    }
                                )
                            }
                        )
                        .testTag("folder_card_${folder.folderName}")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (isSelected) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        AsyncImage(
                            model = coverFile,
                            contentDescription = folder.folderName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (isSelected) Modifier.alpha(0.82f) else Modifier)
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(36.dp)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                    )
                                )
                        )
                        if (selectionMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(8.dp)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else Color.Black.copy(alpha = 0.38f)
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
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = folder.folderName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Text(
                        text = "${folder.mediaCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
}

private fun findFolderIndexAt(
    gridState: LazyGridState,
    count: Int,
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
    if (exact != null && exact.index in 0 until count) return exact.index
    return null
}

private fun computeFolderRangeSelection(
    folders: List<FolderSummary>,
    base: Set<String>,
    anchorIdx: Int,
    currentIdx: Int,
    shouldSelect: Boolean
): Set<String> {
    if (folders.isEmpty()) return base
    val start = minOf(anchorIdx, currentIdx).coerceIn(0, folders.lastIndex)
    val end = maxOf(anchorIdx, currentIdx).coerceIn(0, folders.lastIndex)
    val result = base.toMutableSet()
    for (i in start..end) {
        if (shouldSelect) result.add(folders[i].folderName) else result.remove(folders[i].folderName)
    }
    return result
}
