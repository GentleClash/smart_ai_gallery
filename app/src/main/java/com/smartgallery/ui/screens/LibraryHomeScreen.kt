package com.smartgallery.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smartgallery.ui.components.LibraryRowCard

@Composable
fun LibraryHomeContent(
    trashedCount: Int,
    vaultCount: Int?,
    tagCount: Int = 0,
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onOpenTags: () -> Unit = {},
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenSettings: () -> Unit,
    hasSmartSearchReady: Boolean,
    onOpenSmartSearch: () -> Unit,
    onRequestPermissions: () -> Unit,
    topContentPadding: androidx.compose.ui.unit.Dp = 8.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 8.dp
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LibraryRowCard(
            icon = Icons.Default.Label,
            title = "Tags",
            subtitle = if (tagCount > 0) "$tagCount tag${if (tagCount == 1) "" else "s"} across your library" else "Group photos with custom #tags",
            onClick = onOpenTags
        )
        LibraryRowCard(
            icon = Icons.Default.Lock,
            title = "Private Vault",
            subtitle = if (vaultCount != null) "$vaultCount hidden item${if (vaultCount == 1) "" else "s"}" else "Protected by biometrics or PIN • Auto-locks",
            onClick = onOpenVault
        )
        LibraryRowCard(
            icon = Icons.Default.DeleteOutline,
            title = "Trash",
            subtitle = if (trashedCount > 0) "$trashedCount item${if (trashedCount == 1) "" else "s"} • Deleted after 30 days" else "Empty",
            onClick = onOpenTrash
        )
        LibraryRowCard(
            icon = Icons.Default.Storage,
            title = "Storage & cache",
            subtitle = "View and clear temporary files and trash",
            onClick = onOpenStorage
        )
        LibraryRowCard(
            icon = Icons.Default.Settings,
            title = "Settings",
            subtitle = "Security, themes, backup, and permissions",
            onClick = onOpenSettings
        )
        LibraryRowCard(
            icon = Icons.Default.AutoAwesome,
            title = "Smart search",
            subtitle = if (hasSmartSearchReady) {
                "Search your photos offline by description"
            } else {
                "Optional offline AI search • Tap to set up"
            },
            onClick = onOpenSmartSearch
        )
        LibraryRowCard(
            icon = Icons.Default.Person,
            title = "People",
            subtitle = "On-device face grouping • Planned for a future update",
            enabled = false,
            onClick = {}
        )

        if (!hasAllFiles || !hasManageMedia) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onRequestPermissions)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Finish storage setup",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Grant file permissions so Trash & Vault actually move files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
