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
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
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
import com.smartgallery.core.ai.AiModelVariant
import com.smartgallery.core.ai.CrashGuardStatus
import com.smartgallery.core.ai.ThermalBatterySnapshot
import com.smartgallery.core.ai.ThermalMonitor
import com.smartgallery.core.storage.StorageProfiler
import java.util.Locale

@Composable
internal fun IndexingControlPanel(
    activeVariant: AiModelVariant,
    embeddedCount: Int,
    totalPublicImages: Int,
    diskBytes: Long,
    thermal: ThermalBatterySnapshot,
    failureCount: Int,
    indexProgress: AiIndexingProgressState,
    crashStatus: CrashGuardStatus,
    onStopManual: () -> Unit,
    onResetCrashGuard: () -> Unit
) {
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
                Text(
                    text = "Photo indexing",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "$embeddedCount / $totalPublicImages",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val fraction = if (totalPublicImages > 0) {
                (embeddedCount.toFloat() / totalPublicImages.toFloat()).coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Disk: ${StorageProfiler.formatBytes(diskBytes)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Temp: ${String.format(Locale.US, "%.1f°C", thermal.tempC)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (thermal.tempC >= ThermalMonitor.PAUSE_TEMP_C) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (failureCount > 0) {
                    Text(
                        text = "Skipped: $failureCount",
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

            if (indexProgress.phase == AiIndexJobPhase.RUNNING) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = String.format(
                            Locale.US,
                            "%.1f img/s • dec %.0fms • inf %.0fms",
                            indexProgress.imagesPerSec,
                            indexProgress.avgDecodeMs,
                            indexProgress.avgInferMs
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onStopManual) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stop")
                    }
                }
            }
            if (crashStatus.disabledModelId == activeVariant.modelId) {
                Text(
                    text = "Safety stop triggered after ${crashStatus.consecutiveCrashes} consecutive crashes/OOMs. On low-RAM devices, switch to S0 or reset to retry.",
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
