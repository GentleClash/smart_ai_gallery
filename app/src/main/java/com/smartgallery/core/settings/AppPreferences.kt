package com.smartgallery.core.settings

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appSettingsDataStore by preferencesDataStore(name = "smart_gallery_settings")

data class AppSettingsState(
    val autoLockVaultOnMinimize: Boolean = true,
    val defaultGridColumns: Int = 3
)

/**
 * Persistent user settings backed by Jetpack DataStore.
 */
class AppPreferences(private val context: Context) {

    companion object {
        private val KEY_AUTO_LOCK_VAULT = booleanPreferencesKey("auto_lock_vault_on_minimize")
        private val KEY_DEFAULT_COLUMNS = intPreferencesKey("default_grid_columns")
    }

    val settings: Flow<AppSettingsState> = context.appSettingsDataStore.data.map { prefs ->
        AppSettingsState(
            autoLockVaultOnMinimize = prefs[KEY_AUTO_LOCK_VAULT] ?: true,
            defaultGridColumns = (prefs[KEY_DEFAULT_COLUMNS] ?: 3).coerceIn(2, 6)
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
}
