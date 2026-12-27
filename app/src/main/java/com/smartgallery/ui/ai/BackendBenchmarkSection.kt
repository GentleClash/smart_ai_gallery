package com.smartgallery.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.ai.AiIndexJobPhase
import com.smartgallery.core.ai.AiIndexingProgressState
import com.smartgallery.core.ai.PluginVariant
import com.smartgallery.core.ai.BackendBenchmarkResult
import com.smartgallery.core.ai.CrashGuardStatus
import com.smartgallery.core.ai.DevVerificationReport
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.data.local.entity.IndexingFailureEntity
import java.util.Locale

@Composable
internal fun BackendBenchmarkSection(
    activeVariant: PluginVariant?,
    visionBackend: OrtBackend,
    textBackend: OrtBackend,
    visionOpt: OrtOptProfile,
    textOpt: OrtOptProfile,
    availableFolders: List<String>,
    selectedTestFolder: String?,
    isRunningDevChecks: Boolean,
    isRunningBenchmark: Boolean,
    indexProgress: AiIndexingProgressState,
    textLoadedFlag: Boolean,
    crashStatus: CrashGuardStatus,
    devBenchmark: BackendBenchmarkResult?,
    devReport: DevVerificationReport?,
    failuresList: List<IndexingFailureEntity>,
    onSetVisionBackend: (OrtBackend) -> Unit,
    onSetTextBackend: (OrtBackend) -> Unit,
    onSetVisionOptProfile: (OrtOptProfile) -> Unit,
    onSetTextOptProfile: (OrtOptProfile) -> Unit,
    onOpenTestAlbumPicker: () -> Unit,
    onClearTestFolder: () -> Unit,
    onRunCoreChecks: (PluginVariant) -> Unit,
    onRunBenchmarkMatrix: (PluginVariant) -> Unit,
    onRunBatch100: (PluginVariant) -> Unit,
    onUnloadText: () -> Unit,
    onApplyWinners: (BackendBenchmarkResult) -> Unit,
    onClearFailures: (PluginVariant) -> Unit
) {
    val context = LocalContext.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Runtime backend (per model)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text("Vision encoder backend", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrtBackend.entries.forEach { b ->
                    FilterChip(
                        selected = visionBackend == b,
                        onClick = { onSetVisionBackend(b) },
                        label = { Text(b.label) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrtOptProfile.entries.forEach { p ->
                    FilterChip(
                        selected = visionOpt == p,
                        onClick = { onSetVisionOptProfile(p) },
                        label = { Text(p.label, maxLines = 1) }
                    )
                }
            }
            Text("Text encoder backend", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OrtBackend.entries.forEach { b ->
                    FilterChip(
                        selected = textBackend == b,
                        onClick = { onSetTextBackend(b) },
                        label = { Text(b.label) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OrtOptProfile.entries.forEach { p ->
                    FilterChip(
                        selected = textOpt == p,
                        onClick = { onSetTextOptProfile(p) },
                        label = { Text(p.label, maxLines = 1) }
                    )
                }
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Test album scope selector (plain M3 AlbumPickerSheet)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    .clickable(enabled = availableFolders.isNotEmpty(), onClick = onOpenTestAlbumPicker)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FolderOpen,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Test album: ${selectedTestFolder ?: "All photos"}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Scopes 4×2 Matrix sample, Batch indexing, and Retrieval test",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (selectedTestFolder != null) {
                    TextButton(onClick = onClearTestFolder) {
                        Icon(Icons.Default.Close, contentDescription = "Reset to all photos", modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(2.dp))
                        Text("All")
                    }
                } else {
                    Text(
                        text = if (availableFolders.isEmpty()) "No albums" else "Pick",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = activeVariant != null && !isRunningDevChecks && !isRunningBenchmark,
                    onClick = { activeVariant?.let(onRunCoreChecks) },
                    modifier = Modifier.weight(1f)
                ) {
                    if (isRunningDevChecks) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Core checks", maxLines = 1)
                }
                FilledTonalButton(
                    enabled = activeVariant != null && !isRunningBenchmark && !isRunningDevChecks,
                    onClick = { activeVariant?.let(onRunBenchmarkMatrix) },
                    modifier = Modifier.weight(1f)
                ) {
                    if (isRunningBenchmark) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("4×2 Matrix", maxLines = 1)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = activeVariant != null && indexProgress.phase != AiIndexJobPhase.RUNNING,
                    onClick = { activeVariant?.let(onRunBatch100) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Memory, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (selectedTestFolder != null) "Index album (≤100)" else "Batch 100",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = onUnloadText,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Unload text", maxLines = 1)
                }
            }

            val benchWithWinner = devBenchmark
            if (benchWithWinner != null && (benchWithWinner.visionWinner != null || benchWithWinner.textWinner != null)) {
                val summary = buildString {
                    benchWithWinner.visionWinner?.let {
                        append("V: ${it.backend.label}/${it.optProfile.label}")
                    }
                    if (benchWithWinner.visionWinner != null && benchWithWinner.textWinner != null) append(" • ")
                    benchWithWinner.textWinner?.let {
                        append("T: ${it.backend.label}/${it.optProfile.label}")
                    }
                }
                FilledTonalButton(
                    onClick = { onApplyWinners(benchWithWinner) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Apply winners ($summary)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Text(
                text = "Text session loaded: $textLoadedFlag | Native peak (last batch): ${
                    String.format(Locale.US, "%.1f MB", indexProgress.peakNativeHeapMb)
                } | Crashes: ${crashStatus.consecutiveCrashes}/2",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (activeVariant == null) {
                Text(
                    text = "Download S0 or S2 above to run verification checks and 4×2 matrix benchmarks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Live Markdown Report + Copy button
            devReport?.let { report ->
                val md = remember(report) { report.toMarkdown() }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Verification report",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("MobileCLIP2 Dev Report", md))
                        Toast.makeText(context, "Report copied to clipboard", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy report")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(10.dp)
                ) {
                    Text(
                        text = md,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (failuresList.isNotEmpty()) {
        DevQuarantinedFailuresCard(
            failuresList = failuresList,
            onClear = { activeVariant?.let(onClearFailures) }
        )
    }
}

@Composable
internal fun DevQuarantinedFailuresCard(
    failuresList: List<IndexingFailureEntity>,
    onClear: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Quarantined images (${failuresList.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(onClick = onClear) {
                    Text("Clear")
                }
            }
            failuresList.take(10).forEach { f ->
                Text(
                    text = "${f.fileHash.take(8)}… — ${f.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
