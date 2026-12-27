package com.smartgallery.core.ai

import java.io.File

data class OcrDetConfig(
    val thresh: Float = 0.2f,
    val boxThresh: Float = 0.45f,
    val maxCandidates: Int = 3000,
    val unclipRatio: Float = 1.4f,
    val isBgr: Boolean = true,
    val scale: Float = 1f / 255f,
    val mean: FloatArray = floatArrayOf(0.485f, 0.456f, 0.406f),
    val std: FloatArray = floatArrayOf(0.229f, 0.224f, 0.225f)
)

data class OcrClsConfig(
    val width: Int = 160,
    val height: Int = 80,
    val isBgr: Boolean = true,
    val scale: Float = 1f / 255f,
    val mean: FloatArray = floatArrayOf(0.485f, 0.456f, 0.406f),
    val std: FloatArray = floatArrayOf(0.229f, 0.224f, 0.225f),
    val labelList: List<String> = listOf("0_degree", "180_degree")
)

data class OcrRecConfig(
    val channels: Int = 3,
    val height: Int = 48,
    val defaultWidth: Int = 320,
    val maxWidth: Int = 3200,
    val isBgr: Boolean = true,
    val scale: Float = 1f / 255f,
    val mean: FloatArray = floatArrayOf(0.5f, 0.5f, 0.5f),
    val std: FloatArray = floatArrayOf(0.5f, 0.5f, 0.5f),
    val explicitUseSpaceChar: Boolean? = null,
    val characterDict: List<String>
) {
    /**
     * Builds the CTC vocabulary aligned with PaddleOCR's `CTCLabelDecode`:
     * index `0` is always CTC `<blank>`, followed by `characterDict`, and optionally `" "`
     * appended at the end when `use_space_char` is enabled (inferred from [modelOutputClasses]
     * when omitted in `inference.yml`).
     */
    fun buildCtcVocab(modelOutputClasses: Int? = null): List<String> {
        val appendSpace = explicitUseSpaceChar
            ?: when (modelOutputClasses) {
                characterDict.size + 2 -> true
                characterDict.size + 1 -> false
                else -> true // PaddleX CTCLabelDecode default
            }
        val capacity = 1 + characterDict.size + if (appendSpace) 1 else 0
        return ArrayList<String>(capacity).apply {
            add("") // CTC blank index 0
            addAll(characterDict)
            if (appendSpace) add(" ")
        }
    }
}

/**
 * Dependency-free parser for PaddleX / PaddleOCR `inference.yml` files (`det`, `cls`, `rec`).
 *
 * Avoids pulling SnakeYAML into the APK while faithfully reading thresholds, unclip ratios,
 * fraction scales like `1./255.`, normalization arrays, label lists, and single/double-quoted
 * `character_dict` entries (including `''''` for `'`).
 */
object OcrConfigParser {

    fun parseDetConfig(file: File): OcrDetConfig {
        val lines = file.readLines(Charsets.UTF_8)
        val thresh = readKeyValueInSection(lines, "PostProcess", "thresh")?.toFloatOrNull() ?: 0.2f
        val boxThresh = readKeyValueInSection(lines, "PostProcess", "box_thresh")?.toFloatOrNull() ?: 0.45f
        val maxCandidates = readKeyValueInSection(lines, "PostProcess", "max_candidates")?.toIntOrNull() ?: 3000
        val unclipRatio = readKeyValueInSection(lines, "PostProcess", "unclip_ratio")?.toFloatOrNull() ?: 1.4f
        val imgMode = readKeyValueInSection(lines, "PreProcess", "img_mode")?.uppercase() ?: "BGR"
        val scale = parseScaleExpression(readKeyValueInSection(lines, "PreProcess", "scale")) ?: (1f / 255f)
        val mean = readFloatListInBlock(lines, "NormalizeImage:", "mean:", 3)
            ?: floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = readFloatListInBlock(lines, "NormalizeImage:", "std:", 3)
            ?: floatArrayOf(0.229f, 0.224f, 0.225f)
        return OcrDetConfig(
            thresh = thresh,
            boxThresh = boxThresh,
            maxCandidates = maxCandidates,
            unclipRatio = unclipRatio,
            isBgr = imgMode != "RGB",
            scale = scale,
            mean = mean,
            std = std
        )
    }

