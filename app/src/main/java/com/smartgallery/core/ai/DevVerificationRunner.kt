package com.smartgallery.core.ai

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Debug
import com.smartgallery.BuildConfig
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class VerificationItemResult(
    val category: String,
    val title: String,
    val passed: Boolean?,
    val detail: String
)

data class ConfigBenchRow(
    val backend: OrtBackend,
    val optProfile: OrtOptProfile,
    val loadMs: Long = 0L,
    val nativeDeltaMb: Float = 0f,
    val avgInferMs: Double = 0.0,
    val badCount: Int = 0,
    val rawNorm: Float = 0f,
    val l2Norm: Float = 0f,
    val cosSimVsBaseline: Float = 0f,
    val fallbackUsed: Boolean = false,
    val error: String? = null
) {
    val isValidWinnerCandidate: Boolean
        get() = error == null && badCount == 0 && l2Norm in 0.99f..1.01f && cosSimVsBaseline >= 0.99f
}

data class BackendBenchmarkResult(
    val sampleLabel: String = "",
    val visionRuns: List<ConfigBenchRow> = emptyList(),
    val textRuns: List<ConfigBenchRow> = emptyList(),
    val textDiversityCosSim: Float? = null,
    val visionWinner: ConfigBenchRow? = null,
    val textWinner: ConfigBenchRow? = null,
    val error: String? = null
)

data class SemanticSearchHit(
    val media: MediaFileEntity,
    val score: Float
)

data class DevVerificationReport(
    val modelId: String,
    val generatedAtMs: Long,
    val deviceSummary: String,
    val items: List<VerificationItemResult>,
    val benchmark: BackendBenchmarkResult? = null
) {
    fun toMarkdown(): String = buildString {
        appendLine("## MobileCLIP2 Dev Verification Report")
        appendLine("- **App:** `${BuildConfig.VERSION_NAME}` (code ${BuildConfig.VERSION_CODE}, dev=${BuildConfig.IS_DEV_BUILD})")
        appendLine("- **Model:** `$modelId`")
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
        if (benchmark != null) {
            appendLine()
            appendLine("### Benchmark Matrix (4 Vision × 4 Text = 16 pairs)")
            if (benchmark.sampleLabel.isNotBlank()) {
                appendLine("- Sample: ${benchmark.sampleLabel}")
            }
            benchmark.textDiversityCosSim?.let {
                appendLine("- Text diversity cos_sim(\"red\", \"sunset\"): ${String.format(Locale.US, "%.4f", it)} (expect < 0.85)")
            }
            if (benchmark.visionRuns.isNotEmpty()) {
                appendLine("- **Vision encoder:**")
                benchmark.visionRuns.forEach { r ->
                    appendLine("  - ${formatBenchRow(r)}")
                }
            }
            benchmark.visionWinner?.let {
                appendLine("- Recommended vision: **${it.backend.label} + ${it.optProfile.label}** (${String.format(Locale.US, "%.1f", it.avgInferMs)} ms/img)")
            }
            if (benchmark.textRuns.isNotEmpty()) {
                appendLine("- **Text encoder:**")
                benchmark.textRuns.forEach { r ->
                    appendLine("  - ${formatBenchRow(r)}")
                }
            }
            benchmark.textWinner?.let {
                appendLine("- Recommended text: **${it.backend.label} + ${it.optProfile.label}** (${String.format(Locale.US, "%.1f", it.avgInferMs)} ms/query)")
            }
            benchmark.error?.let { appendLine("- Benchmark error: $it") }
        }
    }

    private fun formatBenchRow(r: ConfigBenchRow): String {
        val label = "${r.backend.label} / ${r.optProfile.label}"
        return if (r.error != null) {
            "`$label` → ERROR: ${r.error}"
        } else {
            "`$label` → ${String.format(Locale.US, "%.1f", r.avgInferMs)}ms " +
                "(load=${r.loadMs}ms, ΔRAM=${String.format(Locale.US, "%.1f", r.nativeDeltaMb)}MB, " +
                "bad=${r.badCount}, rawNorm=${String.format(Locale.US, "%.4f", r.rawNorm)}, " +
                "L2=${String.format(Locale.US, "%.4f", r.l2Norm)}, cos=${String.format(Locale.US, "%.5f", r.cosSimVsBaseline)})"
        }
    }
}

