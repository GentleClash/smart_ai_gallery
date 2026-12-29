package com.smartgallery.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartgallery.core.ai.PluginVariant
import com.smartgallery.core.storage.StorageProfiler

@Composable
internal fun ModelVariantCard(
    variant: PluginVariant,
    isInstalled: Boolean,
    hasOtherInstalled: Boolean,
    isRecommended: Boolean,
    isDownloadingThis: Boolean,
    anyDownloading: Boolean,
    partialBytes: Long,
    isIndexingRunning: Boolean,
    scheduleMode: String,
    onDownloadClick: () -> Unit,
    onClearPartialClick: () -> Unit,
    onIndexNowClick: () -> Unit,
    onIdleScheduleClick: () -> Unit,
    onStopClick: () -> Unit,
    onUninstallClick: () -> Unit
) {
    val isIdleScheduled = scheduleMode == "IDLE_CHARGING"
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = variant.variantLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${StorageProfiler.formatBytes(variant.totalBytes)} • ${variant.recommendedFor}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isInstalled) {
                    Text(
                        text = "Installed",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                } else if (isRecommended) {
                    Text(
                        text = "Recommended",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = variant.shortDescription,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!isInstalled) {
                    Button(
                        enabled = !anyDownloading,
                        onClick = onDownloadClick
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isDownloadingThis) "Downloading..."
                            else if (hasOtherInstalled) "Switch & download"
                            else "Download"
                        )
                    }
                    if (partialBytes > 0L && !anyDownloading) {
                        OutlinedButton(onClick = onClearPartialClick) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear ${StorageProfiler.formatBytes(partialBytes)}", maxLines = 1)
                        }
                    }
                } else {
                    if (isIndexingRunning) {
                        OutlinedButton(onClick = onStopClick) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop indexing")
                        }
                    } else {
                        FilledTonalButton(onClick = onIndexNowClick) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Index now")
                        }
                    }
                    if (isIdleScheduled) {
                        OutlinedButton(onClick = onIdleScheduleClick) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Scheduled", color = MaterialTheme.colorScheme.primary)
                        }
                    } else {
                        OutlinedButton(onClick = onIdleScheduleClick) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Idle schedule")
                        }
                    }
                    TextButton(
                        onClick = onUninstallClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
