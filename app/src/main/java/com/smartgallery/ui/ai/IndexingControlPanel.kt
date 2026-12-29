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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smartgallery.core.ai.AiIndexJobPhase
import com.smartgallery.core.ai.AiIndexingProgressState
import com.smartgallery.core.ai.CrashGuardStatus
import com.smartgallery.core.ai.ThermalBatterySnapshot
import com.smartgallery.core.ai.ThermalMonitor
import com.smartgallery.core.storage.StorageProfiler
import java.util.Locale

internal data class ModelIndexingRowStatus(
    val modelId: String,
    val label: String,
    val indexedCount: Int,
    val failureCount: Int,
    val isActiveNow: Boolean
)

@Composable
internal fun IndexingControlPanel(
    rows: List<ModelIndexingRowStatus>,
    totalPublicImages: Int,
    totalDiskBytes: Long,
    thermal: ThermalBatterySnapshot,
    indexProgress: AiIndexingProgressState,
    scheduleMode: String,
    crashStatus: CrashGuardStatus,
    onIndexAllNow: () -> Unit,
    onScheduleAllIdle: () -> Unit,
    onStopManual: () -> Unit,
    onResetCrashGuard: () -> Unit
) {
    val isRunning = indexProgress.phase == AiIndexJobPhase.RUNNING
    val isIdleScheduled = scheduleMode == "IDLE_CHARGING"
    val totalFailures = rows.sumOf { it.failureCount }
    val disabledRow = rows.firstOrNull { crashStatus.disabledModelId == it.modelId }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Photo indexing",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isRunning && !indexProgress.activeModelLabel.isNullOrBlank()) {
                    Text(
                        text = indexProgress.activeModelLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            rows.forEach { row ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (row.isActiveNow && isRunning) "${row.label} (running)" else row.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (row.isActiveNow && isRunning) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${row.indexedCount} / $totalPublicImages",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val fraction = if (totalPublicImages > 0) {
                        (row.indexedCount.toFloat() / totalPublicImages.toFloat()).coerceIn(0f, 1f)
                    } else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Models: ${StorageProfiler.formatBytes(totalDiskBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Temp: ${String.format(Locale.US, "%.1f°C", thermal.tempC)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (thermal.tempC >= ThermalMonitor.PAUSE_TEMP_C) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (totalFailures > 0) {
                    Text(
                        text = "Skipped: $totalFailures",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            indexProgress.message?.let { msg ->
                val isAlert = indexProgress.phase == AiIndexJobPhase.PAUSED_TOO_HOT ||
                    indexProgress.phase == AiIndexJobPhase.STOPPED_OOM_OR_ERROR
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (isAlert) Icons.Default.WarningAmber else Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.1f img/s • inf %.0fms",
                            indexProgress.imagesPerSec,
                            indexProgress.avgInferMs
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = onStopManual) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop indexing")
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onIndexAllNow) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Index now")
                    }
                    if (isIdleScheduled) {
                        OutlinedButton(onClick = onScheduleAllIdle) {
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
                        OutlinedButton(onClick = onScheduleAllIdle) {
                            Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Idle schedule")
                        }
                    }
                }
            }

            if (disabledRow != null) {
                Text(
                    text = "Safety stop triggered for ${disabledRow.label} after ${crashStatus.consecutiveCrashes} consecutive crashes/OOMs. Switch to a lighter variant or reset to retry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(onClick = onResetCrashGuard) {
                    Text("Reset safety stop")
                }
            }
        }
    }
}
