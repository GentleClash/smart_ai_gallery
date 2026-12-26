package com.smartgallery.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
 * Full customizable configuration for floating Liquid Glass chrome.
 *
 * Defaults are tuned for genuine curved lens refraction (low blur, light tint),
 * avoiding the flat blurred look of heavy tint + high Gaussian blur.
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
    val recentSearches: List<String> = emptyList()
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
        private val KEY_MOTION_PHOTO_BACKFILL_V1 = booleanPreferencesKey("motion_photo_backfill_v1")

        private val json = Json { ignoreUnknownKeys = true }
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
            recentSearches = parsedRecent
        )
    }

    suspend fun setAutoLockVaultOnMinimize(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_AUTO_LOCK_VAULT] = enabled
        }
    }

    suspend fun setDefaultGridColumns(columns: Int) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_COLUMNS] = columns.coerceIn(2, 6)
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setTrueDarkAmoled(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_TRUE_DARK_AMOLED] = enabled
        }
    }

    suspend fun setHideBarsOnScroll(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_HIDE_BARS_ON_SCROLL] = enabled
        }
    }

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
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_RECENT_SEARCHES] = json.encodeToString(clean)
        }
    }

    suspend fun isMotionPhotoBackfillV1Done(): Boolean {
        return context.appSettingsDataStore.data.first()[KEY_MOTION_PHOTO_BACKFILL_V1] ?: false
    }

    suspend fun setMotionPhotoBackfillV1Done() {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_MOTION_PHOTO_BACKFILL_V1] = true
        }
    }
}
