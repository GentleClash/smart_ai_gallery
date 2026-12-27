package com.smartgallery.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import com.smartgallery.ui.components.AlbumPickerSheet
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.smartgallery.core.intent.LaunchIntentMode
import com.smartgallery.core.intent.SystemIntentHandler
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.settings.AppThemeMode
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.UiChromeElement
import com.smartgallery.core.settings.UiSurfaceConfig
import com.smartgallery.core.storage.StorageBucket
import com.smartgallery.core.storage.StorageBucketAction
import com.smartgallery.core.storage.StorageProfileSummary
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.core.update.AppUpdateCheckResult
import com.smartgallery.core.update.AppUpdateChecker
import com.smartgallery.core.update.AppUpdateInfo
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import com.smartgallery.ui.GalleryTab
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.LibrarySection
import com.smartgallery.ui.ViewerSource
import com.smartgallery.ui.components.BarActionSpec
import com.smartgallery.ui.components.LiquidGlassActionBarPill
import com.smartgallery.ui.components.LiquidGlassBottomNavPill
import com.smartgallery.ui.components.LiquidGlassContainer
import com.smartgallery.ui.components.LiquidGlassStudioDialog
import com.smartgallery.ui.components.LiquidGlassTopBarPill
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.components.RecentSearchChipsStrip
import com.smartgallery.ui.components.buildAlbumSelectionActions
import com.smartgallery.ui.components.buildMediaSelectionActions
import com.smartgallery.ui.components.resolveEffectiveGlassQuality
import com.smartgallery.ui.theme.AppMotion
import com.smartgallery.ui.theme.SmartAIGalleryTheme
import com.smartgallery.ui.viewer.DeepZoomMediaViewer
import com.smartgallery.ui.viewer.ExternalMediaViewerScreen
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.smartgallery.BuildConfig
import com.smartgallery.ui.components.LibraryRowCard
import com.smartgallery.ui.components.PermissionRow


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
            defaultGridColumns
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
