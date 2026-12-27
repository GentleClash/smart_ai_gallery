package com.smartgallery.core.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import androidx.exifinterface.media.ExifInterface
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

data class OcrLineResult(
    val text: String,
    val confidence: Float,
    val globalTopY: Float,
    val globalBottomY: Float,
    val leftX: Float,
    val wasRotatedVertical: Boolean,
    val wasFlipped180: Boolean,
    val clsConfidence: Float
)

data class OcrImageResult(
    val fullText: String,
    val lines: List<OcrLineResult>,
    val wordCount: Int,
    val avgConfidence: Float,
    val imageWidth: Int,
    val imageHeight: Int,
    val tileCount: Int,
    val detMs: Long,
    val clsMs: Long,
    val recMs: Long,
    val totalMs: Long
)

/**
 * Pure-Kotlin 3-stage PP-OCRv6 Small ONNX engine (`det` -> `cls` -> `rec` + CTC greedy decode).
 *
 * - Reads detection thresholds/unclip/normalization, orientation input size/normalization,
 *   and recognition normalization/character dictionary directly from the downloaded `inference.yml` files.
 * - Normalizes EXIF orientation before detection.
 * - Caps normal photos to ~1280 px on the longest edge via `inSampleSize`, while decoding tall
 *   scrolling screenshots at ~1080 px width in overlapping vertical tiles (~1280 px tall, 180 px
 *   overlap) via `BitmapRegionDecoder` and deduplicating repeated lines inside the overlap band.
 * - Rotates tall crops (`height >= 1.5 * width`) 90° before running the 0°/180° orientation classifier.
 */
