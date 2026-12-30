package com.smartgallery.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartgallery.BuildConfig
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.ui.components.LibraryRowCard
import com.smartgallery.ui.components.PermissionRow
import com.smartgallery.ui.components.TagChip
import com.smartgallery.ui.components.TagColorSwatchRow


private data class SearchableSettingItem(
    val title: String,
    val subtitle: String,
    val section: String,
    val icon: ImageVector,
    val keywords: String,
    val onClick: () -> Unit
)

@Composable
private fun highlightMatchedText(
    text: String,
    query: String
): AnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) return AnnotatedString(text)
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val highlightFg = MaterialTheme.colorScheme.onPrimaryContainer
    return buildAnnotatedString {
        append(text)
        var start = 0
        while (start < text.length) {
            val idx = text.indexOf(q, startIndex = start, ignoreCase = true)
            if (idx < 0) break
            addStyle(
                style = SpanStyle(
                    background = highlightBg,
                    color = highlightFg,
                    fontWeight = FontWeight.SemiBold
                ),
                start = idx,
                end = idx + q.length
            )
            start = idx + q.length
        }
    }
}


@Composable
fun SettingsContent(
    autoLockVaultOnMinimize: Boolean,
    defaultGridColumns: Int,
    themesSummary: String,
    aiModelsSummary: String,
    ignoredAlbumsCount: Int,
    autoCheckUpdates: Boolean,
    isCheckingUpdate: Boolean,
    updateStatusText: String,
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    searchActive: Boolean,
    searchQuery: String,
    liquidGlassEnabled: Boolean,
    defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    onDefaultTagColorChanged: (String) -> Unit = {},
    onOpenTags: () -> Unit = {},
    onAutoLockChanged: (Boolean) -> Unit,
    onDefaultColumnsChanged: (Int) -> Unit,
    onOpenIgnoredAlbums: () -> Unit,
    onAutoCheckUpdatesChanged: (Boolean) -> Unit,
    onCheckForUpdates: () -> Unit,
    onOpenThemes: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenLiquidGlassStudio: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onRequestManageMedia: () -> Unit,
    onOpenStorage: () -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit
) {
    val ignoredSummary = if (ignoredAlbumsCount == 0) {
        "None"
    } else {
        "$ignoredAlbumsCount album${if (ignoredAlbumsCount == 1) "" else "s"} hidden from gallery & AI indexing"
    }
    if (searchActive) {
        val allEntries = remember(
            autoLockVaultOnMinimize,
            themesSummary,
            aiModelsSummary,
            ignoredAlbumsCount,
            autoCheckUpdates,
            updateStatusText,
            liquidGlassEnabled,
            hasAllFiles,
            hasManageMedia,
            defaultGridColumns,
            defaultTagColorKey
        ) {
            listOf(
                SearchableSettingItem(
                    title = if (BuildConfig.IS_DEV_BUILD) "AI models & plugins (DEV)" else "AI models & plugins",
                    subtitle = aiModelsSummary,
                    section = "AI & smart search",
                    icon = Icons.Default.AutoAwesome,
                    keywords = "ai model clip mobileclip plugin download benchmark xnnpack smart search",
                    onClick = onOpenModels
                ),
                SearchableSettingItem(
                    title = "Ignored albums",
                    subtitle = ignoredSummary,
                    section = "Security & privacy",
                    icon = Icons.Default.VisibilityOff,
                    keywords = "ignore hide album folder nomedia exclude smart search index",
                    onClick = onOpenIgnoredAlbums
                ),
                SearchableSettingItem(
                    title = "Auto-lock Vault on minimize",
                    subtitle = "Locks Private Vault immediately when leaving the app",
                    section = "Security",
                    icon = Icons.Default.Lock,
                    keywords = "vault lock minimize security privacy",
                    onClick = { onAutoLockChanged(!autoLockVaultOnMinimize) }
                ),
                SearchableSettingItem(
                    title = "Themes & customizations",
                    subtitle = themesSummary,
                    section = "Appearance",
                    icon = Icons.Default.Palette,
                    keywords = "theme dark light system amoled glass appearance",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Background theme (System / Dark / Light)",
                    subtitle = "Choose app background theme",
                    section = "Themes & customizations",
                    icon = Icons.Default.Palette,
                    keywords = "background dark light system theme mode",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "True dark (AMOLED)",
                    subtitle = "Pure #000000 black backgrounds for OLED screens",
                    section = "Themes & customizations",
                    icon = Icons.Default.Palette,
                    keywords = "true black amoled oled dark",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Liquid Glass",
                    subtitle = if (liquidGlassEnabled) "On" else "Off",
                    section = "Themes & customizations",
                    icon = Icons.Default.Tune,
                    keywords = "liquid glass refraction blur tint",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Customize Liquid Glass",
                    subtitle = "Live studio with pinned preview, tint, blur & nav bar size",
                    section = "Themes & customizations",
                    icon = Icons.Default.Tune,
                    keywords = "studio customize tint opacity blur edge nav bar size spacing",
                    onClick = onOpenLiquidGlassStudio
                ),
                SearchableSettingItem(
                    title = "Glass on viewer bottom bar",
                    subtitle = "Apply Liquid Glass to Share/Edit/Info/Trash/More pill",
                    section = "Themes & customizations",
                    icon = Icons.Default.Tune,
                    keywords = "viewer bottom bar glass share edit info",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Hide bars while scrolling",
                    subtitle = "Slides top and bottom bars away on brisk downward scroll",
                    section = "Themes & customizations",
                    icon = Icons.Default.Tune,
                    keywords = "hide bars scroll auto hide nav top bar",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Detach search button",
                    subtitle = "Separate circular Search button beside the top bar",
                    section = "Themes & customizations",
                    icon = Icons.Default.Search,
                    keywords = "detach search button circle top bar",
                    onClick = onOpenThemes
                ),
                SearchableSettingItem(
                    title = "Default grid columns",
                    subtitle = "Currently $defaultGridColumns columns",
                    section = "Appearance",
                    icon = Icons.Default.PhotoLibrary,
                    keywords = "grid columns layout size",
                    onClick = { onDefaultColumnsChanged(if (defaultGridColumns >= 5) 2 else defaultGridColumns + 1) }
                ),
                SearchableSettingItem(
                    title = "Default tag color",
                    subtitle = "Currently ${TagColorPalette.swatchLabel(defaultTagColorKey)}",
                    section = "Tag appearance",
                    icon = Icons.AutoMirrored.Filled.Label,
                    keywords = "tag color badge palette appearance default swatch",
                    onClick = onOpenTags
                ),
                SearchableSettingItem(
                    title = "Customize individual tag colors",
                    subtitle = "Set custom colors or rename tags in Library → Tags",
                    section = "Tag appearance",
                    icon = Icons.Default.Palette,
                    keywords = "tag color individual customize palette label",
                    onClick = onOpenTags
                ),
                SearchableSettingItem(
                    title = "Storage & cache",
                    subtitle = "See app storage, Private Vault, Trash, and clear cache",
                    section = "Storage",
                    icon = Icons.Default.Storage,
                    keywords = "storage cache clear trash vault space",
                    onClick = onOpenStorage
                ),
                SearchableSettingItem(
                    title = "Export settings (JSON)",
                    subtitle = "Save theme, layout, ignored albums, and update preferences",
                    section = "Backup",
                    icon = Icons.Default.FileUpload,
                    keywords = "export backup save json settings",
                    onClick = onExportSettings
                ),
                SearchableSettingItem(
                    title = "Import settings (JSON)",
                    subtitle = "Restore preferences from a saved JSON file",
                    section = "Backup",
                    icon = Icons.Default.FileDownload,
                    keywords = "import restore load json settings",
                    onClick = onImportSettings
                ),
                SearchableSettingItem(
                    title = "Check for updates automatically",
                    subtitle = if (autoCheckUpdates) "On • Checks GitHub on launch (silent offline)" else "Off",
                    section = "Updates",
                    icon = Icons.Default.SystemUpdate,
                    keywords = "update auto check github release version",
                    onClick = { onAutoCheckUpdatesChanged(!autoCheckUpdates) }
                ),
                SearchableSettingItem(
                    title = "Check for updates",
                    subtitle = updateStatusText,
                    section = "Updates",
                    icon = Icons.Default.SystemUpdate,
                    keywords = "update check latest release download github version",
                    onClick = onCheckForUpdates
                ),
                SearchableSettingItem(
                    title = "All files access",
                    subtitle = if (hasAllFiles) "Allowed" else "Required for real Trash, Vault, Move & Rename",
                    section = "Permissions",
                    icon = Icons.Default.Security,
                    keywords = "permission all files storage access",
                    onClick = onRequestAllFiles
                ),
                SearchableSettingItem(
                    title = "Manage media",
                    subtitle = if (hasManageMedia) "Allowed" else "Skip extra system delete confirmation prompts",
                    section = "Permissions",
                    icon = Icons.Default.Security,
                    keywords = "permission manage media delete",
                    onClick = onRequestManageMedia
                )
            )
        }
        val q = searchQuery.trim()
        val matches = remember(allEntries, q) {
            if (q.isEmpty()) emptyList()
            else allEntries.filter {
                it.title.contains(q, ignoreCase = true) ||
                    it.subtitle.contains(q, ignoreCase = true) ||
                    it.section.contains(q, ignoreCase = true) ||
                    it.keywords.contains(q, ignoreCase = true)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (matches.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "No results",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (q.isEmpty()) "Type a setting name to search." else "No settings match \"$q\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                matches.forEach { item ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = item.onClick)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = highlightMatchedText(item.title, q),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = highlightMatchedText("${item.section} • ${item.subtitle}", q),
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
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "AI & smart search",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        LibraryRowCard(
            icon = Icons.Default.AutoAwesome,
            title = if (BuildConfig.IS_DEV_BUILD) "AI models & plugins (DEV)" else "AI models & plugins",
            subtitle = aiModelsSummary,
            onClick = onOpenModels
        )

        Text(
            text = "Security & privacy",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "Auto-lock Vault on minimize",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Locks Private Vault immediately whenever you leave or switch apps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoLockVaultOnMinimize,
                    onCheckedChange = onAutoLockChanged
                )
            }
        }
        LibraryRowCard(
            icon = Icons.Default.VisibilityOff,
            title = "Ignored albums",
            subtitle = ignoredSummary,
            onClick = onOpenIgnoredAlbums
        )

        Text(
            text = "Appearance",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        LibraryRowCard(
            icon = Icons.Default.Palette,
            title = "Themes & customizations",
            subtitle = themesSummary,
            onClick = onOpenThemes
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Default grid columns",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2, 3, 4, 5).forEach { cols ->
                        FilterChip(
                            selected = defaultGridColumns == cols,
                            onClick = { onDefaultColumnsChanged(cols) },
                            label = { Text("$cols") }
                        )
                    }
                }
            }
        }

        Text(
            text = "Tag appearance",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Default tag color",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = TagColorPalette.swatchLabel(defaultTagColorKey),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TagChip(
                        tagName = "sample",
                        perTagColors = emptyMap(),
                        defaultColorKey = defaultTagColorKey
                    )
                }
                TagColorSwatchRow(
                    selectedKey = defaultTagColorKey,
                    onSelectKey = onDefaultTagColorChanged
                )
            }
        }
        LibraryRowCard(
            icon = Icons.AutoMirrored.Filled.Label,
            title = "Customize individual tag colors",
            subtitle = "Open Library → Tags to override colors for specific tags",
            onClick = onOpenTags
        )

        Text(
            text = "Storage",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        LibraryRowCard(
            icon = Icons.Default.Storage,
            title = "Storage & cache",
            subtitle = "See app storage and clear cache",
            onClick = onOpenStorage
        )

        Text(
            text = "Backup",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        LibraryRowCard(
            icon = Icons.Default.FileUpload,
            title = "Export settings (JSON)",
            subtitle = "Save theme, layout, ignored albums, and update preferences",
            onClick = onExportSettings
        )
        LibraryRowCard(
            icon = Icons.Default.FileDownload,
            title = "Import settings (JSON)",
            subtitle = "Restore preferences from a saved JSON file",
            onClick = onImportSettings
        )

        Text(
            text = "Updates",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Check for updates automatically",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Checks GitHub releases on launch (ignores dev builds and stays silent offline).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoCheckUpdates,
                        onCheckedChange = onAutoCheckUpdatesChanged
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "App version",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = updateStatusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        enabled = !isCheckingUpdate,
                        onClick = onCheckForUpdates
                    ) {
                        if (isCheckingUpdate) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Check for updates")
                        }
                    }
                }
            }
        }

        Text(
            text = "Permissions",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PermissionRow(
                    title = "All files access",
                    subtitle = "Required for real Trash, Vault, Move & Rename",
                    granted = hasAllFiles,
                    onAllow = onRequestAllFiles
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    PermissionRow(
                        title = "Manage media",
                        subtitle = "Skip extra system delete confirmation prompts",
                        granted = hasManageMedia,
                        onAllow = onRequestManageMedia
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }
}
