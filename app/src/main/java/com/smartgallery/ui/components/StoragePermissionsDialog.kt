package com.smartgallery.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

@Composable
fun StoragePermissionsDialog(
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onRequestAllFiles: () -> Unit,
    onRequestManageMedia: () -> Unit,
    onDismiss: () -> Unit
) {
    val allGranted = hasAllFiles && (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || hasManageMedia)
    AlertDialog(
        onDismissRequest = { if (allGranted) onDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = allGranted,
            dismissOnClickOutside = allGranted
        ),
        title = { Text("Allow file management") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "These permissions are required so deleting, moving, renaming, and hiding photos work reliably on your device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PermissionRow(
                    title = "All files access",
                    subtitle = "Move, rename, trash, and lock files",
                    granted = hasAllFiles,
                    onAllow = onRequestAllFiles
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    PermissionRow(
                        title = "Manage media",
                        subtitle = "Avoid repeated delete confirmations",
                        granted = hasManageMedia,
                        onAllow = onRequestManageMedia
                    )
                }
            }
        },
        confirmButton = {
            if (allGranted) {
                Button(onClick = onDismiss) {
                    Text("Done")
                }
            }
        }
    )
}

