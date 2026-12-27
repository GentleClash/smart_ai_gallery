package com.smartgallery.core.ai

import android.app.ActivityManager
import android.content.Context
import com.smartgallery.data.local.entity.IndexStatusBitmask

/**
 * Execution backend options evaluated in Dev Verification.
 * Only CPU and CPU+XNNPACK are supported in this app (no NNAPI/GPU EP branching).
 */
enum class OrtBackend(val label: String) {
    DEFAULT_CPU("Default CPU"),
    XNNPACK("XNNPACK")
}

/**
 * ONNX Runtime graph optimization / allocator profile.
 * BASIC_OPT is attempted first; NO_OPT_NO_ARENA is the low-RAM fallback.
 */
enum class OrtOptProfile(val label: String) {
    BASIC_OPT("BASIC_OPT + Arena"),
    NO_OPT_NO_ARENA("NO_OPT (No Arena)")
}

enum class AiIndexingScheduleMode(val label: String) {
    IDLE_CHARGING("Idle & charging"),
    MANUAL("Manual only")
}

/**
 * Describes a single downloadable artifact inside a [PluginVariant].
 *
 * Single-repo plugins leave [fullUrl] null and resolve against [PluginVariant.baseUrl] + [relativePath].
 * Multi-repo plugins (such as PP-OCRv6 across `det`, `cls`, and `rec` repos) supply [fullUrl] per file.
 */
data class PluginFileSpec(
    val relativePath: String,
    val localFileName: String,
    val exactBytes: Long,
    val sha256: String,
    val fullUrl: String? = null
) {
    fun url(baseUrl: String): String =
        fullUrl ?: "${baseUrl.trimEnd('/')}/$relativePath"
}

/**
 * Model-family-specific configuration attached to a shared [PluginVariant].
 */
sealed class ModelConfig

data class ClipModelConfig(
    val embeddingDim: Int,
    val visionFileName: String,
    val textFileName: String,
    val tokenizerFileName: String,
    val tokenizerConfigFileName: String,
    val fixedVisionBackend: OrtBackend,
    val fixedVisionOptProfile: OrtOptProfile,
    val fixedTextBackend: OrtBackend,
    val fixedTextOptProfile: OrtOptProfile
) : ModelConfig()

data class OcrModelConfig(
    val detFileName: String,
    val detConfigFileName: String,
    val clsFileName: String,
    val clsConfigFileName: String,
    val recFileName: String,
    val recConfigFileName: String,
    val fixedBackend: OrtBackend,
    val fixedOptProfile: OrtOptProfile,
    val scriptCoverage: String
) : ModelConfig()

data class PluginVariant(
    val pluginId: String,
    val modelId: String,
    val variantLabel: String,
    val shortDescription: String,
    val recommendedFor: String,
    val minRecommendedRamGb: Int,
    val indexBitmaskFlag: Int,
    val licenseName: String,
    val licenseSummary: String,
    val baseUrl: String,
    val files: List<PluginFileSpec>,
    val config: ModelConfig
) {
    val totalBytes: Long get() = files.sumOf { it.exactBytes }
    val clipConfig: ClipModelConfig? get() = config as? ClipModelConfig
    val ocrConfig: OcrModelConfig? get() = config as? OcrModelConfig

    fun requireClipConfig(): ClipModelConfig =
        requireNotNull(clipConfig) { "Variant $modelId is not a CLIP model" }

    fun requireOcrConfig(): OcrModelConfig =
        requireNotNull(ocrConfig) { "Variant $modelId is not an OCR model" }
}

data class AiModelPlugin(
    val pluginId: String,
    val displayName: String,
    val summary: String,
    val licenseName: String,
    val licenseUrl: String,
    val sourceRepoUrl: String,
    val pinnedRevision: String,
    val variants: List<PluginVariant>
)

/**
 * Centralized registry of optional downloadable AI model plugins.
 * Only one variant per plugin is active/installed at a time so vector spaces never mix.
 */
object AiPluginRegistry {

    const val MOBILECLIP2_PLUGIN_ID = "mobileclip2"
    const val MOBILECLIP2_S0_ID = "mobileclip2-s0-fp16"
    const val MOBILECLIP2_S2_ID = "mobileclip2-s2-fp16"

    const val PPOCRV6_PLUGIN_ID = "ppocrv6"
    const val PPOCRV6_SMALL_ID = "ppocrv6-small-fp32"

    private const val MC2_BASE_URL =
        "https://huggingface.co/GentleClash/mobileclip2-onnx-fp16/resolve/v1.0.0"

