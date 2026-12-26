package com.smartgallery.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.appSettingsDataStore by preferencesDataStore(name = "smart_gallery_settings")

enum class LiquidGlassQuality(val label: String) {
    REDUCED("Reduced"),
    BALANCED("Balanced"),
    HIGH("High")
}

data class AppSettingsState(
    val autoLockVaultOnMinimize: Boolean = true,
    val defaultGridColumns: Int = 3,
    val liquidGlassEnabled: Boolean = true,
    val liquidGlassQuality: LiquidGlassQuality = LiquidGlassQuality.BALANCED
)

/**
 * Persistent user settings backed by Jetpack DataStore.
 */
class AppPreferences(private val context: Context) {

    companion object {
        private val KEY_AUTO_LOCK_VAULT = booleanPreferencesKey("auto_lock_vault_on_minimize")
        private val KEY_DEFAULT_COLUMNS = intPreferencesKey("default_grid_columns")
        private val KEY_LIQUID_GLASS_ENABLED = booleanPreferencesKey("liquid_glass_enabled")
        private val KEY_LIQUID_GLASS_QUALITY = stringPreferencesKey("liquid_glass_quality")
        private val KEY_MOTION_PHOTO_BACKFILL_V1 = booleanPreferencesKey("motion_photo_backfill_v1")
    }

    val settings: Flow<AppSettingsState> = context.appSettingsDataStore.data.map { prefs ->
        val rawQuality = prefs[KEY_LIQUID_GLASS_QUALITY]
        val parsedQuality = LiquidGlassQuality.entries.firstOrNull { it.name == rawQuality }
            ?: LiquidGlassQuality.BALANCED
        AppSettingsState(
            autoLockVaultOnMinimize = prefs[KEY_AUTO_LOCK_VAULT] ?: true,
            defaultGridColumns = (prefs[KEY_DEFAULT_COLUMNS] ?: 3).coerceIn(2, 6),
            liquidGlassEnabled = prefs[KEY_LIQUID_GLASS_ENABLED] ?: true,
            liquidGlassQuality = parsedQuality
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

    suspend fun setLiquidGlassEnabled(enabled: Boolean) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_LIQUID_GLASS_ENABLED] = enabled
        }
    }

    suspend fun setLiquidGlassQuality(quality: LiquidGlassQuality) {
        context.appSettingsDataStore.edit { prefs ->
            prefs[KEY_LIQUID_GLASS_QUALITY] = quality.name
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
