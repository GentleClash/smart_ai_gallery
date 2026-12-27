package com.smartgallery.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.core.ai.AiIndexJobPhase
import com.smartgallery.core.ai.AiIndexingStateHolder
import com.smartgallery.core.ai.AiIndexingWorker
import com.smartgallery.core.ai.AiModelVariant
import com.smartgallery.core.ai.AiPluginRegistry
import com.smartgallery.core.ai.BackendBenchmarkResult
import com.smartgallery.core.ai.DevVerificationReport
import com.smartgallery.core.ai.DevVerificationRunner
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.core.ai.SemanticSearchHit
import com.smartgallery.core.ai.ThermalMonitor
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.IndexingFailureEntity
import com.smartgallery.ui.components.AlbumPickerSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun AiModelsScreen(
    activeModelId: String?,
    visionBackendName: String,
    textBackendName: String,
    visionOptProfileName: String,
    textOptProfileName: String,
    availableFolders: List<String> = emptyList(),
    ignoredFolders: Set<String> = emptySet(),
    expandedPluginId: String? = null,
    onExpandPlugin: (String?) -> Unit = {},
    onSetActiveModel: (String?) -> Unit,
    onSetScheduleMode: (String) -> Unit,
    onSetVisionBackend: (OrtBackend) -> Unit,
    onSetTextBackend: (OrtBackend) -> Unit,
    onSetVisionOptProfile: (OrtOptProfile) -> Unit,
    onSetTextOptProfile: (OrtOptProfile) -> Unit,
    onStatusMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as SmartGalleryApplication }
    val pluginManager = app.modelPluginManager
    val runtime = app.mobileClipRuntime
    val crashGuard = app.inferenceCrashGuard
    val dao = remember(context) { SmartGalleryDatabase.getInstance(context).galleryDao() }
    val scope = rememberCoroutineScope()

    val downloadProgress by pluginManager.downloadProgress.collectAsState()
    val indexProgress by AiIndexingStateHolder.state.collectAsState()
    val recommended = remember(context) { AiPluginRegistry.recommendMobileClipVariant(context) }
    val (totalRamGb, _) = remember(context) { AiPluginRegistry.deviceRamSummary(context) }

    var refreshTick by remember { mutableIntStateOf(0) }
    var installedVariant by remember { mutableStateOf<AiModelVariant?>(null) }
    var embeddedCount by remember { mutableIntStateOf(0) }
    var totalPublicImages by remember { mutableIntStateOf(0) }
    var failureCount by remember { mutableIntStateOf(0) }
    var failuresList by remember { mutableStateOf<List<IndexingFailureEntity>>(emptyList()) }
    var diskBytes by remember { mutableStateOf(0L) }
    var variantDiskBytes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var thermal by remember { mutableStateOf(ThermalMonitor.readSnapshot(context)) }
    var crashStatus by remember { mutableStateOf(crashGuard.getStatus()) }

    var pendingSwitchVariant by remember { mutableStateOf<AiModelVariant?>(null) }
    var showPostDownloadChoice by remember { mutableStateOf<AiModelVariant?>(null) }
    var showManualHeatWarning by remember { mutableStateOf<AiModelVariant?>(null) }
    var confirmUninstallVariant by remember { mutableStateOf<AiModelVariant?>(null) }

    // Dev-only state
    var isRunningDevChecks by remember { mutableStateOf(false) }
    var isRunningBenchmark by remember { mutableStateOf(false) }
    var devReport by remember { mutableStateOf<DevVerificationReport?>(null) }
    var devBenchmark by remember { mutableStateOf<BackendBenchmarkResult?>(null) }
    var textLoadedFlag by remember { mutableStateOf(runtime.isTextSessionLoaded()) }
    var selectedTestFolder by remember { mutableStateOf<String?>(null) }
    var showTestAlbumPicker by remember { mutableStateOf(false) }
    var retrievalQuery by remember { mutableStateOf("") }
    var isSearchingRetrieval by remember { mutableStateOf(false) }
    var retrievalHits by remember { mutableStateOf<List<SemanticSearchHit>>(emptyList()) }
    var retrievalError by remember { mutableStateOf<String?>(null) }

    val visionBackend = OrtBackend.entries.firstOrNull { it.name == visionBackendName } ?: OrtBackend.DEFAULT_CPU
    val textBackend = OrtBackend.entries.firstOrNull { it.name == textBackendName } ?: OrtBackend.XNNPACK
    val visionOpt = OrtOptProfile.entries.firstOrNull { it.name == visionOptProfileName } ?: OrtOptProfile.NO_OPT_NO_ARENA
    val textOpt = OrtOptProfile.entries.firstOrNull { it.name == textOptProfileName } ?: OrtOptProfile.BASIC_OPT

    LaunchedEffect(refreshTick, indexProgress.phase, indexProgress.totalIndexedForModel, activeModelId, ignoredFolders) {
        withContext(Dispatchers.IO) {
            val ignoredList = ignoredFolders.toList()
            val installed = pluginManager.getInstalledVariantForPlugin(AiPluginRegistry.MOBILECLIP2_PLUGIN_ID)
            installedVariant = installed
            val sizes = AiPluginRegistry.MOBILECLIP2_PLUGIN.variants.associate { v ->
                v.modelId to pluginManager.getVariantDiskBytes(v)
            }
            variantDiskBytes = sizes
            diskBytes = installed?.let { sizes[it.modelId] } ?: 0L
            totalPublicImages = if (ignoredList.isEmpty()) {
                dao.getPublicImageCount()
            } else {
                dao.getPublicImageCountExcluding(ignoredList)
            }
            if (installed != null) {
                embeddedCount = if (ignoredList.isEmpty()) {
                    dao.getEmbeddedCountForModel(installed.modelId)
                } else {
                    dao.getEmbeddedCountForModelExcluding(installed.modelId, ignoredList)
                }
                failureCount = dao.getFailureCountForModel(installed.modelId)
                if (BuildConfig.IS_DEV_BUILD) {
                    failuresList = dao.getFailuresForModel(installed.modelId)
                }
            } else {
                embeddedCount = 0
                failureCount = 0
                failuresList = emptyList()
            }
        }
        thermal = ThermalMonitor.readSnapshot(context)
        crashStatus = crashGuard.getStatus()
        textLoadedFlag = runtime.isTextSessionLoaded()
    }

    // Release lazy text encoder when leaving the screen in dev/normal mode
    DisposableEffect(Unit) {
        onDispose {
            runtime.unloadTextSession()
        }
    }

    fun startDownload(target: AiModelVariant) {
        scope.launch {
            AiIndexingWorker.cancelAll(context)
            val prevId = installedVariant?.modelId
            runtime.unloadTextSession()
            val res = pluginManager.downloadVariant(target)
            res.onSuccess {
                withContext(Dispatchers.IO) {
                    if (prevId != null && prevId != target.modelId) {
                        dao.deleteEmbeddingsForModel(prevId)
                        dao.clearFailuresForModel(prevId)
                    }
                }
                crashGuard.reset()
                onSetActiveModel(target.modelId)
                refreshTick++
                showPostDownloadChoice = target
            }.onFailure { err ->
                refreshTick++
                if (err !is kotlinx.coroutines.CancellationException) {
                    onStatusMessage("Download failed: ${err.message ?: "network error"}")
                } else {
                    onStatusMessage("Download cancelled")
                }
            }
        }
    }

    fun triggerManualIndexing(target: AiModelVariant, maxImages: Int = Int.MAX_VALUE, folderName: String? = null) {
        val snap = ThermalMonitor.readSnapshot(context)
        thermal = snap
        if (ThermalMonitor.isTooHotForManualStart(snap)) {
            onStatusMessage("Phone is too hot (${String.format(Locale.US, "%.1f°C", snap.tempC)}). Wait until it cools below 38°C.")
            return
        }
        onSetScheduleMode("MANUAL")
        AiIndexingWorker.enqueueManualIndexing(context, target.modelId, maxImages, folderName)
        val scope = if (!folderName.isNullOrBlank()) " in '$folderName'" else ""
        onStatusMessage(
            if (maxImages < Int.MAX_VALUE) "Queued up to $maxImages-photo indexing run$scope"
            else "Started photo indexing$scope"
        )
    }

    fun triggerIdleScheduling(target: AiModelVariant) {
        onSetScheduleMode("IDLE_CHARGING")
        AiIndexingWorker.scheduleIdleIndexing(context, target.modelId)
        onStatusMessage("Scheduled to index when idle, charging, >60%, and under 38°C")
    }

    val plugin = AiPluginRegistry.MOBILECLIP2_PLUGIN

    if (expandedPluginId == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onExpandPlugin(plugin.pluginId) }
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (BuildConfig.IS_DEV_BUILD) "Smart Search using AI (DEV)" else "Smart Search using AI",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = plugin.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = installedVariant?.let {
                                "${it.variantLabel} • $embeddedCount / $totalPublicImages indexed"
                            } ?: "Not downloaded • Tap to choose a model",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (installedVariant != null) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Overview header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = plugin.displayName + if (BuildConfig.IS_DEV_BUILD) " (DEV)" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = plugin.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = if (BuildConfig.IS_DEV_BUILD) {
                        "Offline on-device inference (CPU / XNNPACK). Only one variant is active at a time. Device RAM: ${String.format(Locale.US, "%.1f GB", totalRamGb)}."
                    } else {
                        "Runs completely offline on your device. Only one variant is active at a time. Device RAM: ${String.format(Locale.US, "%.1f GB", totalRamGb)}."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (BuildConfig.IS_DEV_BUILD) {
                        "License: ${plugin.licenseName} (Apple Sample Code License) • Pinned tag ${plugin.pinnedRevision}"
                    } else {
                        "License: ${plugin.licenseName} (Apple Sample Code License)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Download progress banner
        downloadProgress?.let { dp ->
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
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
                            text = if (dp.verifying) "Verifying ${dp.currentFileName}..."
                            else "Downloading ${dp.currentFileName} (${dp.fileIndex}/${dp.fileCount})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { pluginManager.requestCancelDownload() }) {
                            Text("Cancel")
                        }
                    }
                    LinearProgressIndicator(
                        progress = { dp.fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "${StorageProfiler.formatBytes(dp.bytesDownloaded)} / ${StorageProfiler.formatBytes(dp.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Variant picker cards (S0 vs S2)
        Text(
            text = "Variants (choose one)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        plugin.variants.forEach { variant ->
            val isInstalled = installedVariant?.modelId == variant.modelId
            val isRecommended = recommended.modelId == variant.modelId
            val isDownloadingThis = downloadProgress?.modelId == variant.modelId
            val anyDownloading = downloadProgress != null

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
                        val partialBytes = variantDiskBytes[variant.modelId] ?: 0L
                        if (!isInstalled) {
                            Button(
                                enabled = !anyDownloading,
                                onClick = {
                                    if (installedVariant != null) {
                                        pendingSwitchVariant = variant
                                    } else {
                                        startDownload(variant)
                                    }
                                }
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (isDownloadingThis) "Downloading..."
                                    else if (installedVariant != null) "Switch & download"
                                    else "Download"
                                )
                            }
                            if (partialBytes > 0L && !anyDownloading) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            val freed = pluginManager.uninstallVariant(variant)
                                            refreshTick++
                                            onStatusMessage("Cleared partial files (${StorageProfiler.formatBytes(freed)})")
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear ${StorageProfiler.formatBytes(partialBytes)}", maxLines = 1)
                                }
                            }
                        } else {
                            FilledTonalButton(
                                enabled = indexProgress.phase != AiIndexJobPhase.RUNNING,
                                onClick = { showManualHeatWarning = variant }
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Index now")
                            }
                            OutlinedButton(
                                onClick = { triggerIdleScheduling(variant) }
                            ) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Idle schedule")
                            }
                            TextButton(
                                onClick = { confirmUninstallVariant = variant },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        // Indexing status card (shown once a model is installed)
        installedVariant?.let { active ->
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
                            text = "${embeddedCount} / ${totalPublicImages}",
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
                            TextButton(onClick = { AiIndexingWorker.cancelManualOnly(context) }) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Stop")
                            }
                        }
                    }
                    if (crashStatus.disabledModelId == active.modelId) {
                        Text(
                            text = "Safety stop triggered after ${crashStatus.consecutiveCrashes} consecutive crashes/OOMs. On low-RAM devices, switch to S0 or reset to retry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        OutlinedButton(onClick = {
                            crashGuard.reset()
                            crashStatus = crashGuard.getStatus()
                            onStatusMessage("Crash guard reset")
                        }) {
                            Text("Reset safety stop")
                        }
                    }
                }
            }
        }

        // =====================================================================
        // DEV-ONLY VERIFICATION, BENCHMARKS & LOG REPORT (Hidden in Stable APK)
        // =====================================================================
        if (BuildConfig.IS_DEV_BUILD) {
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                text = "Dev verification & benchmarks",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp)
            )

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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    val active = installedVariant

                    // Test album scope selector (plain M3 AlbumPickerSheet)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .clickable(enabled = availableFolders.isNotEmpty()) { showTestAlbumPicker = true }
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
                            TextButton(
                                onClick = { selectedTestFolder = null }
                            ) {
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
                            enabled = active != null && !isRunningDevChecks && !isRunningBenchmark,
                            onClick = {
                                val target = active ?: return@Button
                                isRunningDevChecks = true
                                scope.launch {
                                    val runner = DevVerificationRunner(context, pluginManager, runtime, dao)
                                    val report = runner.runCoreChecks(target)
                                    devReport = report.copy(benchmark = devBenchmark)
                                    isRunningDevChecks = false
                                    refreshTick++
                                }
                            },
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
                            enabled = active != null && !isRunningBenchmark && !isRunningDevChecks,
                            onClick = {
                                val target = active ?: return@FilledTonalButton
                                isRunningBenchmark = true
                                scope.launch {
                                    val runner = DevVerificationRunner(context, pluginManager, runtime, dao)
                                    val bench = runner.runCpuVsXnnpackBenchmark(target, folderName = selectedTestFolder)
                                    devBenchmark = bench
                                    val existing = devReport ?: runner.runCoreChecks(target)
                                    devReport = existing.copy(benchmark = bench)
                                    isRunningBenchmark = false
                                    refreshTick++
                                }
                            },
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
                            enabled = active != null && indexProgress.phase != AiIndexJobPhase.RUNNING,
                            onClick = {
                                active?.let {
                                    triggerManualIndexing(it, maxImages = 100, folderName = selectedTestFolder)
                                }
                            },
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
                            onClick = {
                                runtime.unloadTextSession()
                                textLoadedFlag = runtime.isTextSessionLoaded()
                                onStatusMessage("Text model unloaded")
                            },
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
                            onClick = {
                                benchWithWinner.visionWinner?.let {
                                    onSetVisionBackend(it.backend)
                                    onSetVisionOptProfile(it.optProfile)
                                }
                                benchWithWinner.textWinner?.let {
                                    onSetTextBackend(it.backend)
                                    onSetTextOptProfile(it.optProfile)
                                }
                                onStatusMessage("Applied fastest valid vision & text configs")
                            },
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

                    if (active == null) {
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

            // Retrieval sanity test card
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Retrieval sanity test",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Searching: ${selectedTestFolder ?: "All indexed photos"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = retrievalQuery,
                            onValueChange = { retrievalQuery = it },
                            placeholder = { Text("e.g., food, receipt, sunset, car") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = installedVariant != null && retrievalQuery.isNotBlank() && !isSearchingRetrieval,
                            onClick = {
                                val target = installedVariant ?: return@Button
                                isSearchingRetrieval = true
                                retrievalError = null
                                scope.launch {
                                    runCatching {
                                        val runner = DevVerificationRunner(context, pluginManager, runtime, dao)
                                        runner.semanticSearch(
                                            variant = target,
                                            query = retrievalQuery.trim(),
                                            backend = textBackend,
                                            optProfile = textOpt,
                                            topK = 5,
                                            folderName = selectedTestFolder
                                        )
                                    }.onSuccess { hits ->
                                        retrievalHits = hits
                                        textLoadedFlag = runtime.isTextSessionLoaded()
                                    }.onFailure { err ->
                                        retrievalError = err.message ?: err.javaClass.simpleName
                                    }
                                    isSearchingRetrieval = false
                                }
                            }
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    retrievalError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    if (retrievalHits.size >= 2) {
                        val gap = retrievalHits[0].score - retrievalHits[1].score
                        Text(
                            text = "Top-1 vs Top-2 gap: ${String.format(Locale.US, "+%.4f", gap)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (retrievalHits.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            retrievalHits.forEach { hit ->
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AsyncImage(
                                        model = File(hit.media.filePath),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.3f", hit.score),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = File(hit.media.filePath).name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (failuresList.isNotEmpty()) {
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
                            TextButton(onClick = {
                                val target = installedVariant ?: return@TextButton
                                scope.launch(Dispatchers.IO) {
                                    dao.clearFailuresForModel(target.modelId)
                                    refreshTick++
                                }
                            }) {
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
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    // Post-download indexing choice dialog (both Stable & Dev)
    showPostDownloadChoice?.let { variant ->
        AlertDialog(
            onDismissRequest = { showPostDownloadChoice = null },
            title = { Text("${variant.variantLabel} ready") },
            text = {
                Text(
                    "Choose when to index your photos for offline search:\n\n" +
                        "• Idle & charging (recommended): runs automatically while charging, idle, battery above 60%, and under 38°C.\n" +
                        "• Index now: starts immediately (phone may warm up or pause at 41°C)."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showPostDownloadChoice = null
                    triggerIdleScheduling(variant)
                }) {
                    Text("Idle & charging")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPostDownloadChoice = null
                    showManualHeatWarning = variant
                }) {
                    Text("Index now")
                }
            }
        )
    }

    // Manual "Index now" heat warning dialog
    showManualHeatWarning?.let { variant ->
        AlertDialog(
            onDismissRequest = { showManualHeatWarning = null },
            icon = { Icon(Icons.Default.Thermostat, contentDescription = null) },
            title = { Text("Index photos now?") },
            text = {
                Text(
                    "Running photo indexing right now may warm up your phone and use extra battery. " +
                        "If battery temperature reaches 41°C, indexing will pause automatically and save progress."
                )
            },
            confirmButton = {
                Button(onClick = {
                    showManualHeatWarning = null
                    triggerManualIndexing(variant)
                }) {
                    Text("Start indexing")
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualHeatWarning = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Switch variant warning (S0 <-> S2 incompatible vector spaces)
    pendingSwitchVariant?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingSwitchVariant = null },
            title = { Text("Switch to ${target.variantLabel}?") },
            text = {
                Text(
                    "Only one MobileCLIP2 variant can be active at a time because S0 and S2 embeddings are incompatible. " +
                        "Switching removes the previous variant (${StorageProfiler.formatBytes(diskBytes)}) and clears its cached embeddings so your library can be re-indexed."
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingSwitchVariant = null
                    startDownload(target)
                }) {
                    Text("Switch & download")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingSwitchVariant = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Uninstall confirmation dialog
    confirmUninstallVariant?.let { variant ->
        AlertDialog(
            onDismissRequest = { confirmUninstallVariant = null },
            title = { Text("Uninstall ${variant.variantLabel}?") },
            text = {
                Text(
                    "This deletes the downloaded model files (${StorageProfiler.formatBytes(diskBytes)}) and removes its cached embeddings."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        confirmUninstallVariant = null
                        scope.launch {
                            AiIndexingWorker.cancelAll(context)
                            runtime.unloadTextSession()
                            val freed = pluginManager.uninstallVariant(variant)
                            withContext(Dispatchers.IO) {
                                dao.deleteEmbeddingsForModel(variant.modelId)
                                dao.clearFailuresForModel(variant.modelId)
                            }
                            crashGuard.reset()
                            onSetActiveModel(null)
                            devReport = null
                            devBenchmark = null
                            retrievalHits = emptyList()
                            refreshTick++
                            onStatusMessage("Uninstalled — freed ${StorageProfiler.formatBytes(freed)}")
                        }
                    }
                ) {
                    Text("Uninstall")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstallVariant = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (BuildConfig.IS_DEV_BUILD && showTestAlbumPicker) {
        AlbumPickerSheet(
            title = "Choose test album",
            destinations = availableFolders,
            onSelectAlbum = { folder ->
                selectedTestFolder = folder
                showTestAlbumPicker = false
            },
            onDismiss = { showTestAlbumPicker = false },
            allowCreate = false
        )
    }
}
