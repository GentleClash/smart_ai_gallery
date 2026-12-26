package com.smartgallery.core.ai

import android.app.ActivityManager
import android.content.Context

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

data class PluginFileSpec(
    val relativePath: String,
    val localFileName: String,
    val exactBytes: Long,
    val sha256: String
) {
    fun url(baseUrl: String): String = "${baseUrl.trimEnd('/')}/$relativePath"
}

data class AiModelVariant(
    val pluginId: String,
    val modelId: String,
    val variantLabel: String,
    val shortDescription: String,
    val recommendedFor: String,
    val minRecommendedRamGb: Int,
    val embeddingDim: Int,
    val indexBitmaskFlag: Int,
    val licenseName: String,
    val licenseSummary: String,
    val baseUrl: String,
    val files: List<PluginFileSpec>,
    val visionFileName: String,
    val textFileName: String,
    val tokenizerFileName: String,
    val tokenizerConfigFileName: String,
    val fixedVisionBackend: OrtBackend,
    val fixedVisionOptProfile: OrtOptProfile,
    val fixedTextBackend: OrtBackend,
    val fixedTextOptProfile: OrtOptProfile
) {
    val totalBytes: Long get() = files.sumOf { it.exactBytes }
}

data class AiModelPlugin(
    val pluginId: String,
    val displayName: String,
    val summary: String,
    val licenseName: String,
    val licenseUrl: String,
    val sourceRepoUrl: String,
    val pinnedRevision: String,
    val variants: List<AiModelVariant>
)

/**
 * Centralized registry of optional downloadable AI model plugins.
 * Only one variant per plugin is active/installed at a time so vector spaces never mix.
 */
object AiPluginRegistry {

    const val MOBILECLIP2_PLUGIN_ID = "mobileclip2"
    const val MOBILECLIP2_S0_ID = "mobileclip2-s0-fp16"
    const val MOBILECLIP2_S2_ID = "mobileclip2-s2-fp16"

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

    val MOBILECLIP2_S0 = AiModelVariant(
        pluginId = MOBILECLIP2_PLUGIN_ID,
        modelId = MOBILECLIP2_S0_ID,
        variantLabel = "S0 (Fast & Light)",
        shortDescription = "Smaller vision encoder (~22 MB) paired with S0 text encoder (~121 MB). Lower RAM and faster indexing.",
        recommendedFor = "Older devices or < 8 GB RAM",
        minRecommendedRamGb = 4,
        embeddingDim = 512,
        indexBitmaskFlag = 1,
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

    val MOBILECLIP2_S2 = AiModelVariant(
        pluginId = MOBILECLIP2_PLUGIN_ID,
        modelId = MOBILECLIP2_S2_ID,
        variantLabel = "S2 (Higher Accuracy)",
        shortDescription = "Larger vision encoder (~68 MB) paired with S2 text encoder (~121 MB). Better retrieval accuracy.",
        recommendedFor = "Modern devices with 8+ GB RAM",
        minRecommendedRamGb = 8,
        embeddingDim = 512,
        indexBitmaskFlag = 1,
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

    val ALL_PLUGINS: List<AiModelPlugin> = listOf(MOBILECLIP2_PLUGIN)

    fun findVariant(modelId: String?): AiModelVariant? {
        if (modelId.isNullOrBlank()) return null
        return ALL_PLUGINS.asSequence()
            .flatMap { it.variants.asSequence() }
            .firstOrNull { it.modelId == modelId }
    }

    /**
     * Suggests S0 vs S2 based on total device RAM and CPU core count.
     */
    fun recommendMobileClipVariant(context: Context): AiModelVariant {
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