    private val SHARED_TOKENIZER_FILES = listOf(
        PluginFileSpec(
            relativePath = "tokenizer.json",
            localFileName = "tokenizer.json",
            exactBytes = 2224041L,
            sha256 = "b556ac8c99757ffb677208af34bc8c6721572114111a6e0aaf5fa69ff0b8d842"
        ),
        PluginFileSpec(
            relativePath = "tokenizer_config.json",
            localFileName = "tokenizer_config.json",
            exactBytes = 568L,
            sha256 = "cbcdcf14cede6b5c3a6841f37961364357d82bef3079beb115e95f27252526a0"
        )
    )

    val MOBILECLIP2_S0 = PluginVariant(
        pluginId = MOBILECLIP2_PLUGIN_ID,
        modelId = MOBILECLIP2_S0_ID,
        variantLabel = "S0 (Fast & Light)",
        shortDescription = "Smaller vision encoder (~22 MB) paired with S0 text encoder (~121 MB). Lower RAM and faster indexing.",
        recommendedFor = "Older devices or < 8 GB RAM",
        minRecommendedRamGb = 4,
        indexBitmaskFlag = IndexStatusBitmask.CLIP_EMBEDDED,
        licenseName = "apple-amlr",
        licenseSummary = "Apple Sample Code License (apple-amlr). Optional local download; runs fully offline after download.",
        baseUrl = MC2_BASE_URL,
        files = listOf(
            PluginFileSpec(
                relativePath = "s0/vision_model.onnx",
                localFileName = "vision_model.onnx",
                exactBytes = 22892215L,
                sha256 = "78b383bf53273c506570ed49ef42d3a41fb4763c5a408163a89cd2648a5c04dd"
            ),
            PluginFileSpec(
                relativePath = "s0/text_model.onnx",
                localFileName = "text_model.onnx",
                exactBytes = 127328481L,
                sha256 = "c7940870e38c8950672d8e686b6dcbce49f85ab9f8994e58c0e5b87985a84405"
            ),
            PluginFileSpec(
                relativePath = "s0/config.json",
                localFileName = "config.json",
                exactBytes = 98L,
                sha256 = "f64a3c58520e6ca377fc2fa217eebc276d89148b090c8d4d82e4831035a27739"
            ),
            PluginFileSpec(
                relativePath = "s0/preprocessor_config.json",
                localFileName = "preprocessor_config.json",
                exactBytes = 284L,
                sha256 = "8c1c02280bd0edb8257c70c475e1cf06d936f5ff3a37bc13d1e9db9674356803"
            )
        ) + SHARED_TOKENIZER_FILES,
        config = ClipModelConfig(
            embeddingDim = 512,
            visionFileName = "vision_model.onnx",
            textFileName = "text_model.onnx",
            tokenizerFileName = "tokenizer.json",
            tokenizerConfigFileName = "tokenizer_config.json",
            // Verified via Xiaomi 2511FPC34I 4×2 matrix:
            // Vision XNNPACK produced 512/512 NaN/Inf; Default CPU + NO_OPT was fastest (133ms) and lowest RAM (25.8MB).
            fixedVisionBackend = OrtBackend.DEFAULT_CPU,
            fixedVisionOptProfile = OrtOptProfile.NO_OPT_NO_ARENA,
            // Text XNNPACK + BASIC_OPT was 7.4× faster (196.7ms vs 1449.7ms), half RAM (61.9MB vs 128.7MB), cos=0.99998.
            fixedTextBackend = OrtBackend.XNNPACK,
            fixedTextOptProfile = OrtOptProfile.BASIC_OPT
        )
    )