    fun parseClsConfig(file: File): OcrClsConfig {
        val lines = file.readLines(Charsets.UTF_8)
        val sizeList = readFloatListInBlock(lines, "ResizeImage:", "size:", 2)
        val width = sizeList?.getOrNull(0)?.toInt()?.coerceAtLeast(16) ?: 160
        val height = sizeList?.getOrNull(1)?.toInt()?.coerceAtLeast(16) ?: 80
        val imgMode = readKeyValueInSection(lines, "PreProcess", "img_mode")?.uppercase() ?: "BGR"
        val scale = parseScaleExpression(readKeyValueInSection(lines, "PreProcess", "scale")) ?: (1f / 255f)
        val mean = readFloatListInBlock(lines, "NormalizeImage:", "mean:", 3)
            ?: floatArrayOf(0.485f, 0.456f, 0.406f)
        val std = readFloatListInBlock(lines, "NormalizeImage:", "std:", 3)
            ?: floatArrayOf(0.229f, 0.224f, 0.225f)
        val labels = readStringListInBlock(lines, "Topk:", "label_list:")
            .ifEmpty { listOf("0_degree", "180_degree") }
        return OcrClsConfig(
            width = width,
            height = height,
            isBgr = imgMode != "RGB",
            scale = scale,
            mean = mean,
            std = std,
            labelList = labels
        )
    }

    fun parseRecConfig(file: File): OcrRecConfig {
        val lines = file.readLines(Charsets.UTF_8)
        val imgMode = readKeyValueInSection(lines, "PreProcess", "img_mode")?.uppercase() ?: "BGR"
        val imageShape = readFloatListInBlock(lines, "RecResizeImg:", "image_shape:", 3)
        val channels = imageShape?.getOrNull(0)?.toInt() ?: 3
        val height = imageShape?.getOrNull(1)?.toInt()?.coerceAtLeast(16) ?: 48
        val defaultWidth = imageShape?.getOrNull(2)?.toInt()?.coerceAtLeast(32) ?: 320

        // Read optional trt_dynamic_shapes max width if present (defaults to 3200 in PaddleOCR)
        val maxWidth = parseRecMaxWidth(lines) ?: 3200

        // If NormalizeImage is omitted (as in PP-OCRv6_small_rec), PaddleX uses mean=0.5, std=0.5
        val scale = parseScaleExpression(readKeyValueInSection(lines, "PreProcess", "scale")) ?: (1f / 255f)
        val mean = readFloatListInBlock(lines, "NormalizeImage:", "mean:", 3)
            ?: floatArrayOf(0.5f, 0.5f, 0.5f)
        val std = readFloatListInBlock(lines, "NormalizeImage:", "std:", 3)
            ?: floatArrayOf(0.5f, 0.5f, 0.5f)

        val useSpaceRaw = readKeyValueInSection(lines, "PostProcess", "use_space_char")
        val explicitUseSpace = when (useSpaceRaw?.lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }

        val dict = readStringListInBlock(lines, "PostProcess:", "character_dict:")
        return OcrRecConfig(
            channels = channels,
            height = height,
            defaultWidth = defaultWidth,
            maxWidth = maxWidth,
            isBgr = imgMode != "RGB",
            scale = scale,
            mean = mean,
            std = std,
            explicitUseSpaceChar = explicitUseSpace,
            characterDict = dict
        )
    }

    internal fun parseScaleExpression(raw: String?): Float? {
        val cleaned = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if ('/' in cleaned) {
            val parts = cleaned.split('/')
            if (parts.size == 2) {
                val num = parts[0].trim().toFloatOrNull() ?: return null
                val den = parts[1].trim().toFloatOrNull() ?: return null
                if (den != 0f) return num / den
            }
            return null
        }
        return cleaned.toFloatOrNull()
    }

