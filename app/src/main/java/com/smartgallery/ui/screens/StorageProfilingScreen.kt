package com.smartgallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.smartgallery.core.storage.StorageBucket
import com.smartgallery.core.storage.StorageBucketAction
import com.smartgallery.core.storage.StorageProfileSummary
import com.smartgallery.core.storage.StorageProfiler

@Composable
fun StorageProfilingContent(
    summary: StorageProfileSummary,
    trashItemsCount: Int,
    onRefresh: () -> Unit,
    onClearBucket: (StorageBucket) -> Unit,
    onClearAllCaches: () -> Unit,
    onEmptyTrash: () -> Unit,
    onUnlockVault: () -> Unit,
    onDeleteModels: () -> Unit
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var confirmDeleteModels by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Overview header + segmented storage bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = StorageProfiler.formatBytes(summary.totalBytes),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "App storage • ${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)} cache can be cleared",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (summary.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rescan storage")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Segmented horizontal usage bar (excludes locked Vault)
                val nonZeroTotal = summary.totalBytes.coerceAtLeast(1L).toFloat()
                val activeSegments = summary.buckets.filter { !it.isLocked && it.bytes > 0L }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    activeSegments.forEach { bucket ->
                        val weight = (bucket.bytes.toFloat() / nonZeroTotal).coerceAtLeast(0.02f)
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .fillMaxHeight()
                                .background(Color(bucket.colorArgb))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                FilledTonalButton(
                    onClick = onClearAllCaches,
                    enabled = summary.reclaimableCacheBytes > 0L && !summary.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (summary.reclaimableCacheBytes > 0L) {
                            "Clear cache (${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)})"
                        } else {
                            "No cache to clear"
                        }
                    )
                }
            }
        }

        // Individual category rows with one-tap actions
        summary.buckets.forEach { bucket ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(bucket.colorArgb))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bucket.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val countLabel = if (bucket.isLocked) {
                            ""
                        } else {
                            bucket.itemCount?.let { "$it file${if (it == 1) "" else "s"} • " } ?: ""
                        }
                        Text(
                            text = "$countLabel${bucket.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (bucket.isLocked) "Locked" else StorageProfiler.formatBytes(bucket.bytes),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (bucket.isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        when (bucket.action) {
                            StorageBucketAction.CLEAR_CACHE -> {
                                if (bucket.bytes > 0L) {
                                    TextButton(
                                        onClick = { onClearBucket(bucket) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            StorageBucketAction.EMPTY_TRASH -> {
                                if (bucket.bytes > 0L || trashItemsCount > 0) {
                                    TextButton(
                                        onClick = { confirmEmptyTrash = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Empty", color = MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            StorageBucketAction.UNLOCK_VAULT -> {
                                TextButton(
                                    onClick = onUnlockVault,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Unlock", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            StorageBucketAction.DELETE_MODELS -> {
                                if (bucket.bytes > 0L) {
                                    TextButton(
                                        onClick = { confirmDeleteModels = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            StorageBucketAction.INFO_ONLY -> Unit
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text("Empty Trash permanently?") },
            text = { Text("This deletes all trashed items permanently and can't be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmEmptyTrash = false
                        onEmptyTrash()
                    }
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmDeleteModels) {
        AlertDialog(
            onDismissRequest = { confirmDeleteModels = false },
            title = { Text("Delete AI models & partial files?") },
            text = {
                Text("This removes all downloaded or partial AI model files and clears their cached search embeddings. Your photos and albums are not affected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteModels = false
                        onDeleteModels()
                    }
                ) {
                    Text("Delete models")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteModels = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