class OcrEngine private constructor(
    private val env: OrtEnvironment,
    private val detConfig: OcrDetConfig,
    private val clsConfig: OcrClsConfig,
    private val recConfig: OcrRecConfig,
    private val detOptions: OrtSession.SessionOptions,
    private val detSession: OrtSession,
    private val clsOptions: OrtSession.SessionOptions?,
    private val clsSession: OrtSession?,
    private val recOptions: OrtSession.SessionOptions,
    private val recSession: OrtSession,
    private val detInputName: String,
    private val clsInputName: String?,
    private val recInputName: String,
    val ctcVocab: List<String>,
    val recOutputClasses: Int?,
    val actualProfile: OrtOptProfile,
    val backend: OrtBackend,
    val loadMs: Long,
    val fallbackUsed: Boolean
) : Closeable {

    private data class PointF2(val x: Float, val y: Float)

    private data class DetectedQuad(
        val tl: PointF2,
        val tr: PointF2,
        val br: PointF2,
        val bl: PointF2
    ) {
        val centerY: Float get() = (tl.y + tr.y + br.y + bl.y) * 0.25f
        val minX: Float get() = minOf(tl.x, tr.x, br.x, bl.x)
        val minY: Float get() = minOf(tl.y, tr.y, br.y, bl.y)
        val maxY: Float get() = maxOf(tl.y, tr.y, br.y, bl.y)
        val height: Float get() = (maxY - minY).coerceAtLeast(1f)
    }

    private data class TileSpec(
        val srcRect: Rect,
        val globalTopY: Float,
        val scaleToTile: Float,
        val isFirstTile: Boolean
    )

    fun extractTextFromFile(
        filePath: String,
        useAngleClassifier: Boolean = true,
        fallbackExifOrientation: Int = ExifInterface.ORIENTATION_NORMAL,
        dropScore: Float = DEFAULT_DROP_SCORE
    ): OcrImageResult? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null
        val tTotal0 = System.nanoTime()

        val exifOrientation = runCatching {
            ExifInterface(filePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                fallbackExifOrientation
            )
        }.getOrDefault(fallbackExifOrientation)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val swapsAxes = exifOrientation == ExifInterface.ORIENTATION_ROTATE_90 ||
            exifOrientation == ExifInterface.ORIENTATION_ROTATE_270 ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSPOSE ||
            exifOrientation == ExifInterface.ORIENTATION_TRANSVERSE
        val uprightW = if (swapsAxes) bounds.outHeight else bounds.outWidth
        val uprightH = if (swapsAxes) bounds.outWidth else bounds.outHeight
        val isLongScreenshot = uprightH > uprightW * LONG_SCREENSHOT_ASPECT_RATIO && uprightH > TILE_HEIGHT_PX

        var totalDetMs = 0L
        var totalClsMs = 0L
        var totalRecMs = 0L
        val allLines = mutableListOf<OcrLineResult>()
        var tileCount = 0

        if (isLongScreenshot && exifOrientation == ExifInterface.ORIENTATION_NORMAL) {
            // Stream overlapping vertical tiles via BitmapRegionDecoder so tall screenshots never OOM
            val decoder = runCatching {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(filePath, false)
            }.getOrNull()
            if (decoder != null) {
                try {
                    val sampleSize = computeWidthInSampleSize(uprightW, TARGET_TILE_WIDTH_PX)
                    val tiles = buildVerticalTileSpecs(uprightW, uprightH, sampleSize)
                    tileCount = tiles.size
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inScaled = false
                    }
                    for (tile in tiles) {
                        val rawTile = decoder.decodeRegion(tile.srcRect, decodeOpts) ?: continue
                        val prepared = ensureMaxWidth(rawTile, TARGET_TILE_WIDTH_PX)
                        if (prepared !== rawTile) rawTile.recycle()
                        val effectiveScale = prepared.width.toFloat() / tile.srcRect.width().coerceAtLeast(1).toFloat()
                        try {
                            val tileRes = runPipelineOnBitmap(
                                bitmap = prepared,
                                useAngleClassifier = useAngleClassifier,
                                dropScore = dropScore,
                                globalYOffset = tile.srcRect.top.toFloat(),
                                inverseScaleY = 1f / effectiveScale
                            )
                            totalDetMs += tileRes.detMs
                            totalClsMs += tileRes.clsMs
                            totalRecMs += tileRes.recMs
                            appendTileLinesDeduped(
                                accumulated = allLines,
                                newLines = tileRes.lines,
                                isFirstTile = tile.isFirstTile,
                                overlapGlobalPx = TILE_OVERLAP_PX * (1f / effectiveScale)
                            )
                        } finally {
                            if (!prepared.isRecycled) prepared.recycle()
                        }
                    }
                } finally {
                    decoder.recycle()
                }
            } else {
                // Fallback if BitmapRegionDecoder is unavailable for this format
                val sampleSize = computeWidthInSampleSize(uprightW, TARGET_TILE_WIDTH_PX)
                val full = decodeUprightBitmap(filePath, sampleSize, exifOrientation) ?: return null
                try {
                    val tiles = processInMemoryLongBitmap(full, useAngleClassifier, dropScore)
                    tileCount = tiles.tileCount
                    totalDetMs = tiles.detMs
                    totalClsMs = tiles.clsMs
                    totalRecMs = tiles.recMs
                    allLines.addAll(tiles.lines)
                } finally {
                    if (!full.isRecycled) full.recycle()
                }
            }
        } else if (isLongScreenshot) {
            // Rotated tall screenshot: normalize EXIF first, then tile in memory
            val sampleSize = computeWidthInSampleSize(uprightW, TARGET_TILE_WIDTH_PX)
            val full = decodeUprightBitmap(filePath, sampleSize, exifOrientation) ?: return null
            try {
                val res = processInMemoryLongBitmap(full, useAngleClassifier, dropScore)
                tileCount = res.tileCount
                totalDetMs = res.detMs
                totalClsMs = res.clsMs
                totalRecMs = res.recMs
                allLines.addAll(res.lines)
            } finally {
                if (!full.isRecycled) full.recycle()
            }
        } else {
            val sampleSize = computeLongEdgeInSampleSize(uprightW, uprightH, MAX_NORMAL_LONG_EDGE_PX)
            val upright = decodeUprightBitmap(filePath, sampleSize, exifOrientation) ?: return null
            val capped = ensureMaxLongEdge(upright, MAX_NORMAL_LONG_EDGE_PX)
            if (capped !== upright) upright.recycle()
            try {
                tileCount = 1
                val res = runPipelineOnBitmap(
                    bitmap = capped,
                    useAngleClassifier = useAngleClassifier,
                    dropScore = dropScore,
                    globalYOffset = 0f,
                    inverseScaleY = uprightH.toFloat() / capped.height.coerceAtLeast(1).toFloat()
                )
                totalDetMs = res.detMs
                totalClsMs = res.clsMs
                totalRecMs = res.recMs
                allLines.addAll(res.lines)
            } finally {
                if (!capped.isRecycled) capped.recycle()
            }
        }

        val fullText = allLines.joinToString("\n") { it.text }.trim()
        val wordCount = countWordsAndCjkTokens(fullText)
        val avgConf = if (allLines.isEmpty()) 0f else allLines.map { it.confidence }.average().toFloat()
        val totalMs = (System.nanoTime() - tTotal0) / 1_000_000L

        return OcrImageResult(
            fullText = fullText,
            lines = allLines,
            wordCount = wordCount,
            avgConfidence = avgConf,
            imageWidth = uprightW,
            imageHeight = uprightH,
            tileCount = tileCount,
            detMs = totalDetMs,
            clsMs = totalClsMs,
            recMs = totalRecMs,
            totalMs = totalMs
        )
    }

    /**
     * Runs OCR directly on an in-memory upright [Bitmap] (used by DevVerificationRunner to test
     * synthetic 90°/180° rotations of real gallery samples without modifying files on disk).
     */
    fun extractTextFromBitmap(
        bitmap: Bitmap,
        useAngleClassifier: Boolean = true,
        dropScore: Float = DEFAULT_DROP_SCORE
    ): OcrImageResult {
        val t0 = System.nanoTime()
        val isLong = bitmap.height > bitmap.width * LONG_SCREENSHOT_ASPECT_RATIO && bitmap.height > TILE_HEIGHT_PX
        val res = if (isLong) {
            processInMemoryLongBitmap(bitmap, useAngleClassifier, dropScore)
        } else {
            val capped = ensureMaxLongEdge(bitmap, MAX_NORMAL_LONG_EDGE_PX)
            try {
                val r = runPipelineOnBitmap(
                    bitmap = capped,
                    useAngleClassifier = useAngleClassifier,
                    dropScore = dropScore,
                    globalYOffset = 0f,
                    inverseScaleY = bitmap.height.toFloat() / capped.height.coerceAtLeast(1).toFloat()
                )
                OcrImageResult(
                    fullText = r.lines.joinToString("\n") { it.text }.trim(),
                    lines = r.lines,
                    wordCount = 0,
                    avgConfidence = 0f,
                    imageWidth = bitmap.width,
                    imageHeight = bitmap.height,
                    tileCount = 1,
                    detMs = r.detMs,
                    clsMs = r.clsMs,
                    recMs = r.recMs,
                    totalMs = 0L
                )
            } finally {
                if (capped !== bitmap && !capped.isRecycled) capped.recycle()
            }
        }
        val fullText = res.lines.joinToString("\n") { it.text }.trim()
        val wordCount = countWordsAndCjkTokens(fullText)
        val avgConf = if (res.lines.isEmpty()) 0f else res.lines.map { it.confidence }.average().toFloat()
        return res.copy(
            fullText = fullText,
            wordCount = wordCount,
            avgConfidence = avgConf,
            totalMs = (System.nanoTime() - t0) / 1_000_000L
        )
    }

    private data class TileRunResult(
        val lines: List<OcrLineResult>,
        val detMs: Long,
        val clsMs: Long,
        val recMs: Long
    )

    private fun processInMemoryLongBitmap(
        full: Bitmap,
        useAngleClassifier: Boolean,
        dropScore: Float
    ): OcrImageResult {
        val scaledFull = ensureMaxWidth(full, TARGET_TILE_WIDTH_PX)
        val allLines = mutableListOf<OcrLineResult>()
        var detMs = 0L
        var clsMs = 0L
        var recMs = 0L
        var tileCount = 0
        try {
            val h = scaledFull.height
            val w = scaledFull.width
            var top = 0
            while (top < h) {
                val bottom = min(h, top + TILE_HEIGHT_PX)
                val sliceH = (bottom - top).coerceAtLeast(1)
                val tileBmp = Bitmap.createBitmap(scaledFull, 0, top, w, sliceH)
                try {
                    val tileRes = runPipelineOnBitmap(
                        bitmap = tileBmp,
                        useAngleClassifier = useAngleClassifier,
                        dropScore = dropScore,
                        globalYOffset = top.toFloat(),
                        inverseScaleY = 1f
                    )
                    detMs += tileRes.detMs
                    clsMs += tileRes.clsMs
                    recMs += tileRes.recMs
                    appendTileLinesDeduped(allLines, tileRes.lines, tileCount == 0, TILE_OVERLAP_PX.toFloat())
                    tileCount++
                } finally {
                    if (!tileBmp.isRecycled) tileBmp.recycle()
                }
                if (bottom >= h) break
                top += (TILE_HEIGHT_PX - TILE_OVERLAP_PX)
            }
        } finally {
            if (scaledFull !== full && !scaledFull.isRecycled) scaledFull.recycle()
        }
        return OcrImageResult(
            fullText = allLines.joinToString("\n") { it.text }.trim(),
            lines = allLines,
            wordCount = countWordsAndCjkTokens(allLines.joinToString("\n") { it.text }),
            avgConfidence = if (allLines.isEmpty()) 0f else allLines.map { it.confidence }.average().toFloat(),
            imageWidth = full.width,
            imageHeight = full.height,
            tileCount = tileCount,
            detMs = detMs,
            clsMs = clsMs,
            recMs = recMs,
            totalMs = 0L
        )
    }

    private fun runPipelineOnBitmap(
        bitmap: Bitmap,
        useAngleClassifier: Boolean,
        dropScore: Float,
        globalYOffset: Float,
        inverseScaleY: Float
    ): TileRunResult {
        val srcW = bitmap.width
        val srcH = bitmap.height
        val srcPixels = IntArray(srcW * srcH)
        bitmap.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)

        // Stage 1: Text Detection (DBNet)
        val tDet0 = System.nanoTime()
        val detW = roundUpMultipleOf32(srcW, minSize = 32, maxSize = MAX_DET_SIDE_PX)
        val detH = roundUpMultipleOf32(srcH, minSize = 32, maxSize = MAX_DET_SIDE_PX)
        val detScaled = if (srcW != detW || srcH != detH) {
            Bitmap.createScaledBitmap(bitmap, detW, detH, true)
        } else {
            bitmap
        }
        val probMap: FloatArray
        val outW: Int
        val outH: Int
        try {
            val detTensorData = bitmapToChwFloat(
                bmp = detScaled,
                isBgr = detConfig.isBgr,
                scale = detConfig.scale,
                mean = detConfig.mean,
                std = detConfig.std
            )
            val detShape = longArrayOf(1L, 3L, detH.toLong(), detW.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(detTensorData), detShape).use { input ->
                detSession.run(mapOf(detInputName to input)).use { result ->
                    val shape = (result[0].info as TensorInfo).shape
                    outH = shape.getOrNull(2)?.toInt() ?: detH
                    outW = shape.getOrNull(3)?.toInt() ?: detW
                    probMap = extractFlatFloats(result[0].value, outH * outW)
                }
            }
        } finally {
            if (detScaled !== bitmap && !detScaled.isRecycled) detScaled.recycle()
        }

        val rawQuads = extractTextQuadsFromProbMap(
            probMap = probMap,
            mapW = outW,
            mapH = outH,
            srcW = srcW,
            srcH = srcH,
            cfg = detConfig
        )
        val sortedQuads = sortQuadsReadingOrder(rawQuads)
        val detMs = (System.nanoTime() - tDet0) / 1_000_000L

        if (sortedQuads.isEmpty()) {
            return TileRunResult(emptyList(), detMs, 0L, 0L)
        }

        // Stages 2 & 3: Extract crops -> width-sorted batched rec -> confidence-gated batched cls + flip retry
        var clsMs = 0L
        var recMs = 0L
        val lines = ArrayList<OcrLineResult>(sortedQuads.size)

        data class PendingCrop(
            val quad: DetectedQuad,
            val crop: Bitmap,
            val wasRotatedVertical: Boolean,
            var wasFlipped180: Boolean = false,
            var clsConf: Float = 0f
        )

        val pending = ArrayList<PendingCrop>(sortedQuads.size)
        try {
            for (quad in sortedQuads) {
                var crop = extractRectifiedCrop(srcPixels, srcW, srcH, quad) ?: continue
                var wasRotatedVertical = false
                if (crop.height >= crop.width * VERTICAL_ASPECT_RATIO) {
                    val rotated = rotateBitmap(crop, 90f)
                    if (rotated !== crop) crop.recycle()
                    crop = rotated
                    wasRotatedVertical = true
                }
                pending.add(PendingCrop(quad, crop, wasRotatedVertical))
            }

            if (pending.isEmpty()) {
                return TileRunResult(emptyList(), detMs, 0L, 0L)
            }

            // Pass 1: Batched recognition across all crops (width-sorted, mini-batches of REC_BATCH_SIZE)
            val tRec1 = System.nanoTime()
            val finalRec = runRecognitionBatch(pending.map { it.crop }).toMutableList()
            recMs += (System.nanoTime() - tRec1) / 1_000_000L

            // Pass 2: Confidence-gated 180° check only on low-confidence or vertically rotated crops
            if (useAngleClassifier && clsSession != null && clsInputName != null) {
                val clsCandidateIndices = ArrayList<Int>()
                for (i in pending.indices) {
                    if (pending[i].wasRotatedVertical || finalRec[i].second < CLS_RETRY_CONF_THRESHOLD) {
                        clsCandidateIndices.add(i)
                    }
                }
                if (clsCandidateIndices.isNotEmpty()) {
                    val tCls0 = System.nanoTime()
                    val clsResults = runAngleClassifierBatch(clsCandidateIndices.map { pending[it].crop })
                    clsMs += (System.nanoTime() - tCls0) / 1_000_000L

                    val toFlipIndices = ArrayList<Int>()
                    for (k in clsCandidateIndices.indices) {
                        val idx = clsCandidateIndices[k]
                        val (shouldFlip180, conf) = clsResults[k]
                        pending[idx].clsConf = conf
                        if (shouldFlip180) toFlipIndices.add(idx)
                    }

                    if (toFlipIndices.isNotEmpty()) {
                        val flippedCrops = ArrayList<Bitmap>(toFlipIndices.size)
                        try {
                            for (idx in toFlipIndices) {
                                flippedCrops.add(rotateBitmap(pending[idx].crop, 180f))
                            }
                            val tRec2 = System.nanoTime()
                            val flippedRec = runRecognitionBatch(flippedCrops)
                            recMs += (System.nanoTime() - tRec2) / 1_000_000L
                            for (k in toFlipIndices.indices) {
                                val idx = toFlipIndices[k]
                                val (origText, origConf) = finalRec[idx]
                                val (flipText, flipConf) = flippedRec[k]
                                if (flipText.trim().isNotEmpty() && (origText.trim().isEmpty() || flipConf > origConf)) {
                                    finalRec[idx] = flipText to flipConf
                                    pending[idx].wasFlipped180 = true
                                }
                            }
                        } finally {
                            for (bmp in flippedCrops) {
                                if (!bmp.isRecycled) bmp.recycle()
                            }
                        }
                    }
                }
            }

            for (i in pending.indices) {
                val item = pending[i]
                val (text, recConf) = finalRec[i]
                val trimmed = text.trim()
                if (trimmed.isNotEmpty() && recConf >= dropScore) {
                    lines.add(
                        OcrLineResult(
                            text = trimmed,
                            confidence = recConf,
                            globalTopY = globalYOffset + item.quad.minY * inverseScaleY,
                            globalBottomY = globalYOffset + item.quad.maxY * inverseScaleY,
                            leftX = item.quad.minX,
                            wasRotatedVertical = item.wasRotatedVertical,
                            wasFlipped180 = item.wasFlipped180,
                            clsConfidence = item.clsConf
                        )
                    )
                }
            }
        } finally {
            for (item in pending) {
                if (!item.crop.isRecycled) item.crop.recycle()
            }
        }

        return TileRunResult(lines, detMs, clsMs, recMs)
    }

    private fun runAngleClassifierBatch(crops: List<Bitmap>): List<Pair<Boolean, Float>> {
        val session = clsSession ?: return List(crops.size) { false to 0f }
        val inputName = clsInputName ?: return List(crops.size) { false to 0f }
        if (crops.isEmpty()) return emptyList()

        val results = MutableList(crops.size) { false to 0f }
        val clsW = clsConfig.width
        val clsH = clsConfig.height
        val planeStride = clsW * clsH
        val itemStride = planeStride * 3
        val idx180 = clsConfig.labelList.indexOfFirst { it.contains("180") }.takeIf { it >= 0 } ?: 1
        val numClasses = clsConfig.labelList.size.coerceAtLeast(2)

        var start = 0
        while (start < crops.size) {
            val end = min(crops.size, start + CLS_BATCH_SIZE)
            val batchSize = end - start
            val tensorData = FloatArray(batchSize * itemStride)

            for (b in 0 until batchSize) {
                val crop = crops[start + b]
                val resized = if (crop.width != clsW || crop.height != clsH) {
                    Bitmap.createScaledBitmap(crop, clsW, clsH, true)
                } else {
                    crop
                }
                try {
                    packBitmapChwInto(
                        bmp = resized,
                        dst = tensorData,
                        dstOffset = b * itemStride,
                        dstWidth = clsW,
                        planeStride = planeStride,
                        isBgr = clsConfig.isBgr,
                        scale = clsConfig.scale,
                        mean = clsConfig.mean,
                        std = clsConfig.std
                    )
                } finally {
                    if (resized !== crop && !resized.isRecycled) resized.recycle()
                }
            }

            val shape = longArrayOf(batchSize.toLong(), 3L, clsH.toLong(), clsW.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(tensorData), shape).use { input ->
                session.run(mapOf(inputName to input)).use { out ->
                    val batchValue = out[0].value
                    val rows = batchValue as? Array<*>
                    if (rows != null && rows.size >= batchSize && rows[0] is FloatArray) {
                        for (b in 0 until batchSize) {
                            val raw = rows[b] as FloatArray
                            val probs = ensureProbabilities(raw)
                            val p0 = probs.getOrElse(0) { 0f }
                            val p180 = probs.getOrElse(idx180) { 0f }
                            results[start + b] = (p180 > p0 && p180 >= CLS_FLIP_THRESHOLD) to max(p0, p180)
                        }
                    } else {
                        val flat = extractFlatFloats(batchValue, batchSize * numClasses)
                        for (b in 0 until batchSize) {
                            val raw = FloatArray(numClasses) { c -> flat[b * numClasses + c] }
                            val probs = ensureProbabilities(raw)
                            val p0 = probs.getOrElse(0) { 0f }
                            val p180 = probs.getOrElse(idx180) { 0f }
                            results[start + b] = (p180 > p0 && p180 >= CLS_FLIP_THRESHOLD) to max(p0, p180)
                        }
                    }
                }
            }
            start = end
        }
        return results
    }

    private fun runRecognitionBatch(crops: List<Bitmap>): List<Pair<String, Float>> {
        if (crops.isEmpty()) return emptyList()
        val targetH = recConfig.height
        val results = MutableList(crops.size) { "" to 0f }

        // Sort indices by target width so mini-batches minimize right-padding waste
        data class SizedCrop(val origIndex: Int, val crop: Bitmap, val targetW: Int)
        val sorted = crops.mapIndexed { i, crop ->
            val aspect = crop.width.toFloat() / crop.height.coerceAtLeast(1).toFloat()
            val targetW = (targetH * aspect).roundToInt().coerceIn(8, recConfig.maxWidth)
            SizedCrop(i, crop, targetW)
        }.sortedBy { it.targetW }

        var start = 0
        while (start < sorted.size) {
            val end = min(sorted.size, start + REC_BATCH_SIZE)
            val batchSize = end - start
            val batchMaxW = sorted[end - 1].targetW
            val planeStride = targetH * batchMaxW
            val itemStride = recConfig.channels * planeStride
            // Pre-zeroed: right-padded columns [targetW .. batchMaxW) stay 0.0f (neutral normalized value)
            val tensorData = FloatArray(batchSize * itemStride)

            for (b in 0 until batchSize) {
                val item = sorted[start + b]
                val resized = if (item.crop.width != item.targetW || item.crop.height != targetH) {
                    Bitmap.createScaledBitmap(item.crop, item.targetW, targetH, true)
                } else {
                    item.crop
                }
                try {
                    packBitmapChwInto(
                        bmp = resized,
                        dst = tensorData,
                        dstOffset = b * itemStride,
                        dstWidth = batchMaxW,
                        planeStride = planeStride,
                        isBgr = recConfig.isBgr,
                        scale = recConfig.scale,
                        mean = recConfig.mean,
                        std = recConfig.std
                    )
                } finally {
                    if (resized !== item.crop && !resized.isRecycled) resized.recycle()
                }
            }

            val shape = longArrayOf(batchSize.toLong(), recConfig.channels.toLong(), targetH.toLong(), batchMaxW.toLong())
            OnnxTensor.createTensor(env, FloatBuffer.wrap(tensorData), shape).use { input ->
                recSession.run(mapOf(recInputName to input)).use { out ->
                    val outShape = (out[0].info as TensorInfo).shape
                    val seqLen = outShape.getOrNull(1)?.toInt() ?: 0
                    val numClasses = outShape.getOrNull(2)?.toInt() ?: ctcVocab.size
                    if (seqLen > 0 && numClasses > 0) {
                        val batchValue = out[0].value
                        val batchRows = batchValue as? Array<*>
                        if (batchRows != null && batchRows.size >= batchSize && batchRows[0] is Array<*>) {
                            for (b in 0 until batchSize) {
                                @Suppress("UNCHECKED_CAST")
                                val seqRows = batchRows[b] as Array<FloatArray>
                                results[sorted[start + b].origIndex] =
                                    decodeCtcGreedyRows(seqRows, seqLen, numClasses, ctcVocab)
                            }
                        } else {
                            val flat = extractFlatFloats(batchValue, batchSize * seqLen * numClasses)
                            val perItem = seqLen * numClasses
                            for (b in 0 until batchSize) {
                                val slice = flat.copyOfRange(b * perItem, (b + 1) * perItem)
                                results[sorted[start + b].origIndex] =
                                    decodeCtcGreedy(slice, seqLen, numClasses, ctcVocab)
                            }
                        }
                    }
                }
            }
            start = end
        }
        return results
    }

    private fun packBitmapChwInto(
        bmp: Bitmap,
        dst: FloatArray,
        dstOffset: Int,
        dstWidth: Int,
        planeStride: Int,
        isBgr: Boolean,
        scale: Float,
        mean: FloatArray,
        std: FloatArray
    ) {
        val w = bmp.width
        val h = bmp.height
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        val m0 = mean[0]; val m1 = mean[1]; val m2 = mean[2]
        val invS0 = 1f / std[0]; val invS1 = 1f / std[1]; val invS2 = 1f / std[2]
        val p1Base = dstOffset + planeStride
        val p2Base = dstOffset + planeStride * 2
        for (y in 0 until h) {
            val srcRow = y * w
            val dstRow = y * dstWidth
            for (x in 0 until w) {
                val p = pixels[srcRow + x]
                val r = ((p shr 16) and 0xFF).toFloat()
                val g = ((p shr 8) and 0xFF).toFloat()
                val b = (p and 0xFF).toFloat()
                if (isBgr) {
                    dst[dstOffset + dstRow + x] = (b * scale - m0) * invS0
                    dst[p1Base + dstRow + x] = (g * scale - m1) * invS1
                    dst[p2Base + dstRow + x] = (r * scale - m2) * invS2
                } else {
                    dst[dstOffset + dstRow + x] = (r * scale - m0) * invS0
                    dst[p1Base + dstRow + x] = (g * scale - m1) * invS1
                    dst[p2Base + dstRow + x] = (b * scale - m2) * invS2
                }
            }
        }
    }

    private fun decodeCtcGreedyRows(
        seqRows: Array<FloatArray>,
        seqLen: Int,
        numClasses: Int,
        vocab: List<String>
    ): Pair<String, Float> {
        val sb = StringBuilder(seqLen)
        var prevIdx = -1
        var confSum = 0.0
        var emitted = 0

        val actualSeq = min(seqLen, seqRows.size)
        for (t in 0 until actualSeq) {
            val row = seqRows[t]
            val actualClasses = min(numClasses, row.size)
            var bestIdx = 0
            var bestVal = Float.NEGATIVE_INFINITY
            var minVal = Float.POSITIVE_INFINITY
            for (c in 0 until actualClasses) {
                val v = row[c]
                if (v > bestVal) {
                    bestVal = v
                    bestIdx = c
                }
                if (v < minVal) minVal = v
            }
            if (bestIdx != 0 && bestIdx != prevIdx && bestIdx < vocab.size) {
                val prob = if (minVal >= -0.001f && bestVal <= 1.001f) {
                    bestVal.coerceIn(0f, 1f)
                } else {
                    var sumExp = 0.0
                    for (c in 0 until actualClasses) {
                        sumExp += exp((row[c] - bestVal).toDouble())
                    }
                    (1.0 / sumExp.coerceAtLeast(1e-9)).toFloat()
                }
                sb.append(vocab[bestIdx])
                confSum += prob.toDouble()
                emitted++
            }
            prevIdx = bestIdx
        }
        val avgConf = if (emitted > 0) (confSum / emitted.toDouble()).toFloat() else 0f
        return sb.toString() to avgConf
    }

    // =========================================================================
    // DBNet Post-Processing: connected components, convex hull, min-area quad, unclip
    // =========================================================================

    private fun extractTextQuadsFromProbMap(
        probMap: FloatArray,
        mapW: Int,
        mapH: Int,
        srcW: Int,
        srcH: Int,
        cfg: OcrDetConfig
    ): List<DetectedQuad> {
        val total = mapW * mapH
        if (probMap.size < total || total <= 0) return emptyList()

        val visited = BooleanArray(total)
        val queue = IntArray(total)
        val scaleX = srcW.toFloat() / mapW.toFloat()
        val scaleY = srcH.toFloat() / mapH.toFloat()
        val thresh = cfg.thresh
        val boxThresh = cfg.boxThresh
        val quads = ArrayList<DetectedQuad>(32)

        for (startIdx in 0 until total) {
            if (visited[startIdx] || probMap[startIdx] <= thresh) continue
            if (quads.size >= cfg.maxCandidates) break

            var head = 0
            var tail = 0
            queue[tail++] = startIdx
            visited[startIdx] = true

            var minX = mapW
            var maxX = -1
            var minY = mapH
            var maxY = -1
            var probSum = 0.0
            var count = 0
            val boundary = ArrayList<Int>(64)

            while (head < tail) {
                val idx = queue[head++]
                val x = idx % mapW
                val y = idx / mapW
                count++
                probSum += probMap[idx].toDouble()
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y

                var isBoundary = false
                // 4-neighbors
                if (x > 0) {
                    val n = idx - 1
                    if (probMap[n] > thresh) {
                        if (!visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    } else isBoundary = true
                } else isBoundary = true

                if (x + 1 < mapW) {
                    val n = idx + 1
                    if (probMap[n] > thresh) {
                        if (!visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    } else isBoundary = true
                } else isBoundary = true

                if (y > 0) {
                    val n = idx - mapW
                    if (probMap[n] > thresh) {
                        if (!visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    } else isBoundary = true
                } else isBoundary = true

                if (y + 1 < mapH) {
                    val n = idx + mapW
                    if (probMap[n] > thresh) {
                        if (!visited[n]) {
                            visited[n] = true
                            queue[tail++] = n
                        }
                    } else isBoundary = true
                } else isBoundary = true

                if (isBoundary) {
                    boundary.add(idx)
                }
            }

            val boxW = maxX - minX + 1
            val boxH = maxY - minY + 1
            if (count < 6 || boxW < 3 || boxH < 2) continue

            val meanScore = (probSum / count.toDouble()).toFloat()
            if (meanScore < boxThresh) continue

            val quad = fitAndUnclipMinAreaQuad(
                boundary = boundary,
                mapW = mapW,
                minX = minX,
                minY = minY,
                maxX = maxX,
                maxY = maxY,
                unclipRatio = cfg.unclipRatio,
                scaleX = scaleX,
                scaleY = scaleY,
                srcW = srcW,
                srcH = srcH
            ) ?: continue

            quads.add(quad)
        }

        return quads
    }

    private fun fitAndUnclipMinAreaQuad(
        boundary: List<Int>,
        mapW: Int,
        minX: Int,
        minY: Int,
        maxX: Int,
        maxY: Int,
        unclipRatio: Float,
        scaleX: Float,
        scaleY: Float,
        srcW: Int,
        srcH: Int
    ): DetectedQuad? {
        val hull = if (boundary.size >= 3) {
            val pts = boundary.map { idx ->
                PointF2((idx % mapW).toFloat() + 0.5f, (idx / mapW).toFloat() + 0.5f)
            }
            convexHull(pts)
        } else {
            emptyList()
        }

        var bestArea = Float.POSITIVE_INFINITY
        var bestUx = 1f
        var bestUy = 0f
        var bestMinU = 0f
        var bestMaxU = 0f
        var bestMinV = 0f
        var bestMaxV = 0f

        if (hull.size >= 3) {
            for (i in hull.indices) {
                val p0 = hull[i]
                val p1 = hull[(i + 1) % hull.size]
                val ex = p1.x - p0.x
                val ey = p1.y - p0.y
                val len = hypot(ex, ey)
                if (len < 1e-4f) continue
                val ux = ex / len
                val uy = ey / len
                val vx = -uy
                val vy = ux

                var minU = Float.POSITIVE_INFINITY
                var maxU = Float.NEGATIVE_INFINITY
                var minV = Float.POSITIVE_INFINITY
                var maxV = Float.NEGATIVE_INFINITY
                for (p in hull) {
                    val u = p.x * ux + p.y * uy
                    val v = p.x * vx + p.y * vy
                    if (u < minU) minU = u
                    if (u > maxU) maxU = u
                    if (v < minV) minV = v
                    if (v > maxV) maxV = v
                }
                val area = (maxU - minU) * (maxV - minV)
                if (area < bestArea) {
                    bestArea = area
                    bestUx = ux
                    bestUy = uy
                    bestMinU = minU
                    bestMaxU = maxU
                    bestMinV = minV
                    bestMaxV = maxV
                }
            }
        }

        if (!bestArea.isFinite()) {
            bestMinU = minX.toFloat()
            bestMaxU = (maxX + 1).toFloat()
            bestMinV = minY.toFloat()
            bestMaxV = (maxY + 1).toFloat()
        }

        val w = (bestMaxU - bestMinU).coerceAtLeast(1f)
        val h = (bestMaxV - bestMinV).coerceAtLeast(1f)
        val perimeter = 2f * (w + h)
        val expand = (w * h * unclipRatio) / perimeter.coerceAtLeast(1e-3f)

        val eMinU = bestMinU - expand
        val eMaxU = bestMaxU + expand
        val eMinV = bestMinV - expand
        val eMaxV = bestMaxV + expand
        val bestVx = -bestUy
        val bestVy = bestUx

        fun unproject(u: Float, v: Float): PointF2 {
            val mx = u * bestUx + v * bestVx
            val my = u * bestUy + v * bestVy
            return PointF2(
                x = (mx * scaleX).coerceIn(0f, (srcW - 1).toFloat()),
                y = (my * scaleY).coerceIn(0f, (srcH - 1).toFloat())
            )
        }

        val rawCorners = listOf(
            unproject(eMinU, eMinV),
            unproject(eMaxU, eMinV),
            unproject(eMaxU, eMaxV),
            unproject(eMinU, eMaxV)
        )
        val ordered = orderQuadClockwise(rawCorners)
        val qw = hypot(ordered[1].x - ordered[0].x, ordered[1].y - ordered[0].y)
        val qh = hypot(ordered[3].x - ordered[0].x, ordered[3].y - ordered[0].y)
        if (min(qw, qh) < 4f || max(qw, qh) < 8f) return null
        return DetectedQuad(ordered[0], ordered[1], ordered[2], ordered[3])
    }

    private fun convexHull(points: List<PointF2>): List<PointF2> {
        val sorted = points.sortedWith(compareBy<PointF2> { it.x }.thenBy { it.y })
        if (sorted.size <= 2) return sorted
        fun cross(o: PointF2, a: PointF2, b: PointF2): Float =
            (a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)

        val lower = ArrayList<PointF2>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0f) {
                lower.removeAt(lower.size - 1)
            }
            lower.add(p)
        }
        val upper = ArrayList<PointF2>()
        for (i in sorted.indices.reversed()) {
            val p = sorted[i]
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0f) {
                upper.removeAt(upper.size - 1)
            }
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        lower.addAll(upper)
        return lower
    }

    private fun orderQuadClockwise(pts: List<PointF2>): List<PointF2> {
        // First order around centroid, then pick top-left (smallest x+y) as index 0
        val cx = pts.map { it.x }.average().toFloat()
        val cy = pts.map { it.y }.average().toFloat()
        val ccw = pts.sortedBy { atan2(it.y - cy, it.x - cx) }
        val tlIdx = ccw.indices.minByOrNull { ccw[it].x + ccw[it].y } ?: 0
        return List(4) { i -> ccw[(tlIdx + i) % 4] }
    }

    private fun sortQuadsReadingOrder(quads: List<DetectedQuad>): List<DetectedQuad> {
        if (quads.size <= 1) return quads
        val sortedHeights = quads.map { it.height }.sorted()
        val medianH = sortedHeights[sortedHeights.size / 2].coerceAtLeast(8f)
        val rowTolerance = medianH * 0.55f

        val byY = quads.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<DetectedQuad>>()
        for (q in byY) {
            val lastRow = rows.lastOrNull()
            if (lastRow != null && abs(q.centerY - lastRow.map { it.centerY }.average().toFloat()) <= rowTolerance) {
                lastRow.add(q)
            } else {
                rows.add(mutableListOf(q))
            }
        }
        return rows.flatMap { row -> row.sortedBy { it.minX } }
    }

    private fun extractRectifiedCrop(
        srcPixels: IntArray,
        srcW: Int,
        srcH: Int,
        q: DetectedQuad
    ): Bitmap? {
        val topW = hypot(q.tr.x - q.tl.x, q.tr.y - q.tl.y)
        val botW = hypot(q.br.x - q.bl.x, q.br.y - q.bl.y)
        val leftH = hypot(q.bl.x - q.tl.x, q.bl.y - q.tl.y)
        val rightH = hypot(q.br.x - q.tr.x, q.br.y - q.tr.y)

        val dstW = max(topW, botW).roundToInt().coerceIn(4, 2400)
        val dstH = max(leftH, rightH).roundToInt().coerceIn(4, 2400)
        val outPixels = IntArray(dstW * dstH)

        val invW = if (dstW > 1) 1f / (dstW - 1) else 0f
        val invH = if (dstH > 1) 1f / (dstH - 1) else 0f

        for (dy in 0 until dstH) {
            val v = dy * invH
            val rowStart = dy * dstW
            val leftX = q.tl.x + (q.bl.x - q.tl.x) * v
            val leftY = q.tl.y + (q.bl.y - q.tl.y) * v
            val rightX = q.tr.x + (q.br.x - q.tr.x) * v
            val rightY = q.tr.y + (q.br.y - q.tr.y) * v

            for (dx in 0 until dstW) {
                val u = dx * invW
                val sx = (leftX + (rightX - leftX) * u).coerceIn(0f, (srcW - 1).toFloat())
                val sy = (leftY + (rightY - leftY) * u).coerceIn(0f, (srcH - 1).toFloat())
                outPixels[rowStart + dx] = sampleBilinear(srcPixels, srcW, srcH, sx, sy)
            }
        }
        return Bitmap.createBitmap(outPixels, dstW, dstH, Bitmap.Config.ARGB_8888)
    }

    private fun sampleBilinear(pixels: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val x0 = floor(x).toInt().coerceIn(0, w - 1)
        val y0 = floor(y).toInt().coerceIn(0, h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val fx = x - x0
        val fy = y - y0

        val c00 = pixels[y0 * w + x0]
        val c10 = pixels[y0 * w + x1]
        val c01 = pixels[y1 * w + x0]
        val c11 = pixels[y1 * w + x1]

        fun lerpCh(shift: Int): Int {
            val p00 = (c00 shr shift) and 0xFF
            val p10 = (c10 shr shift) and 0xFF
            val p01 = (c01 shr shift) and 0xFF
            val p11 = (c11 shr shift) and 0xFF
            val top = p00 + (p10 - p00) * fx
            val bot = p01 + (p11 - p01) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }

        val r = lerpCh(16)
        val g = lerpCh(8)
        val b = lerpCh(0)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    override fun close() {
        runCatching { detSession.close() }
        runCatching { detOptions.close() }
        runCatching { clsSession?.close() }
        runCatching { clsOptions?.close() }
        runCatching { recSession.close() }
        runCatching { recOptions.close() }
    }

    companion object {
        const val MAX_NORMAL_LONG_EDGE_PX = 1280
        const val MAX_DET_SIDE_PX = 960
        const val TARGET_TILE_WIDTH_PX = 1080
        const val TILE_HEIGHT_PX = 1280
        const val TILE_OVERLAP_PX = 180
        const val LONG_SCREENSHOT_ASPECT_RATIO = 2.2f
        const val VERTICAL_ASPECT_RATIO = 1.5f
        const val CLS_FLIP_THRESHOLD = 0.85f
        const val CLS_RETRY_CONF_THRESHOLD = 0.70f
        const val REC_BATCH_SIZE = 8
        const val CLS_BATCH_SIZE = 16
        const val DEFAULT_DROP_SCORE = 0.5f

        // Production default locked to DEFAULT_CPU; dev runner can isolate XNNPACK per submodel
        val LOCKED_BACKEND: OrtBackend = OrtBackend.DEFAULT_CPU

        /**
         * Opens det, cls, and rec ONNX sessions plus their YAML configs.
         * All three submodels default to [LOCKED_BACKEND] (`DEFAULT_CPU`); dev isolation tests
         * can override individual submodel backends without affecting production defaults.
         */
        fun open(
            detOnnxFile: File,
            detYmlFile: File,
            clsOnnxFile: File?,
            clsYmlFile: File?,
            recOnnxFile: File,
            recYmlFile: File,
            preferredOptProfile: OrtOptProfile = OrtOptProfile.NO_OPT_NO_ARENA,
            threads: Int = min(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)),
            allowFallback: Boolean = true,
            detBackend: OrtBackend = LOCKED_BACKEND,
            clsBackend: OrtBackend = LOCKED_BACKEND,
            recBackend: OrtBackend = LOCKED_BACKEND
        ): OcrEngine {
            val t0 = System.nanoTime()
            val env = OrtEnvironment.getEnvironment()
            val detCfg = OcrConfigParser.parseDetConfig(detYmlFile)
            val clsCfg = clsYmlFile?.let { OcrConfigParser.parseClsConfig(it) } ?: OcrClsConfig()
            val recCfg = OcrConfigParser.parseRecConfig(recYmlFile)

            var usedProfile = preferredOptProfile
            var fallbackUsed = false

            fun loadSingle(file: File, modelBackend: OrtBackend): Pair<OrtSession.SessionOptions, OrtSession> {
                return try {
                    val opts = buildSessionOptions(usedProfile, threads, modelBackend)
                    val sess = env.createSession(file.absolutePath, opts)
                    opts to sess
                } catch (err: Throwable) {
                    if (!allowFallback || usedProfile == OrtOptProfile.NO_OPT_NO_ARENA) throw err
                    usedProfile = OrtOptProfile.NO_OPT_NO_ARENA
                    fallbackUsed = true
                    val opts = buildSessionOptions(usedProfile, threads, modelBackend)
                    val sess = env.createSession(file.absolutePath, opts)
                    opts to sess
                }
            }

            val (detOpts, detSess) = loadSingle(detOnnxFile, detBackend)
            var clsPair: Pair<OrtSession.SessionOptions, OrtSession>? = null
            var recPair: Pair<OrtSession.SessionOptions, OrtSession>? = null
            try {
                if (clsOnnxFile != null && clsOnnxFile.exists()) {
                    clsPair = loadSingle(clsOnnxFile, clsBackend)
                }
                recPair = loadSingle(recOnnxFile, recBackend)

                val detIn = detSess.inputNames.firstOrNull() ?: "x"
                val clsIn = clsPair?.second?.inputNames?.firstOrNull()
                val recIn = recPair.second.inputNames.firstOrNull() ?: "x"
                val recOutInfo = recPair.second.outputInfo.values.firstOrNull()?.info as? TensorInfo
                val recClasses = recOutInfo?.shape?.getOrNull(2)?.toInt()?.takeIf { it > 0 }
                val vocab = recCfg.buildCtcVocab(recClasses)

                return OcrEngine(
                    env = env,
                    detConfig = detCfg,
                    clsConfig = clsCfg,
                    recConfig = recCfg,
                    detOptions = detOpts,
                    detSession = detSess,
                    clsOptions = clsPair?.first,
                    clsSession = clsPair?.second,
                    recOptions = recPair.first,
                    recSession = recPair.second,
                    detInputName = detIn,
                    clsInputName = clsIn,
                    recInputName = recIn,
                    ctcVocab = vocab,
                    recOutputClasses = recClasses,
                    actualProfile = usedProfile,
                    backend = LOCKED_BACKEND,
                    loadMs = (System.nanoTime() - t0) / 1_000_000L,
                    fallbackUsed = fallbackUsed
                )
            } catch (err: Throwable) {
                runCatching { detSess.close() }
                runCatching { detOpts.close() }
                runCatching { clsPair?.second?.close() }
                runCatching { clsPair?.first?.close() }
                runCatching { recPair?.second?.close() }
                runCatching { recPair?.first?.close() }
                throw err
            }
        }

        private fun buildSessionOptions(
            profile: OrtOptProfile,
            threads: Int,
            backend: OrtBackend
        ): OrtSession.SessionOptions {
            val safeThreads = threads.coerceIn(1, 8)
            return OrtSession.SessionOptions().apply {
                setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
                when (profile) {
                    OrtOptProfile.BASIC_OPT -> {
                        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
                        setCPUArenaAllocator(true)
                        setMemoryPatternOptimization(true)
                    }
                    OrtOptProfile.NO_OPT_NO_ARENA -> {
                        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.NO_OPT)
                        setCPUArenaAllocator(false)
                        setMemoryPatternOptimization(false)
                    }
                }
                when (backend) {
                    OrtBackend.DEFAULT_CPU -> {
                        setIntraOpNumThreads(safeThreads)
                        setInterOpNumThreads(1)
                    }
                    OrtBackend.XNNPACK -> {
                        addConfigEntry("session.intra_op.allow_spinning", "0")
                        setIntraOpNumThreads(1)
                        setInterOpNumThreads(1)
                        addXnnpack(mapOf("intra_op_num_threads" to safeThreads.toString()))
                    }
                }
            }
        }

        /**
         * CTC greedy decode: collapse consecutive duplicate indices and skip index 0 (`<blank>`).
         */
        internal fun decodeCtcGreedy(
            logits: FloatArray,
            seqLen: Int,
            numClasses: Int,
            vocab: List<String>
        ): Pair<String, Float> {
            val sb = StringBuilder(seqLen)
            var prevIdx = -1
            var confSum = 0.0
            var emitted = 0

            for (t in 0 until seqLen) {
                val base = t * numClasses
                var bestIdx = 0
                var bestVal = Float.NEGATIVE_INFINITY
                var minVal = Float.POSITIVE_INFINITY
                for (c in 0 until numClasses) {
                    val v = logits[base + c]
                    if (v > bestVal) {
                        bestVal = v
                        bestIdx = c
                    }
                    if (v < minVal) minVal = v
                }

                if (bestIdx != 0 && bestIdx != prevIdx && bestIdx < vocab.size) {
                    val prob = if (minVal >= -0.001f && bestVal <= 1.001f) {
                        bestVal.coerceIn(0f, 1f)
                    } else {
                        var sumExp = 0.0
                        for (c in 0 until numClasses) {
                            sumExp += exp((logits[base + c] - bestVal).toDouble())
                        }
                        (1.0 / sumExp.coerceAtLeast(1e-9)).toFloat()
                    }
                    sb.append(vocab[bestIdx])
                    confSum += prob.toDouble()
                    emitted++
                }
                prevIdx = bestIdx
            }

            val avgConf = if (emitted > 0) (confSum / emitted.toDouble()).toFloat() else 0f
            return sb.toString() to avgConf
        }

        /**
         * Appends [newLines] from the next overlapping vertical tile, deduplicating repeated lines
         * whose text matches (exact normalized or >= 0.85 similarity) within the overlap vertical band.
         */
        internal fun appendTileLinesDeduped(
            accumulated: MutableList<OcrLineResult>,
            newLines: List<OcrLineResult>,
            isFirstTile: Boolean,
            overlapGlobalPx: Float = TILE_OVERLAP_PX.toFloat()
        ) {
            if (isFirstTile || accumulated.isEmpty()) {
                accumulated.addAll(newLines)
                return
            }
            for (candidate in newLines) {
                val candCenterY = (candidate.globalTopY + candidate.globalBottomY) * 0.5f
                val candH = (candidate.globalBottomY - candidate.globalTopY).coerceAtLeast(12f)
                val normCand = normalizeForDedup(candidate.text)
                var dupIdx = -1
                for (i in accumulated.indices.reversed()) {
                    val prev = accumulated[i]
                    val prevCenterY = (prev.globalTopY + prev.globalBottomY) * 0.5f
                    if (candCenterY - prevCenterY > overlapGlobalPx * 1.15f) break
                    val yClose = abs(candCenterY - prevCenterY) <= max(candH, prev.globalBottomY - prev.globalTopY) * 0.75f
                    if (!yClose) continue
                    val normPrev = normalizeForDedup(prev.text)
                    if (normPrev == normCand || normalizedSimilarity(normPrev, normCand) >= 0.85f) {
                        dupIdx = i
                        break
                    }
                }
                if (dupIdx >= 0) {
                    if (candidate.confidence > accumulated[dupIdx].confidence) {
                        accumulated[dupIdx] = candidate
                    }
                } else {
                    accumulated.add(candidate)
                }
            }
        }

        private fun normalizeForDedup(text: String): String =
            text.trim().lowercase().replace(Regex("\\s+"), " ")

        private fun normalizedSimilarity(a: String, b: String): Float {
            if (a.isEmpty() && b.isEmpty()) return 1f
            val maxLen = max(a.length, b.length)
            if (maxLen == 0) return 1f
            val dist = levenshtein(a, b)
            return 1f - dist.toFloat() / maxLen.toFloat()
        }

        private fun levenshtein(a: String, b: String): Int {
            if (a == b) return 0
            if (a.isEmpty()) return b.length
            if (b.isEmpty()) return a.length
            val prev = IntArray(b.length + 1) { it }
            val curr = IntArray(b.length + 1)
            for (i in a.indices) {
                curr[0] = i + 1
                for (j in b.indices) {
                    val cost = if (a[i] == b[j]) 0 else 1
                    curr[j + 1] = minOf(curr[j] + 1, prev[j + 1] + 1, prev[j] + cost)
                }
                System.arraycopy(curr, 0, prev, 0, prev.size)
            }
            return prev[b.length]
        }

        private fun buildVerticalTileSpecs(srcW: Int, srcH: Int, sampleSize: Int): List<TileSpec> {
            val scale = 1f / sampleSize.coerceAtLeast(1).toFloat()
            val decodedTileH = (TILE_HEIGHT_PX / scale).roundToInt().coerceAtLeast(64)
            val decodedOverlap = (TILE_OVERLAP_PX / scale).roundToInt().coerceAtLeast(16)
            val stride = (decodedTileH - decodedOverlap).coerceAtLeast(32)
            val specs = mutableListOf<TileSpec>()
            var top = 0
            while (top < srcH) {
                val bottom = min(srcH, top + decodedTileH)
                specs.add(
                    TileSpec(
                        srcRect = Rect(0, top, srcW, bottom),
                        globalTopY = top.toFloat(),
                        scaleToTile = scale,
                        isFirstTile = top == 0
                    )
                )
                if (bottom >= srcH) break
                top += stride
            }
            return specs
        }

        private fun computeLongEdgeInSampleSize(w: Int, h: Int, targetMaxLongEdge: Int): Int {
            var sample = 1
            val longest = max(w, h)
            while ((longest / (sample * 2)) >= targetMaxLongEdge) {
                sample *= 2
            }
            return sample.coerceAtLeast(1)
        }

        private fun computeWidthInSampleSize(w: Int, targetWidth: Int): Int {
            var sample = 1
            while ((w / (sample * 2)) >= targetWidth) {
                sample *= 2
            }
            return sample.coerceAtLeast(1)
        }

        private fun ensureMaxLongEdge(bmp: Bitmap, maxEdge: Int): Bitmap {
            val longest = max(bmp.width, bmp.height)
            if (longest <= maxEdge) return bmp
            val ratio = maxEdge.toFloat() / longest.toFloat()
            val nw = (bmp.width * ratio).roundToInt().coerceAtLeast(1)
            val nh = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bmp, nw, nh, true)
        }

        private fun ensureMaxWidth(bmp: Bitmap, maxWidth: Int): Bitmap {
            if (bmp.width <= maxWidth) return bmp
            val ratio = maxWidth.toFloat() / bmp.width.toFloat()
            val nh = (bmp.height * ratio).roundToInt().coerceAtLeast(1)
            return Bitmap.createScaledBitmap(bmp, maxWidth, nh, true)
        }

        private fun roundUpMultipleOf32(size: Int, minSize: Int, maxSize: Int): Int {
            val clamped = size.coerceIn(minSize, maxSize)
            val rounded = (ceil(clamped / 32.0) * 32.0).toInt()
            return rounded.coerceIn(minSize, maxSize)
        }

        private fun decodeUprightBitmap(filePath: String, sampleSize: Int, exifOrientation: Int): Bitmap? {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val raw = BitmapFactory.decodeFile(filePath, opts) ?: return null
            val upright = applyExifOrientation(raw, exifOrientation)
            if (upright !== raw) raw.recycle()
            return upright
        }

        private fun applyExifOrientation(src: Bitmap, orientation: Int): Bitmap {
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.postScale(-1f, 1f)
                }
                else -> return src
            }
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        }

        private fun rotateBitmap(src: Bitmap, degrees: Float): Bitmap {
            val m = Matrix().apply { postRotate(degrees) }
            return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }

        private fun bitmapToChwFloat(
            bmp: Bitmap,
            isBgr: Boolean,
            scale: Float,
            mean: FloatArray,
            std: FloatArray
        ): FloatArray {
            val w = bmp.width
            val h = bmp.height
            val count = w * h
            val pixels = IntArray(count)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)

            val out = FloatArray(count * 3)
            val plane1 = count
            val plane2 = count * 2
            val m0 = mean[0]; val m1 = mean[1]; val m2 = mean[2]
            val invS0 = 1f / std[0]; val invS1 = 1f / std[1]; val invS2 = 1f / std[2]

            for (i in 0 until count) {
                val p = pixels[i]
                val r = ((p shr 16) and 0xFF).toFloat()
                val g = ((p shr 8) and 0xFF).toFloat()
                val b = (p and 0xFF).toFloat()
                if (isBgr) {
                    out[i] = (b * scale - m0) * invS0
                    out[plane1 + i] = (g * scale - m1) * invS1
                    out[plane2 + i] = (r * scale - m2) * invS2
                } else {
                    out[i] = (r * scale - m0) * invS0
                    out[plane1 + i] = (g * scale - m1) * invS1
                    out[plane2 + i] = (b * scale - m2) * invS2
                }
            }
            return out
        }

        private fun ensureProbabilities(raw: FloatArray): FloatArray {
            if (raw.isEmpty()) return raw
            var sum = 0f
            var allInUnit = true
            for (v in raw) {
                sum += v
                if (v < -0.001f || v > 1.001f) allInUnit = false
            }
            if (allInUnit && sum in 0.95f..1.05f) return raw
            val maxV = raw.maxOrNull() ?: 0f
            val exps = FloatArray(raw.size)
            var expSum = 0.0
            for (i in raw.indices) {
                val e = exp((raw[i] - maxV).toDouble())
                exps[i] = e.toFloat()
                expSum += e
            }
            val inv = (1.0 / expSum.coerceAtLeast(1e-9)).toFloat()
            for (i in exps.indices) exps[i] *= inv
            return exps
        }

        private fun extractFlatFloats(value: Any?, expectedLen: Int): FloatArray {
            val out = FloatArray(expectedLen)
            var cursor = 0
            fun visit(node: Any?) {
                if (cursor >= expectedLen || node == null) return
                when (node) {
                    is FloatArray -> {
                        val copy = min(node.size, expectedLen - cursor)
                        System.arraycopy(node, 0, out, cursor, copy)
                        cursor += copy
                    }
                    is Array<*> -> {
                        for (child in node) visit(child)
                    }
                }
            }
            visit(value)
            return out
        }

        internal fun countWordsAndCjkTokens(text: String): Int {
            if (text.isBlank()) return 0
            var count = 0
            var inWord = false
            for (ch in text) {
                val isCjk = Character.UnicodeScript.of(ch.code) in setOf(
                    Character.UnicodeScript.HAN,
                    Character.UnicodeScript.HIRAGANA,
                    Character.UnicodeScript.KATAKANA
                )
                when {
                    isCjk -> {
                        if (inWord) inWord = false
                        count++
                    }
                    ch.isLetterOrDigit() -> {
                        if (!inWord) {
                            inWord = true
                            count++
                        }
                    }
                    else -> inWord = false
                }
            }
            return count
        }
    }
}
