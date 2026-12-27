package com.smartgallery.core.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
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
import com.smartgallery.data.local.dao.MediaForIndexingRow
import com.smartgallery.data.local.entity.MediaEmbeddingEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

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
    val isManualRun: Boolean = false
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
 * WorkManager batch indexer for MobileCLIP2 embeddings.
 *
 * Key optimizations:
 * - Opens a SINGLE reusable `OrtSession` per job and closes it unconditionally in `finally`.
 * - Overlaps decode/preprocess (N+1) with inference (N) via a bounded `Channel(capacity = 2)`
 *   so Bitmaps never pile up in RAM.
 * - Commits embeddings to Room in a single transaction every 32 images.
 * - Thermal hysteresis: starts background only when charging, battery > 60%, temp < 38°C;
 *   pauses at >= 41°C and resumes below < 38°C.
 * - Persistent OOM/crash circuit breaker skips offending images and halts after 2 consecutive failures.
 */
class AiIndexingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val isManual = inputData.getBoolean(KEY_MANUAL_RUN, false)
        val maxImages = inputData.getInt(KEY_MAX_IMAGES, Int.MAX_VALUE)
        val requestedModelId = inputData.getString(KEY_MODEL_ID)
        val targetFolderName = inputData.getString(KEY_FOLDER_NAME)?.takeIf { it.isNotBlank() }

        val app = applicationContext as? SmartGalleryApplication
        val prefs = AppPreferences(applicationContext)
        val settings = prefs.settings.first()
        val modelId = requestedModelId ?: settings.activeAiModelId ?: return Result.success()
        val variant = AiPluginRegistry.findVariant(modelId) ?: return Result.success()

        val pluginManager = ModelPluginManager(applicationContext)
        if (!pluginManager.isVariantInstalledQuick(variant)) {
            return Result.success()
        }

        val dao = SmartGalleryDatabase.getInstance(applicationContext).galleryDao()
        val crashGuard = InferenceCrashGuard(applicationContext)
        val recoveredCrashMsg = crashGuard.recoverFromPreviousCrash(dao, variant.modelId)
        if (crashGuard.isModelDisabled(variant.modelId)) {
            AiIndexingStateHolder.set(
                AiIndexingProgressState(
                    phase = AiIndexJobPhase.STOPPED_OOM_OR_ERROR,
                    modelId = variant.modelId,
                    totalIndexedForModel = dao.getEmbeddedCountForModel(variant.modelId),
                    totalPublicImages = dao.getPublicImageCount(),
                    skippedCount = dao.getFailureCountForModel(variant.modelId),
                    message = recoveredCrashMsg
                        ?: "Stopped after repeated memory/crash events. Try S0 or check available RAM.",
                    isManualRun = isManual
                )
            )
            return Result.failure()
        }

        val initialThermal = ThermalMonitor.readSnapshot(applicationContext)
        if (isManual) {
            if (ThermalMonitor.isTooHotForManualStart(initialThermal)) {
                AiIndexingStateHolder.set(
                    AiIndexingProgressState(
                        phase = AiIndexJobPhase.PAUSED_TOO_HOT,
                        modelId = variant.modelId,
                        totalIndexedForModel = dao.getEmbeddedCountForModel(variant.modelId),
                        totalPublicImages = dao.getPublicImageCount(),
                        skippedCount = dao.getFailureCountForModel(variant.modelId),
                        batteryTempC = initialThermal.tempC,
                        message = "Phone is too hot (${formatTemp(initialThermal.tempC)}). Wait until it cools below 38°C.",
                        isManualRun = true
                    )
                )
                return Result.success()
            }
        } else {
            if (!ThermalMonitor.canStartBackground(initialThermal)) {
                val reason = when {
                    !initialThermal.isCharging -> "Waiting for charger"
                    initialThermal.batteryPercent <= ThermalMonitor.MIN_BACKGROUND_BATTERY_PCT ->
                        "Waiting for battery above 60% (${initialThermal.batteryPercent}%)"
                    else -> "Waiting to cool below 38°C (${formatTemp(initialThermal.tempC)})"
                }
                AiIndexingStateHolder.update {
                    it.copy(
                        phase = if (initialThermal.tempC >= ThermalMonitor.START_OR_RESUME_TEMP_C) {
                            AiIndexJobPhase.PAUSED_TOO_HOT
                        } else {
                            AiIndexJobPhase.PAUSED_BATTERY_OR_CHARGER
                        },
                        modelId = variant.modelId,
                        batteryTempC = initialThermal.tempC,
                        message = reason,
                        isManualRun = false
                    )
                }
                return Result.retry()
            }
        }

        val preferredBackend = if (BuildConfig.IS_DEV_BUILD) {
            OrtBackend.entries.firstOrNull { it.name == settings.aiVisionBackend }
                ?: variant.fixedVisionBackend
        } else {
            variant.fixedVisionBackend
        }
        val preferredOpt = if (BuildConfig.IS_DEV_BUILD) {
            OrtOptProfile.entries.firstOrNull { it.name == settings.aiVisionOptProfile }
                ?: variant.fixedVisionOptProfile
        } else {
            variant.fixedVisionOptProfile
        }

        // Reclaim thumbnail memory if available RAM is under 2.2 GB before loading ONNX Runtime
        val am = applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val pausedThumbs = memInfo.availMem < 2_200L * 1024L * 1024L
        if (pausedThumbs) {
            app?.pauseThumbnailsAndClearCache()
        }

        val ignoredFolders = settings.ignoredFolders.toList()
        val totalPublic = if (ignoredFolders.isEmpty()) {
            dao.getPublicImageCount()
        } else {
            dao.getPublicImageCountExcluding(ignoredFolders)
        }
        var totalEmbedded = if (ignoredFolders.isEmpty()) {
            dao.getEmbeddedCountForModel(variant.modelId)
        } else {
            dao.getEmbeddedCountForModelExcluding(variant.modelId, ignoredFolders)
        }
        var skippedTotal = dao.getFailureCountForModel(variant.modelId)
        val runtime = MobileClipRuntime(pluginManager)
        var visionHandle: VisionSessionHandle? = null
        val startNs = System.nanoTime()

        try {
            val loaded = runtime.openVisionSession(
                variant = variant,
                backend = preferredBackend,
                preferredOptProfile = preferredOpt
            )
            visionHandle = loaded.session

            AiIndexingStateHolder.set(
                AiIndexingProgressState(
                    phase = AiIndexJobPhase.RUNNING,
                    modelId = variant.modelId,
                    processedInRun = 0,
                    totalIndexedForModel = totalEmbedded,
                    totalPublicImages = totalPublic,
                    skippedCount = skippedTotal,
                    batteryTempC = initialThermal.tempC,
                    nativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f),
                    peakNativeHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f),
                    lastBackendUsed = loaded.backend.label,
                    lastOptProfileUsed = loaded.actualProfile.label,
                    message = if (BuildConfig.IS_DEV_BUILD) {
                        if (loaded.fallbackUsed) {
                            "Loaded using low-RAM fallback (${loaded.actualProfile.label})"
                        } else {
                            "Indexing with ${loaded.backend.label}"
                        }
                    } else {
                        if (loaded.fallbackUsed) "Indexing photos (low-memory mode)…"
                        else "Indexing photos…"
                    },
                    isManualRun = isManual
                )
            )

            var lastHash = ""
            var processedCount = 0
            var decodeMsSum = 0L
            var inferMsSum = 0L
            var peakNativeMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
            val pendingBatch = ArrayList<MediaEmbeddingEntity>(DB_BATCH_SIZE)

            outer@ while (!isStopped && processedCount < maxImages) {
                val pageLimit = minOf(PAGE_SIZE, maxImages - processedCount)
                val page = when {
                    targetFolderName != null && targetFolderName !in settings.ignoredFolders -> {
                        dao.getUnindexedImagesInFolderAfter(variant.modelId, targetFolderName, lastHash, pageLimit)
                    }
                    targetFolderName != null -> emptyList()
                    ignoredFolders.isNotEmpty() -> {
                        dao.getUnindexedImagesAfterExcluding(variant.modelId, lastHash, pageLimit, ignoredFolders)
                    }
                    else -> {
                        dao.getUnindexedImagesAfter(variant.modelId, lastHash, pageLimit)
                    }
                }
                if (page.isEmpty()) break
                lastHash = page.last().fileHash

                // Check thermal gate between pages / small batches
                val snap = ThermalMonitor.readSnapshot(applicationContext)
                if (ThermalMonitor.shouldPauseForHeat(snap, alreadyPausedForHeat = false)) {
                    if (pendingBatch.isNotEmpty()) {
                        dao.commitEmbeddingsBatch(pendingBatch.toList(), variant.indexBitmaskFlag)
                        pendingBatch.clear()
                    }
                    AiIndexingStateHolder.update {
                        it.copy(
                            phase = AiIndexJobPhase.PAUSED_TOO_HOT,
                            totalIndexedForModel = totalEmbedded,
                            batteryTempC = snap.tempC,
                            message = if (isManual) {
                                "Phone is too hot (${formatTemp(snap.tempC)}). Paused safely — progress saved."
                            } else {
                                "Paused quietly at ${formatTemp(snap.tempC)}; will resume below 38°C."
                            }
                        )
                    }
                    return if (isManual) Result.success() else Result.retry()
                }
                if (!isManual && (!snap.isCharging || snap.batteryPercent <= ThermalMonitor.MIN_BACKGROUND_BATTERY_PCT)) {
                    if (pendingBatch.isNotEmpty()) {
                        dao.commitEmbeddingsBatch(pendingBatch.toList(), variant.indexBitmaskFlag)
                        pendingBatch.clear()
                    }
                    AiIndexingStateHolder.update {
                        it.copy(
                            phase = AiIndexJobPhase.PAUSED_BATTERY_OR_CHARGER,
                            totalIndexedForModel = totalEmbedded,
                            batteryTempC = snap.tempC,
                            message = "Paused quietly (charger or battery condition changed)."
                        )
                    }
                    return Result.retry()
                }

                // Overlap decode/preprocess (N+1) with inference (N) via bounded queue of size 2
                val queue = Channel<Pair<MediaForIndexingRow, PreparedVisionTensor?>>(capacity = 2)
                var abortForOom: String? = null

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        try {
                            for (row in page) {
                                if (isStopped) break
                                val tensor = try {
                                    VisionPreprocessor.preprocessFile(row.filePath, row.exifOrientation)
                                } catch (_: OutOfMemoryError) {
                                    null
                                } catch (_: Throwable) {
                                    null
                                }
                                queue.send(row to tensor)
                            }
                        } finally {
                            queue.close()
                        }
                    }

                    for ((row, tensor) in queue) {
                        if (isStopped) {
                            producer.cancel()
                            break
                        }
                        if (tensor == null) {
                            skippedTotal++
                            dao.upsertIndexingFailure(
                                com.smartgallery.data.local.entity.IndexingFailureEntity(
                                    fileHash = row.fileHash,
                                    modelId = variant.modelId,
                                    reason = "Failed to decode or preprocess image",
                                    failedAt = System.currentTimeMillis(),
                                    attempts = 1
                                )
                            )
                            continue
                        }

                        crashGuard.markInFlight(variant.modelId, row.fileHash)
                        val stats = try {
                            visionHandle.embed(tensor.chwBuffer).also {
                                if (!it.isValid) {
                                    throw IllegalStateException("Invalid embedding output (dim=${it.outputDim}, bad=${it.nanOrInfCount}, norm=${it.normalizedL2Norm})")
                                }
                                crashGuard.clearInFlightSuccess()
                            }
                        } catch (oom: OutOfMemoryError) {
                            crashGuard.clearInFlightOnly()
                            skippedTotal++
                            val msg = crashGuard.recordFailure(dao, variant.modelId, row.fileHash, "OutOfMemoryError during vision inference")
                            if (crashGuard.isModelDisabled(variant.modelId)) {
                                abortForOom = msg
                                producer.cancel()
                                break
                            }
                            continue
                        } catch (err: Throwable) {
                            crashGuard.clearInFlightOnly()
                            skippedTotal++
                            val msg = crashGuard.recordFailure(dao, variant.modelId, row.fileHash, err.message ?: err.javaClass.simpleName)
                            if (crashGuard.isModelDisabled(variant.modelId)) {
                                abortForOom = msg
                                producer.cancel()
                                break
                            }
                            continue
                        }

                        decodeMsSum += tensor.decodeMs
                        inferMsSum += stats.inferenceMs
                        processedCount++
                        totalEmbedded++

                        pendingBatch.add(
                            MediaEmbeddingEntity(
                                fileHash = row.fileHash,
                                modelId = variant.modelId,
                                dim = stats.outputDim,
                                embeddingBlob = MobileClipRuntime.floatArrayToBlob(stats.normalized),
                                indexedAt = System.currentTimeMillis()
                            )
                        )

                        if (pendingBatch.size >= DB_BATCH_SIZE) {
                            dao.commitEmbeddingsBatch(pendingBatch.toList(), variant.indexBitmaskFlag)
                            pendingBatch.clear()

                            val nowHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
                            if (nowHeapMb > peakNativeMb) peakNativeMb = nowHeapMb
                            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
                            val thermalNow = ThermalMonitor.readSnapshot(applicationContext)
                            AiIndexingStateHolder.update {
                                it.copy(
                                    phase = AiIndexJobPhase.RUNNING,
                                    processedInRun = processedCount,
                                    totalIndexedForModel = totalEmbedded,
                                    skippedCount = skippedTotal,
                                    imagesPerSec = (processedCount / elapsedSec).toFloat(),
                                    avgDecodeMs = decodeMsSum.toFloat() / processedCount,
                                    avgInferMs = inferMsSum.toFloat() / processedCount,
                                    batteryTempC = thermalNow.tempC,
                                    nativeHeapMb = nowHeapMb,
                                    peakNativeHeapMb = peakNativeMb
                                )
                            }
                            if (ThermalMonitor.shouldPauseForHeat(thermalNow, alreadyPausedForHeat = false)) {
                                producer.cancel()
                                abortForOom = THERMAL_ABORT_TOKEN
                                break
                            }
                        }
                    }
                    producer.join()
                }

                if (abortForOom == THERMAL_ABORT_TOKEN) {
                    val thermalNow = ThermalMonitor.readSnapshot(applicationContext)
                    AiIndexingStateHolder.update {
                        it.copy(
                            phase = AiIndexJobPhase.PAUSED_TOO_HOT,
                            totalIndexedForModel = totalEmbedded,
                            skippedCount = skippedTotal,
                            batteryTempC = thermalNow.tempC,
                            message = if (isManual) {
                                "Phone is too hot (${formatTemp(thermalNow.tempC)}). Paused safely — progress saved."
                            } else {
                                "Paused quietly at ${formatTemp(thermalNow.tempC)}; will resume below 38°C."
                            }
                        )
                    }
                    return if (isManual) Result.success() else Result.retry()
                } else if (abortForOom != null) {
                    if (pendingBatch.isNotEmpty()) {
                        dao.commitEmbeddingsBatch(pendingBatch.toList(), variant.indexBitmaskFlag)
                        pendingBatch.clear()
                    }
                    AiIndexingStateHolder.update {
                        it.copy(
                            phase = AiIndexJobPhase.STOPPED_OOM_OR_ERROR,
                            processedInRun = processedCount,
                            totalIndexedForModel = totalEmbedded,
                            skippedCount = skippedTotal,
                            message = abortForOom
                        )
                    }
                    return Result.failure()
                }
            }

            if (pendingBatch.isNotEmpty()) {
                dao.commitEmbeddingsBatch(pendingBatch.toList(), variant.indexBitmaskFlag)
                pendingBatch.clear()
            }

            val endHeapMb = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
            if (endHeapMb > peakNativeMb) peakNativeMb = endHeapMb
            val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
            val thermalEnd = ThermalMonitor.readSnapshot(applicationContext)

            AiIndexingStateHolder.update {
                it.copy(
                    phase = if (isStopped) AiIndexJobPhase.IDLE else AiIndexJobPhase.COMPLETED,
                    processedInRun = processedCount,
                    totalIndexedForModel = totalEmbedded,
                    totalPublicImages = totalPublic,
                    skippedCount = skippedTotal,
                    imagesPerSec = if (processedCount > 0) (processedCount / elapsedSec).toFloat() else 0f,
                    avgDecodeMs = if (processedCount > 0) decodeMsSum.toFloat() / processedCount else 0f,
                    avgInferMs = if (processedCount > 0) inferMsSum.toFloat() / processedCount else 0f,
                    batteryTempC = thermalEnd.tempC,
                    nativeHeapMb = endHeapMb,
                    peakNativeHeapMb = peakNativeMb,
                    message = if (isStopped) {
                        "Indexing stopped — progress saved."
                    } else {
                        "Indexed $processedCount photo${if (processedCount == 1) "" else "s"} (${totalEmbedded}/$totalPublic total)"
                    }
                )
            }
            return Result.success()
        } catch (_: CancellationException) {
            AiIndexingStateHolder.update {
                it.copy(phase = AiIndexJobPhase.IDLE, message = "Indexing cancelled — progress saved.")
            }
            return Result.success()
        } catch (t: Throwable) {
            AiIndexingStateHolder.update {
                it.copy(
                    phase = AiIndexJobPhase.STOPPED_OOM_OR_ERROR,
                    message = "Indexing failed: ${t.message ?: t.javaClass.simpleName}"
                )
            }
            return Result.failure()
        } finally {
            runCatching { visionHandle?.close() }
            if (pausedThumbs) {
                app?.resumeThumbnails()
            }
        }
    }

    companion object {
        const val UNIQUE_IDLE_WORK = "ai_indexing_idle_charging"
        const val UNIQUE_MANUAL_WORK = "ai_indexing_manual"
        const val KEY_MANUAL_RUN = "manual_run"
        const val KEY_MAX_IMAGES = "max_images"
        const val KEY_MODEL_ID = "model_id"
        const val KEY_FOLDER_NAME = "folder_name"
        private const val PAGE_SIZE = 32
        private const val DB_BATCH_SIZE = 32
        private const val THERMAL_ABORT_TOKEN = "__THERMAL_ABORT__"

        private fun formatTemp(c: Float): String = String.format(java.util.Locale.US, "%.1f°C", c)

        fun scheduleIdleIndexing(context: Context, modelId: String) {
            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresDeviceIdle(true)
                .build()
            // Android JobScheduler forbids custom setBackoffCriteria on idle-mode jobs
            val req = PeriodicWorkRequestBuilder<AiIndexingWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_MANUAL_RUN to false, KEY_MODEL_ID to modelId))
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_IDLE_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }

        fun enqueueManualIndexing(
            context: Context,
            modelId: String,
            maxImages: Int = Int.MAX_VALUE,
            folderName: String? = null
        ) {
            val req = OneTimeWorkRequestBuilder<AiIndexingWorker>()
                .setInputData(
                    workDataOf(
                        KEY_MANUAL_RUN to true,
                        KEY_MAX_IMAGES to maxImages,
                        KEY_MODEL_ID to modelId,
                        KEY_FOLDER_NAME to folderName
                    )
                )
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                UNIQUE_MANUAL_WORK,
                ExistingWorkPolicy.REPLACE,
                req
            )
        }

        fun cancelAll(context: Context) {
            val wm = WorkManager.getInstance(context.applicationContext)
            wm.cancelUniqueWork(UNIQUE_MANUAL_WORK)
            wm.cancelUniqueWork(UNIQUE_IDLE_WORK)
        }

        fun cancelManualOnly(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_MANUAL_WORK)
        }
    }
}
