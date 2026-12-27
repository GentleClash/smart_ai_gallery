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

@Composable
fun StorageProfilingContent(
    summary: StorageProfileSummary,
    trashItemsCount: Int,
    onRefresh: () -> Unit,
    onClearBucket: (StorageBucket) -> Unit,
    onClearAllCaches: () -> Unit,
    onEmptyTrash: () -> Unit,
    onUnlockVault: () -> Unit,
    onDeleteModels: () -> Unit
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }
    var confirmDeleteModels by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Overview header + segmented storage bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = StorageProfiler.formatBytes(summary.totalBytes),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "App storage • ${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)} cache can be cleared",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (summary.isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = onRefresh) {
                            Icon(Icons.Default.Refresh, contentDescription = "Rescan storage")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Segmented horizontal usage bar (excludes locked Vault)
                val nonZeroTotal = summary.totalBytes.coerceAtLeast(1L).toFloat()
                val activeSegments = summary.buckets.filter { !it.isLocked && it.bytes > 0L }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    activeSegments.forEach { bucket ->
                        val weight = (bucket.bytes.toFloat() / nonZeroTotal).coerceAtLeast(0.02f)
                        Box(
                            modifier = Modifier
                                .weight(weight)
                                .fillMaxHeight()
                                .background(Color(bucket.colorArgb))
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                FilledTonalButton(
                    onClick = onClearAllCaches,
                    enabled = summary.reclaimableCacheBytes > 0L && !summary.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (summary.reclaimableCacheBytes > 0L) {
                            "Clear cache (${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)})"
                        } else {
                            "No cache to clear"
                        }
                    )
                }
            }
        }

        // Individual category rows with one-tap actions
        summary.buckets.forEach { bucket ->
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color(bucket.colorArgb))
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bucket.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val countLabel = if (bucket.isLocked) {
                            ""
                        } else {
                            bucket.itemCount?.let { "$it file${if (it == 1) "" else "s"} • " } ?: ""
                        }
                        Text(
                            text = "$countLabel${bucket.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (bucket.isLocked) "Locked" else StorageProfiler.formatBytes(bucket.bytes),
                            style = MaterialTheme.typography.titleSmall,
                            color = if (bucket.isLocked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        )
                        when (bucket.action) {
                            StorageBucketAction.CLEAR_CACHE -> {
                                if (bucket.bytes > 0L) {
                                    TextButton(
                                        onClick = { onClearBucket(bucket) },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                            StorageBucketAction.EMPTY_TRASH -> {
                                if (bucket.bytes > 0L || trashItemsCount > 0) {
                                    TextButton(
                                        onClick = { confirmEmptyTrash = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Empty", color = MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            StorageBucketAction.UNLOCK_VAULT -> {
                                TextButton(
                                    onClick = onUnlockVault,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Unlock", color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            StorageBucketAction.DELETE_MODELS -> {
                                if (bucket.bytes > 0L) {
                                    TextButton(
                                        onClick = { confirmDeleteModels = true },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                    ) {
                                        Text("Delete", color = MaterialTheme.colorScheme.tertiary)
                                    }
                                }
                            }
                            StorageBucketAction.INFO_ONLY -> Unit
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    if (confirmEmptyTrash) {
        AlertDialog(
            onDismissRequest = { confirmEmptyTrash = false },
            title = { Text("Empty Trash permanently?") },
            text = { Text("This deletes all trashed items permanently and can't be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmEmptyTrash = false
                        onEmptyTrash()
                    }
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmEmptyTrash = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmDeleteModels) {
        AlertDialog(
            onDismissRequest = { confirmDeleteModels = false },
            title = { Text("Delete AI models & partial files?") },
            text = {
                Text("This removes all downloaded or partial AI model files and clears their cached search embeddings. Your photos and albums are not affected.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteModels = false
                        onDeleteModels()
                    }
                ) {
                    Text("Delete models")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteModels = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