    private fun parseRecMaxWidth(lines: List<String>): Int? {
        var inShapes = false
        val leafInts = mutableListOf<Int>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("trt_dynamic_shapes:")) {
                inShapes = true
                continue
            }
            if (!inShapes) continue
            if (trimmed.startsWith("tensorrt:") || (line.isNotEmpty() && !line[0].isWhitespace())) {
                break
            }
            if (trimmed.startsWith("- ") && !trimmed.startsWith("- -")) {
                trimmed.removePrefix("- ").trim().toIntOrNull()?.let { leafInts.add(it) }
            }
        }
        // Dynamic shape list entries are [N, C, H, W]; take max W from the last shape tuple
        return if (leafInts.size >= 4) leafInts.last().coerceIn(320, 4096) else null
    }

    private fun readKeyValueInSection(lines: List<String>, section: String, key: String): String? {
        var inSection = false
        for (line in lines) {
            if (line.isNotEmpty() && !line[0].isWhitespace()) {
                inSection = line.trim().startsWith("$section:")
                continue
            }
            if (!inSection) continue
            val trimmed = line.trim()
            if (trimmed.startsWith("$key:")) {
                val value = trimmed.substringAfter("$key:").trim()
                if (value.isNotEmpty() && value != "null") {
                    return unquoteYamlScalar(value)
                }
            }
        }
        return null
    }

    private fun readFloatListInBlock(
        lines: List<String>,
        parentMarker: String,
        listKey: String,
        expectedCount: Int
    ): FloatArray? {
        var parentIndent = -1
        var listIndent = -1
        val values = mutableListOf<Float>()
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val indent = line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
            if (listIndent >= 0) {
                if (indent > listIndent || (indent == listIndent && trimmed.startsWith("- "))) {
                    if (trimmed.startsWith("- ")) {
                        val v = trimmed.removePrefix("- ").trim().toFloatOrNull()
                        if (v != null) values.add(v)
                    }
                    continue
                } else {
                    break
                }
            }
            if (parentIndent >= 0) {
                if (indent <= parentIndent && !trimmed.startsWith("- ")) {
                    parentIndent = -1
                } else if (trimmed == listKey) {
                    listIndent = indent
                    continue
                }
            }
            if (trimmed.endsWith(parentMarker) || trimmed.contains(" $parentMarker")) {
                parentIndent = indent
            }
        }
        return if (values.size == expectedCount) values.toFloatArray() else null
    }

    private fun readStringListInBlock(
        lines: List<String>,
        parentMarker: String,
        listKey: String
    ): List<String> {
        var parentIndent = -1
        var listIndent = -1
        val items = ArrayList<String>()
        for (line in lines) {
            if (line.isEmpty() || line.all { it == ' ' || it == '\t' }) continue
            val indent = line.indexOfFirst { it != ' ' && it != '\t' }.coerceAtLeast(0)
            val rest = line.substring(indent)
            val trimmed = rest.trimEnd(' ', '\t')
            if (listIndent >= 0) {
                if (indent >= listIndent && rest.startsWith("- ")) {
                    items.add(unquoteYamlScalar(rest.substring(2)))
                    continue
                } else if (indent <= listIndent) {
                    break
                } else {
                    continue
                }
            }
            if (parentIndent >= 0) {
                if (indent <= parentIndent && !rest.startsWith("- ")) {
                    parentIndent = -1
                } else if (trimmed == listKey) {
                    listIndent = indent
                    continue
                }
            }
            if (trimmed.endsWith(parentMarker) || trimmed.contains(" $parentMarker")) {
                parentIndent = indent
            }
        }
        return items
    }

    /**
     * Unquotes a YAML scalar line item matching `PyYAML` for single-quoted (`''` → `'`),
     * double-quoted (basic escapes), and bare literals.
     */
    internal fun unquoteYamlScalar(raw: String): String {
        if (raw.length >= 2 && raw.startsWith("'") && raw.endsWith("'")) {
            return raw.substring(1, raw.length - 1).replace("''", "'")
        }
        if (raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            val inner = raw.substring(1, raw.length - 1)
            val sb = StringBuilder(inner.length)
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '\\' && i + 1 < inner.length) {
                    val next = inner[i + 1]
                    when (next) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        else -> sb.append(next)
                    }
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }
        return raw
    }
}