    val MOBILECLIP2_S2 = PluginVariant(
        pluginId = MOBILECLIP2_PLUGIN_ID,
        modelId = MOBILECLIP2_S2_ID,
        variantLabel = "S2 (Higher Accuracy)",
        shortDescription = "Larger vision encoder (~68 MB) paired with S2 text encoder (~121 MB). Better retrieval accuracy.",
        recommendedFor = "Modern devices with 8+ GB RAM",
        minRecommendedRamGb = 8,
        indexBitmaskFlag = IndexStatusBitmask.CLIP_EMBEDDED,
        licenseName = "apple-amlr",
        licenseSummary = "Apple Sample Code License (apple-amlr). Optional local download; runs fully offline after download.",
        baseUrl = MC2_BASE_URL,
        files = listOf(
            PluginFileSpec(
                relativePath = "s2/vision_model.onnx",
                localFileName = "vision_model.onnx",
                exactBytes = 71742604L,
                sha256 = "4042d8f7485483a216011d2a1bad84a0aafc334f933c4b928fec7f79b0ed9bb8"
            ),
            PluginFileSpec(
                relativePath = "s2/text_model.onnx",
                localFileName = "text_model.onnx",
                exactBytes = 127328481L,
                sha256 = "523b836ac7070a31a31782bd1075d5271e97ed54b90dc03d1fe1e74685a09aaa"
            ),
            PluginFileSpec(
                relativePath = "s2/config.json",
                localFileName = "config.json",
                exactBytes = 98L,
                sha256 = "f64a3c58520e6ca377fc2fa217eebc276d89148b090c8d4d82e4831035a27739"
            ),
            PluginFileSpec(
                relativePath = "s2/preprocessor_config.json",
                localFileName = "preprocessor_config.json",
                exactBytes = 284L,
                sha256 = "8c1c02280bd0edb8257c70c475e1cf06d936f5ff3a37bc13d1e9db9674356803"
            )
        ) + SHARED_TOKENIZER_FILES,
        config = ClipModelConfig(
            embeddingDim = 512,
            visionFileName = "vision_model.onnx",
            textFileName = "text_model.onnx",
            tokenizerFileName = "tokenizer.json",
            tokenizerConfigFileName = "tokenizer_config.json",
            // Verified via Xiaomi 2511FPC34I 4×2 matrix:
            // Vision XNNPACK produced 512/512 NaN/Inf; Default CPU + NO_OPT was fastest (286ms) and lowest RAM (75.6MB).
            fixedVisionBackend = OrtBackend.DEFAULT_CPU,
            fixedVisionOptProfile = OrtOptProfile.NO_OPT_NO_ARENA,
            // Text XNNPACK + BASIC_OPT was 7.6× faster (193.0ms vs 1468.3ms), half RAM (61.8MB vs 128.6MB), cos=0.99998.
            fixedTextBackend = OrtBackend.XNNPACK,
            fixedTextOptProfile = OrtOptProfile.BASIC_OPT
        )
    )

    val MOBILECLIP2_PLUGIN = AiModelPlugin(
        pluginId = MOBILECLIP2_PLUGIN_ID,
        displayName = "MobileCLIP2 Smart Search",
        summary = "Search your photos offline using natural language (e.g., \"sunset\", \"receipt\", \"red car\").",
        licenseName = "apple-amlr",
        licenseUrl = "https://huggingface.co/GentleClash/mobileclip2-onnx-fp16",
        sourceRepoUrl = "https://huggingface.co/GentleClash/mobileclip2-onnx-fp16",
        pinnedRevision = "v1.0.0",
        variants = listOf(MOBILECLIP2_S0, MOBILECLIP2_S2)
    )

