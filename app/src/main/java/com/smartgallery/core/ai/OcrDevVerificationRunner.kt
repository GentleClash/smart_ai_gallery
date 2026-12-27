package com.smartgallery.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import com.smartgallery.BuildConfig
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class OcrDevFileSpec(
    val fullUrl: String,
    val localFileName: String,
    val exactBytes: Long,
    val sha256: String
)

data class OcrDevDownloadProgress(
    val currentFileName: String,
    val fileIndex: Int,
    val fileCount: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val verifying: Boolean = false
) {
    val fraction: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class OcrBenchRow(
    val backend: OrtBackend,
    val optProfile: OrtOptProfile,
    val loadMs: Long = 0L,
    val nativeDeltaMb: Float = 0f,
    val detMs: Long = 0L,
    val clsMs: Long = 0L,
    val recMs: Long = 0L,
    val totalMs: Long = 0L,
    val lineCount: Int = 0,
    val avgConf: Float = 0f,
    val decodedText: String = "",
    val exactMatchWithBaseline: Boolean = false,
    val error: String? = null
)

data class OcrOrientationCompare(
    val label: String,
    val withClsText: String,
    val withoutClsText: String,
    val withClsMs: Long,
    val withoutClsMs: Long,
    val flippedLinesWithCls: Int,
    val verticalRotatedLines: Int
)

data class OcrSampleResult(
    val fileName: String,
    val dimensions: String,
    val tileCount: Int,
    val wordCount: Int,
    val avgConf: Float,
    val detMs: Long,
    val clsMs: Long,
    val recMs: Long,
    val totalMs: Long,
    val decodedPreview: String
)

data class OcrDevVerificationReport(
    val generatedAtMs: Long,
    val deviceSummary: String,
    val items: List<VerificationItemResult>,
    val orientationComparisons: List<OcrOrientationCompare> = emptyList(),
    val benchRows: List<OcrBenchRow> = emptyList(),
    val sampleResults: List<OcrSampleResult> = emptyList(),
    val recommendedConfig: String? = null
) {
    fun toMarkdown(): String = buildString {
        appendLine("## PP-OCRv6 Small Dev Verification Report (Step 1)")
        appendLine("- **App:** `${BuildConfig.VERSION_NAME}` (code ${BuildConfig.VERSION_CODE}, dev=${BuildConfig.IS_DEV_BUILD})")
        appendLine("- **Models:** `PP-OCRv6_small_det` + `PP-LCNet_x1_0_textline_ori` + `PP-OCRv6_small_rec` (~36.2 MiB FP32)")
        appendLine("- **Device:** $deviceSummary")
        appendLine()
        items.forEach { item ->
            val mark = when (item.passed) {
                true -> "[PASS]"
                false -> "[FAIL]"
                null -> "[MANUAL]"
            }
            appendLine("- $mark **${item.category} — ${item.title}:** ${item.detail}")
        }
        if (orientationComparisons.isNotEmpty()) {
            appendLine()
            appendLine("### Orientation Classifier A/B (with vs. without `cls`)")
            orientationComparisons.forEach { c ->
                val withOne = c.withClsText.replace("\n", " | ").take(120)
                val withoutOne = c.withoutClsText.replace("\n", " | ").take(120)
                appendLine("- **${c.label}:**")
                appendLine("  - WITH cls (${c.withClsMs}ms, flipped=${c.flippedLinesWithCls}, rot90=${c.verticalRotatedLines}): `$withOne`")
                appendLine("  - NO cls (${c.withoutClsMs}ms): `$withoutOne`")
            }
        }
        if (benchRows.isNotEmpty()) {
            appendLine()
            appendLine("### Backend Matrix (2 backends × 2 opt profiles)")
            benchRows.forEach { r ->
                val name = "${r.backend.label} / ${r.optProfile.label}"
                if (r.error != null) {
                    appendLine("- `$name` → ERROR: ${r.error}")
                } else {
                    appendLine(
                        "- `$name` → total=${r.totalMs}ms (det=${r.detMs}, cls=${r.clsMs}, rec=${r.recMs}), " +
                            "load=${r.loadMs}ms, ΔRAM=${String.format(Locale.US, "%.1f", r.nativeDeltaMb)}MB, " +
                            "lines=${r.lineCount}, conf=${String.format(Locale.US, "%.3f", r.avgConf)}, " +
                            "exactParity=${r.exactMatchWithBaseline}"
                    )
                }
            }
            recommendedConfig?.let {
                appendLine("- Recommended OCR config: **$it**")
            }
        }
        if (sampleResults.isNotEmpty()) {
            appendLine()
            appendLine("### Sample Image Decodes (${sampleResults.size})")
            sampleResults.forEach { s ->
                val preview = s.decodedPreview.replace("\n", " | ").take(180)
                appendLine(
                    "- `${s.fileName}` (${s.dimensions}, tiles=${s.tileCount}): " +
                        "${s.totalMs}ms (det=${s.detMs}, cls=${s.clsMs}, rec=${s.recMs}), " +
                        "words=${s.wordCount}, conf=${String.format(Locale.US, "%.3f", s.avgConf)} → `$preview`"
                )
            }
        }
    }
}

/**
 * Dev-only pinned downloader and verification runner for Step 1 (`OcrEngine`).
 *
 * Kept separate from [ModelPluginManifest] and [ModelPluginManager] so Step 2 can cleanly
 * generalize the production plugin manifest after Step 1 passes on-device checks.
 */
object OcrDevModelStore {
    const val PLUGIN_SUBDIR = "ppocrv6/ppocrv6-small-fp32"

    // Pinned official PaddlePaddle ONNX commits verified on Hugging Face
    val FILES: List<OcrDevFileSpec> = listOf(
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/28fe5895c24fd108c19eb3e8479f4ab385fbfc62/inference.onnx",
            localFileName = "det.onnx",
            exactBytes = 9880512L,
            sha256 = "d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e"
        ),
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/28fe5895c24fd108c19eb3e8479f4ab385fbfc62/inference.yml",
            localFileName = "det_inference.yml",
            exactBytes = 885L,
            sha256 = "193f435274bf9f0b5f71a929bbfbcf148282df7e633b34e7c373e8f44741b516"
        ),
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x1_0_textline_ori_onnx/resolve/7fdcf3cf7061163eda7183b224aa334bd33068f7/inference.onnx",
            localFileName = "cls.onnx",
            exactBytes = 6777816L,
            sha256 = "38aa97cd4be591e0ad304e659f07ba30d946f27a63315433f6659c69c8778345"
        ),
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x1_0_textline_ori_onnx/resolve/7fdcf3cf7061163eda7183b224aa334bd33068f7/inference.yml",
            localFileName = "cls_inference.yml",
            exactBytes = 735L,
            sha256 = "8d5120d0e1a30a9df7ed46aa9119da3796ed066777089d1c1d705f132d5e90f9"
        ),
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/b8f84f0b80c529de40b4fbb3544b84fa7233a513/inference.onnx",
            localFileName = "rec.onnx",
            exactBytes = 21159378L,
            sha256 = "5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634"
        ),
        OcrDevFileSpec(
            fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/b8f84f0b80c529de40b4fbb3544b84fa7233a513/inference.yml",
            localFileName = "rec_inference.yml",
            exactBytes = 150579L,
            sha256 = "ab078671bb49f06228eadccd34f1bb501e157f7a047095ffb943ba81512c77d1"
        )
    )

    val TOTAL_BYTES: Long = FILES.sumOf { it.exactBytes }

    private val _progress = MutableStateFlow<OcrDevDownloadProgress?>(null)
    val progress: StateFlow<OcrDevDownloadProgress?> = _progress.asStateFlow()

    @Volatile
    private var cancelFlag = false

    fun dir(context: Context): File =
        File(File(context.applicationContext.filesDir, "ai_plugins"), PLUGIN_SUBDIR)

    fun file(context: Context, name: String): File = File(dir(context), name)

    fun isInstalledQuick(context: Context): Boolean {
        val d = dir(context)
        if (!d.exists()) return false
        return FILES.all { spec ->
            val f = File(d, spec.localFileName)
            f.exists() && f.isFile && f.length() == spec.exactBytes
        }
    }

    fun diskBytes(context: Context): Long {
        val d = dir(context)
        if (!d.exists()) return 0L
        var sum = 0L
        d.walkTopDown().forEach { if (it.isFile) sum += it.length() }
        return sum
    }

    fun requestCancel() {
        cancelFlag = true
    }

    fun clearAll(context: Context): Long {
        val bytes = diskBytes(context)
        val d = dir(context)
        if (d.exists()) d.deleteRecursively()
        return bytes
    }

    private fun cleanupTemps(d: File) {
        if (!d.exists()) return
        d.walkTopDown().forEach { if (it.isFile && it.name.endsWith(".tmp")) runCatching { it.delete() } }
    }

    suspend fun downloadAll(context: Context): Result<Unit> = withContext(Dispatchers.IO) {
        cancelFlag = false
        val targetDir = dir(context).apply { mkdirs() }
        cleanupTemps(targetDir)
        var completed = 0L
        try {
            FILES.forEachIndexed { idx, spec ->
                if (cancelFlag) throw CancellationException("OCR download cancelled")
                val finalFile = File(targetDir, spec.localFileName)
                if (finalFile.exists() && finalFile.length() == spec.exactBytes &&
                    sha256(finalFile).equals(spec.sha256, ignoreCase = true)
                ) {
                    completed += spec.exactBytes
                    _progress.value = OcrDevDownloadProgress(
                        currentFileName = spec.localFileName,
                        fileIndex = idx + 1,
                        fileCount = FILES.size,
                        bytesDownloaded = completed,
                        totalBytes = TOTAL_BYTES
                    )
                    return@forEachIndexed
                }

                val tmp = File(targetDir, "${spec.localFileName}.tmp")
                if (tmp.exists()) tmp.delete()

                val (actualBytes, actualSha) = downloadAndHash(spec.fullUrl, tmp) { readSoFar ->
                    _progress.value = OcrDevDownloadProgress(
                        currentFileName = spec.localFileName,
                        fileIndex = idx + 1,
                        fileCount = FILES.size,
                        bytesDownloaded = (completed + readSoFar).coerceAtMost(TOTAL_BYTES),
                        totalBytes = TOTAL_BYTES
                    )
                }

                _progress.value = OcrDevDownloadProgress(
                    currentFileName = spec.localFileName,
                    fileIndex = idx + 1,
                    fileCount = FILES.size,
                    bytesDownloaded = (completed + actualBytes).coerceAtMost(TOTAL_BYTES),
                    totalBytes = TOTAL_BYTES,
                    verifying = true
                )

                if (actualBytes != spec.exactBytes) {
                    tmp.delete()
                    throw IllegalStateException("Size mismatch for ${spec.localFileName}: $actualBytes/${spec.exactBytes}")
                }
                if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                    tmp.delete()
                    throw IllegalStateException("SHA-256 mismatch for ${spec.localFileName}")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!tmp.renameTo(finalFile)) {
                    tmp.copyTo(finalFile, overwrite = true)
                    tmp.delete()
                }
                completed += spec.exactBytes
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            cleanupTemps(targetDir)
            Result.failure(t)
        } finally {
            _progress.value = null
        }
    }

    fun verifyIntegrity(context: Context): Pair<Boolean, String> {
        var passed = 0
        val failed = mutableListOf<String>()
        for (spec in FILES) {
            val f = file(context, spec.localFileName)
            val ok = f.exists() && f.length() == spec.exactBytes &&
                sha256(f).equals(spec.sha256, ignoreCase = true)
            if (ok) passed++ else failed.add(spec.localFileName)
        }
        return (failed.isEmpty()) to if (failed.isEmpty()) {
            "$passed/${FILES.size} files matched exact bytes & SHA-256"
        } else {
            "$passed/${FILES.size} matched; bad=${failed.joinToString(",")}"
        }
    }

    private fun downloadAndHash(
        urlStr: String,
        tmpFile: File,
        onBytes: (Long) -> Unit
    ): Pair<Long, String> {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                requestMethod = "GET"
            }
            conn.connect()
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code for $urlStr")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            var lastEmit = 0L
            val buf = ByteArray(64 * 1024)
            conn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { out ->
                    while (true) {
                        if (cancelFlag) throw CancellationException("OCR download cancelled")
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        total += n
                        if (total - lastEmit >= 256 * 1024) {
                            lastEmit = total
                            onBytes(total)
                        }
                    }
                    out.flush()
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            return total to hex
        } finally {
            conn?.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        FileInputStream(file).use { fis ->
            while (true) {
                val n = fis.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

class OcrDevVerificationRunner(
    private val context: Context,
    private val dao: GalleryDao
) {
    private fun deviceSummary(): String {
        val (totalRam, availRam) = AiPluginRegistry.deviceRamSummary(context)
        val thermal = ThermalMonitor.readSnapshot(context)
        val cores = Runtime.getRuntime().availableProcessors()
        return "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • " +
            "$cores cores • RAM ${String.format(Locale.US, "%.1f/%.1f GB", availRam, totalRam)} avail • " +
            "Battery ${thermal.batteryPercent}% ${String.format(Locale.US, "%.1f°C", thermal.tempC)}"
    }

    private fun openEngine(backend: OrtBackend, profile: OrtOptProfile, allowFallback: Boolean = false): OcrEngine =
        OcrEngine.open(
            detOnnxFile = OcrDevModelStore.file(context, "det.onnx"),
            detYmlFile = OcrDevModelStore.file(context, "det_inference.yml"),
            clsOnnxFile = OcrDevModelStore.file(context, "cls.onnx"),
            clsYmlFile = OcrDevModelStore.file(context, "cls_inference.yml"),
            recOnnxFile = OcrDevModelStore.file(context, "rec.onnx"),
            recYmlFile = OcrDevModelStore.file(context, "rec_inference.yml"),
            backend = backend,
            preferredOptProfile = profile,
            allowFallback = allowFallback
        )

    /**
     * Runs Step 1 verification: integrity, YAML parsing, CTC vocab alignment against `rec.onnx`,
     * synthetic long-screenshot overlap deduplication, orientation classifier A/B on synthetic
     * 0°/180°/90° real-rendered text, 4-config backend matrix, and sample gallery decodes.
     */
    suspend fun runFullVerification(
        folderName: String? = null,
        maxSamples: Int = 5
    ): OcrDevVerificationReport = withContext(Dispatchers.IO) {
        val items = mutableListOf<VerificationItemResult>()
        val orientComparisons = mutableListOf<OcrOrientationCompare>()
        val benchRows = mutableListOf<OcrBenchRow>()
        val sampleResults = mutableListOf<OcrSampleResult>()

        // 1. Integrity check
        val (intOk, intDetail) = OcrDevModelStore.verifyIntegrity(context)
        items += VerificationItemResult("Integrity", "3-repo SHA-256 & byte sizes", intOk, intDetail)
        if (!intOk) {
            return@withContext OcrDevVerificationReport(
                generatedAtMs = System.currentTimeMillis(),
                deviceSummary = deviceSummary(),
                items = items
            )
        }

        // 2. YAML config parse & vocab sanity check
        val detCfg = OcrConfigParser.parseDetConfig(OcrDevModelStore.file(context, "det_inference.yml"))
        val clsCfg = OcrConfigParser.parseClsConfig(OcrDevModelStore.file(context, "cls_inference.yml"))
        val recCfg = OcrConfigParser.parseRecConfig(OcrDevModelStore.file(context, "rec_inference.yml"))
        val yamlOk = detCfg.thresh in 0.05f..0.9f &&
            detCfg.unclipRatio > 1.0f &&
            clsCfg.width == 160 && clsCfg.height == 80 &&
            recCfg.height == 48 &&
            recCfg.characterDict.size >= 18_000
        items += VerificationItemResult(
            "YAML",
            "det/cls/rec config parse",
            yamlOk,
            "det(thresh=${detCfg.thresh}, box=${detCfg.boxThresh}, unclip=${detCfg.unclipRatio}, BGR=${detCfg.isBgr}) | " +
                "cls(${clsCfg.width}×${clsCfg.height}, labels=${clsCfg.labelList}) | " +
                "rec(h=${recCfg.height}, dict=${recCfg.characterDict.size}, BGR=${recCfg.isBgr})"
        )

        // 3. Long-screenshot overlap deduplication check
        val lineA = OcrLineResult("Hello world receipt", 0.96f, 1100f, 1140f, 20f, false, false, 0.99f)
        val lineB = OcrLineResult("Hello world receipt", 0.98f, 1106f, 1146f, 20f, false, false, 0.99f)
        val lineC = OcrLineResult("Total: \$42.50", 0.95f, 1210f, 1250f, 20f, false, false, 0.99f)
        val acc = mutableListOf(lineA)
        OcrEngine.appendTileLinesDeduped(acc, listOf(lineB, lineC), isFirstTile = false, overlapGlobalPx = 180f)
        val dedupOk = acc.size == 2 && acc[0].confidence == 0.98f && acc[1].text == lineC.text
        items += VerificationItemResult(
            "Tiling",
            "Long-screenshot overlap dedup",
            dedupOk,
            "Merged 3 lines across overlap band -> ${acc.size} unique (kept higher conf=${acc.firstOrNull()?.confidence})"
        )

        // 4. Pick real gallery samples
        val samples = if (!folderName.isNullOrBlank()) {
            dao.getRecentPublicImagesInFolder(folderName, maxSamples)
        } else {
            dao.getRecentPublicImages(maxSamples)
        }

        // 5. Open baseline (DEFAULT_CPU / NO_OPT) to check CTC vocab alignment + orientation A/B + sample decodes
        val loadBefore = nativeHeapMb()
        runCatching {
            openEngine(OrtBackend.DEFAULT_CPU, OrtOptProfile.NO_OPT_NO_ARENA, allowFallback = true).use { engine ->
                val loadAfter = nativeHeapMb()
                val vocabOk = engine.ctcVocab.firstOrNull() == "" &&
                    engine.ctcVocab.lastOrNull() == " " &&
                    (engine.recOutputClasses == null || engine.ctcVocab.size == engine.recOutputClasses)
                items += VerificationItemResult(
                    "Runtime",
                    "CTC vocab & session load",
                    vocabOk,
                    "load=${engine.loadMs}ms, native=${fmtMb(loadBefore)}→${fmtMb(loadAfter)}, vocab=${engine.ctcVocab.size} vs recOut=${engine.recOutputClasses}, blank='${engine.ctcVocab.firstOrNull()}', last='${engine.ctcVocab.lastOrNull()}'"
                )

                // Synthetic 0° / 180° / 90° orientation A/B using crisp rendered text (guarantees reproducible test)
                val uprightTextBmp = renderTestTextBitmap(listOf("Smart AI Gallery 2026", "Receipt Total: \$42.50"))
                val rot180Bmp = rotateBmp(uprightTextBmp, 180f)
                val rot90Bmp = rotateBmp(uprightTextBmp, 90f)
                try {
                    for ((label, bmp) in listOf(
                        "Synthetic 0°" to uprightTextBmp,
                        "Synthetic 180° (upside-down)" to rot180Bmp,
                        "Synthetic 90° (sideways)" to rot90Bmp
                    )) {
                        val withCls = engine.extractTextFromBitmap(bmp, useAngleClassifier = true)
                        val noCls = engine.extractTextFromBitmap(bmp, useAngleClassifier = false)
                        orientComparisons += OcrOrientationCompare(
                            label = label,
                            withClsText = withCls.fullText,
                            withoutClsText = noCls.fullText,
                            withClsMs = withCls.totalMs,
                            withoutClsMs = noCls.totalMs,
                            flippedLinesWithCls = withCls.lines.count { it.wasFlipped180 },
                            verticalRotatedLines = withCls.lines.count { it.wasRotatedVertical }
                        )
                    }
                } finally {
                    uprightTextBmp.recycle()
                    rot180Bmp.recycle()
                    rot90Bmp.recycle()
                }

                // Real gallery samples
                for (row in samples) {
                    val res = engine.extractTextFromFile(row.filePath, useAngleClassifier = true, fallbackExifOrientation = row.exifOrientation)
                        ?: continue
                    sampleResults += OcrSampleResult(
                        fileName = row.filePath.substringAfterLast('/'),
                        dimensions = "${res.imageWidth}×${res.imageHeight}",
                        tileCount = res.tileCount,
                        wordCount = res.wordCount,
                        avgConf = res.avgConfidence,
                        detMs = res.detMs,
                        clsMs = res.clsMs,
                        recMs = res.recMs,
                        totalMs = res.totalMs,
                        decodedPreview = res.fullText.ifEmpty { "(no text)" }
                    )
                }
            }
        }.onFailure { err ->
            items += VerificationItemResult(
                "Runtime",
                "CTC vocab & session load",
                false,
                err.message ?: err.javaClass.simpleName
            )
        }

        // 6. 2×2 backend/opt matrix on the first sample (or synthetic text image if no gallery photos)
        val matrixSample = samples.firstOrNull()
        val matrixFallbackBmp = if (matrixSample == null) {
            renderTestTextBitmap(listOf("Smart AI Gallery 2026", "Receipt Total: \$42.50", "日本語テスト 中文测试"))
        } else null
        try {
            val combos = listOf(
                OrtBackend.DEFAULT_CPU to OrtOptProfile.NO_OPT_NO_ARENA,
                OrtBackend.DEFAULT_CPU to OrtOptProfile.BASIC_OPT,
                OrtBackend.XNNPACK to OrtOptProfile.NO_OPT_NO_ARENA,
                OrtBackend.XNNPACK to OrtOptProfile.BASIC_OPT
            )
            var baselineText: String? = null
            for ((backend, profile) in combos) {
                val beforeMb = nativeHeapMb()
                val row = runCatching {
                    openEngine(backend, profile, allowFallback = false).use { eng ->
                        val deltaMb = (nativeHeapMb() - beforeMb).coerceAtLeast(0f)
                        val res = if (matrixSample != null) {
                            eng.extractTextFromFile(matrixSample.filePath, useAngleClassifier = true, fallbackExifOrientation = matrixSample.exifOrientation)
                                ?: error("Could not decode sample image")
                        } else {
                            eng.extractTextFromBitmap(matrixFallbackBmp!!, useAngleClassifier = true)
                        }
                        if (baselineText == null) baselineText = res.fullText
                        OcrBenchRow(
                            backend = backend,
                            optProfile = eng.actualProfile,
                            loadMs = eng.loadMs,
                            nativeDeltaMb = deltaMb,
                            detMs = res.detMs,
                            clsMs = res.clsMs,
                            recMs = res.recMs,
                            totalMs = res.totalMs,
                            lineCount = res.lines.size,
                            avgConf = res.avgConfidence,
                            decodedText = res.fullText,
                            exactMatchWithBaseline = res.fullText == baselineText
                        )
                    }
                }.getOrElse { err ->
                    OcrBenchRow(
                        backend = backend,
                        optProfile = profile,
                        error = err.message ?: err.javaClass.simpleName
                    )
                }
                benchRows += row
            }
        } finally {
            matrixFallbackBmp?.recycle()
        }

        val winner = benchRows
            .filter { it.error == null && it.exactMatchWithBaseline }
            .minByOrNull { it.totalMs }
        val recommended = winner?.let { "${it.backend.label} + ${it.optProfile.label} (${it.totalMs}ms)" }

        items += VerificationItemResult(
            "Manual",
            "CJK & real-world quality check",
            null,
            "Verify decoded text on English screenshots, long scrolling screenshots, receipts, upside-down/sideways photos, CJK samples, and textless photos"
        )

        OcrDevVerificationReport(
            generatedAtMs = System.currentTimeMillis(),
            deviceSummary = deviceSummary(),
            items = items,
            orientationComparisons = orientComparisons,
            benchRows = benchRows,
            sampleResults = sampleResults,
            recommendedConfig = recommended
        )
    }

    private fun renderTestTextBitmap(lines: List<String>): Bitmap {
        val w = 900
        val h = 140 + lines.size * 110
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 54f
        }
        var y = 110f
        for (line in lines) {
            canvas.drawText(line, 48f, y, paint)
            y += 110f
        }
        return bmp
    }

    private fun rotateBmp(src: Bitmap, deg: Float): Bitmap {
        val m = Matrix().apply { postRotate(deg) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun fmtMb(mb: Float): String = String.format(Locale.US, "%.1fMB", mb)
}
