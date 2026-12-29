package com.smartgallery.ui.ai

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.core.ai.AiIndexJobPhase
import com.smartgallery.core.ai.AiIndexingStateHolder
import com.smartgallery.core.ai.AiIndexingWorker
import com.smartgallery.core.ai.AiPluginRegistry
import com.smartgallery.core.ai.BackendBenchmarkResult
import com.smartgallery.core.ai.DevVerificationReport
import com.smartgallery.core.ai.DevVerificationRunner
import com.smartgallery.core.ai.OcrModelConfig
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.core.ai.PluginDownloadProgress
import com.smartgallery.core.ai.PluginVariant
import com.smartgallery.core.ai.SemanticSearchHit
import com.smartgallery.core.ai.ThermalMonitor
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.IndexingFailureEntity
import com.smartgallery.ui.components.AlbumPickerSheet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun AiModelsScreen(
    activeModelId: String?,
    scheduleMode: String = "IDLE_CHARGING",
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
    var installedClipVariant by remember { mutableStateOf<PluginVariant?>(null) }
    var installedOcrVariant by remember { mutableStateOf<PluginVariant?>(null) }
    var embeddedCount by remember { mutableIntStateOf(0) }
    var ocrIndexedCount by remember { mutableIntStateOf(0) }
    var totalPublicImages by remember { mutableIntStateOf(0) }
    var failureCount by remember { mutableIntStateOf(0) }
    var ocrFailureCount by remember { mutableIntStateOf(0) }
    var failuresList by remember { mutableStateOf<List<IndexingFailureEntity>>(emptyList()) }
    var clipDiskBytes by remember { mutableStateOf(0L) }
    var ocrDiskBytes by remember { mutableStateOf(0L) }
    var variantDiskBytes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var thermal by remember { mutableStateOf(ThermalMonitor.readSnapshot(context)) }
    var crashStatus by remember { mutableStateOf(crashGuard.getStatus()) }

    var pendingSwitchVariant by remember { mutableStateOf<PluginVariant?>(null) }
    var showPostDownloadChoice by remember { mutableStateOf<PluginVariant?>(null) }
    var showManualHeatWarning by remember { mutableStateOf<PluginVariant?>(null) }
    var showManualHeatWarningAll by remember { mutableStateOf(false) }
    var confirmUninstallVariant by remember { mutableStateOf<PluginVariant?>(null) }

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

    LaunchedEffect(
        refreshTick,
        indexProgress.phase,
        indexProgress.totalIndexedForModel,
        indexProgress.modelProgressMap,
        activeModelId,
        ignoredFolders
    ) {
        withContext(Dispatchers.IO) {
            val ignoredList = ignoredFolders.toList()
            val clipInstalled = pluginManager.getInstalledVariantForPlugin(AiPluginRegistry.MOBILECLIP2_PLUGIN_ID)
            val ocrInstalled = pluginManager.getInstalledVariantForPlugin(AiPluginRegistry.PPOCRV6_PLUGIN_ID)
            installedClipVariant = clipInstalled
            installedOcrVariant = ocrInstalled
            val allVariants = AiPluginRegistry.ALL_PLUGINS.flatMap { it.variants }
            val sizes = allVariants.associate { v -> v.modelId to pluginManager.getVariantDiskBytes(v) }
            variantDiskBytes = sizes
            clipDiskBytes = clipInstalled?.let { sizes[it.modelId] } ?: 0L
            ocrDiskBytes = ocrInstalled?.let { sizes[it.modelId] } ?: 0L
            totalPublicImages = if (ignoredList.isEmpty()) {
                dao.getPublicImageCount()
            } else {
                dao.getPublicImageCountExcluding(ignoredList)
            }
            if (clipInstalled != null) {
                embeddedCount = if (ignoredList.isEmpty()) {
                    dao.getEmbeddedCountForModel(clipInstalled.modelId)
                } else {
                    dao.getEmbeddedCountForModelExcluding(clipInstalled.modelId, ignoredList)
                }
                failureCount = dao.getFailureCountForModel(clipInstalled.modelId)
                if (BuildConfig.IS_DEV_BUILD) {
                    failuresList = dao.getFailuresForModel(clipInstalled.modelId)
                }
            } else {
                embeddedCount = 0
                failureCount = 0
                failuresList = emptyList()
            }
            if (ocrInstalled != null) {
                ocrIndexedCount = if (ignoredList.isEmpty()) {
                    dao.getOcrCountForModel(ocrInstalled.modelId)
                } else {
                    dao.getOcrCountForModelExcluding(ocrInstalled.modelId, ignoredList)
                }
                ocrFailureCount = dao.getFailureCountForModel(ocrInstalled.modelId)
            } else {
                ocrIndexedCount = 0
                ocrFailureCount = 0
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

    fun startClipDownload(target: PluginVariant) {
        scope.launch {
            AiIndexingWorker.cancelAll(context)
            val prevId = installedClipVariant?.modelId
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
                if (err !is CancellationException) {
                    onStatusMessage("Download failed: ${err.message ?: "network error"}")
                } else {
                    onStatusMessage("Download cancelled")
                }
            }
        }
    }

    fun startOcrDownload(target: PluginVariant) {
        scope.launch {
            AiIndexingWorker.cancelManualOnly(context)
            val res = pluginManager.downloadVariant(target)
            res.onSuccess {
                withContext(Dispatchers.IO) {
                    val pluginDir = java.io.File(pluginManager.pluginsRootDir, target.pluginId)
                    val oldDirs = pluginDir.listFiles()?.filter { it.isDirectory && it.name != target.modelId }.orEmpty()
                    if (oldDirs.isNotEmpty()) {
                        oldDirs.forEach { oldDir ->
                            dao.deleteOcrForModel(oldDir.name)
                            oldDir.deleteRecursively()
                        }
                        dao.clearIndexStatusBit(target.indexBitmaskFlag)
                    }
                }
                refreshTick++
                showPostDownloadChoice = target
                onStatusMessage("OCR model pack downloaded and verified")
            }.onFailure { err ->
                refreshTick++
                if (err !is CancellationException) {
                    onStatusMessage("Download failed: ${err.message ?: "network error"}")
                } else {
                    onStatusMessage("Download cancelled")
                }
            }
        }
    }

    fun triggerManualIndexing(target: PluginVariant?, maxImages: Int = Int.MAX_VALUE, folderName: String? = null) {
        if (indexProgress.phase == AiIndexJobPhase.RUNNING) {
            onStatusMessage("Indexing is already running")
            return
        }
        val snap = ThermalMonitor.readSnapshot(context)
        thermal = snap
        if (ThermalMonitor.isTooHotForManualStart(snap)) {
            onStatusMessage("Phone is too hot (${String.format(Locale.US, "%.1f°C", snap.tempC)}). Wait until it cools below 38°C.")
            return
        }
        onSetScheduleMode("MANUAL")
        AiIndexingWorker.enqueueManualIndexing(context, target?.modelId, maxImages, folderName)
        val scopeLabel = if (!folderName.isNullOrBlank()) " in '$folderName'" else ""
        onStatusMessage(
            when {
                maxImages < Int.MAX_VALUE -> "Queued up to $maxImages-photo indexing run$scopeLabel"
                target == null -> "Started indexing for installed plugins$scopeLabel"
                else -> "Started photo indexing$scopeLabel"
            }
        )
    }

    fun triggerIdleScheduling(target: PluginVariant?) {
        onSetScheduleMode("IDLE_CHARGING")
        AiIndexingWorker.scheduleIdleIndexing(context, target?.modelId)
        onStatusMessage("Scheduled to index when idle, charging, >60%, and under 38°C")
    }

    val clipPlugin = AiPluginRegistry.MOBILECLIP2_PLUGIN
    val ocrPlugin = AiPluginRegistry.PPOCRV6_PLUGIN

    // =========================================================================
    // Collapsed Plugin Landing List (with lifted multi-model indexing card)
    // =========================================================================
    if (expandedPluginId == null) {
        val indexingRows = buildList {
            installedClipVariant?.let { v ->
                add(
                    ModelIndexingRowStatus(
                        modelId = v.modelId,
                        label = "Smart Search (${v.variantLabel.substringBefore(" ")})",
                        indexedCount = maxOf(embeddedCount, indexProgress.modelProgressMap[v.modelId] ?: 0),
                        failureCount = failureCount,
                        isActiveNow = indexProgress.modelId == v.modelId
                    )
                )
            }
            installedOcrVariant?.let { v ->
                add(
                    ModelIndexingRowStatus(
                        modelId = v.modelId,
                        label = "Text Recognition (OCR)",
                        indexedCount = maxOf(ocrIndexedCount, indexProgress.modelProgressMap[v.modelId] ?: 0),
                        failureCount = ocrFailureCount,
                        isActiveNow = indexProgress.modelId == v.modelId
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (indexingRows.isNotEmpty()) {
                IndexingControlPanel(
                    rows = indexingRows,
                    totalPublicImages = totalPublicImages,
                    totalDiskBytes = clipDiskBytes + ocrDiskBytes,
                    thermal = thermal,
                    indexProgress = indexProgress,
                    scheduleMode = scheduleMode,
                    crashStatus = crashStatus,
                    onIndexAllNow = { showManualHeatWarningAll = true },
                    onScheduleAllIdle = { triggerIdleScheduling(null) },
                    onStopManual = { AiIndexingWorker.cancelManualOnly(context) },
                    onResetCrashGuard = {
                        crashGuard.reset()
                        crashStatus = crashGuard.getStatus()
                        onStatusMessage("Crash guard reset")
                    }
                )
            }

            PluginSummaryCard(
                icon = Icons.Default.AutoAwesome,
                title = if (BuildConfig.IS_DEV_BUILD) "Smart Search using AI (DEV)" else "Smart Search using AI",
                subtitle = clipPlugin.summary,
                statusText = installedClipVariant?.let {
                    "${it.variantLabel} • $embeddedCount / $totalPublicImages indexed"
                } ?: "Not downloaded • Tap to choose a model",
                isActive = installedClipVariant != null,
                onClick = { onExpandPlugin(clipPlugin.pluginId) }
            )

            PluginSummaryCard(
                icon = Icons.Default.DocumentScanner,
                title = if (BuildConfig.IS_DEV_BUILD) "Text Recognition — OCR (DEV)" else "Text Recognition (OCR)",
                subtitle = ocrPlugin.summary,
                statusText = installedOcrVariant?.let {
                    "$ocrIndexedCount / $totalPublicImages indexed • ${StorageProfiler.formatBytes(ocrDiskBytes)}"
                } ?: "Not downloaded • ~16 MB FP32 • Tap to manage",
                isActive = installedOcrVariant != null,
                onClick = { onExpandPlugin(ocrPlugin.pluginId) }
            )
        }

        AiModelsDialogs(
            diskBytes = clipDiskBytes + ocrDiskBytes,
            postDownloadChoice = null,
            manualHeatWarning = null,
            manualHeatWarningAll = showManualHeatWarningAll,
            pendingSwitchVariant = null,
            confirmUninstallVariant = null,
            showTestAlbumPicker = false,
            availableFolders = availableFolders,
            onDismissPostDownload = {},
            onChooseIdleScheduling = {},
            onChooseManualFromPostDownload = {},
            onDismissHeatWarning = { showManualHeatWarningAll = false },
            onConfirmManualIndexing = {
                showManualHeatWarningAll = false
                triggerManualIndexing(null)
            },
            onDismissSwitchVariant = {},
            onConfirmSwitchVariant = {},
            onDismissUninstall = {},
            onConfirmUninstall = {},
            onSelectTestAlbum = {},
            onDismissTestAlbumPicker = {}
        )
        return
    }

    // =========================================================================
    // Expanded OCR Plugin Page
    // =========================================================================
    if (expandedPluginId == ocrPlugin.pluginId) {
        val ocrVariant = AiPluginRegistry.PPOCR_EN_FAST
        val ocrConfig = ocrVariant.requireOcrConfig()
        val isOcrInstalled = installedOcrVariant?.modelId == ocrVariant.modelId
        val ocrProgress = downloadProgress?.takeIf { it.modelId == ocrVariant.modelId }
        val anyDownloading = downloadProgress != null
        val ocrPartialBytes = variantDiskBytes[ocrVariant.modelId] ?: 0L

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                            imageVector = Icons.Default.DocumentScanner,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ocrPlugin.displayName + if (BuildConfig.IS_DEV_BUILD) " (DEV)" else "",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = ocrConfig.scriptCoverage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = "Runs completely offline on your device (~16 MB FP32 across tiny detection, text-line orientation, and mobile English recognition models). Device RAM: ${String.format(Locale.US, "%.1f GB", totalRamGb)}.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "License: ${ocrPlugin.licenseName} (PaddlePaddle) • 3 official ONNX repos",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            ocrProgress?.let { dp ->
                DownloadProgressBanner(
                    dp = dp,
                    onCancel = { pluginManager.requestCancelDownload() }
                )
            }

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
                                text = ocrVariant.variantLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${StorageProfiler.formatBytes(ocrVariant.totalBytes)} • ${ocrConfig.scriptCoverage}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isOcrInstalled) {
                            Text(
                                text = "Installed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Text(
                        text = ocrVariant.shortDescription,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isOcrInstalled) {
                            Button(
                                enabled = !anyDownloading,
                                onClick = { startOcrDownload(ocrVariant) }
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (ocrProgress != null) "Downloading..." else "Download")
                            }
                            if (ocrPartialBytes > 0L && !anyDownloading) {
                                OutlinedButton(onClick = {
                                    scope.launch {
                                        val freed = pluginManager.uninstallVariant(ocrVariant, dao)
                                        refreshTick++
                                        onStatusMessage("Cleared partial files (${StorageProfiler.formatBytes(freed)})")
                                    }
                                }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Clear ${StorageProfiler.formatBytes(ocrPartialBytes)}", maxLines = 1)
                                }
                            }
                        } else {
                            if (indexProgress.phase == AiIndexJobPhase.RUNNING) {
                                OutlinedButton(onClick = { AiIndexingWorker.cancelManualOnly(context) }) {
                                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Stop indexing")
                                }
                            } else {
                                FilledTonalButton(onClick = { showManualHeatWarning = ocrVariant }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Index now")
                                }
                            }
                            if (scheduleMode == "IDLE_CHARGING") {
                                OutlinedButton(onClick = { triggerIdleScheduling(ocrVariant) }) {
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
                                OutlinedButton(onClick = { triggerIdleScheduling(ocrVariant) }) {
                                    Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Idle schedule")
                                }
                            }
                            TextButton(
                                onClick = { confirmUninstallVariant = ocrVariant },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            if (BuildConfig.IS_DEV_BUILD) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                OcrDevVerificationSection(
                    variant = ocrVariant,
                    isInstalled = isOcrInstalled,
                    pluginManager = pluginManager,
                    dao = dao,
                    availableFolders = availableFolders,
                    selectedTestFolder = selectedTestFolder,
                    onOpenTestAlbumPicker = { showTestAlbumPicker = true },
                    onClearTestFolder = { selectedTestFolder = null }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        AiModelsDialogs(
            diskBytes = ocrDiskBytes,
            postDownloadChoice = showPostDownloadChoice?.takeIf { it.modelId == ocrVariant.modelId },
            manualHeatWarning = showManualHeatWarning?.takeIf { it.modelId == ocrVariant.modelId },
            pendingSwitchVariant = null,
            confirmUninstallVariant = confirmUninstallVariant,
            showTestAlbumPicker = showTestAlbumPicker,
            availableFolders = availableFolders,
            onDismissPostDownload = { showPostDownloadChoice = null },
            onChooseIdleScheduling = { variant ->
                showPostDownloadChoice = null
                triggerIdleScheduling(variant)
            },
            onChooseManualFromPostDownload = { variant ->
                showPostDownloadChoice = null
                showManualHeatWarning = variant
            },
            onDismissHeatWarning = { showManualHeatWarning = null },
            onConfirmManualIndexing = { variant ->
                showManualHeatWarning = null
                triggerManualIndexing(variant)
            },
            onDismissSwitchVariant = {},
            onConfirmSwitchVariant = {},
            onDismissUninstall = { confirmUninstallVariant = null },
            onConfirmUninstall = { variant ->
                confirmUninstallVariant = null
                scope.launch {
                    AiIndexingWorker.cancelManualOnly(context)
                    val freed = pluginManager.uninstallVariant(variant, dao)
                    refreshTick++
                    onStatusMessage("Uninstalled OCR — freed ${StorageProfiler.formatBytes(freed)}")
                }
            },
            onSelectTestAlbum = { folder ->
                selectedTestFolder = folder
                showTestAlbumPicker = false
            },
            onDismissTestAlbumPicker = { showTestAlbumPicker = false }
        )
        return
    }

    // =========================================================================
    // Expanded MobileCLIP2 Plugin Page
    // =========================================================================
    val clipProgress = downloadProgress?.takeIf { dp ->
        clipPlugin.variants.any { it.modelId == dp.modelId }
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
                            text = clipPlugin.displayName + if (BuildConfig.IS_DEV_BUILD) " (DEV)" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = clipPlugin.summary,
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
                        "License: ${clipPlugin.licenseName} (Apple Sample Code License) • Pinned tag ${clipPlugin.pinnedRevision}"
                    } else {
                        "License: ${clipPlugin.licenseName} (Apple Sample Code License)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        clipProgress?.let { dp ->
            DownloadProgressBanner(
                dp = dp,
                onCancel = { pluginManager.requestCancelDownload() }
            )
        }

        // Variant picker cards (S0 vs S2)
        Text(
            text = "Variants (choose one)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        clipPlugin.variants.forEach { variant ->
            ModelVariantCard(
                variant = variant,
                isInstalled = installedClipVariant?.modelId == variant.modelId,
                hasOtherInstalled = installedClipVariant != null,
                isRecommended = recommended.modelId == variant.modelId,
                isDownloadingThis = downloadProgress?.modelId == variant.modelId,
                anyDownloading = downloadProgress != null,
                partialBytes = variantDiskBytes[variant.modelId] ?: 0L,
                isIndexingRunning = indexProgress.phase == AiIndexJobPhase.RUNNING,
                scheduleMode = scheduleMode,
                onDownloadClick = {
                    if (installedClipVariant != null) {
                        pendingSwitchVariant = variant
                    } else {
                        startClipDownload(variant)
                    }
                },
                onClearPartialClick = {
                    scope.launch {
                        val freed = pluginManager.uninstallVariant(variant)
                        refreshTick++
                        onStatusMessage("Cleared partial files (${StorageProfiler.formatBytes(freed)})")
                    }
                },
                onIndexNowClick = { showManualHeatWarning = variant },
                onIdleScheduleClick = { triggerIdleScheduling(variant) },
                onStopClick = { AiIndexingWorker.cancelManualOnly(context) },
                onUninstallClick = { confirmUninstallVariant = variant }
            )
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

            BackendBenchmarkSection(
                activeVariant = installedClipVariant,
                visionBackend = visionBackend,
                textBackend = textBackend,
                visionOpt = visionOpt,
                textOpt = textOpt,
                availableFolders = availableFolders,
                selectedTestFolder = selectedTestFolder,
                isRunningDevChecks = isRunningDevChecks,
                isRunningBenchmark = isRunningBenchmark,
                indexProgress = indexProgress,
                textLoadedFlag = textLoadedFlag,
                crashStatus = crashStatus,
                devBenchmark = devBenchmark,
                devReport = devReport,
                failuresList = failuresList,
                onSetVisionBackend = onSetVisionBackend,
                onSetTextBackend = onSetTextBackend,
                onSetVisionOptProfile = onSetVisionOptProfile,
                onSetTextOptProfile = onSetTextOptProfile,
                onOpenTestAlbumPicker = { showTestAlbumPicker = true },
                onClearTestFolder = { selectedTestFolder = null },
                onRunCoreChecks = { target ->
                    isRunningDevChecks = true
                    scope.launch {
                        val runner = DevVerificationRunner(context, pluginManager, runtime, dao)
                        val report = runner.runCoreChecks(target)
                        devReport = report.copy(benchmark = devBenchmark)
                        isRunningDevChecks = false
                        refreshTick++
                    }
                },
                onRunBenchmarkMatrix = { target ->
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
                onRunBatch100 = { target ->
                    triggerManualIndexing(target, maxImages = 100, folderName = selectedTestFolder)
                },
                onUnloadText = {
                    runtime.unloadTextSession()
                    textLoadedFlag = runtime.isTextSessionLoaded()
                    onStatusMessage("Text model unloaded")
                },
                onApplyWinners = { benchWithWinner ->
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
                onClearFailures = { target ->
                    scope.launch(Dispatchers.IO) {
                        dao.clearFailuresForModel(target.modelId)
                        refreshTick++
                    }
                }
            )

            SemanticSearchTestSection(
                hasInstalledVariant = installedClipVariant != null,
                selectedTestFolder = selectedTestFolder,
                query = retrievalQuery,
                isSearching = isSearchingRetrieval,
                hits = retrievalHits,
                error = retrievalError,
                onQueryChange = { retrievalQuery = it },
                onSearchClick = {
                    val target = installedClipVariant ?: return@SemanticSearchTestSection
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
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    AiModelsDialogs(
        diskBytes = clipDiskBytes,
        postDownloadChoice = showPostDownloadChoice,
        manualHeatWarning = showManualHeatWarning,
        pendingSwitchVariant = pendingSwitchVariant,
        confirmUninstallVariant = confirmUninstallVariant,
        showTestAlbumPicker = showTestAlbumPicker,
        availableFolders = availableFolders,
        onDismissPostDownload = { showPostDownloadChoice = null },
        onChooseIdleScheduling = { variant ->
            showPostDownloadChoice = null
            triggerIdleScheduling(variant)
        },
        onChooseManualFromPostDownload = { variant ->
            showPostDownloadChoice = null
            showManualHeatWarning = variant
        },
        onDismissHeatWarning = { showManualHeatWarning = null },
        onConfirmManualIndexing = { variant ->
            showManualHeatWarning = null
            triggerManualIndexing(variant)
        },
        onDismissSwitchVariant = { pendingSwitchVariant = null },
        onConfirmSwitchVariant = { target ->
            pendingSwitchVariant = null
            startClipDownload(target)
        },
        onDismissUninstall = { confirmUninstallVariant = null },
        onConfirmUninstall = { variant ->
            confirmUninstallVariant = null
            scope.launch {
                val freed = if (variant.config is OcrModelConfig) {
                    pluginManager.uninstallVariant(variant, dao)
                } else {
                    AiIndexingWorker.cancelAll(context)
                    runtime.unloadTextSession()
                    val bytes = pluginManager.uninstallVariant(variant)
                    withContext(Dispatchers.IO) {
                        dao.deleteEmbeddingsForModel(variant.modelId)
                        dao.clearFailuresForModel(variant.modelId)
                    }
                    crashGuard.reset()
                    onSetActiveModel(null)
                    devReport = null
                    devBenchmark = null
                    retrievalHits = emptyList()
                    bytes
                }
                refreshTick++
                onStatusMessage("Uninstalled — freed ${StorageProfiler.formatBytes(freed)}")
            }
        },
        onSelectTestAlbum = { folder ->
            selectedTestFolder = folder
            showTestAlbumPicker = false
        },
        onDismissTestAlbumPicker = { showTestAlbumPicker = false }
    )
}

@Composable
private fun PluginSummaryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    statusText: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isActive) MaterialTheme.colorScheme.primary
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

@Composable
private fun DownloadProgressBanner(
    dp: PluginDownloadProgress,
    onCancel: () -> Unit
) {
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
                TextButton(onClick = onCancel) {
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
