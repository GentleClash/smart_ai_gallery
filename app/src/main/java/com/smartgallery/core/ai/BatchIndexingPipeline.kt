package com.smartgallery.core.ai

import android.app.ActivityManager
import android.content.Context
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.dao.MediaForIndexingRow
import com.smartgallery.data.local.entity.IndexingFailureEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.Locale

internal enum class BatchRunStatus {
    COMPLETED,
    PAUSED_TOO_HOT,
    PAUSED_BATTERY_OR_CHARGER,
    STOPPED_OOM_OR_ERROR,
    CANCELLED
}

internal data class BatchModelOutcome(
    val status: BatchRunStatus,
    val modelId: String,
    val processedInRun: Int,
    val totalIndexedForModel: Int,
    val skippedCount: Int,
    val imagesPerSec: Float,
    val avgDecodeMs: Float,
    val avgInferMs: Float,
    val batteryTempC: Float,
    val nativeHeapMb: Float,
    val peakNativeHeapMb: Float,
    val message: String?
)

internal data class BatchInferenceOutput<TEntity>(
    val entity: TEntity,
    val decodeMs: Long,
    val inferMs: Long
)

internal data class BatchModelSpec<TSession, TPrepared, TEntity>(
    val variant: PluginVariant,
    val isManual: Boolean,
    val isMicroBatch: Boolean,
    val maxImages: Int,
    val startNs: Long,
    val totalPublicImages: Int,
    val initialIndexedCount: Int,
    val initialSkippedCount: Int,
    val canContinueCondition: (ThermalBatterySnapshot) -> Boolean,
    val pauseConditionMessage: String,
    val fetchPage: suspend (lastHash: String, limit: Int) -> List<MediaForIndexingRow>,
    val openSession: () -> Pair<TSession, LoadedSessionMeta>,
    val closeSession: (TSession) -> Unit,
    val prepare: (MediaForIndexingRow) -> TPrepared?,
    val runInference: (TSession, MediaForIndexingRow, TPrepared) -> BatchInferenceOutput<TEntity>,
    val commitBatch: suspend (List<TEntity>, Int) -> Unit,
    val formatSuccessMessage: (processed: Int, indexed: Int, total: Int) -> String,
    val isStopped: () -> Boolean,
    val onProgress: (AiIndexingProgressState) -> Unit,
    val baseProgressMap: Map<String, Int>
)

internal data class LoadedSessionMeta(
    val backendLabel: String,
    val optProfileLabel: String,
    val fallbackUsed: Boolean,
    val startMessage: String
)

/**
 * Shared batch inference engine for on-device ONNX plugins (MobileCLIP2, PP-OCRv6 Small).
 *
 * Guarantees:
 * - Opens a single reusable session per model run and closes it unconditionally in `finally`.
 * - Overlaps item preparation (N+1) with inference (N) via a bounded `Channel(capacity = 2)`
 *   so decoded Bitmaps never accumulate in memory.
 * - Commits Room writes in single transactions every 32 items.
 * - Checks battery/thermal hysteresis (pause >= 41°C, resume < 38°C) between pages and batches.
 * - Enforces the 2-strike synchronous [InferenceCrashGuard] circuit breaker.
 */
internal object BatchIndexingPipeline {

    const val PAGE_SIZE = 32
    const val DB_BATCH_SIZE = 32
    const val DECODE_CHANNEL_CAPACITY = 2
    private const val THERMAL_ABORT_TOKEN = "__THERMAL_ABORT__"
    private const val LOW_RAM_RECLAIM_THRESHOLD_BYTES = 2_200L * 1024L * 1024L

    fun formatTemp(c: Float): String = String.format(Locale.US, "%.1f°C", c)

