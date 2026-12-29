package com.smartgallery.core.ai

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.dao.MediaForIndexingRow
import com.smartgallery.data.local.entity.MediaEmbeddingEntity
import com.smartgallery.data.local.entity.MediaOcrEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class AiIndexJobPhase {
    IDLE,
    RUNNING,
    PAUSED_TOO_HOT,
    PAUSED_BATTERY_OR_CHARGER,
    STOPPED_OOM_OR_ERROR,
    COMPLETED
}

data class AiIndexingProgressState(
    val phase: AiIndexJobPhase = AiIndexJobPhase.IDLE,
    val modelId: String? = null,
    val activeModelLabel: String? = null,
    val processedInRun: Int = 0,
    val totalIndexedForModel: Int = 0,
    val totalPublicImages: Int = 0,
    val skippedCount: Int = 0,
    val imagesPerSec: Float = 0f,
    val avgDecodeMs: Float = 0f,
    val avgInferMs: Float = 0f,
    val batteryTempC: Float = 0f,
    val nativeHeapMb: Float = 0f,
    val peakNativeHeapMb: Float = 0f,
    val lastBackendUsed: String? = null,
    val lastOptProfileUsed: String? = null,
    val message: String? = null,
    val isManualRun: Boolean = false,
    val isMicroBatch: Boolean = false,
    val modelProgressMap: Map<String, Int> = emptyMap()
)

object AiIndexingStateHolder {
    private val _state = MutableStateFlow(AiIndexingProgressState())
    val state: StateFlow<AiIndexingProgressState> = _state.asStateFlow()

    internal fun update(transform: (AiIndexingProgressState) -> AiIndexingProgressState) {
        _state.update(transform)
    }

    internal fun set(next: AiIndexingProgressState) {
        _state.value = next
    }
}

/**
 * WorkManager batch indexer executing installed AI plugins (MobileCLIP2, PP-OCRv6 Small)
 * strictly sequentially (**model-outer, images-inner**) via [BatchIndexingPipeline].
 *
 * Guarantees CLIP and OCR native sessions never overlap in RAM, respects the 38°C/41°C thermal
 * hysteresis and battery gates, and persists progress every 32 items with a 2-strike crash guard.
 */
class AiIndexingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val isManual = inputData.getBoolean(KEY_MANUAL_RUN, false)
        val isMicroBatch = inputData.getBoolean(KEY_MICRO_BATCH, false)
        val maxImages = inputData.getInt(KEY_MAX_IMAGES, Int.MAX_VALUE)
        val requestedModelId = inputData.getString(KEY_MODEL_ID)?.takeIf { it.isNotBlank() }
        val targetFolderName = inputData.getString(KEY_FOLDER_NAME)?.takeIf { it.isNotBlank() }
        val rawTargetHashes = inputData.getStringArray(KEY_TARGET_HASHES)
            ?.filter { it.isNotBlank() }
            ?.distinct()
            .orEmpty()

        // Prevent two WorkManager jobs from ever loading ONNX sessions concurrently
        if (!runMutex.tryLock()) {
            return if (isManual || isMicroBatch) Result.success() else Result.retry()
        }

        try {
            // Never load Vision/OCR while Search is active (and avoid draining pending auto-delta hashes)
            if (isSearchActive.get()) {
                return if (isManual) Result.success() else Result.retry()
            }

            val targetHashes = if (isMicroBatch) {
                drainPendingAutoDeltaHashes(applicationContext, rawTargetHashes)
            } else {
                rawTargetHashes
            }
            // Safety guard: auto-delta micro-batches must never fall back to scanning the old backlog
            if (isMicroBatch && targetHashes.isEmpty()) {
                return Result.success()
            }

            if (isManual) {
                activeManualRun = ManualRunParams(
                    modelId = requestedModelId,
                    maxImages = maxImages,
                    folderName = targetFolderName,
                    targetHashes = rawTargetHashes.takeIf { it.isNotEmpty() }
                )
            }

            // Release any leftover cached Text session before opening Vision or OCR
            (applicationContext as? SmartGalleryApplication)?.mobileClipRuntime?.unloadTextSession()

            val prefs = AppPreferences(applicationContext)
            val settings = prefs.settings.first()
            val pluginManager = ModelPluginManager(applicationContext)
            val variantsToRun = resolveVariantsToRun(pluginManager, requestedModelId, settings.activeAiModelId)
            if (variantsToRun.isEmpty()) return Result.success()

            val dao = SmartGalleryDatabase.getInstance(applicationContext).galleryDao()
            val crashGuard = InferenceCrashGuard(applicationContext)
            val ignoredFolders = settings.ignoredFolders.toList()
            val totalPublic = if (ignoredFolders.isEmpty()) {
                dao.getPublicImageCount()
            } else {
                dao.getPublicImageCountExcluding(ignoredFolders)
            }

            // Compute initial per-model indexed counts for the lifted progress card
            val progressMap = LinkedHashMap<String, Int>(variantsToRun.size)
            for (v in variantsToRun) {
                progressMap[v.modelId] = countIndexedForVariant(dao, v, ignoredFolders)
            }

            // Recover any mid-inference process kill recorded during the prior run
            var recoveredMsg: String? = null
            for (v in variantsToRun) {
                val msg = crashGuard.recoverFromPreviousCrash(dao, v.modelId)
                if (msg != null) recoveredMsg = msg
            }

            val initialThermal = ThermalMonitor.readSnapshot(applicationContext)
            val initialGateFailure = evaluateInitialGate(
                snapshot = initialThermal,
                isManual = isManual,
                isMicroBatch = isMicroBatch
            )
            if (initialGateFailure != null) {
                val firstVariant = variantsToRun.first()
                val (phase, msg, shouldRetry) = initialGateFailure
                if (isManual) {
                    AiIndexingStateHolder.set(
                        AiIndexingProgressState(
                            phase = phase,
                            modelId = firstVariant.modelId,
                            activeModelLabel = firstVariant.variantLabel,
                            totalIndexedForModel = progressMap[firstVariant.modelId] ?: 0,
                            totalPublicImages = totalPublic,
                            skippedCount = dao.getFailureCountForModel(firstVariant.modelId),
                            batteryTempC = initialThermal.tempC,
                            message = msg,
                            isManualRun = true,
                            isMicroBatch = false,
                            modelProgressMap = progressMap.toMap()
                        )
                    )
                } else {
                    AiIndexingStateHolder.update {
                        it.copy(
                            phase = phase,
                            modelId = firstVariant.modelId,
                            activeModelLabel = firstVariant.variantLabel,
                            totalPublicImages = totalPublic,
                            batteryTempC = initialThermal.tempC,
                            message = msg,
                            isManualRun = false,
                            isMicroBatch = isMicroBatch,
                            modelProgressMap = progressMap.toMap()
                        )
                    }
                }
                return if (shouldRetry) Result.retry() else Result.success()
            }

            val runtime = MobileClipRuntime(pluginManager)
            var totalProcessedAllModels = 0
            var lastOutcome: BatchModelOutcome? = null

            val canContinueFn: (ThermalBatterySnapshot) -> Boolean = when {
                isManual -> { _ -> true }
                isMicroBatch -> { snap -> snap.batteryPercent >= ThermalMonitor.MIN_MICRO_BATCH_BATTERY_PCT }
                else -> { snap -> snap.isCharging && snap.batteryPercent > ThermalMonitor.MIN_BACKGROUND_BATTERY_PCT }
            }
            val pauseMsg = when {
                isMicroBatch -> "Paused quietly (battery below 30%)."
                else -> "Paused quietly (charger or battery condition changed)."
            }

            val runnableVariants = ArrayList<PluginVariant>(variantsToRun.size)
            for (v in variantsToRun) {
                if (crashGuard.isModelDisabled(v.modelId)) {
                    if (variantsToRun.size == 1) {
                        AiIndexingStateHolder.set(
                            AiIndexingProgressState(
                                phase = AiIndexJobPhase.STOPPED_OOM_OR_ERROR,
                                modelId = v.modelId,
                                activeModelLabel = v.variantLabel,
                                totalIndexedForModel = progressMap[v.modelId] ?: 0,
                                totalPublicImages = totalPublic,
                                skippedCount = dao.getFailureCountForModel(v.modelId),
                                message = recoveredMsg
                                    ?: "Stopped after repeated memory/crash events. Try a lighter variant or reset safety stop.",
                                isManualRun = isManual,
                                isMicroBatch = isMicroBatch,
                                modelProgressMap = progressMap.toMap()
                            )
                        )
                        return Result.failure()
                    }
                    continue
                }
                runnableVariants.add(v)
            }
            if (runnableVariants.isEmpty()) {
                return Result.failure()
            }

            for (variant in runnableVariants) {
                if (isStopped) break
                val startNs = System.nanoTime()
                val initialIndexed = progressMap[variant.modelId] ?: 0
                val initialSkipped = dao.getFailureCountForModel(variant.modelId)

                val outcome = when (variant.config) {
                    is ClipModelConfig -> runClipVariant(
                        variant = variant,
                        clip = variant.config,
                        runtime = runtime,
                        dao = dao,
                        crashGuard = crashGuard,
                        settingsVisionBackend = settings.aiVisionBackend,
                        settingsVisionOpt = settings.aiVisionOptProfile,
                        targetFolderName = targetFolderName,
                        targetHashes = targetHashes,
                        ignoredFoldersSet = settings.ignoredFolders,
                        ignoredFoldersList = ignoredFolders,
                        totalPublicImages = totalPublic,
                        initialIndexed = initialIndexed,
                        initialSkipped = initialSkipped,
                        isManual = isManual,
                        isMicroBatch = isMicroBatch,
                        maxImages = maxImages,
                        startNs = startNs,
                        canContinueCondition = canContinueFn,
                        pauseConditionMessage = pauseMsg,
                        baseProgressMap = progressMap.toMap()
                    )

                    is OcrModelConfig -> runOcrVariant(
                        variant = variant,
                        ocr = variant.config,
                        pluginManager = pluginManager,
                        dao = dao,
                        crashGuard = crashGuard,
                        targetFolderName = targetFolderName,
                        targetHashes = targetHashes,
                        ignoredFoldersSet = settings.ignoredFolders,
                        ignoredFoldersList = ignoredFolders,
                        totalPublicImages = totalPublic,
                        initialIndexed = initialIndexed,
                        initialSkipped = initialSkipped,
                        isManual = isManual,
                        isMicroBatch = isMicroBatch,
                        maxImages = maxImages,
                        startNs = startNs,
                        canContinueCondition = canContinueFn,
                        pauseConditionMessage = pauseMsg,
                        baseProgressMap = progressMap.toMap()
                    )
                }

                lastOutcome = outcome
                progressMap[variant.modelId] = outcome.totalIndexedForModel
                totalProcessedAllModels += outcome.processedInRun

                when (outcome.status) {
                    BatchRunStatus.PAUSED_TOO_HOT -> {
                        AiIndexingStateHolder.update {
                            it.copy(
                                phase = AiIndexJobPhase.PAUSED_TOO_HOT,
                                modelId = variant.modelId,
                                activeModelLabel = variant.variantLabel,
                                totalIndexedForModel = outcome.totalIndexedForModel,
                                totalPublicImages = totalPublic,
                                skippedCount = outcome.skippedCount,
                                batteryTempC = outcome.batteryTempC,
                                nativeHeapMb = outcome.nativeHeapMb,
                                peakNativeHeapMb = maxOf(it.peakNativeHeapMb, outcome.peakNativeHeapMb),
                                message = outcome.message,
                                isMicroBatch = isMicroBatch,
                                modelProgressMap = progressMap.toMap()
                            )
                        }
                        return if (isManual || isMicroBatch) Result.success() else Result.retry()
                    }

                    BatchRunStatus.PAUSED_BATTERY_OR_CHARGER -> {
                        AiIndexingStateHolder.update {
                            it.copy(
                                phase = AiIndexJobPhase.PAUSED_BATTERY_OR_CHARGER,
                                modelId = variant.modelId,
                                activeModelLabel = variant.variantLabel,
                                totalIndexedForModel = outcome.totalIndexedForModel,
                                totalPublicImages = totalPublic,
                                skippedCount = outcome.skippedCount,
                                batteryTempC = outcome.batteryTempC,
                                message = outcome.message,
                                isMicroBatch = isMicroBatch,
                                modelProgressMap = progressMap.toMap()
                            )
                        }
                        return if (isMicroBatch) Result.success() else Result.retry()
                    }

                    BatchRunStatus.STOPPED_OOM_OR_ERROR -> {
                        AiIndexingStateHolder.update {
                            it.copy(
                                phase = AiIndexJobPhase.STOPPED_OOM_OR_ERROR,
                                modelId = variant.modelId,
                                activeModelLabel = variant.variantLabel,
                                processedInRun = totalProcessedAllModels,
                                totalIndexedForModel = outcome.totalIndexedForModel,
                                totalPublicImages = totalPublic,
                                skippedCount = outcome.skippedCount,
                                message = outcome.message,
                                isMicroBatch = isMicroBatch,
                                modelProgressMap = progressMap.toMap()
                            )
                        }
                        return Result.failure()
                    }

                    BatchRunStatus.CANCELLED -> {
                        val interruptedBySearch = !isManual && isSearchActive.get()
                        AiIndexingStateHolder.update {
                            it.copy(
                                phase = AiIndexJobPhase.IDLE,
                                modelId = variant.modelId,
                                activeModelLabel = variant.variantLabel,
                                processedInRun = totalProcessedAllModels,
                                totalIndexedForModel = outcome.totalIndexedForModel,
                                totalPublicImages = totalPublic,
                                skippedCount = outcome.skippedCount,
                                message = if (interruptedBySearch) "Paused while searching." else outcome.message,
                                isMicroBatch = isMicroBatch,
                                modelProgressMap = progressMap.toMap()
                            )
                        }
                        return if (interruptedBySearch) Result.retry() else Result.success()
                    }

                    BatchRunStatus.COMPLETED -> {
                        // Proceed to next installed plugin only after previous session closed in finally
                    }
                }
            }

            val finalOutcome = lastOutcome
            val finalModel = runnableVariants.last()
            val finalSummary = if (runnableVariants.size > 1) {
                val perModel = runnableVariants.joinToString(" • ") { v ->
                    val shortName = if (v.config is OcrModelConfig) "OCR" else "Search"
                    "$shortName ${progressMap[v.modelId] ?: 0}/$totalPublic"
                }
                if (totalProcessedAllModels > 0) {
                    "Indexed $totalProcessedAllModels item${if (totalProcessedAllModels == 1) "" else "s"} ($perModel)"
                } else {
                    "Up to date ($perModel)"
                }
            } else {
                finalOutcome?.message ?: "Up to date"
            }

            AiIndexingStateHolder.update {
                it.copy(
                    phase = if (isStopped) AiIndexJobPhase.IDLE else AiIndexJobPhase.COMPLETED,
                    modelId = finalModel.modelId,
                    activeModelLabel = finalModel.variantLabel,
                    processedInRun = totalProcessedAllModels,
                    totalIndexedForModel = finalOutcome?.totalIndexedForModel ?: (progressMap[finalModel.modelId] ?: 0),
                    totalPublicImages = totalPublic,
                    skippedCount = finalOutcome?.skippedCount ?: 0,
                    imagesPerSec = finalOutcome?.imagesPerSec ?: 0f,
                    avgDecodeMs = finalOutcome?.avgDecodeMs ?: 0f,
                    avgInferMs = finalOutcome?.avgInferMs ?: 0f,
                    batteryTempC = finalOutcome?.batteryTempC ?: ThermalMonitor.readSnapshot(applicationContext).tempC,
                    nativeHeapMb = finalOutcome?.nativeHeapMb ?: nativeHeapMb(),
                    peakNativeHeapMb = maxOf(it.peakNativeHeapMb, finalOutcome?.peakNativeHeapMb ?: nativeHeapMb()),
                    message = if (isStopped) "Indexing stopped — progress saved." else finalSummary,
                    isManualRun = isManual,
                    isMicroBatch = isMicroBatch,
                    modelProgressMap = progressMap.toMap()
                )
            }

            // If a micro-batch hit its cap with backlog remaining, ensure the strict idle job is queued
            if (isMicroBatch && settings.aiIndexingScheduleMode != "MANUAL") {
                val hasBacklog = runnableVariants.any { (progressMap[it.modelId] ?: 0) < totalPublic }
                if (hasBacklog && totalProcessedAllModels > 0) {
                    scheduleIdleIndexing(applicationContext, modelId = null)
                }
            }

            return Result.success()
        } finally {
            if (isManual) activeManualRun = null
            runMutex.unlock()
        }
    }

    private fun resolveVariantsToRun(
        pluginManager: ModelPluginManager,
        requestedModelId: String?,
        activeClipModelId: String?
    ): List<PluginVariant> {
        if (requestedModelId != null) {
            val single = AiPluginRegistry.findVariant(requestedModelId) ?: return emptyList()
            return if (pluginManager.isVariantInstalledQuick(single)) listOf(single) else emptyList()
        }
        val installed = AiPluginRegistry.getInstalledVariants(pluginManager)
        if (installed.size <= 1) return installed
        return installed.sortedBy { variant ->
            when {
                variant.config is ClipModelConfig && variant.modelId == activeClipModelId -> 0
                variant.config is ClipModelConfig -> 1
                else -> 2
            }
        }
    }

    private suspend fun countIndexedForVariant(
        dao: GalleryDao,
        variant: PluginVariant,
        ignoredFolders: List<String>
    ): Int = when (variant.config) {
        is ClipModelConfig -> if (ignoredFolders.isEmpty()) {
            dao.getEmbeddedCountForModel(variant.modelId)
        } else {
            dao.getEmbeddedCountForModelExcluding(variant.modelId, ignoredFolders)
        }
        is OcrModelConfig -> if (ignoredFolders.isEmpty()) {
            dao.getOcrCountForModel(variant.modelId)
        } else {
            dao.getOcrCountForModelExcluding(variant.modelId, ignoredFolders)
        }
    }

    private fun evaluateInitialGate(
        snapshot: ThermalBatterySnapshot,
        isManual: Boolean,
        isMicroBatch: Boolean
    ): Triple<AiIndexJobPhase, String, Boolean>? {
        val formatTemp = BatchIndexingPipeline::formatTemp
        return when {
            isManual -> {
                if (ThermalMonitor.isTooHotForManualStart(snapshot)) {
                    Triple(
                        AiIndexJobPhase.PAUSED_TOO_HOT,
                        "Phone is too hot (${formatTemp(snapshot.tempC)}). Wait until it cools below 38°C.",
                        false
                    )
                } else null
            }
            isMicroBatch -> {
                if (!ThermalMonitor.canStartMicroBatch(snapshot)) {
                    val phase = if (snapshot.tempC >= ThermalMonitor.START_OR_RESUME_TEMP_C) {
                        AiIndexJobPhase.PAUSED_TOO_HOT
                    } else {
                        AiIndexJobPhase.PAUSED_BATTERY_OR_CHARGER
                    }
                    val reason = if (snapshot.batteryPercent < ThermalMonitor.MIN_MICRO_BATCH_BATTERY_PCT) {
                        "Auto-index deferred (battery ${snapshot.batteryPercent}% < 30%)"
                    } else {
                        "Auto-index deferred (phone temp ${formatTemp(snapshot.tempC)})"
                    }
                    Triple(phase, reason, false)
                } else null
            }
            else -> {
                if (!ThermalMonitor.canStartBackground(snapshot)) {
                    val phase = if (snapshot.tempC >= ThermalMonitor.START_OR_RESUME_TEMP_C) {
                        AiIndexJobPhase.PAUSED_TOO_HOT
                    } else {
                        AiIndexJobPhase.PAUSED_BATTERY_OR_CHARGER
                    }
                    val reason = when {
                        !snapshot.isCharging -> "Waiting for charger"
                        snapshot.batteryPercent <= ThermalMonitor.MIN_BACKGROUND_BATTERY_PCT ->
                            "Waiting for battery above 60% (${snapshot.batteryPercent}%)"
                        else -> "Waiting to cool below 38°C (${formatTemp(snapshot.tempC)})"
                    }
                    Triple(phase, reason, true)
                } else null
            }
        }
    }

    private suspend fun runClipVariant(
        variant: PluginVariant,
        clip: ClipModelConfig,
        runtime: MobileClipRuntime,
        dao: GalleryDao,
        crashGuard: InferenceCrashGuard,
        settingsVisionBackend: String,
        settingsVisionOpt: String,
        targetFolderName: String?,
        targetHashes: List<String>,
        ignoredFoldersSet: Set<String>,
        ignoredFoldersList: List<String>,
        totalPublicImages: Int,
        initialIndexed: Int,
        initialSkipped: Int,
        isManual: Boolean,
        isMicroBatch: Boolean,
        maxImages: Int,
        startNs: Long,
        canContinueCondition: (ThermalBatterySnapshot) -> Boolean,
        pauseConditionMessage: String,
        baseProgressMap: Map<String, Int>
    ): BatchModelOutcome {
        val preferredBackend = if (BuildConfig.IS_DEV_BUILD) {
            OrtBackend.entries.firstOrNull { it.name == settingsVisionBackend }
                ?: clip.fixedVisionBackend
        } else {
            clip.fixedVisionBackend
        }
        val preferredOpt = if (BuildConfig.IS_DEV_BUILD) {
            OrtOptProfile.entries.firstOrNull { it.name == settingsVisionOpt }
                ?: clip.fixedVisionOptProfile
        } else {
            clip.fixedVisionOptProfile
        }
        var targetFetched = false

        val spec = BatchModelSpec<VisionSessionHandle, PreparedVisionTensor, MediaEmbeddingEntity>(
            variant = variant,
            isManual = isManual,
            isMicroBatch = isMicroBatch,
            maxImages = maxImages,
            startNs = startNs,
            totalPublicImages = totalPublicImages,
            initialIndexedCount = initialIndexed,
            initialSkippedCount = initialSkipped,
            canContinueCondition = canContinueCondition,
            pauseConditionMessage = pauseConditionMessage,
            fetchPage = { lastHash, limit ->
                when {
                    targetHashes.isNotEmpty() -> {
                        if (targetFetched) {
                            emptyList()
                        } else {
                            targetFetched = true
                            if (isManual) {
                                dao.getPublicImagesByHashes(targetHashes)
                            } else {
                                dao.getUnindexedClipImagesByHashes(variant.modelId, targetHashes)
                            }
                        }
                    }
                    targetFolderName != null && targetFolderName !in ignoredFoldersSet -> {
                        dao.getUnindexedImagesInFolderAfter(variant.modelId, targetFolderName, lastHash, limit)
                    }
                    targetFolderName != null -> emptyList()
                    ignoredFoldersList.isNotEmpty() -> {
                        dao.getUnindexedImagesAfterExcluding(variant.modelId, lastHash, limit, ignoredFoldersList)
                    }
                    else -> dao.getUnindexedImagesAfter(variant.modelId, lastHash, limit)
                }
            },
            openSession = {
                val loaded = runtime.openVisionSession(
                    variant = variant,
                    backend = preferredBackend,
                    preferredOptProfile = preferredOpt
                )
                val msg = if (BuildConfig.IS_DEV_BUILD) {
                    if (loaded.fallbackUsed) "Smart Search fallback (${loaded.actualProfile.label})"
                    else "Indexing Smart Search (${loaded.backend.label})…"
                } else {
                    if (loaded.fallbackUsed) "Indexing photos for Smart Search (low-memory mode)…"
                    else "Indexing photos for Smart Search…"
                }
                loaded.session to LoadedSessionMeta(
                    backendLabel = loaded.backend.label,
                    optProfileLabel = loaded.actualProfile.label,
                    fallbackUsed = loaded.fallbackUsed,
                    startMessage = msg
                )
            },
            closeSession = { it.close() },
            prepare = { row -> VisionPreprocessor.preprocessFile(row.filePath, row.exifOrientation) },
            runInference = { session, row, tensor ->
                val stats = session.embed(tensor.chwBuffer)
                if (!stats.isValid) {
                    throw IllegalStateException("Invalid embedding output (dim=${stats.outputDim}, bad=${stats.nanOrInfCount}, norm=${stats.normalizedL2Norm})")
                }
                BatchInferenceOutput(
                    entity = MediaEmbeddingEntity(
                        fileHash = row.fileHash,
                        modelId = variant.modelId,
                        dim = stats.outputDim,
                        embeddingBlob = MobileClipRuntime.floatArrayToBlob(stats.normalized),
                        indexedAt = System.currentTimeMillis()
                    ),
                    decodeMs = tensor.decodeMs,
                    inferMs = stats.inferenceMs
                )
            },
            commitBatch = { batch, bitmask -> dao.commitEmbeddingsBatch(batch, bitmask) },
            formatSuccessMessage = { processed, indexed, total ->
                "Indexed $processed photo${if (processed == 1) "" else "s"} ($indexed/$total total)"
            },
            isStopped = { isStopped || isSearchActive.get() },
            onProgress = { AiIndexingStateHolder.set(it) },
            baseProgressMap = baseProgressMap
        )
        return BatchIndexingPipeline.run(applicationContext, dao, crashGuard, spec)
    }

    private suspend fun runOcrVariant(
        variant: PluginVariant,
        ocr: OcrModelConfig,
        pluginManager: ModelPluginManager,
        dao: GalleryDao,
        crashGuard: InferenceCrashGuard,
        targetFolderName: String?,
        targetHashes: List<String>,
        ignoredFoldersSet: Set<String>,
        ignoredFoldersList: List<String>,
        totalPublicImages: Int,
        initialIndexed: Int,
        initialSkipped: Int,
        isManual: Boolean,
        isMicroBatch: Boolean,
        maxImages: Int,
        startNs: Long,
        canContinueCondition: (ThermalBatterySnapshot) -> Boolean,
        pauseConditionMessage: String,
        baseProgressMap: Map<String, Int>
    ): BatchModelOutcome {
        var inPriorityPhase = targetFolderName == null && targetHashes.isEmpty()
        var ocrCursor = ""
        var targetFetched = false

        val spec = BatchModelSpec<OcrEngine, File, MediaOcrEntity>(
            variant = variant,
            isManual = isManual,
            isMicroBatch = isMicroBatch,
            maxImages = maxImages,
            startNs = startNs,
            totalPublicImages = totalPublicImages,
            initialIndexedCount = initialIndexed,
            initialSkippedCount = initialSkipped,
            canContinueCondition = canContinueCondition,
            pauseConditionMessage = pauseConditionMessage,
            fetchPage = { _, limit ->
                if (targetHashes.isNotEmpty()) {
                    if (targetFetched) {
                        emptyList()
                    } else {
                        targetFetched = true
                        if (isManual) {
                            dao.getPublicImagesByHashes(targetHashes)
                        } else {
                            dao.getUnindexedOcrImagesByHashes(
                                modelId = variant.modelId,
                                ocrBitmask = variant.indexBitmaskFlag,
                                hashes = targetHashes
                            )
                        }
                    }
                } else if (targetFolderName != null) {
                    if (targetFolderName in ignoredFoldersSet) {
                        emptyList()
                    } else {
                        val rows = dao.getUnindexedOcrImagesInFolderAfter(
                            modelId = variant.modelId,
                            ocrBitmask = variant.indexBitmaskFlag,
                            folderName = targetFolderName,
                            lastHash = ocrCursor,
                            limit = limit
                        )
                        if (rows.isNotEmpty()) ocrCursor = rows.last().fileHash
                        rows
                    }
                } else {
                    if (inPriorityPhase) {
                        val prio = if (ignoredFoldersList.isNotEmpty()) {
                            dao.getUnindexedOcrPriorityImagesAfterExcluding(
                                variant.modelId, variant.indexBitmaskFlag, ocrCursor, limit, ignoredFoldersList
                            )
                        } else {
                            dao.getUnindexedOcrPriorityImagesAfter(
                                variant.modelId, variant.indexBitmaskFlag, ocrCursor, limit
                            )
                        }
                        if (prio.isNotEmpty()) {
                            ocrCursor = prio.last().fileHash
                            return@BatchModelSpec prio
                        }
                        inPriorityPhase = false
                        ocrCursor = ""
                    }
                    val other = if (ignoredFoldersList.isNotEmpty()) {
                        dao.getUnindexedOcrOtherImagesAfterExcluding(
                            variant.modelId, variant.indexBitmaskFlag, ocrCursor, limit, ignoredFoldersList
                        )
                    } else {
                        dao.getUnindexedOcrOtherImagesAfter(
                            variant.modelId, variant.indexBitmaskFlag, ocrCursor, limit
                        )
                    }
                    if (other.isNotEmpty()) ocrCursor = other.last().fileHash
                    other
                }
            },
            openSession = {
                val engine = OcrEngine.open(
                    detOnnxFile = pluginManager.getVariantFile(variant, ocr.detFileName),
                    detYmlFile = pluginManager.getVariantFile(variant, ocr.detConfigFileName),
                    clsOnnxFile = pluginManager.getVariantFile(variant, ocr.clsFileName),
                    clsYmlFile = pluginManager.getVariantFile(variant, ocr.clsConfigFileName),
                    recOnnxFile = pluginManager.getVariantFile(variant, ocr.recFileName),
                    recYmlFile = pluginManager.getVariantFile(variant, ocr.recConfigFileName),
                    preferredOptProfile = ocr.fixedOptProfile,
                    allowFallback = true
                )
                val msg = if (BuildConfig.IS_DEV_BUILD) {
                    if (engine.fallbackUsed) "OCR fallback (${engine.actualProfile.label})"
                    else "Extracting text (${engine.backend.label})…"
                } else {
                    if (engine.fallbackUsed) "Extracting text from photos (low-memory mode)…"
                    else "Extracting text from photos…"
                }
                engine to LoadedSessionMeta(
                    backendLabel = engine.backend.label,
                    optProfileLabel = engine.actualProfile.label,
                    fallbackUsed = engine.fallbackUsed,
                    startMessage = msg
                )
            },
            closeSession = { it.close() },
            // OCR decodes & tiles internally via BitmapRegionDecoder so full bitmaps never sit in the channel
            prepare = { row ->
                val f = File(row.filePath)
                if (f.exists() && f.isFile) f else null
            },
            runInference = { engine, row, file ->
                val res = engine.extractTextFromFile(
                    filePath = file.absolutePath,
                    useAngleClassifier = true,
                    fallbackExifOrientation = row.exifOrientation
                ) ?: throw IllegalStateException("Could not decode image for OCR")
                BatchInferenceOutput(
                    entity = MediaOcrEntity(
                        fileHash = row.fileHash,
                        modelId = variant.modelId,
                        fullText = res.fullText,
                        wordCount = res.wordCount,
                        avgConfidence = res.avgConfidence,
                        extractedAt = System.currentTimeMillis()
                    ),
                    decodeMs = 0L,
                    inferMs = res.totalMs
                )
            },
            commitBatch = { batch, bitmask -> dao.commitOcrBatch(batch, bitmask) },
            formatSuccessMessage = { processed, indexed, total ->
                "Scanned text on $processed photo${if (processed == 1) "" else "s"} ($indexed/$total total)"
            },
            isStopped = { isStopped || isSearchActive.get() },
            onProgress = { AiIndexingStateHolder.set(it) },
            baseProgressMap = baseProgressMap
        )
        return BatchIndexingPipeline.run(applicationContext, dao, crashGuard, spec)
    }

    companion object {
        const val UNIQUE_IDLE_WORK = "ai_indexing_idle_charging"
        const val UNIQUE_MANUAL_WORK = "ai_indexing_manual"
        const val UNIQUE_AUTO_DELTA_WORK = "ai_indexing_auto_delta"
        const val KEY_MANUAL_RUN = "manual_run"
        const val KEY_MICRO_BATCH = "micro_batch"
        const val KEY_MAX_IMAGES = "max_images"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_FOLDER_NAME = "folder_name"
        const val KEY_TARGET_HASHES = "target_hashes"
        const val AUTO_INDEX_DEBOUNCE_SECONDS = 10L
        private const val AUTO_DELTA_PREFS = "ai_auto_delta_queue"
        private const val KEY_PENDING_HASHES = "pending_hashes"

        data class ManualRunParams(
            val modelId: String?,
            val maxImages: Int,
            val folderName: String?,
            val targetHashes: List<String>?
        )

        val isSearchActive: AtomicBoolean = AtomicBoolean(false)

        @Volatile
        var activeManualRun: ManualRunParams? = null
            internal set

        private val runMutex = Mutex()
        private val autoDeltaLock = Any()

        /**
         * Suspends until any active indexing worker finishes its current photo, closes its ONNX
         * sessions in `finally`, and releases [runMutex].
         */
        suspend fun awaitWorkerIdle() {
            runMutex.withLock { }
        }

        private fun drainPendingAutoDeltaHashes(context: Context, inputHashes: List<String>): List<String> =
            synchronized(autoDeltaLock) {
                val prefs = context.applicationContext.getSharedPreferences(AUTO_DELTA_PREFS, Context.MODE_PRIVATE)
                val stored = prefs.getStringSet(KEY_PENDING_HASHES, emptySet()).orEmpty()
                if (stored.isNotEmpty()) {
                    prefs.edit().remove(KEY_PENDING_HASHES).commit()
                }
                val merged = LinkedHashSet<String>(stored.size + inputHashes.size).apply {
                    addAll(inputHashes)
                    addAll(stored)
                }
                merged.toList()
            }

        private fun clearPendingAutoDeltaHashes(context: Context) {
            synchronized(autoDeltaLock) {
                context.applicationContext
                    .getSharedPreferences(AUTO_DELTA_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_PENDING_HASHES)
                    .commit()
            }
        }

        /**
         * Schedules the strict background periodic job (charging, device idle, battery > 60%, < 38°C).
         * Passing `modelId = null` indexes all installed plugins sequentially.
         */
        fun scheduleIdleIndexing(context: Context, modelId: String? = null) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()
            // Android JobScheduler forbids custom setBackoffCriteria on idle-mode jobs
            val req = PeriodicWorkRequestBuilder<AiIndexingWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(
                    workDataOf(
                        KEY_MANUAL_RUN to false,
                        KEY_MICRO_BATCH to false,
                        KEY_MODEL_ID to (modelId ?: "")
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_IDLE_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        /**
         * Enqueues an immediate manual indexing run. Passing `modelId = null` indexes all installed
         * plugins sequentially (CLIP first, then OCR). Passing [targetHashes] restricts the run to
         * those exact images (e.g., single-image manual indexing from the viewer).
         */
        fun enqueueManualIndexing(
            context: Context,
            modelId: String? = null,
            maxImages: Int = Int.MAX_VALUE,
            folderName: String? = null,
            targetHashes: List<String>? = null
        ) {
            val cleanedHashes = targetHashes?.asSequence()?.filter { it.isNotBlank() }?.distinct()?.toList()
            activeManualRun = ManualRunParams(
                modelId = modelId?.takeIf { it.isNotBlank() },
                maxImages = cleanedHashes?.size ?: maxImages,
                folderName = folderName?.takeIf { it.isNotBlank() },
                targetHashes = cleanedHashes?.takeIf { it.isNotEmpty() }
            )
            val req = OneTimeWorkRequestBuilder<AiIndexingWorker>()
                .setInputData(
                    workDataOf(
                        KEY_MANUAL_RUN to true,
                        KEY_MICRO_BATCH to false,
                        KEY_MAX_IMAGES to (cleanedHashes?.size ?: maxImages),
                        KEY_MODEL_ID to (modelId ?: ""),
                        KEY_FOLDER_NAME to folderName,
                        KEY_TARGET_HASHES to cleanedHashes?.toTypedArray()
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_MANUAL_WORK,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        /**
         * Debounced auto-indexing triggered after `MediaStoreSyncEngine` inserts new images.
         * - Merges exact newly inserted hashes into a pending set so photos arriving during the 10s
         *   debounce are combined rather than dropped, and NEVER dips into the old backlog.
         * - Small deltas (<= 20 new images): runs after 10s if battery >= 30% and < 38°C.
         * - Larger backlogs (> 20 new images): clears pending set and defers to strict idle + charging.
         */
        fun enqueueAutoDeltaIndexing(context: Context, newImageHashes: List<String>) {
            val cleaned = newImageHashes.asSequence().filter { it.isNotBlank() }.distinct().toList()
            if (cleaned.isEmpty()) return
            val appCtx = context.applicationContext
            val pluginManager = ModelPluginManager(appCtx)
            if (AiPluginRegistry.getInstalledVariants(pluginManager).isEmpty()) return

            val merged = synchronized(autoDeltaLock) {
                val prefs = appCtx.getSharedPreferences(AUTO_DELTA_PREFS, Context.MODE_PRIVATE)
                val existing = prefs.getStringSet(KEY_PENDING_HASHES, emptySet()).orEmpty()
                val next = LinkedHashSet<String>(existing.size + cleaned.size).apply {
                    addAll(existing)
                    addAll(cleaned)
                }
                if (next.size > ThermalMonitor.MICRO_BATCH_MAX_IMAGES) {
                    prefs.edit().remove(KEY_PENDING_HASHES).commit()
                    null
                } else {
                    prefs.edit().putStringSet(KEY_PENDING_HASHES, HashSet(next)).commit()
                    next.toList()
                }
            }

            if (merged == null) {
                WorkManager.getInstance(appCtx).cancelUniqueWork(UNIQUE_AUTO_DELTA_WORK)
                scheduleIdleIndexing(appCtx, modelId = null)
                return
            }

            val req = OneTimeWorkRequestBuilder<AiIndexingWorker>()
                .setInitialDelay(AUTO_INDEX_DEBOUNCE_SECONDS, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        KEY_MANUAL_RUN to false,
                        KEY_MICRO_BATCH to true,
                        KEY_MAX_IMAGES to merged.size,
                        KEY_MODEL_ID to "",
                        KEY_TARGET_HASHES to merged.toTypedArray()
                    )
                )
                .build()
            WorkManager.getInstance(appCtx).enqueueUniqueWork(
                UNIQUE_AUTO_DELTA_WORK,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        fun cancelAll(context: Context) {
            activeManualRun = null
            clearPendingAutoDeltaHashes(context)
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(UNIQUE_MANUAL_WORK)
            wm.cancelUniqueWork(UNIQUE_AUTO_DELTA_WORK)
            wm.cancelUniqueWork(UNIQUE_IDLE_WORK)
        }

        fun cancelManualOnly(context: Context, clearPendingAutoDelta: Boolean = true) {
            if (clearPendingAutoDelta) {
                clearPendingAutoDeltaHashes(context)
            }
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(UNIQUE_MANUAL_WORK)
            wm.cancelUniqueWork(UNIQUE_AUTO_DELTA_WORK)
        }
    }
}
