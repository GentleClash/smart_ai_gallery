package com.smartgallery.core.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class PreparedVisionTensor(
    val chwBuffer: FloatArray,
    val rawWidth: Int,
    val rawHeight: Int,
    val exifOrientation: Int,
    val uprightWidth: Int,
    val uprightHeight: Int,
    val minValue: Float,
    val maxValue: Float,
    val decodeMs: Long
)

/**
 * MobileCLIP2 vision encoder preprocessor:
 * 1. Read EXIF orientation and rotate/flip upright BEFORE resizing/cropping.
 * 2. Downsample safely with `inSampleSize` so RAM stays low on high-MP photos.
 * 3. Resize shortest side to 256 (bilinear) and center-crop exact 256×256.
 * 4. Strip alpha, keep RGB order, scale `[0, 255]` → `[0.0, 1.0]` with NO mean/std normalization.
 * 5. Transpose HWC → CHW into contiguous `float32[3 * 256 * 256]` and recycle every Bitmap immediately.
 */
object VisionPreprocessor {
    const val INPUT_SIZE = 256
    const val CHANNELS = 3
    const val TENSOR_ELEMENT_COUNT = CHANNELS * INPUT_SIZE * INPUT_SIZE

    fun preprocessFile(filePath: String, fallbackExifOrientation: Int = ExifInterface.ORIENTATION_NORMAL): PreparedVisionTensor? {
        val file = File(filePath)
        if (!file.exists() || !file.isFile) return null
        val t0 = System.nanoTime()

        val exifOrientation = runCatching {
            ExifInterface(filePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                fallbackExifOrientation
            )
        }.getOrDefault(fallbackExifOrientation)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(filePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        val sampleSize = computeSafeInSampleSize(rawW, rawH, INPUT_SIZE)

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = BitmapFactory.decodeFile(filePath, decodeOpts) ?: return null

        var upright: Bitmap? = null
        var scaled: Bitmap? = null
        var cropped: Bitmap? = null
        return try {
            upright = applyExifTransform(decoded, exifOrientation)
            if (upright !== decoded) {
                decoded.recycle()
            }
            val uW = upright.width
            val uH = upright.height

            val shortest = min(uW, uH).coerceAtLeast(1)
            val scale = INPUT_SIZE.toFloat() / shortest.toFloat()
            val targetW = max(INPUT_SIZE, (uW * scale).roundToInt())
            val targetH = max(INPUT_SIZE, (uH * scale).roundToInt())

            scaled = if (uW != targetW || uH != targetH) {
                Bitmap.createScaledBitmap(upright, targetW, targetH, true)
            } else {
                upright
            }
            if (scaled !== upright) {
                upright.recycle()
                upright = null
            }

            val cropX = ((scaled.width - INPUT_SIZE) / 2).coerceAtLeast(0)
            val cropY = ((scaled.height - INPUT_SIZE) / 2).coerceAtLeast(0)
            cropped = if (scaled.width != INPUT_SIZE || scaled.height != INPUT_SIZE) {
                Bitmap.createBitmap(scaled, cropX, cropY, INPUT_SIZE, INPUT_SIZE)
            } else {
                scaled
            }
            if (cropped !== scaled) {
                scaled.recycle()
                scaled = null
            }

            val pixelCount = INPUT_SIZE * INPUT_SIZE
            val pixels = IntArray(pixelCount)
            cropped.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            cropped.recycle()
            cropped = null

            val chw = FloatArray(TENSOR_ELEMENT_COUNT)
            val inv255 = 1f / 255f
            val planeG = pixelCount
            val planeB = pixelCount * 2
            var minV = Float.POSITIVE_INFINITY
            var maxV = Float.NEGATIVE_INFINITY

            for (i in 0 until pixelCount) {
                val p = pixels[i]
                // Strip alpha; keep RGB order, scale [0, 255] -> [0.0, 1.0], NO mean/std normalization
                val r = ((p shr 16) and 0xFF) * inv255
                val g = ((p shr 8) and 0xFF) * inv255
                val b = (p and 0xFF) * inv255
                chw[i] = r
                chw[planeG + i] = g
                chw[planeB + i] = b
                if (r < minV) minV = r
                if (g < minV) minV = g
                if (b < minV) minV = b
                if (r > maxV) maxV = r
                if (g > maxV) maxV = g
                if (b > maxV) maxV = b
            }

            val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
            PreparedVisionTensor(
                chwBuffer = chw,
                rawWidth = rawW,
                rawHeight = rawH,
                exifOrientation = exifOrientation,
                uprightWidth = uW,
                uprightHeight = uH,
                minValue = minV,
                maxValue = maxV,
                decodeMs = elapsedMs
            )
        } finally {
            if (!decoded.isRecycled && decoded !== upright && decoded !== scaled && decoded !== cropped) {
                decoded.recycle()
            }
            if (upright != null && !upright.isRecycled && upright !== scaled && upright !== cropped) {
                upright.recycle()
            }
            if (scaled != null && !scaled.isRecycled && scaled !== cropped) {
                scaled.recycle()
            }
            if (cropped != null && !cropped.isRecycled) {
                cropped.recycle()
            }
        }
    }

    /**
     * Generates a synthetic EXIF-rotated bitmap tensor check (verifies matrix math swaps W×H for 90°/270°).
     */
    fun verifySyntheticOrientationMath(): Pair<Boolean, String> {
        val src = Bitmap.createBitmap(120, 60, Bitmap.Config.ARGB_8888)
        return try {
            val r90 = applyExifTransform(src, ExifInterface.ORIENTATION_ROTATE_90)
            val r270 = applyExifTransform(src, ExifInterface.ORIENTATION_ROTATE_270)
            val ok = r90.width == 60 && r90.height == 120 && r270.width == 60 && r270.height == 120
            val msg = "120×60 → rot90=${r90.width}×${r90.height}, rot270=${r270.width}×${r270.height}"
            if (r90 !== src) r90.recycle()
            if (r270 !== src) r270.recycle()
            ok to msg
        } finally {
            if (!src.isRecycled) src.recycle()
        }
    }

    private fun computeSafeInSampleSize(width: Int, height: Int, minShortestEdge: Int): Int {
        var inSampleSize = 1
        val shortest = min(width, height)
        if (shortest > minShortestEdge * 2) {
            val halfShortest = shortest / 2
            while ((halfShortest / inSampleSize) >= minShortestEdge) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun applyExifTransform(src: Bitmap, orientation: Int): Bitmap {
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
}
