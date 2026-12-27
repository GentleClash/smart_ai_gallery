package com.smartgallery.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Single source of truth for an action button displayed inside selection or album action bars.
 *
 * Both Material 3 and Liquid Glass bars (plus the Settings live preview) render directly from
 * this list so adding, removing, renaming, or reordering an action only needs one edit.
 */
data class BarActionSpec(
    val id: String,
    val icon: ImageVector,
    val label: String,
    val selected: Boolean = false,
    val enabled: Boolean = true,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * Canonical action list for selected photos/videos across Material 3, Liquid Glass,
 * and the Liquid Glass Studio preview.
 */
fun buildMediaSelectionActions(
    inTrash: Boolean,
    inVault: Boolean,
    allFavorited: Boolean,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onVaultToggle: () -> Unit,
    onTrashOrDelete: () -> Unit,
    onRestoreTrash: () -> Unit
): List<BarActionSpec> = if (inTrash) {
    listOf(
        BarActionSpec(
            id = "restore",
            icon = Icons.Default.RestoreFromTrash,
            label = "Restore",
            onClick = onRestoreTrash
        ),
        BarActionSpec(
            id = "delete_permanent",
            icon = Icons.Default.DeleteForever,
            label = "Delete",
            isDestructive = true,
            onClick = onTrashOrDelete
        )
    )
} else {
    buildList {
        add(
            BarActionSpec(
                id = "share",
                icon = Icons.Default.Share,
                label = "Share",
                onClick = onShare
            )
        )
        add(
            BarActionSpec(
                id = "favorite",
                icon = if (allFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = if (allFavorited) "Unfav" else "Fav",
                selected = allFavorited,
                onClick = onToggleFavorite
            )
        )
        if (!inVault) {
            add(
                BarActionSpec(
                    id = "copy",
                    icon = Icons.Default.ContentCopy,
                    label = "Copy",
                    onClick = onCopy
                )
            )
            add(
                BarActionSpec(
                    id = "move",
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = "Move",
                    onClick = onMove
                )
            )
        }
        add(
            BarActionSpec(
                id = "vault",
                icon = if (inVault) Icons.Default.LockOpen else Icons.Default.Lock,
                label = if (inVault) "Unhide" else "Vault",
                onClick = onVaultToggle
            )
        )
        add(
            BarActionSpec(
                id = "trash",
                icon = Icons.Default.DeleteOutline,
                label = "Trash",
                isDestructive = true,
                onClick = onTrashOrDelete
            )
        )
    }
}

/**
 * Canonical action list for whole-album selection across Material 3, Liquid Glass,
 * and the Liquid Glass Studio preview.
 */
fun buildAlbumSelectionActions(
    canRename: Boolean,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onIgnore: () -> Unit,
    onDelete: () -> Unit
): List<BarActionSpec> = listOf(
    BarActionSpec(
        id = "rename",
        icon = Icons.Default.DriveFileRenameOutline,
        label = "Rename",
        enabled = canRename,
        onClick = onRename
    ),
    BarActionSpec(
        id = "copy",
        icon = Icons.Default.ContentCopy,
        label = "Copy",
        onClick = onCopy
    ),
    BarActionSpec(
        id = "move",
        icon = Icons.AutoMirrored.Filled.DriveFileMove,
        label = "Move",
        onClick = onMove
    ),
    BarActionSpec(
        id = "ignore",
        icon = androidx.compose.material.icons.Icons.Default.VisibilityOff,
        label = "Ignore",
        onClick = onIgnore
    ),
    BarActionSpec(
        id = "delete",
        icon = Icons.Default.DeleteOutline,
        label = "Delete",
        isDestructive = true,
        onClick = onDelete
    )
)
