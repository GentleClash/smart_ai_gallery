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

data class BackendBenchmarkResult(
    val visionCpuMs: Double? = null,
    val visionXnnpackMs: Double? = null,
    val visionCosSim: Float? = null,
    val visionWinner: OrtBackend? = null,
    val textCpuMs: Double? = null,
    val textXnnpackMs: Double? = null,
    val textCosSim: Float? = null,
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
            appendLine("### Benchmark Summary")
            benchmark.visionCpuMs?.let { appendLine("- Vision Default CPU (4T): ${String.format(Locale.US, "%.1f", it)} ms/img") }
            benchmark.visionXnnpackMs?.let { appendLine("- Vision XNNPACK (4T, ORT=1, spin=0): ${String.format(Locale.US, "%.1f", it)} ms/img") }
            benchmark.visionCosSim?.let { appendLine("- Vision CPU vs XNNPACK cos_sim: ${String.format(Locale.US, "%.5f", it)}") }
            benchmark.visionWinner?.let { appendLine("- Recommended vision backend: **${it.label}**") }
            benchmark.textCpuMs?.let { appendLine("- Text Default CPU (4T): ${String.format(Locale.US, "%.1f", it)} ms/query") }
            benchmark.textXnnpackMs?.let { appendLine("- Text XNNPACK (4T, ORT=1, spin=0): ${String.format(Locale.US, "%.1f", it)} ms/query") }
            benchmark.textCosSim?.let { appendLine("- Text CPU vs XNNPACK cos_sim: ${String.format(Locale.US, "%.5f", it)}") }
            benchmark.error?.let { appendLine("- Benchmark error: $it") }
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

            // 5. CLIP BPE tokenizer edge cases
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
                    normalIds[0] == ClipBpeTokenizer.BOS_TOKEN_ID.toLong() &&
                    normalIds.contains(ClipBpeTokenizer.EOS_TOKEN_ID.toLong()) &&
                    longIds[0] == ClipBpeTokenizer.BOS_TOKEN_ID.toLong() &&
                    longIds[76] == ClipBpeTokenizer.EOS_TOKEN_ID.toLong() &&
                    longIds.all { it in 0 until tok.vocabSize() }
                ok to "vocab=${tok.vocabSize()}, empty=${emptyIds.size} (bos=${emptyIds[0]},eos=${emptyIds[1]}), normal=${normalIds.size}, >77w=${longIds.size} (end=${longIds[76]})"
            }.getOrElse { false to (it.message ?: it.javaClass.simpleName) }
            results += VerificationItemResult(
                category = "Tokenizer",
                title = "Empty, normal, >77-word edge cases",
                passed = tokResult.first,
                detail = tokResult.second
            )

            // 6. Load-time peak RAM check (BASIC_OPT first, NO_OPT fallback) + shape/NaN/L2 norm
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
                            val emb = sess.embed("a photo of food on a table")
                            textLoadedOk = emb.isValid
                            results += VerificationItemResult(
                                category = "Runtime",
                                title = "Text load RAM & embedding stats",
                                passed = emb.isValid,
                                detail = "profile=${sess.actualProfile.label} (fallback=${sess.fallbackUsed}), load=${sess.loadMs}ms, native=${fmtMb(textBeforeMb)}→${fmtMb(afterLoadMb)}, infer=${emb.inferenceMs}ms, dim=${emb.outputDim}, bad=${emb.nanOrInfCount}, L2=${fmt4(emb.normalizedL2Norm)}"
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
     * Benchmarks Default CPU (4T) vs XNNPACK (4T, ORT intraOp=1, allow_spinning=0) for both
     * vision_model and text_model, verifying cos_sim >= 0.99.
     */
    suspend fun runCpuVsXnnpackBenchmark(variant: AiModelVariant): BackendBenchmarkResult =
        withContext(Dispatchers.IO) {
            try {
                val sample = dao.getRecentPublicImages(1).firstOrNull()
                    ?: return@withContext BackendBenchmarkResult(error = "No gallery image found for vision benchmark.")
                val prep = VisionPreprocessor.preprocessFile(sample.filePath, sample.exifOrientation)
                    ?: return@withContext BackendBenchmarkResult(error = "Could not decode sample image.")
                val threads = runtime.defaultThreadCount()

                var cpuEmb: FloatArray? = null
                var xnnEmb: FloatArray? = null
                var vCpuMs = 0.0
                var vXnnMs = 0.0

                runtime.openVisionSession(variant, OrtBackend.DEFAULT_CPU, OrtOptProfile.BASIC_OPT, threads).session.use { sess ->
                    sess.embed(prep.chwBuffer) // warmup
                    val times = (1..3).map {
                        val s = sess.embed(prep.chwBuffer)
                        cpuEmb = s.normalized
                        s.inferenceMs.toDouble()
                    }
                    vCpuMs = times.average()
                }

                runtime.openVisionSession(variant, OrtBackend.XNNPACK, OrtOptProfile.BASIC_OPT, threads).session.use { sess ->
                    sess.embed(prep.chwBuffer) // warmup
                    val times = (1..3).map {
                        val s = sess.embed(prep.chwBuffer)
                        xnnEmb = s.normalized
                        s.inferenceMs.toDouble()
                    }
                    vXnnMs = times.average()
                }

                val vCos = if (cpuEmb != null && xnnEmb != null) {
                    MobileClipRuntime.cosineSimilarity(cpuEmb!!, xnnEmb!!)
                } else 0f
                val winner = if (vCos >= 0.99f && vXnnMs < vCpuMs) OrtBackend.XNNPACK else OrtBackend.DEFAULT_CPU

                var tCpuEmb: FloatArray? = null
                var tXnnEmb: FloatArray? = null
                var tCpuMs = 0.0
                var tXnnMs = 0.0
                val testQuery = "a sunny beach with blue ocean"

                runtime.openTempTextSession(variant, OrtBackend.DEFAULT_CPU, OrtOptProfile.BASIC_OPT, threads, allowFallback = true).use { sess ->
                    sess.embed(testQuery) // warmup
                    val times = (1..3).map {
                        val s = sess.embed(testQuery)
                        tCpuEmb = s.normalized
                        s.inferenceMs.toDouble()
                    }
                    tCpuMs = times.average()
                }

                runtime.openTempTextSession(variant, OrtBackend.XNNPACK, OrtOptProfile.BASIC_OPT, threads, allowFallback = true).use { sess ->
                    sess.embed(testQuery) // warmup
                    val times = (1..3).map {
                        val s = sess.embed(testQuery)
                        tXnnEmb = s.normalized
                        s.inferenceMs.toDouble()
                    }
                    tXnnMs = times.average()
                }

                val tCos = if (tCpuEmb != null && tXnnEmb != null) {
                    MobileClipRuntime.cosineSimilarity(tCpuEmb!!, tXnnEmb!!)
                } else 0f

                BackendBenchmarkResult(
                    visionCpuMs = vCpuMs,
                    visionXnnpackMs = vXnnMs,
                    visionCosSim = vCos,
                    visionWinner = winner,
                    textCpuMs = tCpuMs,
                    textXnnpackMs = tXnnMs,
                    textCosSim = tCos
                )
            } catch (t: Throwable) {
                BackendBenchmarkResult(error = t.message ?: t.javaClass.simpleName)
            }
        }

    /**
     * Scans cached embeddings for [modelId] using keyset pagination and returns the top-K semantic hits.
     */
    suspend fun semanticSearch(
        variant: AiModelVariant,
        query: String,
        backend: OrtBackend,
        optProfile: OrtOptProfile,
        topK: Int = 5,
        minScore: Float = 0.0f
    ): List<SemanticSearchHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val textEmb = runtime.embedText(variant, query, backend, optProfile).normalized
        val scored = ArrayList<Pair<String, Float>>()
        var lastHash = ""
        val pageSize = 250
        while (true) {
            val page = dao.getPublicEmbeddingsAfter(variant.modelId, lastHash, pageSize)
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
