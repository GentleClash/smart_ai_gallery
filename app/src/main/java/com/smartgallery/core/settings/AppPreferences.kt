package com.smartgallery.core.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.core.tags.TagNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.appSettingsDataStore by preferencesDataStore(name = "smart_gallery_settings")

enum class AppThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

enum class LiquidGlassQuality(val label: String) {
    REDUCED("Reduced"),
    BALANCED("Balanced"),
    HIGH("High")
}

data class LiquidGlassTintPreset(
    val id: String,
    val label: String,
    val argbHex: Long
)

val LIQUID_GLASS_TINT_PRESETS: List<LiquidGlassTintPreset> = listOf(
    LiquidGlassTintPreset(id = "dark", label = "Obsidian", argbHex = 0xFF141820L),
    LiquidGlassTintPreset(id = "slate", label = "Slate", argbHex = 0xFF283244L),
    LiquidGlassTintPreset(id = "clear", label = "Frost", argbHex = 0xFFEAF2FFL),
    LiquidGlassTintPreset(id = "ocean", label = "Ocean", argbHex = 0xFF0C3B5EL),
    LiquidGlassTintPreset(id = "rose", label = "Rose", argbHex = 0xFF4A1D2EL),
    LiquidGlassTintPreset(id = "emerald", label = "Forest", argbHex = 0xFF103B30L)
)

/**
 * Customizable configuration for floating Liquid Glass surfaces.
 */
data class LiquidGlassConfig(
    val enabled: Boolean = true,
    val quality: LiquidGlassQuality = LiquidGlassQuality.BALANCED,
    val tintColorHex: Long = 0xFF141820L,
    val tintOpacity: Float = 0.14f,
    val blurDp: Float = 0.5f,
    val lightEdgeEnabled: Boolean = true,
    val navCornerRound: Boolean = true,
    val holdDragTabs: Boolean = true,
    val detachSearchButton: Boolean = false,
    val viewerControlsLiquidGlass: Boolean = false,
    val navBottomMarginDp: Float = 12f,
    val navHeightDp: Float = 62f,
    val navWidthPercent: Float = 0.92f,
    val navButtonSpacingDp: Float = 4f
) {
    fun normalized(): LiquidGlassConfig = copy(
        tintOpacity = tintOpacity.coerceIn(0f, 0.60f),
        blurDp = blurDp.coerceIn(0f, 12f),
        navBottomMarginDp = navBottomMarginDp.coerceIn(0f, 36f),
        navHeightDp = navHeightDp.coerceIn(52f, 78f),
        navWidthPercent = navWidthPercent.coerceIn(0.70f, 1.00f),
        navButtonSpacingDp = navButtonSpacingDp.coerceIn(0f, 16f)
    )
}

data class AppSettingsState(
    val autoLockVaultOnMinimize: Boolean = true,
    val defaultGridColumns: Int = 3,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val trueDarkAmoled: Boolean = false,
    val hideBarsOnScroll: Boolean = false,
    val liquidGlass: LiquidGlassConfig = LiquidGlassConfig(),
    val recentSearches: List<String> = emptyList(),
    val ignoredFolders: Set<String> = emptySet(),
    val autoCheckUpdates: Boolean = true,
    val smartSearchPromoDismissed: Boolean = false,
    val defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    val perTagColors: Map<String, String> = emptyMap(),
    val activeAiModelId: String? = null,
    val aiIndexingScheduleMode: String = "IDLE_CHARGING",
    val aiVisionBackend: String = "DEFAULT_CPU",
    val aiTextBackend: String = "XNNPACK",
    val aiVisionOptProfile: String = "NO_OPT_NO_ARENA",
    val aiTextOptProfile: String = "BASIC_OPT"
)

