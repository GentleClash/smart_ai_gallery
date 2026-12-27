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
    ALL_OPT("ALL_OPT + Arena"),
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
    const val PPOCR_EN_FAST_ID = "ppocr-en-fast-fp32"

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

    val PPOCR_EN_FAST = PluginVariant(
        pluginId = PPOCRV6_PLUGIN_ID,
        modelId = PPOCR_EN_FAST_ID,
        variantLabel = "English Fast (~16 MB FP32)",
        shortDescription = "PP-OCRv6 tiny det + confidence-gated text-line ori + en PP-OCRv5 mobile rec (~15.7 MiB FP32). Optimized for English, numbers, symbols, and accented Latin.",
        recommendedFor = "Fast offline English screenshots, receipts & documents",
        minRecommendedRamGb = 4,
        indexBitmaskFlag = IndexStatusBitmask.OCR_EXTRACTED,
        licenseName = "Apache-2.0",
        licenseSummary = "Apache License 2.0 (PaddlePaddle). Optional local download (~15.7 MiB FP32); runs fully offline after download.",
        baseUrl = "https://huggingface.co/PaddlePaddle",
        files = listOf(
            PluginFileSpec(
                relativePath = "PP-OCRv6_tiny_det_onnx/inference.onnx",
                localFileName = "det.onnx",
                exactBytes = 1780590L,
                sha256 = "193bab7a04fca699a6c82e6abb5b81bdb28177f0abd4062552b04908dafb19f8",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx/resolve/2ba1506c0380b8f0b03dd142459aac66d4421f6c/inference.onnx"
            ),
            PluginFileSpec(
                relativePath = "PP-OCRv6_tiny_det_onnx/inference.yml",
                localFileName = "det_inference.yml",
                exactBytes = 883L,
                sha256 = "3ac018be6f97499a08faa3bbdeb33640968d9307f6736d152902747a9f259593",
                fullUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx/resolve/2ba1506c0380b8f0b03dd142459aac66d4421f6c/inference.yml"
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
                relativePath = "en_PP-OCRv5_mobile_rec_onnx/inference.onnx",
                localFileName = "rec.onnx",
                exactBytes = 7848423L,
                sha256 = "b5f833dfc5d0eb71da397b4efa06ebeee9b431b690a47d6af40d77d8eabc557f",
                fullUrl = "https://huggingface.co/PaddlePaddle/en_PP-OCRv5_mobile_rec_onnx/resolve/3fafbc3b5dcf93dd72add9f48368be8a3a2cd33b/inference.onnx"
            ),
            PluginFileSpec(
                relativePath = "en_PP-OCRv5_mobile_rec_onnx/inference.yml",
                localFileName = "rec_inference.yml",
                exactBytes = 3964L,
                sha256 = "27e91d0582f40168aa218303c76e184bc78fa7a5d105aad0cfbad8458b441067",
                fullUrl = "https://huggingface.co/PaddlePaddle/en_PP-OCRv5_mobile_rec_onnx/resolve/3fafbc3b5dcf93dd72add9f48368be8a3a2cd33b/inference.yml"
            )
        ),
        config = OcrModelConfig(
            detFileName = "det.onnx",
            detConfigFileName = "det_inference.yml",
            clsFileName = "cls.onnx",
            clsConfigFileName = "cls_inference.yml",
            recFileName = "rec.onnx",
            recConfigFileName = "rec_inference.yml",
            // Locked strictly to DEFAULT_CPU (XNNPACK crashes on PP-OCRv6/v5 on-device).
            // On-device benchmark (Xiaomi 2511FPC34I): ALL_OPT 974ms (ΔRAM 22.8MB) vs BASIC_OPT 993ms (22.9MB) vs NO_OPT 2125ms (22.7MB), exact parity.
            fixedBackend = OrtBackend.DEFAULT_CPU,
            fixedOptProfile = OrtOptProfile.ALL_OPT,
            scriptCoverage = "English, digits, symbols & Latin"
        )
    )

    val PPOCRV6_PLUGIN = AiModelPlugin(
        pluginId = PPOCRV6_PLUGIN_ID,
        displayName = "Text Recognition (OCR)",
        summary = "Fast offline OCR for English screenshots, documents & receipts (~16 MB FP32).",
        licenseName = "Apache-2.0",
        licenseUrl = "https://huggingface.co/PaddlePaddle/en_PP-OCRv5_mobile_rec_onnx",
        sourceRepoUrl = "https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx",
        pinnedRevision = "pinned-sha",
        variants = listOf(PPOCR_EN_FAST)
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
