package com.smartgallery.core.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.min
import kotlin.math.sqrt

data class EmbeddingStats(
    val normalized: FloatArray,
    val outputDim: Int,
    val nanOrInfCount: Int,
    val rawL2Norm: Float,
    val normalizedL2Norm: Float,
    val inferenceMs: Long
) {
    val isValid: Boolean
        get() = outputDim == 512 && nanOrInfCount == 0 && normalizedL2Norm in 0.99f..1.01f
}

data class SessionLoadResult<T>(
    val session: T,
    val actualProfile: OrtOptProfile,
    val backend: OrtBackend,
    val loadMs: Long,
    val fallbackUsed: Boolean
)

/**
 * Reusable single-session handle for batch image indexing.
 * Caller MUST close it in `finally`.
 */
class VisionSessionHandle internal constructor(
    private val env: OrtEnvironment,
    private val options: OrtSession.SessionOptions,
    private val session: OrtSession,
    val variant: PluginVariant,
    val backend: OrtBackend,
    val actualOptProfile: OrtOptProfile
) : Closeable {

    private val shape = longArrayOf(1L, 3L, 256L, 256L)

    fun embed(chwBuffer: FloatArray): EmbeddingStats {
        val t0 = System.nanoTime()
        val floatBuf = FloatBuffer.wrap(chwBuffer)
        OnnxTensor.createTensor(env, floatBuf, shape).use { inputTensor ->
            session.run(mapOf(VISION_INPUT_NAME to inputTensor)).use { result ->
                val rawObj = result[0].value
                val raw = extract512Vector(rawObj)
                val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                return MobileClipRuntime.normalizeWithStats(raw, elapsedMs)
            }
        }
    }

    override fun close() {
        runCatching { session.close() }
        runCatching { options.close() }
    }

    companion object {
        const val VISION_INPUT_NAME = "pixel_values"
    }
}

/**
 * ONNX Runtime host for MobileCLIP2 (CPU + XNNPACK only).
 *
 * - Vision encoder sessions are created on demand for batch indexing, reused across images, and closed after.
 * - Text encoder session + CLIP BPE tokenizer are lazy-loaded only when Search opens and unloaded
 *   immediately on background / `onTrimMemory()` / Search exit.
 * - Tries `BASIC_OPT` first, automatically falling back to `NO_OPT` + `setCPUArenaAllocator(false)` if needed.
 */
class MobileClipRuntime(private val pluginManager: ModelPluginManager) {

    private val env: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val textMutex = Mutex()
    private val textLock = Any()

    @Volatile
    private var textSession: OrtSession? = null
    @Volatile
    private var textOptions: OrtSession.SessionOptions? = null
    @Volatile
    private var textTokenizer: ClipBpeTokenizer? = null
    @Volatile
    private var loadedTextModelId: String? = null
    @Volatile
    private var loadedTextBackend: OrtBackend? = null
    @Volatile
    private var loadedTextOptProfile: OrtOptProfile? = null

    fun isTextSessionLoaded(): Boolean = synchronized(textLock) { textSession != null }

