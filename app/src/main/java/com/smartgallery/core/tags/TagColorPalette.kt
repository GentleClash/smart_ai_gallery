package com.smartgallery.core.tags

import androidx.compose.ui.graphics.Color

/**
 * Resolved background and foreground colors for rendering a tag chip or badge.
 */
data class TagChipColors(
    val containerColor: Color,
    val contentColor: Color,
    val isDefault: Boolean = false
)

/**
 * A single harmonious tag swatch with paired light and dark mode container/content colors.
 */
data class TagColorSwatch(
    val key: String,
    val label: String,
    val lightContainer: Color,
    val lightContent: Color,
    val darkContainer: Color,
    val darkContent: Color
)

/**
 * Curated palette of harmonious swatches (plus [DEFAULT_TAG_COLOR_KEY] backed by Material 3 theme tokens).
 */
object TagColorPalette {
    const val DEFAULT_TAG_COLOR_KEY = "default"

    val SWATCHES: List<TagColorSwatch> = listOf(
        TagColorSwatch(
            key = "slate",
            label = "Slate",
            lightContainer = Color(0xFFE2E8F0),
            lightContent = Color(0xFF1E293B),
            darkContainer = Color(0xFF334155),
            darkContent = Color(0xFFE2E8F0)
        ),
        TagColorSwatch(
            key = "ocean",
            label = "Ocean",
            lightContainer = Color(0xFFDBEAFE),
            lightContent = Color(0xFF1E3A8A),
            darkContainer = Color(0xFF1E3A5F),
            darkContent = Color(0xFFBFDBFE)
        ),
        TagColorSwatch(
            key = "teal",
            label = "Teal",
            lightContainer = Color(0xFFCCFBF1),
            lightContent = Color(0xFF115E59),
            darkContainer = Color(0xFF134E4A),
            darkContent = Color(0xFF99F6E4)
        ),
        TagColorSwatch(
            key = "sage",
            label = "Sage",
            lightContainer = Color(0xFFDCFCE7),
            lightContent = Color(0xFF166534),
            darkContainer = Color(0xFF14532D),
            darkContent = Color(0xFFBBF7D0)
        ),
        TagColorSwatch(
            key = "amber",
            label = "Amber",
            lightContainer = Color(0xFFFEF3C7),
            lightContent = Color(0xFF92400E),
            darkContainer = Color(0xFF5C3D0E),
            darkContent = Color(0xFFFDE68A)
        ),
        TagColorSwatch(
            key = "coral",
            label = "Coral",
            lightContainer = Color(0xFFFFEDD5),
            lightContent = Color(0xFF9A3412),
            darkContainer = Color(0xFF5E2C1A),
            darkContent = Color(0xFFFED7AA)
        ),
        TagColorSwatch(
            key = "rose",
            label = "Rose",
            lightContainer = Color(0xFFFFE4E6),
            lightContent = Color(0xFF9F1239),
            darkContainer = Color(0xFF5C1D2E),
            darkContent = Color(0xFFFECDD3)
        ),
        TagColorSwatch(
            key = "plum",
            label = "Plum",
            lightContainer = Color(0xFFF3E8FF),
            lightContent = Color(0xFF6B21A8),
            darkContainer = Color(0xFF3E2259),
            darkContent = Color(0xFFE9D5FF)
        ),
        TagColorSwatch(
            key = "indigo",
            label = "Indigo",
            lightContainer = Color(0xFFE0E7FF),
            lightContent = Color(0xFF3730A3),
            darkContainer = Color(0xFF282B5C),
            darkContent = Color(0xFFC7D2FE)
        )
    )

    private val SWATCHES_BY_KEY: Map<String, TagColorSwatch> =
        SWATCHES.associateBy { it.key }

    val VALID_KEYS: Set<String> = buildSet {
        add(DEFAULT_TAG_COLOR_KEY)
        addAll(SWATCHES_BY_KEY.keys)
    }

    fun normalizeColorKey(rawKey: String?): String {
        val clean = rawKey?.trim()?.lowercase()
        return if (clean != null && clean in VALID_KEYS) clean else DEFAULT_TAG_COLOR_KEY
    }

    fun findSwatch(key: String?): TagColorSwatch? {
        val normalized = normalizeColorKey(key)
        return if (normalized == DEFAULT_TAG_COLOR_KEY) null else SWATCHES_BY_KEY[normalized]
    }

    fun swatchLabel(key: String?): String =
        findSwatch(key)?.label ?: "Default"

    /**
     * Resolves container and high-contrast content colors for [tagName] using any per-tag override,
     * falling back to [defaultColorKey], and finally to Material 3 theme tokens (or sensible defaults
     * when called outside a Compose theme).
     */
    fun resolveTagColors(
        tagName: String?,
        perTagColors: Map<String, String>,
        defaultColorKey: String,
        isDark: Boolean,
        defaultContainerColor: Color = if (isDark) Color(0xFF2D3138) else Color(0xFFE8EAF0),
        defaultContentColor: Color = if (isDark) Color(0xFFE6E9F0) else Color(0xFF1F2430)
    ): TagChipColors {
        val normalizedTag = tagName?.let { TagNormalizer.normalize(it) }
        val overrideKey = if (normalizedTag != null) perTagColors[normalizedTag] else null
        val chosenKey = when {
            overrideKey != null && normalizeColorKey(overrideKey) != DEFAULT_TAG_COLOR_KEY ->
                normalizeColorKey(overrideKey)
            else -> normalizeColorKey(defaultColorKey)
        }
        val swatch = SWATCHES_BY_KEY[chosenKey]
            ?: return TagChipColors(
                containerColor = defaultContainerColor,
                contentColor = defaultContentColor,
                isDefault = true
            )
        return if (isDark) {
            TagChipColors(
                containerColor = swatch.darkContainer,
                contentColor = swatch.darkContent,
                isDefault = false
            )
        } else {
            TagChipColors(
                containerColor = swatch.lightContainer,
                contentColor = swatch.lightContent,
                isDefault = false
            )
        }
    }
}
