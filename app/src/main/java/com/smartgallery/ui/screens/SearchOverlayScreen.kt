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
import androidx.compose.runtime.derivedStateOf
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
import com.smartgallery.ui.components.MaterialActionBar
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchOverlayScreen(
    query: String,
    placeholder: String,
    isAlbumNameSearch: Boolean,
    showRecentChips: Boolean,
    recentSearches: List<String>,
    matchedFolders: List<FolderSummary>,
    matchedMedia: List<MediaFileEntity>,
    gridColumns: Int,
    selectedHashes: Set<String> = emptySet(),
    selectedFolders: Set<String> = emptySet(),
    mediaSelectionActions: List<BarActionSpec> = emptyList(),
    albumSelectionActions: List<BarActionSpec> = emptyList(),
    onMediaSelectionChanged: (Set<String>) -> Unit = {},
    onFolderSelectionChanged: (Set<String>) -> Unit = {},
    onToggleFolderSelection: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    hasMoreSemantic: Boolean = false,
    isLoadingMoreSemantic: Boolean = false,
    semanticLoadedCount: Int = 0,
    semanticTotalCount: Int = 0,
    onLoadMoreSemantic: () -> Unit = {},
    statusHint: String? = null,
    textMatchSnippets: Map<String, String> = emptyMap(),
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClearRecents: () -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onFolderClick: (FolderSummary) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit,
    onClose: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val searchGridState = rememberLazyGridState()
    val albumSelectionMode = isAlbumNameSearch && selectedFolders.isNotEmpty()
    val mediaSelectionMode = !isAlbumNameSearch && selectedHashes.isNotEmpty()
    val anySelectionMode = albumSelectionMode || mediaSelectionMode

    LaunchedEffect(Unit) {
        if (!anySelectionMode) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Automatically hydrate the next page of ranked CLIP matches when scrolling within ~8 items of the end
    val shouldLoadMore by remember(hasMoreSemantic, isLoadingMoreSemantic, isAlbumNameSearch) {
        derivedStateOf {
            if (isAlbumNameSearch || !hasMoreSemantic || isLoadingMoreSemantic) {
                return@derivedStateOf false
            }
            val info = searchGridState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            total > 0 && lastVisible >= total - 8
        }
    }
    LaunchedEffect(shouldLoadMore, semanticLoadedCount, semanticTotalCount) {
        if (shouldLoadMore) {
            onLoadMoreSemantic()
        }
    }

    // Dedicated opaque search screen (plain Material 3 per UiSurfaceConfig.SEARCH_SCREEN)
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            if (anySelectionMode) {
                TopAppBar(
                    title = {
                        Text(
                            text = if (albumSelectionMode) {
                                "${selectedFolders.size} album${if (selectedFolders.size == 1) "" else "s"} selected"
                            } else {
                                "${selectedHashes.size} selected"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Default.Close, contentDescription = "Clear selection")
                        }
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(
                                Icons.Default.SelectAll,
                                contentDescription = if (albumSelectionMode) "Select all albums" else "Select all"
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                    }
                    OutlinedTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = { Text(placeholder) },
                        singleLine = true,
                        shape = RoundedCornerShape(24.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmitQuery(query) }),
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                            .focusRequester(focusRequester)
                            .testTag("timeline_search_input")
                    )
                }

                if (showRecentChips && recentSearches.isNotEmpty()) {
                    RecentSearchChipsStrip(
                        recentSearches = recentSearches,
                        onSelectQuery = { keyword ->
                            onQueryChange(keyword)
                            onSubmitQuery(keyword)
                        },
                        onRemoveQuery = onRemoveRecent,
                        onClearAll = onClearRecents,
                        backdrop = null,
                        quality = null,
                        config = LiquidGlassConfig(enabled = false),
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }

            if (!statusHint.isNullOrBlank()) {
                Text(
                    text = statusHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            val trimmed = query.trim()
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (anySelectionMode) Modifier else Modifier.navigationBarsPadding())
            ) {
                when {
                    trimmed.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(32.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "No results",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    isAlbumNameSearch -> {
                        AlbumsGrid(
                            folders = matchedFolders,
                            gridState = searchGridState,
                            selectedFolders = selectedFolders,
                            onFolderClick = { folder ->
                                if (albumSelectionMode) onToggleFolderSelection(folder.folderName)
                                else onFolderClick(folder)
                            },
                            onFolderLongClick = { onToggleFolderSelection(it.folderName) },
                            onSelectionChanged = onFolderSelectionChanged,
                            enableGlideSelect = true,
                            topContentPadding = 12.dp,
                            bottomContentPadding = 16.dp,
                            emptyTitle = "No results",
                            emptySubtitle = "No album names match \"$trimmed\"."
                        )
                    }
                    else -> {
                        val showFooter = isLoadingMoreSemantic || (hasMoreSemantic && semanticTotalCount > 0)
                        PinchZoomMediaGrid(
                            mediaItems = matchedMedia,
                            columns = gridColumns,
                            highlightedFileHash = null,
                            onColumnsChanged = onColumnsChanged,
                            onMediaClick = onMediaClick,
                            gridState = searchGridState,
                            groupByDate = false,
                            selectedHashes = selectedHashes,
                            onSelectionChanged = onMediaSelectionChanged,
                            textMatchSnippets = textMatchSnippets,
                            topContentPadding = 4.dp,
                            bottomContentPadding = 16.dp,
                            emptyTitle = "No results",
                            emptySubtitle = "Nothing matches \"$trimmed\".",
                            footerContent = if (showFooter) {
                                {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 14.dp, horizontal = 16.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isLoadingMoreSemantic) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = if (isLoadingMoreSemantic) {
                                                "Loading more matches…"
                                            } else {
                                                "Showing $semanticLoadedCount of $semanticTotalCount smart matches"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            if (albumSelectionMode) {
                MaterialActionBar(actions = albumSelectionActions)
            } else if (mediaSelectionMode) {
                MaterialActionBar(actions = mediaSelectionActions)
            }
        }
    }
}