@Serializable
data class ExportedLiquidGlassSettings(
    val enabled: Boolean = true,
    val quality: String = LiquidGlassQuality.BALANCED.name,
    val tintColorHex: Long = 0xFF141820L,
    val tintOpacity: Float = 0.14f,
    val blurDp: Float = 0.5f,
    val lightEdgeEnabled: Boolean = true,
    val navCornerRound: Boolean = true,
    val holdDragTabs: Boolean = true,
    val detachSearchButton: Boolean = false,
    val viewerControlsLiquidGlass: Boolean = false,
    val navBottomMarginDp: Float = 12f,
    val navHeightDp: Float = 62f,
    val navWidthPercent: Float = 0.92f,
    val navButtonSpacingDp: Float = 4f
)

/**
 * Portable JSON backup format for app preferences (excludes private keys, Vault PIN,
 * search history, one-time prompts, per-tag color overrides, and AI model state).
 */
@Serializable
data class ExportedAppSettings(
    val schemaVersion: Int = 2,
    val autoLockVaultOnMinimize: Boolean = true,
    val defaultGridColumns: Int = 3,
    val themeMode: String = AppThemeMode.DARK.name,
    val trueDarkAmoled: Boolean = false,
    val hideBarsOnScroll: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val ignoredFolders: List<String> = emptyList(),
    val defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    val liquidGlass: ExportedLiquidGlassSettings = ExportedLiquidGlassSettings()
)

/**
 * Persistent user settings backed by Jetpack DataStore.
 */
class AppPreferences(private val context: Context) {

    companion object {
        const val MAX_RECENT_SEARCHES = 5

        private val KEY_AUTO_LOCK_VAULT = booleanPreferencesKey("auto_lock_vault_on_minimize")
        private val KEY_DEFAULT_COLUMNS = intPreferencesKey("default_grid_columns")
        private val KEY_THEME_MODE = stringPreferencesKey("app_theme_mode")
        private val KEY_TRUE_DARK_AMOLED = booleanPreferencesKey("true_dark_amoled")
        private val KEY_HIDE_BARS_ON_SCROLL = booleanPreferencesKey("hide_bars_on_scroll")
        private val KEY_LIQUID_GLASS_ENABLED = booleanPreferencesKey("liquid_glass_enabled")
        private val KEY_LIQUID_GLASS_QUALITY = stringPreferencesKey("liquid_glass_quality")
        private val KEY_LG_TINT_COLOR = longPreferencesKey("lg_tint_color")
        private val KEY_LG_TINT_OPACITY = floatPreferencesKey("lg_tint_opacity")
        private val KEY_LG_BLUR_DP = floatPreferencesKey("lg_blur_dp")
        private val KEY_LG_LIGHT_EDGE = booleanPreferencesKey("lg_light_edge")
        private val KEY_LG_NAV_CORNER_ROUND = booleanPreferencesKey("lg_nav_corner_round")
        private val KEY_LG_HOLD_DRAG_TABS = booleanPreferencesKey("lg_hold_drag_tabs")
        private val KEY_LG_DETACH_SEARCH = booleanPreferencesKey("lg_detach_search_button")
        private val KEY_LG_VIEWER_CONTROLS = booleanPreferencesKey("lg_viewer_controls")
        private val KEY_LG_NAV_BOTTOM_MARGIN = floatPreferencesKey("lg_nav_bottom_margin_dp")
        private val KEY_LG_NAV_HEIGHT = floatPreferencesKey("lg_nav_height_dp")
        private val KEY_LG_NAV_WIDTH_PERCENT = floatPreferencesKey("lg_nav_width_percent")
        private val KEY_LG_NAV_BUTTON_SPACING = floatPreferencesKey("lg_nav_button_spacing_dp")
        private val KEY_RECENT_SEARCHES = stringPreferencesKey("recent_search_queries")
        private val KEY_IGNORED_FOLDERS = stringPreferencesKey("ignored_folders")
        private val KEY_AUTO_CHECK_UPDATES = booleanPreferencesKey("auto_check_updates")
        private val KEY_SMART_SEARCH_PROMO_DISMISSED = booleanPreferencesKey("smart_search_promo_dismissed")
        private val KEY_DEFAULT_TAG_COLOR_KEY = stringPreferencesKey("default_tag_color_key")
        private val KEY_PER_TAG_COLORS = stringPreferencesKey("per_tag_colors_json")
        private val KEY_MOTION_PHOTO_BACKFILL_V1 = booleanPreferencesKey("motion_photo_backfill_v1")
        private val KEY_ACTIVE_AI_MODEL_ID = stringPreferencesKey("active_ai_model_id")
        private val KEY_AI_INDEX_SCHEDULE_MODE = stringPreferencesKey("ai_index_schedule_mode")
        private val KEY_AI_VISION_BACKEND = stringPreferencesKey("ai_vision_backend")
        private val KEY_AI_TEXT_BACKEND = stringPreferencesKey("ai_text_backend")
        private val KEY_AI_VISION_OPT_PROFILE = stringPreferencesKey("ai_vision_opt_profile")
        private val KEY_AI_TEXT_OPT_PROFILE = stringPreferencesKey("ai_text_opt_profile")

        private val json = Json {
            ignoreUnknownKeys = true
            prettyPrint = true
            encodeDefaults = true
        }
    }

