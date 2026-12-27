package com.smartgallery.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Plain Material 3 confirmation dialog states (title + body + Cancel + Confirm).
 * Text-input dialogs, list dialogs, and [AlbumPickerSheet] stay separate.
 */
sealed interface GalleryDialogState {
    data class ConfirmBatchMoveToVault(val count: Int) : GalleryDialogState
    data class ConfirmBatchMoveToTrash(val count: Int) : GalleryDialogState
    data class ConfirmBatchDeleteTrash(val count: Int) : GalleryDialogState
    data class ConfirmDeselectAll(val count: Int) : GalleryDialogState
    data class ConfirmAlbumTrash(val folderCount: Int, val mediaTotal: Int) : GalleryDialogState
    data class ConfirmAlbumIgnore(val label: String) : GalleryDialogState
}

/**
 * Reusable plain Material 3 confirmation dialog (never uses Liquid Glass).
 */
@Composable
fun ConfirmActionDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = "Cancel",
    icon: ImageVector? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { vec -> { Icon(vec, contentDescription = null) } },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(dismissLabel)
            }
        }
    )
}
