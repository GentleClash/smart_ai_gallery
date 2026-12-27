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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.IndexingFailureEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
                if (err !is CancellationException) {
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
        val scopeLabel = if (!folderName.isNullOrBlank()) " in '$folderName'" else ""
        onStatusMessage(
            if (maxImages < Int.MAX_VALUE) "Queued up to $maxImages-photo indexing run$scopeLabel"
            else "Started photo indexing$scopeLabel"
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
            ModelVariantCard(
                variant = variant,
                isInstalled = installedVariant?.modelId == variant.modelId,
                hasOtherInstalled = installedVariant != null,
                isRecommended = recommended.modelId == variant.modelId,
                isDownloadingThis = downloadProgress?.modelId == variant.modelId,
                anyDownloading = downloadProgress != null,
                partialBytes = variantDiskBytes[variant.modelId] ?: 0L,
                isIndexingRunning = indexProgress.phase == AiIndexJobPhase.RUNNING,
                onDownloadClick = {
                    if (installedVariant != null) {
                        pendingSwitchVariant = variant
                    } else {
                        startDownload(variant)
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
                onUninstallClick = { confirmUninstallVariant = variant }
            )
        }

        // Indexing status card (shown once a model is installed)
        installedVariant?.let { active ->
            IndexingControlPanel(
                activeVariant = active,
                embeddedCount = embeddedCount,
                totalPublicImages = totalPublicImages,
                diskBytes = diskBytes,
                thermal = thermal,
                failureCount = failureCount,
                indexProgress = indexProgress,
                crashStatus = crashStatus,
                onStopManual = { AiIndexingWorker.cancelManualOnly(context) },
                onResetCrashGuard = {
                    crashGuard.reset()
                    crashStatus = crashGuard.getStatus()
                    onStatusMessage("Crash guard reset")
                }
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
                activeVariant = installedVariant,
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
                hasInstalledVariant = installedVariant != null,
                selectedTestFolder = selectedTestFolder,
                query = retrievalQuery,
                isSearching = isSearchingRetrieval,
                hits = retrievalHits,
                error = retrievalError,
                onQueryChange = { retrievalQuery = it },
                onSearchClick = {
                    val target = installedVariant ?: return@SemanticSearchTestSection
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

            OcrDevVerificationSection(
                dao = dao,
                selectedTestFolder = selectedTestFolder,
                onStatusMessage = onStatusMessage
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }

    AiModelsDialogs(
        diskBytes = diskBytes,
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
            startDownload(target)
        },
        onDismissUninstall = { confirmUninstallVariant = null },
        onConfirmUninstall = { variant ->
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
        },
        onSelectTestAlbum = { folder ->
            selectedTestFolder = folder
            showTestAlbumPicker = false
        },
        onDismissTestAlbumPicker = { showTestAlbumPicker = false }
    )
}