    val settings: Flow<AppSettingsState> = context.appSettingsDataStore.data.map { prefs ->
        val rawQuality = prefs[KEY_LIQUID_GLASS_QUALITY]
        val parsedQuality = LiquidGlassQuality.entries.firstOrNull { it.name == rawQuality }
            ?: LiquidGlassQuality.BALANCED
        val rawTheme = prefs[KEY_THEME_MODE]
        val parsedTheme = AppThemeMode.entries.firstOrNull { it.name == rawTheme }
            ?: AppThemeMode.DARK
        val defaults = LiquidGlassConfig()
        val rawRecent = prefs[KEY_RECENT_SEARCHES]
        val parsedRecent = if (rawRecent.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<String>>(rawRecent) }
                .getOrDefault(emptyList())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }
                .take(MAX_RECENT_SEARCHES)
        }
        val rawIgnored = prefs[KEY_IGNORED_FOLDERS]
        val parsedIgnored = if (rawIgnored.isNullOrBlank()) {
            emptySet()
        } else {
            runCatching { json.decodeFromString<List<String>>(rawIgnored) }
                .getOrDefault(emptyList())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .sortedWith(String.CASE_INSENSITIVE_ORDER)
                .toSet()
        }
        val rawDefaultTagColor = prefs[KEY_DEFAULT_TAG_COLOR_KEY]
        val parsedDefaultTagColor = TagColorPalette.normalizeColorKey(rawDefaultTagColor)
        val rawPerTagColors = prefs[KEY_PER_TAG_COLORS]
        val parsedPerTagColors = sanitizeTagColors(
            if (rawPerTagColors.isNullOrBlank()) emptyMap()
            else runCatching { json.decodeFromString<Map<String, String>>(rawPerTagColors) }
                .getOrDefault(emptyMap())
        )
        AppSettingsState(
            autoLockVaultOnMinimize = prefs[KEY_AUTO_LOCK_VAULT] ?: true,
            defaultGridColumns = (prefs[KEY_DEFAULT_COLUMNS] ?: 3).coerceIn(2, 6),
            themeMode = parsedTheme,
            trueDarkAmoled = prefs[KEY_TRUE_DARK_AMOLED] ?: false,
            hideBarsOnScroll = prefs[KEY_HIDE_BARS_ON_SCROLL] ?: false,
            liquidGlass = LiquidGlassConfig(
                enabled = prefs[KEY_LIQUID_GLASS_ENABLED] ?: defaults.enabled,
                quality = parsedQuality,
                tintColorHex = prefs[KEY_LG_TINT_COLOR] ?: defaults.tintColorHex,
                tintOpacity = prefs[KEY_LG_TINT_OPACITY] ?: defaults.tintOpacity,
                blurDp = prefs[KEY_LG_BLUR_DP] ?: defaults.blurDp,
                lightEdgeEnabled = prefs[KEY_LG_LIGHT_EDGE] ?: defaults.lightEdgeEnabled,
                navCornerRound = prefs[KEY_LG_NAV_CORNER_ROUND] ?: defaults.navCornerRound,
                holdDragTabs = prefs[KEY_LG_HOLD_DRAG_TABS] ?: defaults.holdDragTabs,
                detachSearchButton = prefs[KEY_LG_DETACH_SEARCH] ?: defaults.detachSearchButton,
                viewerControlsLiquidGlass = prefs[KEY_LG_VIEWER_CONTROLS] ?: defaults.viewerControlsLiquidGlass,
                navBottomMarginDp = prefs[KEY_LG_NAV_BOTTOM_MARGIN] ?: defaults.navBottomMarginDp,
                navHeightDp = prefs[KEY_LG_NAV_HEIGHT] ?: defaults.navHeightDp,
                navWidthPercent = prefs[KEY_LG_NAV_WIDTH_PERCENT] ?: defaults.navWidthPercent,
                navButtonSpacingDp = prefs[KEY_LG_NAV_BUTTON_SPACING] ?: defaults.navButtonSpacingDp
            ).normalized(),
            recentSearches = parsedRecent,
            ignoredFolders = parsedIgnored,
            autoCheckUpdates = prefs[KEY_AUTO_CHECK_UPDATES] ?: true,
            smartSearchPromoDismissed = prefs[KEY_SMART_SEARCH_PROMO_DISMISSED] ?: false,
            defaultTagColorKey = parsedDefaultTagColor,
            perTagColors = parsedPerTagColors,
            activeAiModelId = prefs[KEY_ACTIVE_AI_MODEL_ID]?.takeIf { it.isNotBlank() },
            aiIndexingScheduleMode = prefs[KEY_AI_INDEX_SCHEDULE_MODE] ?: "IDLE_CHARGING",
            aiVisionBackend = prefs[KEY_AI_VISION_BACKEND] ?: "DEFAULT_CPU",
            aiTextBackend = prefs[KEY_AI_TEXT_BACKEND] ?: "XNNPACK",
            aiVisionOptProfile = prefs[KEY_AI_VISION_OPT_PROFILE] ?: "NO_OPT_NO_ARENA",
            aiTextOptProfile = prefs[KEY_AI_TEXT_OPT_PROFILE] ?: "BASIC_OPT"
        )
    }

    private fun sanitizeTagColors(raw: Map<String, String>): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        raw.forEach { (tag, key) ->
            val cleanTag = TagNormalizer.normalize(tag) ?: return@forEach
            val cleanKey = TagColorPalette.normalizeColorKey(key)
            if (cleanKey != TagColorPalette.DEFAULT_TAG_COLOR_KEY) {
                result[cleanTag] = cleanKey
            }
        }
        return result
    }

    suspend fun exportSettingsJson(): String {
        val current = settings.first()
        val lg = current.liquidGlass.normalized()
        val payload = ExportedAppSettings(
            schemaVersion = 2,
            autoLockVaultOnMinimize = current.autoLockVaultOnMinimize,
            defaultGridColumns = current.defaultGridColumns,
            themeMode = current.themeMode.name,
            trueDarkAmoled = current.trueDarkAmoled,
            hideBarsOnScroll = current.hideBarsOnScroll,
            autoCheckUpdates = current.autoCheckUpdates,
            ignoredFolders = current.ignoredFolders.sortedWith(String.CASE_INSENSITIVE_ORDER),
            defaultTagColorKey = TagColorPalette.normalizeColorKey(current.defaultTagColorKey),
            liquidGlass = ExportedLiquidGlassSettings(
                enabled = lg.enabled,
                quality = lg.quality.name,
                tintColorHex = lg.tintColorHex,
                tintOpacity = lg.tintOpacity,
                blurDp = lg.blurDp,
                lightEdgeEnabled = lg.lightEdgeEnabled,
                navCornerRound = lg.navCornerRound,
                holdDragTabs = lg.holdDragTabs,
                detachSearchButton = lg.detachSearchButton,
                viewerControlsLiquidGlass = lg.viewerControlsLiquidGlass,
                navBottomMarginDp = lg.navBottomMarginDp,
                navHeightDp = lg.navHeightDp,
                navWidthPercent = lg.navWidthPercent,
                navButtonSpacingDp = lg.navButtonSpacingDp
            )
        )
        return json.encodeToString(payload)
    }

    suspend fun importSettingsJson(rawJson: String): Result<AppSettingsState> = runCatching {
        val parsed = json.decodeFromString<ExportedAppSettings>(rawJson)
        val parsedTheme = AppThemeMode.entries.firstOrNull { it.name == parsed.themeMode }
            ?: AppThemeMode.DARK
        val parsedQuality = LiquidGlassQuality.entries.firstOrNull { it.name == parsed.liquidGlass.quality }
            ?: LiquidGlassQuality.BALANCED
        val allowedTints = LIQUID_GLASS_TINT_PRESETS.map { it.argbHex }.toSet()
        val tintHex = parsed.liquidGlass.tintColorHex.takeIf { it in allowedTints } ?: 0xFF141820L
        val lg = LiquidGlassConfig(
            enabled = parsed.liquidGlass.enabled,
            quality = parsedQuality,
            tintColorHex = tintHex,
            tintOpacity = parsed.liquidGlass.tintOpacity,
            blurDp = parsed.liquidGlass.blurDp,
            lightEdgeEnabled = parsed.liquidGlass.lightEdgeEnabled,
            navCornerRound = parsed.liquidGlass.navCornerRound,
            holdDragTabs = parsed.liquidGlass.holdDragTabs,
            detachSearchButton = parsed.liquidGlass.detachSearchButton,
            viewerControlsLiquidGlass = parsed.liquidGlass.viewerControlsLiquidGlass,
            navBottomMarginDp = parsed.liquidGlass.navBottomMarginDp,
            navHeightDp = parsed.liquidGlass.navHeightDp,
            navWidthPercent = parsed.liquidGlass.navWidthPercent,
            navButtonSpacingDp = parsed.liquidGlass.navButtonSpacingDp
        ).normalized()
        val cols = parsed.defaultGridColumns.coerceIn(2, 6)
        val ignoredClean = parsed.ignoredFolders
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .toSet()
        val defaultTagKey = TagColorPalette.normalizeColorKey(parsed.defaultTagColorKey)
        var preservedPerTagColors: Map<String, String> = emptyMap()

        context.appSettingsDataStore.edit { prefs ->
            preservedPerTagColors = sanitizeTagColors(
                prefs[KEY_PER_TAG_COLORS]
                    ?.takeIf { it.isNotBlank() }
                    ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                    .orEmpty()
            )
            prefs[KEY_AUTO_LOCK_VAULT] = parsed.autoLockVaultOnMinimize
            prefs[KEY_DEFAULT_COLUMNS] = cols
            prefs[KEY_THEME_MODE] = parsedTheme.name
            prefs[KEY_TRUE_DARK_AMOLED] = parsed.trueDarkAmoled
            prefs[KEY_HIDE_BARS_ON_SCROLL] = parsed.hideBarsOnScroll
            prefs[KEY_AUTO_CHECK_UPDATES] = parsed.autoCheckUpdates
            prefs[KEY_IGNORED_FOLDERS] = json.encodeToString(ignoredClean.toList())
            prefs[KEY_DEFAULT_TAG_COLOR_KEY] = defaultTagKey
            prefs[KEY_LIQUID_GLASS_ENABLED] = lg.enabled
            prefs[KEY_LIQUID_GLASS_QUALITY] = lg.quality.name
            prefs[KEY_LG_TINT_COLOR] = lg.tintColorHex
            prefs[KEY_LG_TINT_OPACITY] = lg.tintOpacity
            prefs[KEY_LG_BLUR_DP] = lg.blurDp
            prefs[KEY_LG_LIGHT_EDGE] = lg.lightEdgeEnabled
            prefs[KEY_LG_NAV_CORNER_ROUND] = lg.navCornerRound
            prefs[KEY_LG_HOLD_DRAG_TABS] = lg.holdDragTabs
            prefs[KEY_LG_DETACH_SEARCH] = lg.detachSearchButton
            prefs[KEY_LG_VIEWER_CONTROLS] = lg.viewerControlsLiquidGlass
            prefs[KEY_LG_NAV_BOTTOM_MARGIN] = lg.navBottomMarginDp
            prefs[KEY_LG_NAV_HEIGHT] = lg.navHeightDp
            prefs[KEY_LG_NAV_WIDTH_PERCENT] = lg.navWidthPercent
            prefs[KEY_LG_NAV_BUTTON_SPACING] = lg.navButtonSpacingDp
        }

        AppSettingsState(
            autoLockVaultOnMinimize = parsed.autoLockVaultOnMinimize,
            defaultGridColumns = cols,
            themeMode = parsedTheme,
            trueDarkAmoled = parsed.trueDarkAmoled,
            hideBarsOnScroll = parsed.hideBarsOnScroll,
            liquidGlass = lg,
            ignoredFolders = ignoredClean,
            autoCheckUpdates = parsed.autoCheckUpdates,
            defaultTagColorKey = defaultTagKey,
            perTagColors = preservedPerTagColors
        )
    }

    private suspend fun <T> writePref(key: Preferences.Key<T>, value: T) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[key] = value
        }
    }

    suspend fun setAutoLockVaultOnMinimize(enabled: Boolean) = writePref(KEY_AUTO_LOCK_VAULT, enabled)

    suspend fun setDefaultGridColumns(columns: Int) = writePref(KEY_DEFAULT_COLUMNS, columns.coerceIn(2, 6))

    suspend fun setThemeMode(mode: AppThemeMode) = writePref(KEY_THEME_MODE, mode.name)

    suspend fun setTrueDarkAmoled(enabled: Boolean) = writePref(KEY_TRUE_DARK_AMOLED, enabled)

    suspend fun setHideBarsOnScroll(enabled: Boolean) = writePref(KEY_HIDE_BARS_ON_SCROLL, enabled)

    suspend fun saveLiquidGlassConfig(config: LiquidGlassConfig) {
        val c = config.normalized()
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_LIQUID_GLASS_ENABLED] = c.enabled
            prefs[KEY_LIQUID_GLASS_QUALITY] = c.quality.name
            prefs[KEY_LG_TINT_COLOR] = c.tintColorHex
            prefs[KEY_LG_TINT_OPACITY] = c.tintOpacity
            prefs[KEY_LG_BLUR_DP] = c.blurDp
            prefs[KEY_LG_LIGHT_EDGE] = c.lightEdgeEnabled
            prefs[KEY_LG_NAV_CORNER_ROUND] = c.navCornerRound
            prefs[KEY_LG_HOLD_DRAG_TABS] = c.holdDragTabs
            prefs[KEY_LG_DETACH_SEARCH] = c.detachSearchButton
            prefs[KEY_LG_VIEWER_CONTROLS] = c.viewerControlsLiquidGlass
            prefs[KEY_LG_NAV_BOTTOM_MARGIN] = c.navBottomMarginDp
            prefs[KEY_LG_NAV_HEIGHT] = c.navHeightDp
            prefs[KEY_LG_NAV_WIDTH_PERCENT] = c.navWidthPercent
            prefs[KEY_LG_NAV_BUTTON_SPACING] = c.navButtonSpacingDp
        }
    }

    suspend fun setRecentSearches(queries: List<String>) {
        val clean = queries
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.lowercase() }
            .take(MAX_RECENT_SEARCHES)
        writePref(KEY_RECENT_SEARCHES, json.encodeToString(clean))
    }

    suspend fun isMotionPhotoBackfillV1Done(): Boolean {
        return context.appSettingsDataStore.data.first()[KEY_MOTION_PHOTO_BACKFILL_V1] ?: false
    }

    suspend fun setMotionPhotoBackfillV1Done() = writePref(KEY_MOTION_PHOTO_BACKFILL_V1, true)

    suspend fun setActiveAiModelId(modelId: String?) {
        context.appSettingsDataStore.edit { prefs ->
            if (modelId.isNullOrBlank()) prefs.remove(KEY_ACTIVE_AI_MODEL_ID)
            else prefs[KEY_ACTIVE_AI_MODEL_ID] = modelId
        }
    }

    suspend fun setAiIndexingScheduleMode(mode: String) = writePref(KEY_AI_INDEX_SCHEDULE_MODE, mode)

    suspend fun setAiVisionBackend(backend: String) = writePref(KEY_AI_VISION_BACKEND, backend)

    suspend fun setAiTextBackend(backend: String) = writePref(KEY_AI_TEXT_BACKEND, backend)

    suspend fun setAiVisionOptProfile(profile: String) = writePref(KEY_AI_VISION_OPT_PROFILE, profile)

    suspend fun setAiTextOptProfile(profile: String) = writePref(KEY_AI_TEXT_OPT_PROFILE, profile)

    suspend fun setIgnoredFolders(folders: Set<String>) {
        val clean = folders
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        writePref(KEY_IGNORED_FOLDERS, json.encodeToString(clean))
    }

    suspend fun setDefaultTagColorKey(key: String) =
        writePref(KEY_DEFAULT_TAG_COLOR_KEY, TagColorPalette.normalizeColorKey(key))

    suspend fun setTagColor(tagName: String, colorKey: String) {
        val cleanTag = TagNormalizer.normalize(tagName) ?: return
        val cleanKey = TagColorPalette.normalizeColorKey(colorKey)
        context.appSettingsDataStore.edit { prefs ->
            val current = prefs[KEY_PER_TAG_COLORS]
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { json.decodeFromString<Map<String, String>>(it) }.getOrNull() }
                .orEmpty()
                .let(::sanitizeTagColors)
                .toMutableMap()
            if (cleanKey == TagColorPalette.DEFAULT_TAG_COLOR_KEY) {
                current.remove(cleanTag)
            } else {
                current[cleanTag] = cleanKey
            }
            prefs[KEY_PER_TAG_COLORS] = json.encodeToString(current)
        }
    }

    suspend fun renameTagColor(oldName: String, newName: String) {
        val cleanOld = TagNormalizer.normalize(oldName) ?: return
        val cleanNew = TagNormalizer.normalize(newName) ?: return
        if (cleanOld == cleanNew) return
        context.appSettingsDataStore.edit { prefs ->
            val raw = prefs[KEY_PER_TAG_COLORS]?.takeIf { it.isNotBlank() } ?: return@edit
            val current = runCatching { json.decodeFromString<Map<String, String>>(raw) }
                .getOrNull()
                ?.let(::sanitizeTagColors)
                ?.toMutableMap()
                ?: return@edit
            val oldColor = current.remove(cleanOld) ?: return@edit
            // Preserve the destination tag's own color if merging into one that already has an override
            if (cleanNew !in current) {
                current[cleanNew] = oldColor
            }
            prefs[KEY_PER_TAG_COLORS] = json.encodeToString(current)
        }
    }

    suspend fun removeTagColor(tagName: String) {
        val cleanTag = TagNormalizer.normalize(tagName) ?: return
        context.appSettingsDataStore.edit { prefs ->
            val raw = prefs[KEY_PER_TAG_COLORS]?.takeIf { it.isNotBlank() } ?: return@edit
            val current = runCatching { json.decodeFromString<Map<String, String>>(raw) }
                .getOrNull()
                ?.let(::sanitizeTagColors)
                ?.toMutableMap()
                ?: return@edit
            if (current.remove(cleanTag) != null) {
                prefs[KEY_PER_TAG_COLORS] = json.encodeToString(current)
            }
        }
    }

    suspend fun setAutoCheckUpdates(enabled: Boolean) = writePref(KEY_AUTO_CHECK_UPDATES, enabled)

    suspend fun setSmartSearchPromoDismissed(dismissed: Boolean) =
        writePref(KEY_SMART_SEARCH_PROMO_DISMISSED, dismissed)
}
