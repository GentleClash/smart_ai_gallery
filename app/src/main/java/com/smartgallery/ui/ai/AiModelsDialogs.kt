package com.smartgallery.ui.ai

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.smartgallery.BuildConfig
import com.smartgallery.core.ai.OcrModelConfig
import com.smartgallery.core.ai.PluginVariant
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.ui.components.AlbumPickerSheet

@Composable
internal fun AiModelsDialogs(
    diskBytes: Long,
    postDownloadChoice: PluginVariant?,
    manualHeatWarning: PluginVariant?,
    manualHeatWarningAll: Boolean = false,
    pendingSwitchVariant: PluginVariant?,
    confirmUninstallVariant: PluginVariant?,
    showTestAlbumPicker: Boolean,
    availableFolders: List<String>,
    onDismissPostDownload: () -> Unit,
    onChooseIdleScheduling: (PluginVariant) -> Unit,
    onChooseManualFromPostDownload: (PluginVariant) -> Unit,
    onDismissHeatWarning: () -> Unit,
    onConfirmManualIndexing: (PluginVariant?) -> Unit,
    onDismissSwitchVariant: () -> Unit,
    onConfirmSwitchVariant: (PluginVariant) -> Unit,
    onDismissUninstall: () -> Unit,
    onConfirmUninstall: (PluginVariant) -> Unit,
    onSelectTestAlbum: (String) -> Unit,
    onDismissTestAlbumPicker: () -> Unit
) {
    // Post-download indexing choice dialog (both Stable & Dev)
    postDownloadChoice?.let { variant ->
        AlertDialog(
            onDismissRequest = onDismissPostDownload,
            title = { Text("${variant.variantLabel} ready") },
            text = {
                Text(
                    "Choose when to index your photos for offline search:\n\n" +
                        "• Idle & charging (recommended): runs automatically while charging, idle, battery above 60%, and under 38°C.\n" +
                        "• Index now: starts immediately (phone may warm up or pause at 41°C)."
                )
            },
            confirmButton = {
                Button(onClick = { onChooseIdleScheduling(variant) }) {
                    Text("Idle & charging")
                }
            },
            dismissButton = {
                TextButton(onClick = { onChooseManualFromPostDownload(variant) }) {
                    Text("Index now")
                }
            }
        )
    }

    // Manual "Index now" heat warning dialog (single variant or all installed plugins)
    if (manualHeatWarning != null || manualHeatWarningAll) {
        AlertDialog(
            onDismissRequest = onDismissHeatWarning,
            icon = { Icon(Icons.Default.Thermostat, contentDescription = null) },
            title = { Text("Index photos now?") },
            text = {
                Text(
                    "Running photo indexing right now may warm up your phone and use extra battery. " +
                        "If battery temperature reaches 41°C, indexing will pause automatically and save progress."
                )
            },
            confirmButton = {
                Button(onClick = { onConfirmManualIndexing(manualHeatWarning) }) {
                    Text("Start indexing")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissHeatWarning) {
                    Text("Cancel")
                }
            }
        )
    }

    // Switch variant warning (S0 <-> S2 incompatible vector spaces)
    pendingSwitchVariant?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissSwitchVariant,
            title = { Text("Switch to ${target.variantLabel}?") },
            text = {
                Text(
                    "Only one MobileCLIP2 variant can be active at a time because S0 and S2 embeddings are incompatible. " +
                        "Switching removes the previous variant (${StorageProfiler.formatBytes(diskBytes)}) and clears its cached embeddings so your library can be re-indexed."
                )
            },
            confirmButton = {
                Button(onClick = { onConfirmSwitchVariant(target) }) {
                    Text("Switch & download")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSwitchVariant) {
                    Text("Cancel")
                }
            }
        )
    }

    // Uninstall confirmation dialog
    confirmUninstallVariant?.let { variant ->
        val dataLabel = if (variant.config is OcrModelConfig) "extracted text index" else "cached embeddings"
        AlertDialog(
            onDismissRequest = onDismissUninstall,
            title = { Text("Uninstall ${variant.variantLabel}?") },
            text = {
                Text(
                    "This deletes the downloaded model files (${StorageProfiler.formatBytes(diskBytes)}) and removes its $dataLabel."
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { onConfirmUninstall(variant) }
                ) {
                    Text("Uninstall")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissUninstall) {
                    Text("Cancel")
                }
            }
        )
    }

    if (BuildConfig.IS_DEV_BUILD && showTestAlbumPicker) {
        AlbumPickerSheet(
            title = "Choose test album",
            destinations = availableFolders,
            onSelectAlbum = onSelectTestAlbum,
            onDismiss = onDismissTestAlbumPicker,
            allowCreate = false
        )
    }
}