    val PPOCRV6_SMALL = PluginVariant(
        pluginId = PPOCRV6_PLUGIN_ID,
        modelId = PPOCRV6_SMALL_ID,
        variantLabel = "PP-OCRv6 Small (~35 MB FP32)",
        shortDescription = "Detection + text-line orientation + recognition (~36.2 MiB FP32). Reads English, Latin, Chinese, and Japanese text.",
        recommendedFor = "Screenshots, receipts, documents & photos with text",
        minRecommendedRamGb = 4,
        indexBitmaskFlag = IndexStatusBitmask.OCR_EXTRACTED,
        licenseName = "Apache-2.0",
        licenseSummary = "Apache License 2.0 (PaddlePaddle). Optional local download (~36.2 MiB FP32); runs fully offline after download.",
        baseUrl = "https://huggingface.co/PaddlePaddle",
        files = listOf(
            PluginFileSpec(
                relativePath = "PP-OCRv6_small_det_onnx/inference.onnx",
                localFileName = "det.onnx",
                exactBytes = 9880512L,
                sha256 = "d73e0058b7a8086bbd57f3d10b8bcd4ff95363f67e06e2762b5e814fe9c9410e",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/28fe5895c24fd108c19eb3e8479f4ab385fbfc62/inference.onnx"
            ),
            PluginFileSpec(
                relativePath = "PP-OCRv6_small_det_onnx/inference.yml",
                localFileName = "det_inference.yml",
                exactBytes = 885L,
                sha256 = "193f435274bf9f0b5f71a929bbfbcf148282df7e633b34e7c373e8f44741b516",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx/resolve/28fe5895c24fd108c19eb3e8479f4ab385fbfc62/inference.yml"
            ),
            PluginFileSpec(
                relativePath = "PP-LCNet_x1_0_textline_ori_onnx/inference.onnx",
                localFileName = "cls.onnx",
                exactBytes = 6777816L,
                sha256 = "38aa97cd4be591e0ad304e659f07ba30d946f27a63315433f6659c69c8778345",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x1_0_textline_ori_onnx/resolve/7fdcf3cf7061163eda7183b224aa334bd33068f7/inference.onnx"
            ),
            PluginFileSpec(
                relativePath = "PP-LCNet_x1_0_textline_ori_onnx/inference.yml",
                localFileName = "cls_inference.yml",
                exactBytes = 735L,
                sha256 = "8d5120d0e1a30a9df7ed46aa9119da3796ed066777089d1c1d705f132d5e90f9",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-LCNet_x1_0_textline_ori_onnx/resolve/7fdcf3cf7061163eda7183b224aa334bd33068f7/inference.yml"
            ),
            PluginFileSpec(
                relativePath = "PP-OCRv6_small_rec_onnx/inference.onnx",
                localFileName = "rec.onnx",
                exactBytes = 21159378L,
                sha256 = "5435fd747c9e0efe15a96d0b378d5bd157e9492ed8fd80edf08f30d02fa24634",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/b8f84f0b80c529de40b4fbb3544b84fa7233a513/inference.onnx"
            ),
            PluginFileSpec(
                relativePath = "PP-OCRv6_small_rec_onnx/inference.yml",
                localFileName = "rec_inference.yml",
                exactBytes = 150579L,
                sha256 = "ab078671bb49f06228eadccd34f1bb501e157f7a047095ffb943ba81512c77d1",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx/resolve/b8f84f0b80c529de40b4fbb3544b84fa7233a513/inference.yml"
            )
        ),
        config = OcrModelConfig(
            detFileName = "det.onnx",
            detConfigFileName = "det_inference.yml",
            clsFileName = "cls.onnx",
            clsConfigFileName = "cls_inference.yml",
            recFileName = "rec.onnx",
            recConfigFileName = "rec_inference.yml",
            // Verified via Xiaomi 2511FPC34I Step 1 benchmark:
            // XNNPACK degraded PP-OCRv6; DEFAULT_CPU + BASIC_OPT beat NO_OPT (10117ms vs 11174ms, ΔRAM 43.7MB vs 43.2MB, exactParity=true).
            fixedBackend = OrtBackend.DEFAULT_CPU,
            fixedOptProfile = OrtOptProfile.BASIC_OPT,
            scriptCoverage = "English, Latin, Chinese & Japanese"
        )
    )

    val PPOCRV6_PLUGIN = AiModelPlugin(
        pluginId = PPOCRV6_PLUGIN_ID,
        displayName = "Text Recognition (PP-OCRv6 Small)",
        summary = "Offline OCR for screenshots, documents & receipts (~35 MB FP32 • English, Latin, Chinese, Japanese).",
        licenseName = "Apache-2.0",
        licenseUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_rec_onnx",
        sourceRepoUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_small_det_onnx",
        pinnedRevision = "pinned-sha",
        variants = listOf(PPOCRV6_SMALL)
    )

    val ALL_PLUGINS: List<AiModelPlugin> = listOf(MOBILECLIP2_PLUGIN, PPOCRV6_PLUGIN)

    fun findVariant(modelId: String?): PluginVariant? {
        if (modelId.isNullOrBlank()) return null
        return ALL_PLUGINS.asSequence()
            .flatMap { it.variants.asSequence() }
            .firstOrNull { it.modelId == modelId }
    }

    fun findClipVariant(modelId: String?): PluginVariant? =
        findVariant(modelId)?.takeIf { it.config is ClipModelConfig }

    fun findOcrVariant(modelId: String?): PluginVariant? =
        findVariant(modelId)?.takeIf { it.config is OcrModelConfig }

    fun getInstalledVariants(pluginManager: ModelPluginManager): List<PluginVariant> =
        ALL_PLUGINS.mapNotNull { pluginManager.getInstalledVariantForPlugin(it.pluginId) }

    /**
     * Runtime replacement for static `FULL_INDEXED`: returns the bitwise OR of index flags for
     * all plugin variants currently installed on this device.
     */
    fun computeActiveIndexedMask(pluginManager: ModelPluginManager): Int =
        getInstalledVariants(pluginManager).fold(0) { acc, variant -> acc or variant.indexBitmaskFlag }

    /**
     * Suggests S0 vs S2 based on total device RAM and CPU core count.
     */
    fun recommendMobileClipVariant(context: Context): PluginVariant {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val totalRamGb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
        val cores = Runtime.getRuntime().availableProcessors()
        return if (totalRamGb >= 7.2 && cores >= 8) MOBILECLIP2_S2 else MOBILECLIP2_S0
    }

    fun deviceRamSummary(context: Context): Pair<Double, Double> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availGb = info.availMem / (1024.0 * 1024.0 * 1024.0)
        return totalGb to availGb
    }
}
