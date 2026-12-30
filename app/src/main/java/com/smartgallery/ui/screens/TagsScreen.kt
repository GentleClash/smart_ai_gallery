package com.smartgallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.ConfirmActionDialog
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.components.TagChip
import com.smartgallery.ui.components.TagColorSwatchRow
import java.io.File
import java.util.Locale

/**
 * Library → Tags screen displaying either a 2-column grid of manual tags (with per-tag color
 * override, merge-safe rename, and confirmed global delete) or the photo grid for the opened tag.
 */
@Composable
fun TagsScreen(
    tagSummaries: List<TagSummary>,
    selectedTag: String?,
    tagMedia: List<MediaFileEntity>,
    gridColumns: Int,
    tagsGridState: LazyGridState,
    detailGridState: LazyGridState,
    selectedHashes: Set<String>,
    onTagClick: (String) -> Unit,
    onRenameTag: (oldName: String, newName: String) -> Unit,
    onDeleteTag: (tagName: String) -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit,
    onSelectionChanged: (Set<String>) -> Unit,
    onMediaLoadError: (MediaFileEntity) -> Unit,
    modifier: Modifier = Modifier,
    defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    perTagColors: Map<String, String> = emptyMap(),
    onSetTagColor: (tagName: String, colorKey: String) -> Unit = { _, _ -> }
) {
    var filterQuery by remember { mutableStateOf("") }
    var renamingTag by remember { mutableStateOf<TagSummary?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deletingTag by remember { mutableStateOf<TagSummary?>(null) }
    var coloringTag by remember { mutableStateOf<TagSummary?>(null) }
    var draftColorKey by remember { mutableStateOf(TagColorPalette.DEFAULT_TAG_COLOR_KEY) }

    if (selectedTag != null) {
        PinchZoomMediaGrid(
            mediaItems = tagMedia,
            columns = gridColumns,
            highlightedFileHash = null,
            onColumnsChanged = onColumnsChanged,
            onMediaClick = onMediaClick,
            gridState = detailGridState,
            selectedHashes = selectedHashes,
            onSelectionChanged = onSelectionChanged,
            onMediaLoadError = onMediaLoadError,
            emptyTitle = "No photos tagged #$selectedTag",
            emptySubtitle = "Add #$selectedTag from any photo's Details sheet.",
            modifier = modifier
        )
        return
    }

    if (tagSummaries.isEmpty()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Label,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "No tags yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Open any photo, tap Info, and add tags to group items across albums.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val normalizedFilter = remember(filterQuery) {
        filterQuery.trim().trimStart('#').lowercase(Locale.ROOT)
    }
    val displayedTags = remember(tagSummaries, normalizedFilter) {
        if (normalizedFilter.isEmpty()) tagSummaries
        else tagSummaries.filter { it.tagName.contains(normalizedFilter) }
    }

    Column(modifier = modifier.fillMaxSize()) {
        OutlinedTextField(
            value = filterQuery,
            onValueChange = {
                if (it.length <= TagNormalizer.MAX_TAG_INPUT_LENGTH) filterQuery = it
            },
            placeholder = { Text("Search tags") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null
                )
            },
            trailingIcon = if (filterQuery.isNotEmpty()) {
                {
                    IconButton(onClick = { filterQuery = "" }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear"
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        if (displayedTags.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "No matching tags",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "No tags match \"${filterQuery.trim()}\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyVerticalGrid(
                state = tagsGridState,
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                items(displayedTags, key = { it.tagName }) { summary ->
                    val coverFile = remember(summary.coverFilePath) { File(summary.coverFilePath) }
                    var menuExpanded by remember { mutableStateOf(false) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onTagClick(summary.tagName) }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = "#${summary.tagName}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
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
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    ) {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .size(32.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Tag options",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Color") },
                                leadingIcon = { Icon(Icons.Default.Palette, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    draftColorKey = perTagColors[summary.tagName]
                                        ?: TagColorPalette.DEFAULT_TAG_COLOR_KEY
                                    coloringTag = summary
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    renameInput = summary.tagName
                                    renamingTag = summary
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    deletingTag = summary
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TagChip(
                        tagName = summary.tagName,
                        perTagColors = perTagColors,
                        defaultColorKey = defaultTagColorKey,
                        modifier = Modifier.weight(1f, fill = false).padding(end = 6.dp)
                    )
                    Text(
                        text = summary.count.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
    }
    }

    coloringTag?.let { target ->
        val previewColors = remember(draftColorKey, target.tagName) {
            if (draftColorKey == TagColorPalette.DEFAULT_TAG_COLOR_KEY) {
                emptyMap()
            } else {
                mapOf(target.tagName to draftColorKey)
            }
        }
        AlertDialog(
            onDismissRequest = { coloringTag = null },
            title = { Text("Color for #${target.tagName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TagChip(
                            tagName = target.tagName,
                            perTagColors = previewColors,
                            defaultColorKey = defaultTagColorKey
                        )
                        Text(
                            text = if (draftColorKey == TagColorPalette.DEFAULT_TAG_COLOR_KEY) {
                                "Using default (${TagColorPalette.swatchLabel(defaultTagColorKey)})"
                            } else {
                                TagColorPalette.swatchLabel(draftColorKey)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TagColorSwatchRow(
                        selectedKey = draftColorKey,
                        onSelectKey = { draftColorKey = it }
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val key = draftColorKey
                        coloringTag = null
                        onSetTagColor(target.tagName, key)
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (draftColorKey != TagColorPalette.DEFAULT_TAG_COLOR_KEY) {
                        TextButton(onClick = { draftColorKey = TagColorPalette.DEFAULT_TAG_COLOR_KEY }) {
                            Text("Reset")
                        }
                    }
                    TextButton(onClick = { coloringTag = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    renamingTag?.let { target ->
        val normalized = remember(renameInput) { TagNormalizer.normalize(renameInput) }
        val willMerge = normalized != null &&
            normalized != target.tagName &&
            tagSummaries.any { it.tagName == normalized }

        AlertDialog(
            onDismissRequest = { renamingTag = null },
            title = { Text("Rename #${target.tagName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = renameInput,
                        onValueChange = {
                            if (it.length <= TagNormalizer.MAX_TAG_INPUT_LENGTH) renameInput = it
                        },
                        label = { Text("New tag name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (willMerge) {
                        Text(
                            text = "#$normalized already exists — tags will be merged safely.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (normalized != null && normalized != renameInput.trim()) {
                        Text(
                            text = "Will be saved as #$normalized",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = normalized != null && normalized != target.tagName,
                    onClick = {
                        val next = renameInput
                        renamingTag = null
                        onRenameTag(target.tagName, next)
                    }
                ) {
                    Text(if (willMerge) "Merge" else "Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingTag = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    deletingTag?.let { target ->
        ConfirmActionDialog(
            title = "Delete #${target.tagName}?",
            body = "Remove #${target.tagName} from ${target.count} item${if (target.count == 1) "" else "s"}? Your photos and videos will not be deleted.",
            confirmLabel = "Delete tag",
            onConfirm = {
                deletingTag = null
                onDeleteTag(target.tagName)
            },
            onDismiss = { deletingTag = null }
        )
    }
}
