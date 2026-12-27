package com.smartgallery.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.BuildConfig
import com.smartgallery.core.ai.AiPluginRegistry
import com.smartgallery.core.storage.StorageConstants
import com.smartgallery.core.update.AppUpdateInfo
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.ui.components.AlbumPickerSheet
import com.smartgallery.ui.components.ConfirmActionDialog
import com.smartgallery.ui.components.GalleryDialogState

/**
 * Centralized host for plain Material 3 dialogs and album picker sheets.
 * Plain title + body + Cancel + Confirm prompts flow through [ConfirmActionDialog];
 * text-input dialogs, list dialogs, and [AlbumPickerSheet] stay dedicated.
 */
@Composable
fun GalleryDialogHost(
    uiState: GalleryUiState,
    folders: List<FolderSummary>,
    dialogState: GalleryDialogState?,
    onDismissDialog: () -> Unit,
    showBatchMoveSheet: Boolean,
    onDismissBatchMoveSheet: () -> Unit,
    showBatchCopySheet: Boolean,
    onDismissBatchCopySheet: () -> Unit,
    showAlbumMoveSheet: Boolean,
    onDismissAlbumMoveSheet: () -> Unit,
    showAlbumCopySheet: Boolean,
    onDismissAlbumCopySheet: () -> Unit,
    showAlbumRenameDialog: Boolean,
    albumRenameInput: String,
    onAlbumRenameInputChange: (String) -> Unit,
    onDismissAlbumRenameDialog: () -> Unit,
    showIgnoredAlbumsDialog: Boolean,
    onDismissIgnoredAlbumsDialog: () -> Unit,
    availableUpdateInfo: AppUpdateInfo?,
    onDismissUpdateInfo: () -> Unit,
    showSmartSearchPromo: Boolean,
    onCheckOutSmartSearch: () -> Unit,
    onDismissSmartSearchPromo: () -> Unit,
    viewModel: GalleryViewModel
) {
    val context = LocalContext.current

    if (showBatchMoveSheet) {
        val realDestinations = folders.map { it.folderName }
            .filter { it != uiState.selectedFolder && it != StorageConstants.VAULT_FOLDER_NAME }
        val count = uiState.selectedHashes.size
        AlbumPickerSheet(
            title = "Move $count item${if (count == 1) "" else "s"} to album",
            destinations = realDestinations,
            onSelectAlbum = { folder ->
                onDismissBatchMoveSheet()
                viewModel.moveSelectedToFolder(folder)
            },
            onDismiss = onDismissBatchMoveSheet
        )
    }

    if (showBatchCopySheet) {
        val realDestinations = folders.map { it.folderName }
            .filter { it != StorageConstants.VAULT_FOLDER_NAME }
        val count = uiState.selectedHashes.size
        AlbumPickerSheet(
            title = "Copy $count item${if (count == 1) "" else "s"} to album",
            destinations = realDestinations,
            onSelectAlbum = { folder ->
                onDismissBatchCopySheet()
                viewModel.copySelectedToFolder(folder)
            },
            onDismiss = onDismissBatchCopySheet
        )
    }

    when (dialogState) {
        is GalleryDialogState.ConfirmBatchMoveToVault -> {
            val count = dialogState.count
            ConfirmActionDialog(
                title = "Move to Private Vault?",
                body = "Move $count selected item${if (count == 1) "" else "s"} to Private Vault? They will be hidden from the gallery and other apps until restored.",
                confirmLabel = "Move to Vault",
                onConfirm = {
                    onDismissDialog()
                    viewModel.moveSelectedToVault()
                },
                onDismiss = onDismissDialog
            )
        }

        is GalleryDialogState.ConfirmBatchMoveToTrash -> {
            val count = dialogState.count
            ConfirmActionDialog(
                title = "Move to Trash?",
                body = "Move $count selected item${if (count == 1) "" else "s"} to Trash? You can restore within 30 days from Library → Trash.",
                confirmLabel = "Move to Trash",
                onConfirm = {
                    onDismissDialog()
                    viewModel.moveSelectedToTrash()
                },
                onDismiss = onDismissDialog
            )
        }

        is GalleryDialogState.ConfirmBatchDeleteTrash -> {
            val count = dialogState.count
            ConfirmActionDialog(
                title = "Delete permanently?",
                body = "This permanently deletes $count item${if (count == 1) "" else "s"}. This can't be undone.",
                confirmLabel = "Delete",
                onConfirm = {
                    onDismissDialog()
                    viewModel.purgeSelectedFromTrash()
                },
                onDismiss = onDismissDialog
            )
        }

        is GalleryDialogState.ConfirmDeselectAll -> {
            val count = dialogState.count
            ConfirmActionDialog(
                title = "Deselect all?",
                body = "This will deselect $count selected item${if (count == 1) "" else "s"}.",
                confirmLabel = "Deselect",
                onConfirm = {
                    onDismissDialog()
                    viewModel.clearSelection()
                },
                onDismiss = onDismissDialog
            )
        }

        is GalleryDialogState.ConfirmAlbumTrash -> {
            ConfirmActionDialog(
                title = "Move album items to Trash?",
                body = "Move ${dialogState.mediaTotal} item${if (dialogState.mediaTotal == 1) "" else "s"} from " +
                    "${dialogState.folderCount} selected album${if (dialogState.folderCount == 1) "" else "s"} to Trash? " +
                    "You can restore them within 30 days from Library → Trash.",
                confirmLabel = "Move to Trash",
                onConfirm = {
                    onDismissDialog()
                    viewModel.trashSelectedAlbums()
                },
                onDismiss = onDismissDialog
            )
        }

        is GalleryDialogState.ConfirmAlbumIgnore -> {
            ConfirmActionDialog(
                icon = Icons.Default.VisibilityOff,
                title = "Ignore ${dialogState.label}?",
                body = "Ignored albums are hidden from Photos, Albums, Search, and skipped during Smart Search indexing. " +
                    "Your files are not deleted or modified. You can restore them anytime from Settings → Ignored albums.",
                confirmLabel = "Ignore",
                onConfirm = {
                    onDismissDialog()
                    viewModel.ignoreSelectedAlbums()
                },
                onDismiss = onDismissDialog
            )
        }

        null -> Unit
    }

    if (showAlbumRenameDialog && uiState.selectedFolders.size == 1) {
        AlertDialog(
            onDismissRequest = onDismissAlbumRenameDialog,
            title = { Text("Rename album") },
            text = {
                OutlinedTextField(
                    value = albumRenameInput,
                    onValueChange = onAlbumRenameInputChange,
                    label = { Text("Album name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = albumRenameInput.isNotBlank(),
                    onClick = {
                        val name = albumRenameInput.trim()
                        onDismissAlbumRenameDialog()
                        viewModel.renameSelectedAlbum(name)
                    }
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissAlbumRenameDialog) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAlbumMoveSheet && uiState.selectedFolders.isNotEmpty()) {
        val realDestinations = folders.map { it.folderName }
            .filter { it !in uiState.selectedFolders && it != StorageConstants.VAULT_FOLDER_NAME }
        val albumCount = uiState.selectedFolders.size
        AlbumPickerSheet(
            title = "Move items from $albumCount album${if (albumCount == 1) "" else "s"} to",
            destinations = realDestinations,
            onSelectAlbum = { folder ->
                onDismissAlbumMoveSheet()
                viewModel.moveSelectedAlbumsToFolder(folder)
            },
            onDismiss = onDismissAlbumMoveSheet
        )
    }

    if (showAlbumCopySheet && uiState.selectedFolders.isNotEmpty()) {
        val realDestinations = folders.map { it.folderName }
            .filter { it != StorageConstants.VAULT_FOLDER_NAME }
        val albumCount = uiState.selectedFolders.size
        AlbumPickerSheet(
            title = "Copy items from $albumCount album${if (albumCount == 1) "" else "s"} to",
            destinations = realDestinations,
            onSelectAlbum = { folder ->
                onDismissAlbumCopySheet()
                viewModel.copySelectedAlbumsToFolder(folder)
            },
            onDismiss = onDismissAlbumCopySheet
        )
    }

    if (showIgnoredAlbumsDialog) {
        val sortedIgnored = remember(uiState.ignoredFolders) {
            uiState.ignoredFolders.sortedWith(String.CASE_INSENSITIVE_ORDER)
        }
        AlertDialog(
            onDismissRequest = onDismissIgnoredAlbumsDialog,
            title = { Text("Ignored albums") },
            text = {
                if (sortedIgnored.isEmpty()) {
                    Text(
                        text = "No ignored albums. Long-press an album in the Albums tab and tap Ignore to hide it and skip it during Smart Search indexing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        sortedIgnored.forEach { folderName ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = folderName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                TextButton(onClick = { viewModel.unignoreFolder(folderName) }) {
                                    Text("Restore")
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissIgnoredAlbumsDialog) {
                    Text("Done")
                }
            },
            dismissButton = if (sortedIgnored.size > 1) {
                {
                    TextButton(onClick = { viewModel.clearIgnoredFolders() }) {
                        Text("Restore all")
                    }
                }
            } else {
                null
            }
        )
    }

    availableUpdateInfo?.let { info ->
        AlertDialog(
            onDismissRequest = onDismissUpdateInfo,
            icon = { Icon(Icons.Default.SystemUpdate, contentDescription = null) },
            title = { Text("Update available (${info.latestTag})") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "You have v${BuildConfig.VERSION_NAME}. ${info.releaseName} is available on GitHub.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (info.releaseNotes.isNotBlank()) {
                        Text(
                            text = info.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val url = info.apkDownloadUrl ?: info.releaseUrl
                        onDismissUpdateInfo()
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }.onFailure {
                            viewModel.showStatusMessage("Could not open browser")
                        }
                    }
                ) {
                    Text("Download")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissUpdateInfo) {
                    Text("Later")
                }
            }
        )
    }

    if (showSmartSearchPromo) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
            title = { Text("New: Smart Search is available") },
            text = {
                Text(
                    "Find photos offline by typing what's in them (like \"sunset\", \"receipt\", or \"car\"). " +
                        "Download an optional on-device AI model in Settings whenever you're ready."
                )
            },
            confirmButton = {
                Button(onClick = onCheckOutSmartSearch) {
                    Text("Check it out")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSmartSearchPromo) {
                    Text("Ignore")
                }
            }
        )
    }
}