    suspend fun <TSession, TPrepared, TEntity> run(
        context: Context,
        dao: GalleryDao,
        crashGuard: InferenceCrashGuard,
        spec: BatchModelSpec<TSession, TPrepared, TEntity>
    ): BatchModelOutcome {
        val modelId = spec.variant.modelId
        val app = context.applicationContext as? SmartGalleryApplication

        // Reclaim thumbnail memory if available RAM is under 2.2 GB before loading ONNX Runtime
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val pausedThumbs = memInfo.availMem < LOW_RAM_RECLAIM_THRESHOLD_BYTES
        if (pausedThumbs) {
            app?.pauseThumbnailsAndClearCache()
        }

        var session: TSession? = null
        var totalIndexed = spec.initialIndexedCount
        var skippedTotal = spec.initialSkippedCount
        var processedCount = 0
        var decodeMsSum = 0L
        var inferMsSum = 0L
        var peakNativeMb = nativeHeapMb()
        val pendingBatch = ArrayList<TEntity>(DB_BATCH_SIZE)

        suspend fun flushPending() {
            if (pendingBatch.isEmpty()) return
            spec.commitBatch(pendingBatch.toList(), spec.variant.indexBitmaskFlag)
            pendingBatch.clear()
        }

        try {
            val (openedSession, meta) = spec.openSession()
            session = openedSession
            val initialTemp = ThermalMonitor.readSnapshot(context).tempC
            val startHeap = nativeHeapMb()
            peakNativeMb = startHeap

            val progressMap = spec.baseProgressMap.toMutableMap().apply {
                put(modelId, totalIndexed)
            }
            spec.onProgress(
                AiIndexingProgressState(
                    phase = AiIndexJobPhase.RUNNING,
                    modelId = modelId,
                    activeModelLabel = spec.variant.variantLabel,
                    processedInRun = 0,
                    totalIndexedForModel = totalIndexed,
                    totalPublicImages = spec.totalPublicImages,
                    skippedCount = skippedTotal,
                    batteryTempC = initialTemp,
                    nativeHeapMb = startHeap,
                    peakNativeHeapMb = peakNativeMb,
                    lastBackendUsed = meta.backendLabel,
                    lastOptProfileUsed = meta.optProfileLabel,
                    message = meta.startMessage,
                    isManualRun = spec.isManual,
                    isMicroBatch = spec.isMicroBatch,
                    modelProgressMap = progressMap.toMap()
                )
            )

            var lastHash = ""

            while (!spec.isStopped() && processedCount < spec.maxImages) {
                val pageLimit = minOf(PAGE_SIZE, spec.maxImages - processedCount)
                val page = spec.fetchPage(lastHash, pageLimit)
                if (page.isEmpty()) break
                lastHash = page.last().fileHash

                // Check thermal and power conditions between pages / small batches
                val snap = ThermalMonitor.readSnapshot(context)
                if (ThermalMonitor.shouldPauseForHeat(snap, alreadyPausedForHeat = false)) {
                    flushPending()
                    val msg = if (spec.isManual) {
                        "Phone is too hot (${formatTemp(snap.tempC)}). Paused safely — progress saved."
                    } else {
                        "Paused quietly at ${formatTemp(snap.tempC)}; will resume below 38°C."
                    }
                    return BatchModelOutcome(
                        status = BatchRunStatus.PAUSED_TOO_HOT,
                        modelId = modelId,
                        processedInRun = processedCount,
                        totalIndexedForModel = totalIndexed,
                        skippedCount = skippedTotal,
                        imagesPerSec = computeRate(processedCount, spec.startNs),
                        avgDecodeMs = avg(decodeMsSum, processedCount),
                        avgInferMs = avg(inferMsSum, processedCount),
                        batteryTempC = snap.tempC,
                        nativeHeapMb = nativeHeapMb(),
                        peakNativeHeapMb = peakNativeMb,
                        message = msg
                    )
                }
                if (!spec.canContinueCondition(snap)) {
                    flushPending()
                    return BatchModelOutcome(
                        status = BatchRunStatus.PAUSED_BATTERY_OR_CHARGER,
                        modelId = modelId,
                        processedInRun = processedCount,
                        totalIndexedForModel = totalIndexed,
                        skippedCount = skippedTotal,
                        imagesPerSec = computeRate(processedCount, spec.startNs),
                        avgDecodeMs = avg(decodeMsSum, processedCount),
                        avgInferMs = avg(inferMsSum, processedCount),
                        batteryTempC = snap.tempC,
                        nativeHeapMb = nativeHeapMb(),
                        peakNativeHeapMb = peakNativeMb,
                        message = spec.pauseConditionMessage
                    )
                }

                // Overlap prepare (N+1) with inference (N) via bounded queue of size 2
                val queue = Channel<Pair<MediaForIndexingRow, TPrepared?>>(capacity = DECODE_CHANNEL_CAPACITY)
                var abortReason: String? = null

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        try {
                            for (row in page) {
                                if (spec.isStopped()) break
                                val prepared = try {
                                    spec.prepare(row)
                                } catch (_: OutOfMemoryError) {
                                    null
                                } catch (_: Throwable) {
                                    null
                                }
                                queue.send(row to prepared)
                            }
                        } finally {
                            queue.close()
                        }
                    }

                    for ((row, prepared) in queue) {
                        if (spec.isStopped()) {
                            producer.cancel()
                            break
                        }
                        if (prepared == null) {
                            skippedTotal++
                            dao.upsertIndexingFailure(
                                IndexingFailureEntity(
                                    fileHash = row.fileHash,
                                    modelId = modelId,
                                    reason = "Failed to decode or preprocess image",
                                    failedAt = System.currentTimeMillis(),
                                    attempts = 1
                                )
                            )
                            continue
                        }

                        crashGuard.markInFlight(modelId, row.fileHash)
                        val output = try {
                            spec.runInference(openedSession, row, prepared).also {
                                crashGuard.clearInFlightSuccess()
                            }
                        } catch (_: OutOfMemoryError) {
                            crashGuard.clearInFlightOnly()
                            skippedTotal++
                            val msg = crashGuard.recordFailure(
                                dao = dao,
                                modelId = modelId,
                                fileHash = row.fileHash,
                                reason = "OutOfMemoryError during inference"
                            )
                            if (crashGuard.isModelDisabled(modelId)) {
                                abortReason = msg
                                producer.cancel()
                                break
                            }
                            continue
                        } catch (err: Throwable) {
                            crashGuard.clearInFlightOnly()
                            skippedTotal++
                            val msg = crashGuard.recordFailure(
                                dao = dao,
                                modelId = modelId,
                                fileHash = row.fileHash,
                                reason = err.message ?: err.javaClass.simpleName
                            )
                            if (crashGuard.isModelDisabled(modelId)) {
                                abortReason = msg
                                producer.cancel()
                                break
                            }
                            continue
                        }

                        decodeMsSum += output.decodeMs
                        inferMsSum += output.inferMs
                        processedCount++
                        totalIndexed++
                        pendingBatch.add(output.entity)

                        if (pendingBatch.size >= DB_BATCH_SIZE) {
                            flushPending()
                            val nowHeapMb = nativeHeapMb()
                            if (nowHeapMb > peakNativeMb) peakNativeMb = nowHeapMb
                            val thermalNow = ThermalMonitor.readSnapshot(context)
                            progressMap[modelId] = totalIndexed
                            spec.onProgress(
                                AiIndexingProgressState(
                                    phase = AiIndexJobPhase.RUNNING,
                                    modelId = modelId,
                                    activeModelLabel = spec.variant.variantLabel,
                                    processedInRun = processedCount,
                                    totalIndexedForModel = totalIndexed,
                                    totalPublicImages = spec.totalPublicImages,
                                    skippedCount = skippedTotal,
                                    imagesPerSec = computeRate(processedCount, spec.startNs),
                                    avgDecodeMs = avg(decodeMsSum, processedCount),
                                    avgInferMs = avg(inferMsSum, processedCount),
                                    batteryTempC = thermalNow.tempC,
                                    nativeHeapMb = nowHeapMb,
                                    peakNativeHeapMb = peakNativeMb,
                                    lastBackendUsed = meta.backendLabel,
                                    lastOptProfileUsed = meta.optProfileLabel,
                                    message = meta.startMessage,
                                    isManualRun = spec.isManual,
                                    isMicroBatch = spec.isMicroBatch,
                                    modelProgressMap = progressMap.toMap()
                                )
                            )
                            if (ThermalMonitor.shouldPauseForHeat(thermalNow, alreadyPausedForHeat = false)) {
                                producer.cancel()
                                abortReason = THERMAL_ABORT_TOKEN
                                break
                            }
                        }
                    }
                    producer.join()
                }

                if (abortReason == THERMAL_ABORT_TOKEN) {
                    val thermalNow = ThermalMonitor.readSnapshot(context)
                    return BatchModelOutcome(
                        status = BatchRunStatus.PAUSED_TOO_HOT,
                        modelId = modelId,
                        processedInRun = processedCount,
                        totalIndexedForModel = totalIndexed,
                        skippedCount = skippedTotal,
                        imagesPerSec = computeRate(processedCount, spec.startNs),
                        avgDecodeMs = avg(decodeMsSum, processedCount),
                        avgInferMs = avg(inferMsSum, processedCount),
                        batteryTempC = thermalNow.tempC,
                        nativeHeapMb = nativeHeapMb(),
                        peakNativeHeapMb = peakNativeMb,
                        message = if (spec.isManual) {
                            "Phone is too hot (${formatTemp(thermalNow.tempC)}). Paused safely — progress saved."
                        } else {
                            "Paused quietly at ${formatTemp(thermalNow.tempC)}; will resume below 38°C."
                        }
                    )
                } else if (abortReason != null) {
                    flushPending()
                    return BatchModelOutcome(
                        status = BatchRunStatus.STOPPED_OOM_OR_ERROR,
                        modelId = modelId,
                        processedInRun = processedCount,
                        totalIndexedForModel = totalIndexed,
                        skippedCount = skippedTotal,
                        imagesPerSec = computeRate(processedCount, spec.startNs),
                        avgDecodeMs = avg(decodeMsSum, processedCount),
                        avgInferMs = avg(inferMsSum, processedCount),
                        batteryTempC = ThermalMonitor.readSnapshot(context).tempC,
                        nativeHeapMb = nativeHeapMb(),
                        peakNativeHeapMb = peakNativeMb,
                        message = abortReason
                    )
                }
            }

