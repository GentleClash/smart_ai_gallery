package com.smartgallery.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.os.Build
import com.smartgallery.BuildConfig
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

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

data class OcrSubmodelBenchRow(
    val label: String,
    val detBackend: OrtBackend,
    val clsBackend: OrtBackend,
    val recBackend: OrtBackend,
    val loadMs: Long = 0L,
    val nativeDeltaMb: Float = 0f,
    val detMs: Long = 0L,
    val clsMs: Long = 0L,
    val recMs: Long = 0L,
    val totalMs: Long = 0L,
    val exactMatchWithBaseline: Boolean = false,
    val error: String? = null
)

data class OcrDevVerificationReport(
    val modelId: String,
    val generatedAtMs: Long,
    val deviceSummary: String,
    val items: List<VerificationItemResult>,
    val orientationComparisons: List<OcrOrientationCompare> = emptyList(),
    val benchRows: List<OcrBenchRow> = emptyList(),
    val submodelBenchRows: List<OcrSubmodelBenchRow> = emptyList(),
    val sampleResults: List<OcrSampleResult> = emptyList(),
    val recommendedConfig: String? = null
) {
    fun toMarkdown(): String = buildString {
        appendLine("## PP-OCRv6 Small Dev Verification Report")
        appendLine("- **App:** `${BuildConfig.VERSION_NAME}` (code ${BuildConfig.VERSION_CODE}, dev=${BuildConfig.IS_DEV_BUILD})")
        appendLine("- **Model:** `$modelId` (~36.2 MiB FP32 • det≤${OcrEngine.MAX_DET_SIDE_PX}px, recBatch=${OcrEngine.REC_BATCH_SIZE}, clsGate<${OcrEngine.CLS_RETRY_CONF_THRESHOLD})")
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
            appendLine("### Orientation Classifier A/B (confidence-gated vs. disabled)")
            orientationComparisons.forEach { c ->
                val withOne = c.withClsText.replace("\n", " | ").take(120)
                val withoutOne = c.withoutClsText.replace("\n", " | ").take(120)
                appendLine("- **${c.label}:**")
                appendLine("  - WITH gated cls (${c.withClsMs}ms, flipped=${c.flippedLinesWithCls}, rot90=${c.verticalRotatedLines}): `$withOne`")
                appendLine("  - NO cls (${c.withoutClsMs}ms): `$withoutOne`")
            }
        }
        if (benchRows.isNotEmpty()) {
            appendLine()
            appendLine("### Optimization Profile Matrix (DEFAULT_CPU: NO_OPT vs. BASIC_OPT)")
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
        if (submodelBenchRows.isNotEmpty()) {
            appendLine()
            appendLine("### Per-Submodel XNNPACK Isolation (BASIC_OPT)")
            submodelBenchRows.forEach { r ->
                if (r.error != null) {
                    appendLine("- `${r.label}` → ERROR: ${r.error}")
                } else {
                    appendLine(
                        "- `${r.label}` → total=${r.totalMs}ms (det=${r.detMs}, cls=${r.clsMs}, rec=${r.recMs}), " +
                            "load=${r.loadMs}ms, ΔRAM=${String.format(Locale.US, "%.1f", r.nativeDeltaMb)}MB, " +
                            "exactParity=${r.exactMatchWithBaseline}"
                    )
                }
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
 * Dev-only verification runner for PP-OCRv6 Small (`OcrEngine`), backed directly by
 * [ModelPluginManager] and [AiPluginRegistry.PPOCRV6_SMALL].
 */
class OcrDevVerificationRunner(
    private val context: Context,
    private val pluginManager: ModelPluginManager,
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

    private fun openEngine(
        variant: PluginVariant,
        profile: OrtOptProfile,
        allowFallback: Boolean = false,
        detBackend: OrtBackend = OcrEngine.LOCKED_BACKEND,
        clsBackend: OrtBackend = OcrEngine.LOCKED_BACKEND,
        recBackend: OrtBackend = OcrEngine.LOCKED_BACKEND
    ): OcrEngine {
        val cfg = variant.requireOcrConfig()
        return OcrEngine.open(
            detOnnxFile = pluginManager.getVariantFile(variant, cfg.detFileName),
            detYmlFile = pluginManager.getVariantFile(variant, cfg.detConfigFileName),
            clsOnnxFile = pluginManager.getVariantFile(variant, cfg.clsFileName),
            clsYmlFile = pluginManager.getVariantFile(variant, cfg.clsConfigFileName),
            recOnnxFile = pluginManager.getVariantFile(variant, cfg.recFileName),
            recYmlFile = pluginManager.getVariantFile(variant, cfg.recConfigFileName),
            preferredOptProfile = profile,
            allowFallback = allowFallback,
            detBackend = detBackend,
            clsBackend = clsBackend,
            recBackend = recBackend
        )
    }

    /**
     * Benchmarks `det`, `cls`, and `rec` individually on XNNPACK (keeping the other two on
     * DEFAULT_CPU) so dev builds can pinpoint which submodel benefits or fails on XNNPACK.
     */
    suspend fun runSubmodelXnnpackIsolation(
        variant: PluginVariant,
        folderName: String? = null
    ): OcrDevVerificationReport = withContext(Dispatchers.IO) {
        val samples = if (!folderName.isNullOrBlank()) {
            dao.getRecentPublicImagesInFolder(folderName, 1)
        } else {
            dao.getRecentPublicImages(1)
        }
        val sample = samples.firstOrNull()
        val fallbackBmp = if (sample == null) {
            renderTestTextBitmap(listOf("Smart AI Gallery 2026", "Receipt Total: \$42.50", "日本語テスト 中文测试"))
        } else null

        val rows = mutableListOf<OcrSubmodelBenchRow>()
        val configs = listOf(
            Triple("All DEFAULT_CPU (baseline)", OrtBackend.DEFAULT_CPU, OrtBackend.DEFAULT_CPU to OrtBackend.DEFAULT_CPU),
            Triple("XNNPACK rec only", OrtBackend.DEFAULT_CPU, OrtBackend.DEFAULT_CPU to OrtBackend.XNNPACK),
            Triple("XNNPACK det only", OrtBackend.XNNPACK, OrtBackend.DEFAULT_CPU to OrtBackend.DEFAULT_CPU),
            Triple("XNNPACK cls only", OrtBackend.DEFAULT_CPU, OrtBackend.XNNPACK to OrtBackend.DEFAULT_CPU)
        )
        var baselineText: String? = null
        try {
            for ((label, detB, clsRec) in configs) {
                val (clsB, recB) = clsRec
                val beforeMb = nativeHeapMb()
                val row = runCatching {
                    openEngine(
                        variant = variant,
                        profile = OrtOptProfile.BASIC_OPT,
                        allowFallback = false,
                        detBackend = detB,
                        clsBackend = clsB,
                        recBackend = recB
                    ).use { eng ->
                        val deltaMb = (nativeHeapMb() - beforeMb).coerceAtLeast(0f)
                        val res = if (sample != null) {
                            eng.extractTextFromFile(
                                sample.filePath,
                                useAngleClassifier = true,
                                fallbackExifOrientation = sample.exifOrientation
                            ) ?: error("Could not decode sample image")
                        } else {
                            eng.extractTextFromBitmap(fallbackBmp!!, useAngleClassifier = true)
                        }
                        if (baselineText == null) baselineText = res.fullText
                        OcrSubmodelBenchRow(
                            label = label,
                            detBackend = detB,
                            clsBackend = clsB,
                            recBackend = recB,
                            loadMs = eng.loadMs,
                            nativeDeltaMb = deltaMb,
                            detMs = res.detMs,
                            clsMs = res.clsMs,
                            recMs = res.recMs,
                            totalMs = res.totalMs,
                            exactMatchWithBaseline = res.fullText == baselineText
                        )
                    }
                }.getOrElse { err ->
                    OcrSubmodelBenchRow(
                        label = label,
                        detBackend = detB,
                        clsBackend = clsB,
                        recBackend = recB,
                        error = err.message ?: err.javaClass.simpleName
                    )
                }
                rows += row
            }
        } finally {
            fallbackBmp?.recycle()
        }

        val winner = rows.filter { it.error == null && it.exactMatchWithBaseline }.minByOrNull { it.totalMs }
        OcrDevVerificationReport(
            modelId = variant.modelId,
            generatedAtMs = System.currentTimeMillis(),
            deviceSummary = deviceSummary(),
            items = listOf(
                VerificationItemResult(
                    "Isolation",
                    "Per-submodel XNNPACK test",
                    rows.any { it.error == null },
                    "Sample: ${sample?.filePath?.substringAfterLast('/') ?: "synthetic"} • Winner: ${winner?.label ?: "none"}"
                )
            ),
            submodelBenchRows = rows,
            recommendedConfig = winner?.let { "${it.label} (${it.totalMs}ms)" }
        )
    }

    suspend fun runFullVerification(
        variant: PluginVariant,
        folderName: String? = null,
        maxSamples: Int = 5
    ): OcrDevVerificationReport = withContext(Dispatchers.IO) {
        val cfg = variant.requireOcrConfig()
        val items = mutableListOf<VerificationItemResult>()
        val orientComparisons = mutableListOf<OcrOrientationCompare>()
        val benchRows = mutableListOf<OcrBenchRow>()
        val sampleResults = mutableListOf<OcrSampleResult>()

        // 1. Multi-repo integrity check via ModelPluginManager
        val integrity = pluginManager.verifyVariantIntegrity(variant)
        val passedCount = integrity.checks.count { it.passed }
        val badDetail = integrity.checks.filterNot { it.passed }
            .joinToString(", ") { "${it.localFileName}(exists=${it.exists},bytes=${it.actualBytes}/${it.expectedBytes})" }
        items += VerificationItemResult(
            category = "Integrity",
            title = "3-repo SHA-256 & byte sizes",
            passed = integrity.allPassed,
            detail = if (integrity.allPassed) {
                "$passedCount/${integrity.checks.size} files matched exact bytes & SHA-256, 0 stray .tmp"
            } else {
                "$passedCount/${integrity.checks.size} matched; strayTmp=${integrity.strayTempFiles.size}; $badDetail"
            }
        )
        if (!integrity.allPassed) {
            return@withContext OcrDevVerificationReport(
                modelId = variant.modelId,
                generatedAtMs = System.currentTimeMillis(),
                deviceSummary = deviceSummary(),
                items = items
            )
        }

        // 2. Temp cleanup simulation
        val (tmpOk, tmpMsg) = pluginManager.simulateTempFileCleanupCheck(variant)
        items += VerificationItemResult("Integrity", "Partial .tmp cleanup", tmpOk, tmpMsg)

        // 3. YAML config parse sanity check
        val detCfg = OcrConfigParser.parseDetConfig(pluginManager.getVariantFile(variant, cfg.detConfigFileName))
        val clsCfg = OcrConfigParser.parseClsConfig(pluginManager.getVariantFile(variant, cfg.clsConfigFileName))
        val recCfg = OcrConfigParser.parseRecConfig(pluginManager.getVariantFile(variant, cfg.recConfigFileName))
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

        // 4. Long-screenshot overlap deduplication check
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

        // 5. Pick real gallery samples
        val samples = if (!folderName.isNullOrBlank()) {
            dao.getRecentPublicImagesInFolder(folderName, maxSamples)
        } else {
            dao.getRecentPublicImages(maxSamples)
        }

        // 6. Open locked DEFAULT_CPU + BASIC_OPT baseline for vocab check, orientation A/B, and sample decodes
        val loadBefore = nativeHeapMb()
        runCatching {
            openEngine(variant, cfg.fixedOptProfile, allowFallback = true).use { engine ->
                val loadAfter = nativeHeapMb()
                val vocabOk = engine.ctcVocab.firstOrNull() == "" &&
                    engine.ctcVocab.lastOrNull() == " " &&
                    (engine.recOutputClasses == null || engine.ctcVocab.size == engine.recOutputClasses)
                items += VerificationItemResult(
                    "Runtime",
                    "CTC vocab & session load",
                    vocabOk,
                    "profile=${engine.actualProfile.label} (fallback=${engine.fallbackUsed}), load=${engine.loadMs}ms, " +
                        "native=${fmtMb(loadBefore)}→${fmtMb(loadAfter)}, vocab=${engine.ctcVocab.size} vs recOut=${engine.recOutputClasses}"
                )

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

                for (row in samples) {
                    val res = engine.extractTextFromFile(
                        row.filePath,
                        useAngleClassifier = true,
                        fallbackExifOrientation = row.exifOrientation
                    ) ?: continue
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

        // 7. DEFAULT_CPU optimization profile matrix (NO_OPT vs. BASIC_OPT)
        val matrixSample = samples.firstOrNull()
        val matrixFallbackBmp = if (matrixSample == null) {
            renderTestTextBitmap(listOf("Smart AI Gallery 2026", "Receipt Total: \$42.50", "日本語テスト 中文测试"))
        } else null
        try {
            val profiles = listOf(
                OrtOptProfile.NO_OPT_NO_ARENA,
                OrtOptProfile.BASIC_OPT
            )
            var baselineText: String? = null
            for (profile in profiles) {
                val beforeMb = nativeHeapMb()
                val row = runCatching {
                    openEngine(variant, profile, allowFallback = false).use { eng ->
                        val deltaMb = (nativeHeapMb() - beforeMb).coerceAtLeast(0f)
                        val res = if (matrixSample != null) {
                            eng.extractTextFromFile(
                                matrixSample.filePath,
                                useAngleClassifier = true,
                                fallbackExifOrientation = matrixSample.exifOrientation
                            ) ?: error("Could not decode sample image")
                        } else {
                            eng.extractTextFromBitmap(matrixFallbackBmp!!, useAngleClassifier = true)
                        }
                        if (baselineText == null) baselineText = res.fullText
                        OcrBenchRow(
                            backend = eng.backend,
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
                        backend = OcrEngine.LOCKED_BACKEND,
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
            "License",
            "Apache-2.0 attribution visible",
            variant.licenseName == "Apache-2.0",
            variant.licenseSummary
        )

        OcrDevVerificationReport(
            modelId = variant.modelId,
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