    fun defaultThreadCount(): Int = min(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))

    /**
     * Opens a dedicated reusable `vision_model.onnx` session with automatic low-RAM fallback.
     */
    fun openVisionSession(
        variant: PluginVariant,
        backend: OrtBackend,
        preferredOptProfile: OrtOptProfile = OrtOptProfile.BASIC_OPT,
        threads: Int = defaultThreadCount(),
        allowFallback: Boolean = true
    ): SessionLoadResult<VisionSessionHandle> {
        val clip = variant.requireClipConfig()
        val modelFile = pluginManager.getVariantFile(variant, clip.visionFileName)
        require(modelFile.exists()) { "Vision model file missing: ${modelFile.name}" }
        val (opts, session, actualProfile, loadMs, fallbackUsed) = loadOrtSession(
            modelFile = modelFile,
            backend = backend,
            preferredProfile = preferredOptProfile,
            threads = threads,
            allowFallback = allowFallback
        )
        return SessionLoadResult(
            session = VisionSessionHandle(env, opts, session, variant, backend, actualProfile),
            actualProfile = actualProfile,
            backend = backend,
            loadMs = loadMs,
            fallbackUsed = fallbackUsed
        )
    }

    /**
     * Lazy-loads `text_model.onnx` and `tokenizer.json` for search or dev verification.
     */
    suspend fun ensureTextLoaded(
        variant: PluginVariant,
        backend: OrtBackend,
        preferredOptProfile: OrtOptProfile = OrtOptProfile.BASIC_OPT,
        threads: Int = defaultThreadCount()
    ): SessionLoadResult<Unit> = withContext(Dispatchers.IO) {
        textMutex.withLock {
            synchronized(textLock) {
                if (textSession != null &&
                    loadedTextModelId == variant.modelId &&
                    loadedTextBackend == backend &&
                    loadedTextOptProfile == preferredOptProfile
                ) {
                    return@withLock SessionLoadResult(
                        session = Unit,
                        actualProfile = loadedTextOptProfile ?: preferredOptProfile,
                        backend = backend,
                        loadMs = 0L,
                        fallbackUsed = false
                    )
                }
                unloadTextLocked()
            }
            val clip = variant.requireClipConfig()
            val textFile = pluginManager.getVariantFile(variant, clip.textFileName)
            val tokFile = pluginManager.getVariantFile(variant, clip.tokenizerFileName)
            require(textFile.exists()) { "Text model missing: ${textFile.name}" }
            require(tokFile.exists()) { "Tokenizer missing: ${tokFile.name}" }

            val loaded = loadOrtSession(
                modelFile = textFile,
                backend = backend,
                preferredProfile = preferredOptProfile,
                threads = threads,
                allowFallback = true
            )
            val tok = ClipBpeTokenizer.loadFromFile(tokFile)
            synchronized(textLock) {
                textOptions = loaded.first
                textSession = loaded.second
                textTokenizer = tok
                loadedTextModelId = variant.modelId
                loadedTextBackend = backend
                loadedTextOptProfile = loaded.third
            }

            SessionLoadResult(
                session = Unit,
                actualProfile = loaded.third,
                backend = backend,
                loadMs = loaded.fourth,
                fallbackUsed = loaded.fifth
            )
        }
    }

    suspend fun embedText(
        variant: PluginVariant,
        query: String,
        backend: OrtBackend,
        preferredOptProfile: OrtOptProfile = OrtOptProfile.BASIC_OPT,
        threads: Int = defaultThreadCount()
    ): EmbeddingStats = withContext(Dispatchers.IO) {
        ensureTextLoaded(variant, backend, preferredOptProfile, threads)
        textMutex.withLock {
            synchronized(textLock) {
                val session = textSession ?: throw IllegalStateException("Text session failed to load")
                val tok = textTokenizer ?: throw IllegalStateException("Tokenizer failed to load")
                val t0 = System.nanoTime()
                val ids = tok.tokenize(query)
                val shape = longArrayOf(1L, ClipBpeTokenizer.SEQ_LEN.toLong())
                OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { inputTensor ->
                    session.run(mapOf(TEXT_INPUT_NAME to inputTensor)).use { result ->
                        val raw = extract512Vector(result[0].value)
                        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                        normalizeWithStats(raw, elapsedMs)
                    }
                }
            }
        }
    }

    /**
     * Opens a temporary standalone text session for isolated dev benchmarking without mutating the cached session.
     */
    fun openTempTextSession(
        variant: PluginVariant,
        backend: OrtBackend,
        profile: OrtOptProfile,
        threads: Int = defaultThreadCount(),
        allowFallback: Boolean = false
    ): LoadedTempTextSession {
        val clip = variant.requireClipConfig()
        val textFile = pluginManager.getVariantFile(variant, clip.textFileName)
        val tokFile = pluginManager.getVariantFile(variant, clip.tokenizerFileName)
        require(textFile.exists() && tokFile.exists()) { "Text model or tokenizer missing" }
        val loaded = loadOrtSession(textFile, backend, profile, threads, allowFallback)
        val tok = ClipBpeTokenizer.loadFromFile(tokFile)
        return LoadedTempTextSession(
            env = env,
            options = loaded.first,
            session = loaded.second,
            tokenizer = tok,
            actualProfile = loaded.third,
            loadMs = loaded.fourth,
            fallbackUsed = loaded.fifth
        )
    }

    fun unloadTextSession() {
        synchronized(textLock) {
            unloadTextLocked()
        }
    }

    private fun unloadTextLocked() {
        runCatching { textSession?.close() }
        runCatching { textOptions?.close() }
        textSession = null
        textOptions = null
        textTokenizer = null
        loadedTextModelId = null
        loadedTextBackend = null
        loadedTextOptProfile = null
    }

    private data class FiveTuple<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    private fun loadOrtSession(
        modelFile: File,
        backend: OrtBackend,
        preferredProfile: OrtOptProfile,
        threads: Int,
        allowFallback: Boolean
    ): FiveTuple<OrtSession.SessionOptions, OrtSession, OrtOptProfile, Long, Boolean> {
        val t0 = System.nanoTime()
        return try {
            val opts = buildSessionOptions(backend, preferredProfile, threads)
            val sess = env.createSession(modelFile.absolutePath, opts)
            FiveTuple(opts, sess, preferredProfile, (System.nanoTime() - t0) / 1_000_000L, false)
        } catch (firstErr: Throwable) {
            if (!allowFallback || preferredProfile == OrtOptProfile.NO_OPT_NO_ARENA) {
                throw firstErr
            }
            val fallbackOpts = buildSessionOptions(backend, OrtOptProfile.NO_OPT_NO_ARENA, threads)
            val sess = env.createSession(modelFile.absolutePath, fallbackOpts)
            FiveTuple(
                fallbackOpts,
                sess,
                OrtOptProfile.NO_OPT_NO_ARENA,
                (System.nanoTime() - t0) / 1_000_000L,
                true
            )
        }
    }

    private fun buildSessionOptions(
        backend: OrtBackend,
        profile: OrtOptProfile,
        threads: Int
    ): OrtSession.SessionOptions {
        val safeThreads = threads.coerceIn(1, 8)
        return OrtSession.SessionOptions().apply {
            setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            when (profile) {
                OrtOptProfile.ALL_OPT -> {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setCPUArenaAllocator(true)
                    setMemoryPatternOptimization(true)
                }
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
                    // Per ONNX Runtime XNNPACK docs: avoid threadpool contention with ORT intra-op pool
                    addConfigEntry("session.intra_op.allow_spinning", "0")
                    setIntraOpNumThreads(1)
                    setInterOpNumThreads(1)
                    addXnnpack(mapOf("intra_op_num_threads" to safeThreads.toString()))
                }
            }
        }
    }

    class LoadedTempTextSession internal constructor(
        private val env: OrtEnvironment,
        private val options: OrtSession.SessionOptions,
        private val session: OrtSession,
        private val tokenizer: ClipBpeTokenizer,
        val actualProfile: OrtOptProfile,
        val loadMs: Long,
        val fallbackUsed: Boolean
    ) : Closeable {
        fun embed(query: String): EmbeddingStats {
            val t0 = System.nanoTime()
            val ids = tokenizer.tokenize(query)
            val shape = longArrayOf(1L, ClipBpeTokenizer.SEQ_LEN.toLong())
            OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { input ->
                session.run(mapOf(TEXT_INPUT_NAME to input)).use { result ->
                    val raw = extract512Vector(result[0].value)
                    val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
                    return normalizeWithStats(raw, elapsedMs)
                }
            }
        }

        override fun close() {
            runCatching { session.close() }
            runCatching { options.close() }
        }
    }

    companion object {
        const val TEXT_INPUT_NAME = "input_ids"

        fun normalizeWithStats(raw: FloatArray, inferenceMs: Long): EmbeddingStats {
            var badCount = 0
            var sumSq = 0.0
            for (v in raw) {
                if (v.isNaN() || v.isInfinite()) {
                    badCount++
                } else {
                    sumSq += v.toDouble() * v.toDouble()
                }
            }
            val rawNorm = sqrt(sumSq).toFloat()
            val out = FloatArray(raw.size)
            var normSq = 0.0
            if (rawNorm > 0f && badCount == 0) {
                val inv = 1.0 / rawNorm.toDouble()
                for (i in raw.indices) {
                    val nv = (raw[i] * inv).toFloat()
                    out[i] = nv
                    normSq += nv.toDouble() * nv.toDouble()
                }
            }
            return EmbeddingStats(
                normalized = out,
                outputDim = raw.size,
                nanOrInfCount = badCount,
                rawL2Norm = rawNorm,
                normalizedL2Norm = sqrt(normSq).toFloat(),
                inferenceMs = inferenceMs
            )
        }

        fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
            if (a.size != b.size) return 0f
            var dot = 0.0
            for (i in a.indices) {
                dot += a[i].toDouble() * b[i].toDouble()
            }
            return dot.toFloat()
        }

        fun floatArrayToBlob(vector: FloatArray): ByteArray {
            val buf = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in vector) buf.putFloat(v)
            return buf.array()
        }

        fun blobToFloatArray(blob: ByteArray): FloatArray {
            val count = blob.size / 4
            val buf = ByteBuffer.wrap(blob).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(count) { buf.getFloat() }
        }
    }
}

private fun extract512Vector(value: Any?): FloatArray = when (value) {
    is Array<*> -> {
        val first = value.firstOrNull()
        if (first is FloatArray) first else FloatArray(0)
    }
    is FloatArray -> value
    else -> FloatArray(0)
}