            flushPending()
            val endHeapMb = nativeHeapMb()
            if (endHeapMb > peakNativeMb) peakNativeMb = endHeapMb
            val thermalEnd = ThermalMonitor.readSnapshot(context)
            val stopped = spec.isStopped()
            return BatchModelOutcome(
                status = if (stopped) BatchRunStatus.CANCELLED else BatchRunStatus.COMPLETED,
                modelId = modelId,
                processedInRun = processedCount,
                totalIndexedForModel = totalIndexed,
                skippedCount = skippedTotal,
                imagesPerSec = computeRate(processedCount, spec.startNs),
                avgDecodeMs = avg(decodeMsSum, processedCount),
                avgInferMs = avg(inferMsSum, processedCount),
                batteryTempC = thermalEnd.tempC,
                nativeHeapMb = endHeapMb,
                peakNativeHeapMb = peakNativeMb,
                message = if (stopped) {
                    "Indexing stopped — progress saved."
                } else {
                    spec.formatSuccessMessage(processedCount, totalIndexed, spec.totalPublicImages)
                }
            )
        } catch (_: CancellationException) {
            runCatching { flushPending() }
            return BatchModelOutcome(
                status = BatchRunStatus.CANCELLED,
                modelId = modelId,
                processedInRun = processedCount,
                totalIndexedForModel = totalIndexed,
                skippedCount = skippedTotal,
                imagesPerSec = computeRate(processedCount, spec.startNs),
                avgDecodeMs = avg(decodeMsSum, processedCount),
                avgInferMs = avg(inferMsSum, processedCount),
                batteryTempC = ThermalMonitor.readSnapshot(context).tempC,
                nativeHeapMb = nativeHeapMb(),
                peakNativeHeapMb = peakNativeMb,
                message = "Indexing cancelled — progress saved."
            )
        } catch (t: Throwable) {
            runCatching { flushPending() }
            return BatchModelOutcome(
                status = BatchRunStatus.STOPPED_OOM_OR_ERROR,
                modelId = modelId,
                processedInRun = processedCount,
                totalIndexedForModel = totalIndexed,
                skippedCount = skippedTotal,
                imagesPerSec = computeRate(processedCount, spec.startNs),
                avgDecodeMs = avg(decodeMsSum, processedCount),
                avgInferMs = avg(inferMsSum, processedCount),
                batteryTempC = ThermalMonitor.readSnapshot(context).tempC,
                nativeHeapMb = nativeHeapMb(),
                peakNativeHeapMb = peakNativeMb,
                message = "Indexing failed: ${t.message ?: t.javaClass.simpleName}"
            )
        } finally {
            session?.let { runCatching { spec.closeSession(it) } }
            if (pausedThumbs) {
                app?.resumeThumbnails()
            }
        }
    }

    private fun computeRate(processedCount: Int, startNs: Long): Float {
        if (processedCount <= 0) return 0f
        val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.001)
        return (processedCount / elapsedSec).toFloat()
    }

    private fun avg(sumMs: Long, count: Int): Float =
        if (count > 0) sumMs.toFloat() / count else 0f
}