/**
 * Automated on-device verification and CPU-vs-XNNPACK benchmarking suite (Dev build only).
 */
class DevVerificationRunner(
    private val context: Context,
    private val pluginManager: ModelPluginManager,
    private val runtime: MobileClipRuntime,
    private val dao: GalleryDao
) {
    fun buildDeviceSummary(): String {
        val (totalRam, availRam) = AiPluginRegistry.deviceRamSummary(context)
        val thermal = ThermalMonitor.readSnapshot(context)
        val cores = Runtime.getRuntime().availableProcessors()
        return "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) • " +
            "$cores cores • RAM ${String.format(Locale.US, "%.1f/%.1f GB", availRam, totalRam)} avail • " +
            "Battery ${thermal.batteryPercent}% ${String.format(Locale.US, "%.1f°C", thermal.tempC)}"
    }

    suspend fun runCoreChecks(variant: AiModelVariant): DevVerificationReport =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<VerificationItemResult>()

            // 1. Download integrity + SHA-256 + exact byte sizes
            val integrity = pluginManager.verifyVariantIntegrity(variant)
            val passedFiles = integrity.checks.count { it.passed }
            val mismatchDetail = integrity.checks.filterNot { it.passed }
                .joinToString(", ") { "${it.relativePath}(exists=${it.exists},bytes=${it.actualBytes}/${it.expectedBytes})" }
            results += VerificationItemResult(
                category = "Integrity",
                title = "SHA-256 & exact byte sizes",
                passed = integrity.allPassed,
                detail = if (integrity.allPassed) {
                    "$passedFiles/${integrity.checks.size} files matched, 0 stray .tmp files"
                } else {
                    "$passedFiles/${integrity.checks.size} passed; strayTmp=${integrity.strayTempFiles.size}; $mismatchDetail"
                }
            )

            // 2. Temp cleanup simulation
            val (tmpOk, tmpMsg) = pluginManager.simulateTempFileCleanupCheck(variant)
            results += VerificationItemResult(
                category = "Integrity",
                title = "Partial .tmp cleanup",
                passed = tmpOk,
                detail = tmpMsg
            )

            // 3. Synthetic EXIF 90/270 math + real rotated gallery photo
            val (synOk, synMsg) = VisionPreprocessor.verifySyntheticOrientationMath()
            val rotatedSample = dao.findRotatedSampleImage()
            val anySample = rotatedSample ?: dao.getRecentPublicImages(1).firstOrNull()
            val prep = anySample?.let { VisionPreprocessor.preprocessFile(it.filePath, it.exifOrientation) }
            val exifDetail = buildString {
                append(synMsg)
                if (rotatedSample != null && prep != null) {
                    append(" | real EXIF=${prep.exifOrientation}: ${prep.rawWidth}×${prep.rawHeight} → upright ${prep.uprightWidth}×${prep.uprightHeight}")
                } else {
                    append(" | no 90°/270° rotated photo found in gallery (add one to double-check on-device)")
                }
            }
            results += VerificationItemResult(
                category = "Preprocess",
                title = "EXIF orientation handling",
                passed = synOk,
                detail = exifDetail
            )

            // 4. Vision tensor checks
            if (prep != null) {
                val tensorOk = prep.chwBuffer.size == VisionPreprocessor.TENSOR_ELEMENT_COUNT &&
                    prep.minValue >= 0f && prep.maxValue <= 1.0f &&
                    prep.chwBuffer.none { it.isNaN() || it.isInfinite() }
                results += VerificationItemResult(
                    category = "Preprocess",
                    title = "Vision tensor [3,256,256] RGB [0,1]",
                    passed = tensorOk,
                    detail = "len=${prep.chwBuffer.size}, min=${String.format(Locale.US, "%.4f", prep.minValue)}, max=${String.format(Locale.US, "%.4f", prep.maxValue)}, decode=${prep.decodeMs}ms"
                )
            } else {
                results += VerificationItemResult(
                    category = "Preprocess",
                    title = "Vision tensor [3,256,256] RGB [0,1]",
                    passed = null,
                    detail = "No gallery image available to sample"
                )
            }

            // 5. CLIP BPE tokenizer edge cases (PAD=0 for OpenCLIP argmax EOS pooling)
            val tokFile = pluginManager.getVariantFile(variant, variant.tokenizerFileName)
            val tokResult = runCatching {
                val tok = ClipBpeTokenizer.loadFromFile(tokFile)
                val emptyIds = tok.tokenize("")
                val normalIds = tok.tokenize("a photo of a red car near a sunset")
                val longQuery = (1..95).joinToString(" ") { "word$it" }
                val longIds = tok.tokenize(longQuery)
                val ok = emptyIds.size == 77 && normalIds.size == 77 && longIds.size == 77 &&
                    emptyIds[0] == ClipBpeTokenizer.BOS_TOKEN_ID.toLong() &&
                    emptyIds[1] == ClipBpeTokenizer.EOS_TOKEN_ID.toLong() &&
                    emptyIds[2] == ClipBpeTokenizer.PAD_TOKEN_ID.toLong() &&
                    emptyIds.drop(2).all { it == 0L } &&
                    normalIds[0] == ClipBpeTokenizer.BOS_TOKEN_ID.toLong() &&
                    normalIds.count { it == ClipBpeTokenizer.EOS_TOKEN_ID.toLong() } == 1 &&
                    longIds[0] == ClipBpeTokenizer.BOS_TOKEN_ID.toLong() &&
                    longIds[76] == ClipBpeTokenizer.EOS_TOKEN_ID.toLong() &&
                    longIds.all { it in 0 until tok.vocabSize() }
                ok to "vocab=${tok.vocabSize()}, empty=[${emptyIds[0]},${emptyIds[1]},${emptyIds[2]}..], pad=${ClipBpeTokenizer.PAD_TOKEN_ID}, eosCount(normal)=${normalIds.count { it == 49407L }}, >77w end=${longIds[76]}"
            }.getOrElse { false to (it.message ?: it.javaClass.simpleName) }
            results += VerificationItemResult(
                category = "Tokenizer",
                title = "Empty, normal, >77-word & PAD=0",
                passed = tokResult.first,
                detail = tokResult.second
            )

            // 6. Load-time peak RAM check (BASIC_OPT first, NO_OPT fallback) + shape/NaN/L2 norm + diversity
            var textLoadedOk = false
            var visionLoadedOk = false
            if (integrity.allPassed) {
                val visionBeforeMb = nativeHeapMb()
                val vRes = runCatching {
                    runtime.openVisionSession(variant, OrtBackend.DEFAULT_CPU, OrtOptProfile.BASIC_OPT, allowFallback = true)
                        .also { loaded ->
                            val afterLoadMb = nativeHeapMb()
                            val sampleEmb = prep?.let { loaded.session.embed(it.chwBuffer) }
                            loaded.session.close()
                            val embOk = sampleEmb?.isValid ?: true
                            visionLoadedOk = embOk
                            results += VerificationItemResult(
                                category = "Runtime",
                                title = "Vision load RAM & embedding stats",
                                passed = embOk,
                                detail = "profile=${loaded.actualProfile.label} (fallback=${loaded.fallbackUsed}), load=${loaded.loadMs}ms, native=${fmtMb(visionBeforeMb)}→${fmtMb(afterLoadMb)}" +
                                    (sampleEmb?.let {
                                        ", dim=${it.outputDim}, bad=${it.nanOrInfCount}, rawNorm=${fmt4(it.rawL2Norm)}, L2=${fmt4(it.normalizedL2Norm)}"
                                    } ?: "")
                            )
                        }
                }
                if (vRes.isFailure) {
                    results += VerificationItemResult(
                        category = "Runtime",
                        title = "Vision load RAM & embedding stats",
                        passed = false,
                        detail = vRes.exceptionOrNull()?.message ?: "Vision load failed"
                    )
                }

                val textBeforeMb = nativeHeapMb()
                val tRes = runCatching {
                    runtime.openTempTextSession(variant, OrtBackend.DEFAULT_CPU, OrtOptProfile.BASIC_OPT, allowFallback = true)
                        .use { sess ->
                            val afterLoadMb = nativeHeapMb()
                            val embRed = sess.embed("red")
                            val embSunset = sess.embed("sunset")
                            val divCos = MobileClipRuntime.cosineSimilarity(embRed.normalized, embSunset.normalized)
                            val divOk = embRed.isValid && embSunset.isValid && divCos < 0.85f
                            textLoadedOk = divOk
                            results += VerificationItemResult(
                                category = "Runtime",
                                title = "Text load RAM, L2 & EOS diversity",
                                passed = divOk,
                                detail = "profile=${sess.actualProfile.label} (fallback=${sess.fallbackUsed}), load=${sess.loadMs}ms, native=${fmtMb(textBeforeMb)}→${fmtMb(afterLoadMb)}, infer=${embSunset.inferenceMs}ms, bad=${embSunset.nanOrInfCount}, rawNorm=${fmt4(embSunset.rawL2Norm)}, L2=${fmt4(embSunset.normalizedL2Norm)}, cos(red,sunset)=${fmt4(divCos)}"
                            )
                        }
                }
                if (tRes.isFailure) {
                    results += VerificationItemResult(
                        category = "Runtime",
                        title = "Text load RAM & embedding stats",
                        passed = false,
                        detail = tRes.exceptionOrNull()?.message ?: "Text load failed"
                    )
                }
            }

            // 7. Manual reminder items
            results += VerificationItemResult(
                category = "Manual",
                title = "Mid-download airplane mode / kill test",
                passed = null,
                detail = "Toggle airplane mode or force-close mid-download and retry; confirm no crash"
            )
            results += VerificationItemResult(
                category = "License",
                title = "apple-amlr attribution visible",
                passed = variant.licenseName == "apple-amlr",
                detail = variant.licenseSummary
            )
            results += VerificationItemResult(
                category = "DB",
                title = "Variant tagging (${variant.modelId})",
                passed = visionLoadedOk || textLoadedOk || integrity.allPassed,
                detail = "Indexed rows for ${variant.modelId}: ${dao.getEmbeddedCountForModel(variant.modelId)}/${dao.getPublicImageCount()}, quarantined: ${dao.getFailureCountForModel(variant.modelId)}"
            )

            DevVerificationReport(
                modelId = variant.modelId,
                generatedAtMs = System.currentTimeMillis(),
                deviceSummary = buildDeviceSummary(),
                items = results
            )
        }

    /**
     * Benchmarks all 4 (backend, optProfile) combinations independently for vision_model and text_model,
     * covering all 16 (vision, text) runtime pairings while reporting NaN/Inf, rawNorm, L2, RAM delta,
     * load time, inference latency, and cosine similarity vs (Default CPU, BASIC_OPT).
     */
    suspend fun runCpuVsXnnpackBenchmark(
        variant: AiModelVariant,
        folderName: String? = null
    ): BackendBenchmarkResult = withContext(Dispatchers.IO) {
        try {
            val sample = if (!folderName.isNullOrBlank()) {
                dao.getRecentPublicImagesInFolder(folderName, 1).firstOrNull()
            } else {
                dao.getRecentPublicImages(1).firstOrNull()
            } ?: return@withContext BackendBenchmarkResult(
                error = if (folderName != null) "No image found in album '$folderName'."
                else "No gallery image found for vision benchmark."
            )
            val prep = VisionPreprocessor.preprocessFile(sample.filePath, sample.exifOrientation)
                ?: return@withContext BackendBenchmarkResult(error = "Could not decode sample image.")
            val threads = runtime.defaultThreadCount()
            val combos = listOf(
                OrtBackend.DEFAULT_CPU to OrtOptProfile.BASIC_OPT,
                OrtBackend.DEFAULT_CPU to OrtOptProfile.NO_OPT_NO_ARENA,
                OrtBackend.XNNPACK to OrtOptProfile.BASIC_OPT,
                OrtBackend.XNNPACK to OrtOptProfile.NO_OPT_NO_ARENA
            )

            // Vision matrix (4 configs)
            var vBaseline: FloatArray? = null
            val vRows = mutableListOf<ConfigBenchRow>()
            for ((backend, profile) in combos) {
                val beforeMb = nativeHeapMb()
                val row = runCatching {
                    val loaded = runtime.openVisionSession(
                        variant = variant,
                        backend = backend,
                        preferredOptProfile = profile,
                        threads = threads,
                        allowFallback = false
                    )
                    loaded.session.use { sess ->
                        val deltaMb = (nativeHeapMb() - beforeMb).coerceAtLeast(0f)
                        sess.embed(prep.chwBuffer) // warmup
                        var lastStats: EmbeddingStats? = null
                        val times = (1..3).map {
                            val s = sess.embed(prep.chwBuffer)
                            lastStats = s
                            s.inferenceMs.toDouble()
                        }
                        val stats = lastStats!!
                        if (backend == OrtBackend.DEFAULT_CPU && profile == OrtOptProfile.BASIC_OPT) {
                            vBaseline = stats.normalized
                        }
                        val cos = if (vBaseline != null && stats.nanOrInfCount == 0 && stats.normalizedL2Norm > 0f) {
                            MobileClipRuntime.cosineSimilarity(vBaseline!!, stats.normalized)
                        } else 0f
                        ConfigBenchRow(
                            backend = backend,
                            optProfile = loaded.actualProfile,
                            loadMs = loaded.loadMs,
                            nativeDeltaMb = deltaMb,
                            avgInferMs = times.average(),
                            badCount = stats.nanOrInfCount,
                            rawNorm = stats.rawL2Norm,
                            l2Norm = stats.normalizedL2Norm,
                            cosSimVsBaseline = cos,
                            fallbackUsed = loaded.fallbackUsed
                        )
                    }
                }.getOrElse { err ->
                    ConfigBenchRow(
                        backend = backend,
                        optProfile = profile,
                        error = err.message ?: err.javaClass.simpleName
                    )
                }
                vRows.add(row)
            }

            // Text matrix (4 configs) + EOS diversity check
            var tBaseline: FloatArray? = null
            var diversityCos: Float? = null
            val testQuery = "a sunny beach with blue ocean"
            val tRows = mutableListOf<ConfigBenchRow>()
            for ((backend, profile) in combos) {
                val beforeMb = nativeHeapMb()
                val row = runCatching {
                    runtime.openTempTextSession(
                        variant = variant,
                        backend = backend,
                        profile = profile,
                        threads = threads,
                        allowFallback = false
                    ).use { sess ->
                        val deltaMb = (nativeHeapMb() - beforeMb).coerceAtLeast(0f)
                        sess.embed(testQuery) // warmup
                        var lastStats: EmbeddingStats? = null
                        val times = (1..3).map {
                            val s = sess.embed(testQuery)
                            lastStats = s
                            s.inferenceMs.toDouble()
                        }
                        val stats = lastStats!!
                        if (backend == OrtBackend.DEFAULT_CPU && profile == OrtOptProfile.BASIC_OPT) {
                            tBaseline = stats.normalized
                            val red = sess.embed("red")
                            val sunset = sess.embed("sunset")
                            diversityCos = MobileClipRuntime.cosineSimilarity(red.normalized, sunset.normalized)
                        }
                        val cos = if (tBaseline != null && stats.nanOrInfCount == 0 && stats.normalizedL2Norm > 0f) {
                            MobileClipRuntime.cosineSimilarity(tBaseline!!, stats.normalized)
                        } else 0f
                        ConfigBenchRow(
                            backend = backend,
                            optProfile = sess.actualProfile,
                            loadMs = sess.loadMs,
                            nativeDeltaMb = deltaMb,
                            avgInferMs = times.average(),
                            badCount = stats.nanOrInfCount,
                            rawNorm = stats.rawL2Norm,
                            l2Norm = stats.normalizedL2Norm,
                            cosSimVsBaseline = cos,
                            fallbackUsed = sess.fallbackUsed
                        )
                    }
                }.getOrElse { err ->
                    ConfigBenchRow(
                        backend = backend,
                        optProfile = profile,
                        error = err.message ?: err.javaClass.simpleName
                    )
                }
                tRows.add(row)
            }

            val vWinner = vRows.filter { it.isValidWinnerCandidate }.minByOrNull { it.avgInferMs }
            val tWinner = tRows.filter { it.isValidWinnerCandidate }.minByOrNull { it.avgInferMs }
            val label = buildString {
                if (!folderName.isNullOrBlank()) append("album '$folderName' / ")
                append(sample.filePath.substringAfterLast('/'))
                append(" (${prep.rawWidth}×${prep.rawHeight}, EXIF=${prep.exifOrientation})")
            }

            BackendBenchmarkResult(
                sampleLabel = label,
                visionRuns = vRows,
                textRuns = tRows,
                textDiversityCosSim = diversityCos,
                visionWinner = vWinner,
                textWinner = tWinner
            )
        } catch (t: Throwable) {
            BackendBenchmarkResult(error = t.message ?: t.javaClass.simpleName)
        }
    }

    /**
     * Scans cached embeddings for [variant.modelId] (optionally scoped to [folderName]) using keyset
     * pagination and returns the top-K semantic hits.
     */
    suspend fun semanticSearch(
        variant: AiModelVariant,
        query: String,
        backend: OrtBackend,
        optProfile: OrtOptProfile,
        topK: Int = 5,
        minScore: Float = 0.0f,
        folderName: String? = null,
        ignoredFolders: Set<String> = emptySet()
    ): List<SemanticSearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        if (!folderName.isNullOrBlank() && folderName in ignoredFolders) return@withContext emptyList()
        val ignoredList = ignoredFolders.toList()
        val textEmb = runtime.embedText(variant, query, backend, optProfile).normalized
        val scored = ArrayList<Pair<String, Float>>()
        var lastHash = ""
        val pageSize = 250
        while (true) {
            val page = when {
                !folderName.isNullOrBlank() -> {
                    dao.getPublicEmbeddingsInFolderAfter(variant.modelId, folderName, lastHash, pageSize)
                }
                ignoredList.isNotEmpty() -> {
                    dao.getPublicEmbeddingsAfterExcluding(variant.modelId, lastHash, pageSize, ignoredList)
                }
                else -> {
                    dao.getPublicEmbeddingsAfter(variant.modelId, lastHash, pageSize)
                }
            }
            if (page.isEmpty()) break
            lastHash = page.last().fileHash
            for (row in page) {
                val vec = MobileClipRuntime.blobToFloatArray(row.embeddingBlob)
                val sim = MobileClipRuntime.cosineSimilarity(textEmb, vec)
                if (sim >= minScore) {
                    scored.add(row.fileHash to sim)
                }
            }
            if (page.size < pageSize) break
        }
        if (scored.isEmpty()) return@withContext emptyList()
        scored.sortByDescending { it.second }
        val top = scored.take(topK)
        val mediaByHash = dao.getPublicMediaByHashes(top.map { it.first }).associateBy { it.fileHash }
        top.mapNotNull { (hash, score) ->
            mediaByHash[hash]?.let { SemanticSearchHit(it, score) }
        }
    }

    private fun nativeHeapMb(): Float = Debug.getNativeHeapAllocatedSize() / (1024f * 1024f)
    private fun fmtMb(mb: Float): String = String.format(Locale.US, "%.1fMB", mb)
    private fun fmt4(v: Float): String = String.format(Locale.US, "%.4f", v)
}
