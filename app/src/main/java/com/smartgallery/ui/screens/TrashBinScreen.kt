package com.smartgallery.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.PinchZoomMediaGrid

@Composable
fun TrashBinContent(
    trashedItems: List<MediaFileEntity>,
    columns: Int,
    gridState: LazyGridState,
    selectedHashes: Set<String>,
    onSelectionChanged: (Set<String>) -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onRestoreItem: (MediaFileEntity) -> Unit,
    onDeleteItemPermanently: (MediaFileEntity) -> Unit,
    onPurgeAll: () -> Unit
) {
    var selectedTrashItem by remember { mutableStateOf<MediaFileEntity?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Items are deleted after 30 days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (trashedItems.isNotEmpty()) {
                TextButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.testTag("trash_purge_all_button")
                ) {
                    Icon(
                        Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Empty", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        PinchZoomMediaGrid(
            mediaItems = trashedItems,
            columns = columns,
            highlightedFileHash = null,
            onColumnsChanged = onColumnsChanged,
            onMediaClick = { selectedTrashItem = it },
            gridState = gridState,
            selectedHashes = selectedHashes,
            onSelectionChanged = onSelectionChanged,
            emptyTitle = "Trash is empty",
            emptySubtitle = "Deleted photos and videos stay here for 30 days before removal."
        )
    }

    selectedTrashItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedTrashItem = null },
            title = { Text("Trashed item") },
            text = { Text("Restore this item back to your gallery or delete it permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRestoreItem(item)
                        selectedTrashItem = null
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onDeleteItemPermanently(item)
                            selectedTrashItem = null
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.tertiary)
                    }
                    TextButton(onClick = { selectedTrashItem = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This permanently deletes ${trashedItems.size} item${if (trashedItems.size == 1) "" else "s"}. This can't be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        onPurgeAll()
                    }
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
