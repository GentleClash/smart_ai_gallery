package com.smartgallery

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.smartgallery.core.storage.StorageBucket
import com.smartgallery.core.storage.StorageBucketAction
import com.smartgallery.core.storage.StorageProfileSummary
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import com.smartgallery.ui.GalleryTab
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.LibrarySection
import com.smartgallery.ui.ViewerSource
import com.smartgallery.ui.components.LiquidGlassAlbumActionPill
import com.smartgallery.ui.components.LiquidGlassBottomNavPill
import com.smartgallery.ui.components.LiquidGlassContainer
import com.smartgallery.ui.components.LiquidGlassOverflowMenu
import com.smartgallery.ui.components.LiquidGlassSelectionActionPill
import com.smartgallery.ui.components.LiquidGlassStudioDialog
import com.smartgallery.ui.components.LiquidGlassTopBarPill
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.components.RecentSearchChipsStrip
import com.smartgallery.ui.components.resolveEffectiveGlassQuality
import com.smartgallery.ui.theme.SmartAIGalleryTheme
import com.smartgallery.ui.viewer.DeepZoomMediaViewer
import com.smartgallery.ui.viewer.ExternalMediaViewerScreen
import java.io.File

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = SmartGalleryDatabase.getInstance(applicationContext)
        val trashManager = TrashManager(applicationContext, database.galleryDao())
        val appPreferences = AppPreferences(applicationContext)
        val repository = GalleryRepository(applicationContext, database, database.galleryDao(), trashManager, appPreferences)
        val vaultAuthManager = VaultAuthManager(applicationContext)
        val storageProfiler = StorageProfiler(applicationContext, trashManager)
        val launchMode = SystemIntentHandler.parseInboundIntent(intent)

        setContent {
            val galleryViewModel: GalleryViewModel = viewModel(
                factory = GalleryViewModel.Factory(
                    repository = repository,
                    vaultAuthManager = vaultAuthManager,
                    appPreferences = appPreferences,
                    storageProfiler = storageProfiler
                )
            )
            val rootUiState by galleryViewModel.uiState.collectAsStateWithLifecycle()

            SmartAIGalleryTheme(
                themeMode = rootUiState.themeMode,
                trueDarkAmoled = rootUiState.trueDarkAmoled
            ) {
                SmartGalleryApp(
                    activity = this,
                    viewModel = galleryViewModel,
                    vaultAuthManager = vaultAuthManager,
                    launchMode = launchMode
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartGalleryApp(
    activity: FragmentActivity,
    viewModel: GalleryViewModel,
    vaultAuthManager: VaultAuthManager,
    launchMode: LaunchIntentMode
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val timelineMedia by viewModel.timelineMedia.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderMedia by viewModel.activeFolderMedia.collectAsStateWithLifecycle()
    val favoriteMedia by viewModel.favoriteMedia.collectAsStateWithLifecycle()
    val vaultMedia by viewModel.vaultMedia.collectAsStateWithLifecycle()
    val trashedMedia by viewModel.trashedMedia.collectAsStateWithLifecycle()

    // Hoisted grid states so closing the viewer NEVER resets scroll position
    val scope = rememberCoroutineScope()
    val timelineGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val folderGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()
    val vaultGridState = rememberLazyGridState()
    val trashGridState = rememberLazyGridState()

    var showExternalViewer by remember(launchMode) {
        mutableStateOf(launchMode is LaunchIntentMode.ExternalViewMode)
    }
    var showTopMenu by remember { mutableStateOf(false) }
    var showBatchMoveSheet by remember { mutableStateOf(false) }
    var batchMoveFolderInput by remember { mutableStateOf("") }
    var confirmBatchMoveToTrash by remember { mutableStateOf(false) }
    var confirmBatchMoveToVault by remember { mutableStateOf(false) }
    var confirmBatchDeleteTrash by remember { mutableStateOf(false) }
    var confirmDeselectAll by remember { mutableStateOf(false) }
    var showAlbumMoveSheet by remember { mutableStateOf(false) }
    var albumMoveFolderInput by remember { mutableStateOf("") }
    var showAlbumRenameDialog by remember { mutableStateOf(false) }
    var albumRenameInput by remember { mutableStateOf("") }
    var confirmAlbumTrash by remember { mutableStateOf(false) }
    var resumeTick by remember { mutableIntStateOf(0) }

    val exportSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = runCatching {
                    val json = viewModel.exportSettingsJson()
                    context.contentResolver.openOutputStream(uri)?.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                    } ?: error("Output stream unavailable")
                }.isSuccess
                viewModel.showStatusMessage(if (ok) "Settings exported" else "Could not export settings")
            }
        }
    }
    val importSettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val raw = runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
                if (raw.isNullOrBlank()) {
                    viewModel.showStatusMessage("Could not read settings file")
                } else {
                    viewModel.importSettingsJson(raw)
                }
            }
        }
    }
    var launchPermissionCheckDone by remember { mutableStateOf(false) }
    var hasAllFiles by remember { mutableStateOf(SystemIntentHandler.hasAllFilesAccess()) }
    var hasManageMedia by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                SystemIntentHandler.canManageMedia(context)
        )
    }

    // Lifecycle observer: auto-lock Vault on minimize (ON_STOP) & refresh permission flags on ON_RESUME
    DisposableEffect(activity, uiState.autoLockVaultOnMinimize) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (!activity.isChangingConfigurations && uiState.autoLockVaultOnMinimize) {
                        viewModel.lockVault()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val prevAllFiles = hasAllFiles
                    val newAllFiles = SystemIntentHandler.hasAllFilesAccess()
                    val newManageMedia = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                        SystemIntentHandler.canManageMedia(context)
                    hasAllFiles = newAllFiles
                    hasManageMedia = newManageMedia
                    resumeTick++
                    if (newAllFiles && newManageMedia) {
                        viewModel.dismissPermissionPrompt()
                    }
                    if (!prevAllFiles && newAllFiles) {
                        viewModel.syncMediaStore()
                    }
                }
                else -> Unit
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    // Protect Recents thumbnail preview when Vault is unlocked or viewing a private item
    val viewingPrivateContent = (
        uiState.activeTab == GalleryTab.LIBRARY &&
            uiState.librarySection == LibrarySection.VAULT &&
            uiState.isVaultUnlocked
        ) || uiState.activeViewerMedia?.isPrivate == 1
    DisposableEffect(activity, viewingPrivateContent) {
        if (viewingPrivateContent) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.syncMediaStore()
        val missingSpecial = !SystemIntentHandler.hasAllFilesAccess() ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !SystemIntentHandler.canManageMedia(context))
        if (!launchPermissionCheckDone && missingSpecial && launchMode !is LaunchIntentMode.ExternalViewMode) {
            launchPermissionCheckDone = true
            viewModel.requestPermissionPrompt()
        }
    }

    LaunchedEffect(Unit) {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms)
    }

    if (uiState.permissionPromptRequested && (!hasAllFiles || !hasManageMedia)) {
        StoragePermissionsDialog(
            hasAllFiles = hasAllFiles,
            hasManageMedia = hasManageMedia,
            onRequestAllFiles = { SystemIntentHandler.requestManageExternalStorage(context) },
            onRequestManageMedia = { SystemIntentHandler.requestManageMediaPermission(context) },
            onDismiss = { viewModel.dismissPermissionPrompt() }
        )
    }

    if (showExternalViewer && launchMode is LaunchIntentMode.ExternalViewMode) {
        ExternalMediaViewerScreen(
            uri = launchMode.targetUri,
            mimeType = launchMode.mimeType,
            onBack = { activity.finish() },
            onOpenGallery = { showExternalViewer = false }
        )
        return
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    val handleMediaClick: (MediaFileEntity, List<MediaFileEntity>, ViewerSource) -> Unit = { media, list, source ->
        if (source == ViewerSource.TIMELINE && uiState.isSearchActive && uiState.searchQuery.isNotBlank()) {
            viewModel.recordRecentSearch(uiState.searchQuery)
        }
        when (launchMode) {
            is LaunchIntentMode.PickerMode -> {
                SystemIntentHandler.finishPickerWithSelection(activity, media)
            }
            else -> viewModel.openMediaViewer(media, list, source)
        }
    }

    val inLibrarySubScreen = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection != LibrarySection.HOME
    val inThemesScreen = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.THEMES
    val inFolderDetail = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder != null
    val inTrash = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.TRASH
    val inVault = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.VAULT
    val selectionMode = uiState.selectedHashes.isNotEmpty()
    val albumSelectionMode = uiState.activeTab == GalleryTab.FOLDERS &&
        uiState.selectedFolder == null &&
        uiState.selectedFolders.isNotEmpty()
    val anySelectionMode = selectionMode || albumSelectionMode
    val inSearch = uiState.activeTab == GalleryTab.TIMELINE && uiState.isSearchActive

    var showLiquidGlassStudio by remember { mutableStateOf(false) }
    var barsHiddenByScroll by remember { mutableStateOf(false) }
    val density = LocalDensity.current

    val canHideBars = uiState.hideBarsOnScroll &&
        !inSearch &&
        !anySelectionMode &&
        !inLibrarySubScreen &&
        uiState.activeViewerMedia == null &&
        !showTopMenu &&
        !showBatchMoveSheet &&
        !confirmBatchMoveToTrash &&
        !confirmBatchMoveToVault &&
        !confirmDeselectAll &&
        !showAlbumMoveSheet &&
        !showAlbumRenameDialog &&
        !confirmAlbumTrash

    LaunchedEffect(canHideBars, uiState.activeTab, uiState.selectedFolder) {
        if (!canHideBars) barsHiddenByScroll = false
    }

    val shouldHideBars = canHideBars && barsHiddenByScroll
    val barsHideProgress by animateFloatAsState(
        targetValue = if (shouldHideBars) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "bars_hide_progress"
    )

    // Velocity-gated scroll hiding: small or slow downward nudges never hide the bars.
    val minHideSpeedPxPerSec = with(density) { 650.dp.toPx() }
    val minHideDistPx = with(density) { 80.dp.toPx() }
    val minShowUpDistPx = with(density) { 40.dp.toPx() }
    val barHideNestedScroll = remember(canHideBars, minHideSpeedPxPerSec, minHideDistPx, minShowUpDistPx) {
        var accumulatedDown = 0f
        var accumulatedUp = 0f
        var lastEventMs = 0L
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!canHideBars) return Offset.Zero
                val nowMs = SystemClock.uptimeMillis()
                val dtSec = if (lastEventMs > 0L) ((nowMs - lastEventMs).coerceIn(1L, 120L)) / 1000f else 0.016f
                lastEventMs = nowMs

                if (consumed.y < -0.5f) {
                    accumulatedUp = 0f
                    val speedPxPerSec = (-consumed.y) / dtSec
                    // Reset burst accumulation if the user scrolls slowly
                    if (speedPxPerSec < minHideSpeedPxPerSec * 0.45f) {
                        accumulatedDown = 0f
                    } else {
                        accumulatedDown += -consumed.y
                        if (speedPxPerSec >= minHideSpeedPxPerSec &&
                            accumulatedDown >= minHideDistPx &&
                            !barsHiddenByScroll
                        ) {
                            barsHiddenByScroll = true
                            accumulatedDown = 0f
                        }
                    }
                } else if (consumed.y > 0.5f) {
                    accumulatedDown = 0f
                    accumulatedUp += consumed.y
                    if (accumulatedUp >= minShowUpDistPx && barsHiddenByScroll) {
                        barsHiddenByScroll = false
                        accumulatedUp = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    val currentSelectableList: List<MediaFileEntity> = when {
        uiState.activeTab == GalleryTab.TIMELINE -> timelineMedia
        inFolderDetail -> activeFolderMedia
        uiState.activeTab == GalleryTab.FAVORITES -> favoriteMedia
        inVault -> vaultMedia
        inTrash -> trashedMedia
        else -> emptyList()
    }

    if (selectionMode && uiState.activeViewerMedia == null) {
        BackHandler { viewModel.clearSelection() }
    } else if (albumSelectionMode && uiState.activeViewerMedia == null) {
        BackHandler { viewModel.clearFolderSelection() }
    } else if (
        inSearch &&
        uiState.activeViewerMedia == null &&
        !showTopMenu &&
        !showBatchMoveSheet &&
        !confirmBatchMoveToTrash &&
        !confirmBatchMoveToVault &&
        !confirmDeselectAll
    ) {
        BackHandler {
            keyboardController?.hide()
            viewModel.setSearchActive(false)
        }
    }

    val topTitle = when {
        inFolderDetail -> uiState.selectedFolder.orEmpty()
        inVault -> "Private Vault"
        inTrash -> "Trash"
        inThemesScreen -> "Themes & customizations"
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.STORAGE -> "Storage & cache"
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.SETTINGS -> "Settings"
        uiState.activeTab == GalleryTab.TIMELINE -> "Photos"
        uiState.activeTab == GalleryTab.FOLDERS -> "Albums"
        uiState.activeTab == GalleryTab.FAVORITES -> "Favorites"
        else -> "Library"
    }

    val effectiveGlassQuality = resolveEffectiveGlassQuality(
        context = context,
        enabled = uiState.liquidGlass.enabled,
        requested = uiState.liquidGlass.quality
    )
    val glassActive = effectiveGlassQuality != null &&
        uiState.activeViewerMedia == null &&
        !inLibrarySubScreen
    val backdrop = rememberLayerBackdrop()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val showRecentChips = inSearch && uiState.recentSearches.isNotEmpty()
    val glassContentTop = statusBarTop + 72.dp + if (showRecentChips) 42.dp else 0.dp
    val glassContentBottom = navBarBottom + uiState.liquidGlass.navHeightDp.dp + uiState.liquidGlass.navBottomMarginDp.dp + 18.dp
    val topBarHidePx = with(density) { (statusBarTop + 96.dp).toPx() }
    val bottomBarHidePx = with(density) { (navBarBottom + uiState.liquidGlass.navHeightDp.dp + uiState.liquidGlass.navBottomMarginDp.dp + 28.dp).toPx() }

    val handleSelectAllClick: () -> Unit = {
        val selectAllLimit = if (uiState.activeTab == GalleryTab.TIMELINE) 100 else null
        val window = GalleryViewModel.computeSelectAllWindow(
            items = currentSelectableList,
            selectedHashes = uiState.selectedHashes,
            maxCount = selectAllLimit
        )
        if (window.isAlreadySelected) {
            confirmDeselectAll = true
        } else {
            viewModel.selectAll(currentSelectableList, maxCount = selectAllLimit)
        }
    }

    val handleTimelineTabClick: () -> Unit = {
        if (uiState.activeTab == GalleryTab.TIMELINE) {
            barsHiddenByScroll = false
            scope.launch { timelineGridState.animateScrollToItem(0) }
        } else {
            viewModel.selectTab(GalleryTab.TIMELINE)
        }
    }
    val handleFoldersTabClick: () -> Unit = {
        if (uiState.activeTab == GalleryTab.FOLDERS) {
            barsHiddenByScroll = false
            if (uiState.selectedFolder != null) {
                viewModel.selectFolder(null)
            } else {
                scope.launch { albumsGridState.animateScrollToItem(0) }
            }
        } else {
            viewModel.selectTab(GalleryTab.FOLDERS)
        }
    }
    val handleFavoritesTabClick: () -> Unit = {
        if (uiState.activeTab == GalleryTab.FAVORITES) {
            barsHiddenByScroll = false
            scope.launch { favoritesGridState.animateScrollToItem(0) }
        } else {
            viewModel.selectTab(GalleryTab.FAVORITES)
        }
    }
    val handleLibraryTabClick: () -> Unit = {
        if (uiState.activeTab == GalleryTab.LIBRARY) {
            barsHiddenByScroll = false
            viewModel.openLibrarySection(LibrarySection.HOME)
        } else {
            viewModel.selectTab(GalleryTab.LIBRARY)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(barHideNestedScroll)
    ) {
        Scaffold(
            topBar = {
                if (glassActive) {
                    // Rendered as floating Liquid Glass pill above the layerBackdrop content
                } else if (albumSelectionMode) {
                    TopAppBar(
                        title = {
                            Text(
                                text = "${uiState.selectedFolders.size} album${if (uiState.selectedFolders.size == 1) "" else "s"} selected",
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.clearFolderSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear selection")
                            }
                        },
                        actions = {
                            IconButton(onClick = { viewModel.selectAllFolders(folders) }) {
                                Icon(Icons.Default.SelectAll, contentDescription = "Select all albums")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                } else if (selectionMode) {
                    TopAppBar(
                        title = {
                            Text(
                                text = "${uiState.selectedHashes.size} selected",
                                style = MaterialTheme.typography.titleMedium
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.clearSelection() }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear selection")
                            }
                        },
                        actions = {
                            IconButton(onClick = handleSelectAllClick) {
                                Icon(Icons.Default.SelectAll, contentDescription = "Select all")
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                } else if (inSearch) {
                    TopAppBar(
                        title = {
                            OutlinedTextField(
                                value = uiState.searchQuery,
                                onValueChange = { viewModel.updateSearchQuery(it) },
                                placeholder = { Text("Search photos or albums") },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        viewModel.recordRecentSearch(uiState.searchQuery)
                                        keyboardController?.hide()
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp)
                                    .testTag("timeline_search_input")
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    viewModel.setSearchActive(false)
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                            }
                        },
                        actions = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                } else {
                    AnimatedVisibility(
                        visible = !shouldHideBars,
                        enter = slideInVertically(tween(200)) { -it } + fadeIn(tween(180)),
                        exit = slideOutVertically(tween(200)) { -it } + fadeOut(tween(160))
                    ) {
                        TopAppBar(
                            title = {
                                if (uiState.activeTab == GalleryTab.TIMELINE) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { viewModel.setSearchActive(true) }
                                            .padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = topTitle,
                                            style = MaterialTheme.typography.headlineMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Search",
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = topTitle,
                                        style = MaterialTheme.typography.headlineMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            navigationIcon = {
                                if (inFolderDetail) {
                                    IconButton(onClick = { viewModel.selectFolder(null) }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                } else if (inThemesScreen) {
                                    IconButton(onClick = { viewModel.openLibrarySection(LibrarySection.SETTINGS) }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                } else if (inLibrarySubScreen) {
                                    IconButton(onClick = { viewModel.openLibrarySection(LibrarySection.HOME) }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                }
                            },
                            actions = {
                                if (!inLibrarySubScreen) {
                                    Box {
                                        IconButton(onClick = { showTopMenu = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                                        }
                                        DropdownMenu(
                                            expanded = showTopMenu,
                                            onDismissRequest = { showTopMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Refresh media") },
                                                leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                                onClick = {
                                                    showTopMenu = false
                                                    viewModel.syncMediaStore(fromUserPull = true)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Settings") },
                                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                                onClick = {
                                                    showTopMenu = false
                                                    viewModel.openLibrarySection(LibrarySection.SETTINGS)
                                                }
                                            )
                                            HorizontalDivider()
                                            listOf(2, 3, 4, 5).forEach { cols ->
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (uiState.gridColumns == cols) "$cols columns (current)"
                                                            else "$cols columns"
                                                        )
                                                    },
                                                    onClick = {
                                                        showTopMenu = false
                                                        viewModel.setGridColumns(cols, persistDefault = true)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background
                            )
                        )
                    }
                }
            },
            bottomBar = {
                if (glassActive) {
                    // Rendered as floating Liquid Glass pill above the layerBackdrop content
                } else if (albumSelectionMode) {
                    AlbumActionBar(
                        canRename = uiState.selectedFolders.size == 1,
                        onRename = {
                            albumRenameInput = uiState.selectedFolders.singleOrNull().orEmpty()
                            showAlbumRenameDialog = true
                        },
                        onMove = {
                            albumMoveFolderInput = ""
                            showAlbumMoveSheet = true
                        },
                        onDelete = { confirmAlbumTrash = true }
                    )
                } else if (selectionMode) {
                    val selectedItems = remember(currentSelectableList, uiState.selectedHashes) {
                        currentSelectableList.filter { it.fileHash in uiState.selectedHashes }
                    }
                    SelectionActionBar(
                        inTrash = inTrash,
                        inVault = inVault,
                        allFavorited = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite == 1 },
                        onShare = {
                            SystemIntentHandler.shareMultipleMedia(context, selectedItems)
                        },
                        onToggleFavorite = {
                            val targetFav = !(selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite == 1 })
                            viewModel.favoriteSelected(targetFav)
                        },
                        onMove = {
                            batchMoveFolderInput = ""
                            showBatchMoveSheet = true
                        },
                        onVaultToggle = {
                            if (inVault) viewModel.restoreSelectedFromVault()
                            else confirmBatchMoveToVault = true
                        },
                        onTrashOrDelete = {
                            if (inTrash) confirmBatchDeleteTrash = true
                            else confirmBatchMoveToTrash = true
                        },
                        onRestoreTrash = { viewModel.restoreSelectedFromTrash() }
                    )
                } else if (!inLibrarySubScreen) {
                    AnimatedVisibility(
                        visible = !shouldHideBars,
                        enter = slideInVertically(tween(200)) { it } + fadeIn(tween(180)),
                        exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160))
                    ) {
                        val navColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onBackground,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            NavigationBarItem(
                                selected = uiState.activeTab == GalleryTab.TIMELINE,
                                onClick = handleTimelineTabClick,
                                icon = {
                                    Icon(
                                        if (uiState.activeTab == GalleryTab.TIMELINE) Icons.Filled.PhotoLibrary
                                        else Icons.Outlined.PhotoLibrary,
                                        contentDescription = "Photos"
                                    )
                                },
                                label = { Text("Photos", maxLines = 1, softWrap = false) },
                                colors = navColors,
                                modifier = Modifier.testTag("nav_tab_timeline")
                            )
                            NavigationBarItem(
                                selected = uiState.activeTab == GalleryTab.FOLDERS,
                                onClick = handleFoldersTabClick,
                                icon = {
                                    Icon(
                                        if (uiState.activeTab == GalleryTab.FOLDERS) Icons.Filled.Folder
                                        else Icons.Outlined.Folder,
                                        contentDescription = "Albums"
                                    )
                                },
                                label = { Text("Albums", maxLines = 1, softWrap = false) },
                                colors = navColors,
                                modifier = Modifier.testTag("nav_tab_folders")
                            )
                            NavigationBarItem(
                                selected = uiState.activeTab == GalleryTab.FAVORITES,
                                onClick = handleFavoritesTabClick,
                                icon = {
                                    Icon(
                                        if (uiState.activeTab == GalleryTab.FAVORITES) Icons.Filled.Favorite
                                        else Icons.Outlined.FavoriteBorder,
                                        contentDescription = "Favorites"
                                    )
                                },
                                label = { Text("Favorites", maxLines = 1, softWrap = false) },
                                colors = navColors,
                                modifier = Modifier.testTag("nav_tab_favorites")
                            )
                            NavigationBarItem(
                                selected = uiState.activeTab == GalleryTab.LIBRARY,
                                onClick = handleLibraryTabClick,
                                icon = { Icon(Icons.Outlined.VideoLibrary, contentDescription = "Library") },
                                label = { Text("Library", maxLines = 1, softWrap = false) },
                                colors = navColors,
                                modifier = Modifier.testTag("nav_tab_library")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            val contentModifier = if (glassActive) {
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .layerBackdrop(backdrop)
            } else {
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            }
            Column(modifier = contentModifier) {
                if (launchMode is LaunchIntentMode.PickerMode) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (glassActive) Modifier.padding(top = glassContentTop) else Modifier)
                    ) {
                        Text(
                            text = "Select a photo or video to attach",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }

                val effectiveTopPad = if (glassActive && launchMode !is LaunchIntentMode.PickerMode) glassContentTop else 0.dp
                val effectiveBottomPad = if (glassActive) glassContentBottom else 12.dp

                // Material 3 (non-glass) recent search chips strip right below TopAppBar
                if (!glassActive && showRecentChips) {
                    RecentSearchChipsStrip(
                        recentSearches = uiState.recentSearches,
                        onSelectQuery = { keyword ->
                            viewModel.updateSearchQuery(keyword)
                            viewModel.recordRecentSearch(keyword)
                            keyboardController?.hide()
                        },
                        onRemoveQuery = { viewModel.removeRecentSearch(it) },
                        onClearAll = { viewModel.clearRecentSearches() },
                        backdrop = null,
                        quality = null,
                        config = uiState.liquidGlass,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }

                when (uiState.activeTab) {
                    GalleryTab.TIMELINE -> {
                        if (inSearch) {
                            PinchZoomMediaGrid(
                                mediaItems = timelineMedia,
                                columns = uiState.gridColumns,
                                highlightedFileHash = uiState.highlightedFileHash,
                                onColumnsChanged = { viewModel.setGridColumns(it) },
                                onMediaClick = { handleMediaClick(it, timelineMedia, ViewerSource.TIMELINE) },
                                gridState = timelineGridState,
                                groupByDate = true,
                                selectedHashes = uiState.selectedHashes,
                                onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                onMediaLoadError = { viewModel.reportMissingMedia(it.fileHash) },
                                topContentPadding = effectiveTopPad,
                                bottomContentPadding = effectiveBottomPad,
                                emptyTitle = if (uiState.searchQuery.isNotBlank()) "No matches found" else "No photos or videos yet",
                                emptySubtitle = if (uiState.searchQuery.isNotBlank()) {
                                    "Try a different filename or album name."
                                } else {
                                    "Type a keyword or pick a recent search above."
                                }
                            )
                        } else {
                            val pullState = rememberPullToRefreshState()
                            PullToRefreshBox(
                                isRefreshing = uiState.isPullRefreshing,
                                onRefresh = { viewModel.syncMediaStore(fromUserPull = true) },
                                state = pullState,
                                indicator = {
                                    PullToRefreshDefaults.Indicator(
                                        state = pullState,
                                        isRefreshing = uiState.isPullRefreshing,
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = effectiveTopPad + 6.dp)
                                    )
                                },
                                modifier = Modifier.fillMaxSize()
                            ) {
                                PinchZoomMediaGrid(
                                    mediaItems = timelineMedia,
                                    columns = uiState.gridColumns,
                                    highlightedFileHash = uiState.highlightedFileHash,
                                    onColumnsChanged = { viewModel.setGridColumns(it) },
                                    onMediaClick = { handleMediaClick(it, timelineMedia, ViewerSource.TIMELINE) },
                                    gridState = timelineGridState,
                                    groupByDate = true,
                                    selectedHashes = uiState.selectedHashes,
                                    onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                    onMediaLoadError = { viewModel.reportMissingMedia(it.fileHash) },
                                    topContentPadding = effectiveTopPad,
                                    bottomContentPadding = effectiveBottomPad,
                                    emptyTitle = "No photos or videos yet",
                                    emptySubtitle = "Allow media access and pull down to refresh."
                                )
                            }
                        }
                    }

                    GalleryTab.FOLDERS -> {
                        val selectedFolder = uiState.selectedFolder
                        val pullState = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = uiState.isPullRefreshing,
                            onRefresh = { viewModel.syncMediaStore(fromUserPull = true) },
                            state = pullState,
                            indicator = {
                                PullToRefreshDefaults.Indicator(
                                    state = pullState,
                                    isRefreshing = uiState.isPullRefreshing,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = effectiveTopPad + 6.dp)
                                )
                            },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (selectedFolder == null) {
                                AlbumsGrid(
                                    folders = folders,
                                    gridState = albumsGridState,
                                    selectedFolders = uiState.selectedFolders,
                                    onFolderClick = {
                                        if (albumSelectionMode) viewModel.toggleFolderSelection(it.folderName)
                                        else viewModel.selectFolder(it.folderName)
                                    },
                                    onFolderLongClick = { viewModel.toggleFolderSelection(it.folderName) },
                                    topContentPadding = if (glassActive) effectiveTopPad + 8.dp else 12.dp,
                                    bottomContentPadding = if (glassActive) effectiveBottomPad else 12.dp
                                )
                            } else {
                                BackHandler(enabled = uiState.activeViewerMedia == null && !selectionMode) {
                                    viewModel.selectFolder(null)
                                }
                                PinchZoomMediaGrid(
                                    mediaItems = activeFolderMedia,
                                    columns = uiState.gridColumns,
                                    highlightedFileHash = uiState.highlightedFileHash,
                                    onColumnsChanged = { viewModel.setGridColumns(it) },
                                    onMediaClick = { handleMediaClick(it, activeFolderMedia, ViewerSource.FOLDER) },
                                    gridState = folderGridState,
                                    selectedHashes = uiState.selectedHashes,
                                    onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                    onMediaLoadError = { viewModel.reportMissingMedia(it.fileHash) },
                                    topContentPadding = effectiveTopPad,
                                    bottomContentPadding = effectiveBottomPad,
                                    emptyTitle = "This album is empty",
                                    emptySubtitle = "Photos and videos you add to $selectedFolder will appear here."
                                )
                            }
                        }
                    }

                    GalleryTab.FAVORITES -> {
                        val pullState = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = uiState.isPullRefreshing,
                            onRefresh = { viewModel.syncMediaStore(fromUserPull = true) },
                            state = pullState,
                            indicator = {
                                PullToRefreshDefaults.Indicator(
                                    state = pullState,
                                    isRefreshing = uiState.isPullRefreshing,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(top = effectiveTopPad + 6.dp)
                                )
                            },
                            modifier = Modifier.fillMaxSize()
                        ) {
                            PinchZoomMediaGrid(
                                mediaItems = favoriteMedia,
                                columns = uiState.gridColumns,
                                highlightedFileHash = uiState.highlightedFileHash,
                                onColumnsChanged = { viewModel.setGridColumns(it) },
                                onMediaClick = { handleMediaClick(it, favoriteMedia, ViewerSource.FAVORITES) },
                                gridState = favoritesGridState,
                                selectedHashes = uiState.selectedHashes,
                                onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                onMediaLoadError = { viewModel.reportMissingMedia(it.fileHash) },
                                topContentPadding = effectiveTopPad,
                                bottomContentPadding = effectiveBottomPad,
                                emptyTitle = "No favorites yet",
                                emptySubtitle = "Tap the heart icon while viewing a photo to save it here."
                            )
                        }
                    }

                    GalleryTab.LIBRARY -> {
                        when (uiState.librarySection) {
                            LibrarySection.HOME -> {
                                LibraryHomeContent(
                                    trashedCount = trashedMedia.size,
                                    vaultCount = if (uiState.isVaultUnlocked) vaultMedia.size else null,
                                    hasAllFiles = hasAllFiles,
                                    hasManageMedia = hasManageMedia,
                                    onOpenVault = { viewModel.openLibrarySection(LibrarySection.VAULT) },
                                    onOpenTrash = { viewModel.openLibrarySection(LibrarySection.TRASH) },
                                    onOpenStorage = { viewModel.openLibrarySection(LibrarySection.STORAGE) },
                                    onOpenSettings = { viewModel.openLibrarySection(LibrarySection.SETTINGS) },
                                    onRequestPermissions = { viewModel.requestPermissionPrompt() },
                                    topContentPadding = if (glassActive) effectiveTopPad + 8.dp else 8.dp,
                                    bottomContentPadding = if (glassActive) effectiveBottomPad else 8.dp
                                )
                            }

                            LibrarySection.VAULT -> {
                                BackHandler(enabled = uiState.activeViewerMedia == null && !selectionMode) {
                                    viewModel.openLibrarySection(LibrarySection.HOME)
                                }
                                PrivateVaultContent(
                                    activity = activity,
                                    vaultAuthManager = vaultAuthManager,
                                    isUnlocked = uiState.isVaultUnlocked,
                                    isCustomPinConfigured = uiState.isCustomPinConfigured,
                                    pinError = uiState.vaultPinError,
                                    vaultItems = vaultMedia,
                                    columns = uiState.gridColumns,
                                    gridState = vaultGridState,
                                    selectedHashes = uiState.selectedHashes,
                                    onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                    onBiometricSuccess = { viewModel.onBiometricUnlockSuccess() },
                                    onVerifyPin = { viewModel.verifyVaultPin(it) },
                                    onUpdatePin = { viewModel.updateVaultPin(it) },
                                    onLockVault = { viewModel.lockVault() },
                                    onColumnsChanged = { viewModel.setGridColumns(it) },
                                    onMediaClick = { handleMediaClick(it, vaultMedia, ViewerSource.VAULT) }
                                )
                            }

                            LibrarySection.TRASH -> {
                                BackHandler(enabled = uiState.activeViewerMedia == null && !selectionMode) {
                                    viewModel.openLibrarySection(LibrarySection.HOME)
                                }
                                TrashBinContent(
                                    trashedItems = trashedMedia,
                                    columns = uiState.gridColumns,
                                    gridState = trashGridState,
                                    selectedHashes = uiState.selectedHashes,
                                    onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                    onColumnsChanged = { viewModel.setGridColumns(it) },
                                    onRestoreItem = { viewModel.restoreFromTrash(it.fileHash) },
                                    onDeleteItemPermanently = { viewModel.purgeTrashPermanently(listOf(it.fileHash)) },
                                    onPurgeAll = { viewModel.purgeTrashPermanently(trashedMedia.map { it.fileHash }) }
                                )
                            }

                            LibrarySection.STORAGE -> {
                                BackHandler(enabled = uiState.activeViewerMedia == null) {
                                    viewModel.openLibrarySection(LibrarySection.HOME)
                                }
                                StorageProfilingContent(
                                    summary = uiState.storageProfile,
                                    trashItemsCount = trashedMedia.size,
                                    onRefresh = { viewModel.refreshStorageProfile() },
                                    onClearBucket = { viewModel.clearStorageBucket(it.id) },
                                    onClearAllCaches = { viewModel.clearAllCaches() },
                                    onEmptyTrash = { viewModel.purgeTrashPermanently(trashedMedia.map { it.fileHash }) }
                                )
                            }

                            LibrarySection.SETTINGS -> {
                                BackHandler(enabled = uiState.activeViewerMedia == null) {
                                    viewModel.openLibrarySection(LibrarySection.HOME)
                                }
                                val systemDark = isSystemInDarkTheme()
                                val effectiveDark = when (uiState.themeMode) {
                                    AppThemeMode.SYSTEM -> systemDark
                                    AppThemeMode.DARK -> true
                                    AppThemeMode.LIGHT -> false
                                }
                                val themeLabel = when {
                                    !effectiveDark -> "Light"
                                    uiState.trueDarkAmoled -> "True Dark (AMOLED)"
                                    uiState.themeMode == AppThemeMode.SYSTEM -> "System (Dark)"
                                    else -> "Dark"
                                }
                                val glassSummary = if (uiState.liquidGlass.enabled) {
                                    "Liquid Glass (${uiState.liquidGlass.quality.label})"
                                } else {
                                    "Material 3"
                                }
                                SettingsContent(
                                    autoLockVaultOnMinimize = uiState.autoLockVaultOnMinimize,
                                    defaultGridColumns = uiState.gridColumns,
                                    themesSummary = "$themeLabel • $glassSummary",
                                    hasAllFiles = hasAllFiles,
                                    hasManageMedia = hasManageMedia,
                                    onAutoLockChanged = { viewModel.setAutoLockVaultOnMinimize(it) },
                                    onDefaultColumnsChanged = { viewModel.setGridColumns(it, persistDefault = true) },
                                    onOpenThemes = { viewModel.openLibrarySection(LibrarySection.THEMES) },
                                    onRequestAllFiles = { SystemIntentHandler.requestManageExternalStorage(context) },
                                    onRequestManageMedia = { SystemIntentHandler.requestManageMediaPermission(context) },
                                    onOpenStorage = { viewModel.openLibrarySection(LibrarySection.STORAGE) },
                                    onExportSettings = {
                                        exportSettingsLauncher.launch("smart-ai-gallery-settings.json")
                                    },
                                    onImportSettings = {
                                        importSettingsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    }
                                )
                            }

                            LibrarySection.THEMES -> {
                                BackHandler(enabled = uiState.activeViewerMedia == null && !showLiquidGlassStudio) {
                                    viewModel.openLibrarySection(LibrarySection.SETTINGS)
                                }
                                ThemesAndCustomizationsContent(
                                    themeMode = uiState.themeMode,
                                    trueDarkAmoled = uiState.trueDarkAmoled,
                                    hideBarsOnScroll = uiState.hideBarsOnScroll,
                                    liquidGlass = uiState.liquidGlass,
                                    onThemeModeChanged = { viewModel.setThemeMode(it) },
                                    onTrueDarkChanged = { viewModel.setTrueDarkAmoled(it) },
                                    onHideBarsOnScrollChanged = { viewModel.setHideBarsOnScroll(it) },
                                    onLiquidGlassChanged = { cfg, persist -> viewModel.updateLiquidGlassConfig(cfg, persist) },
                                    onOpenStudio = { showLiquidGlassStudio = true }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating Liquid Glass chrome (strictly top bar, search chips, bottom bar/selection bar & overflow menu)
        if (glassActive) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer {
                        translationY = -topBarHidePx * barsHideProgress
                        alpha = (1f - barsHideProgress * 1.15f).coerceIn(0f, 1f)
                    }
            ) {
                LiquidGlassTopBarPill(
                    backdrop = backdrop,
                    quality = effectiveGlassQuality,
                    config = uiState.liquidGlass,
                    title = topTitle,
                    selectionMode = anySelectionMode,
                    selectedCount = if (albumSelectionMode) uiState.selectedFolders.size else uiState.selectedHashes.size,
                    isSearchActive = inSearch,
                    searchQuery = uiState.searchQuery,
                    showBack = inFolderDetail,
                    showSearchButton = uiState.activeTab == GalleryTab.TIMELINE,
                    onBack = { viewModel.selectFolder(null) },
                    onClearSelection = {
                        if (albumSelectionMode) viewModel.clearFolderSelection() else viewModel.clearSelection()
                    },
                    onSelectAll = {
                        if (albumSelectionMode) viewModel.selectAllFolders(folders) else handleSelectAllClick()
                    },
                    onOpenSearch = { viewModel.setSearchActive(true) },
                    onCloseSearch = {
                        keyboardController?.hide()
                        viewModel.setSearchActive(false)
                    },
                    onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                    onSubmitSearch = { query ->
                        viewModel.recordRecentSearch(query)
                        keyboardController?.hide()
                    },
                    onOpenMenu = { showTopMenu = true }
                )

                if (showRecentChips) {
                    RecentSearchChipsStrip(
                        recentSearches = uiState.recentSearches,
                        onSelectQuery = { keyword ->
                            viewModel.updateSearchQuery(keyword)
                            viewModel.recordRecentSearch(keyword)
                            keyboardController?.hide()
                        },
                        onRemoveQuery = { viewModel.removeRecentSearch(it) },
                        onClearAll = { viewModel.clearRecentSearches() },
                        backdrop = backdrop,
                        quality = effectiveGlassQuality,
                        config = uiState.liquidGlass,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            if (albumSelectionMode) {
                LiquidGlassAlbumActionPill(
                    backdrop = backdrop,
                    quality = effectiveGlassQuality,
                    config = uiState.liquidGlass,
                    canRename = uiState.selectedFolders.size == 1,
                    onRename = {
                        albumRenameInput = uiState.selectedFolders.singleOrNull().orEmpty()
                        showAlbumRenameDialog = true
                    },
                    onMove = {
                        albumMoveFolderInput = ""
                        showAlbumMoveSheet = true
                    },
                    onDelete = { confirmAlbumTrash = true },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            } else if (selectionMode) {
                val selectedItems = remember(currentSelectableList, uiState.selectedHashes) {
                    currentSelectableList.filter { it.fileHash in uiState.selectedHashes }
                }
                val allFav = selectedItems.isNotEmpty() && selectedItems.all { it.isFavorite == 1 }
                LiquidGlassSelectionActionPill(
                    backdrop = backdrop,
                    quality = effectiveGlassQuality,
                    config = uiState.liquidGlass,
                    allFavorited = allFav,
                    onShare = { SystemIntentHandler.shareMultipleMedia(context, selectedItems) },
                    onToggleFavorite = { viewModel.favoriteSelected(!allFav) },
                    onMove = {
                        batchMoveFolderInput = ""
                        showBatchMoveSheet = true
                    },
                    onVault = { confirmBatchMoveToVault = true },
                    onTrash = { confirmBatchMoveToTrash = true },
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            } else {
                LiquidGlassBottomNavPill(
                    backdrop = backdrop,
                    quality = effectiveGlassQuality,
                    config = uiState.liquidGlass,
                    activeTab = uiState.activeTab,
                    onTabSelected = { tab -> viewModel.selectTab(tab) },
                    onTabReselected = { tab ->
                        when (tab) {
                            GalleryTab.TIMELINE -> handleTimelineTabClick()
                            GalleryTab.FOLDERS -> handleFoldersTabClick()
                            GalleryTab.FAVORITES -> handleFavoritesTabClick()
                            GalleryTab.LIBRARY -> handleLibraryTabClick()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            translationY = bottomBarHidePx * barsHideProgress
                            alpha = (1f - barsHideProgress * 1.15f).coerceIn(0f, 1f)
                        }
                )
            }

            LiquidGlassOverflowMenu(
                visible = showTopMenu,
                backdrop = backdrop,
                quality = effectiveGlassQuality,
                config = uiState.liquidGlass,
                currentGridColumns = uiState.gridColumns,
                onDismiss = { showTopMenu = false },
                onRefresh = { viewModel.syncMediaStore(fromUserPull = true) },
                onOpenSettings = { viewModel.openLibrarySection(LibrarySection.SETTINGS) },
                onSelectColumns = { viewModel.setGridColumns(it, persistDefault = true) }
            )
        }

        // Full-screen Viewer overlay layered ABOVE the mounted Scaffold (preserves exact scroll position!)
        val activeViewerMedia = uiState.activeViewerMedia
        if (activeViewerMedia != null) {
            val liveViewerList = when (uiState.activeViewerSource) {
                ViewerSource.TIMELINE -> timelineMedia
                ViewerSource.FOLDER -> activeFolderMedia
                ViewerSource.FAVORITES -> favoriteMedia
                ViewerSource.VAULT -> vaultMedia
                null -> uiState.activeViewerList
            }.ifEmpty { uiState.activeViewerList.ifEmpty { listOf(activeViewerMedia) } }

            DeepZoomMediaViewer(
                mediaItems = liveViewerList,
                activeMedia = activeViewerMedia,
                exifMetadata = uiState.activeExifMetadata,
                availableFolders = folders.map { it.folderName },
                onActiveMediaChanged = { viewModel.updateActiveViewerMedia(it) },
                onBack = { viewModel.closeMediaViewer() },
                onToggleFavorite = { viewModel.toggleFavorite(it) },
                onLocateInFolder = { viewModel.locateInFolder(it) },
                onOpenExifInspector = { viewModel.loadExifInspector(it.fileHash) },
                onDismissExifInspector = { viewModel.dismissExifInspector() },
                onMoveToFolder = { target, folder -> viewModel.moveFileToFolder(target.fileHash, folder) },
                onCopyToFolder = { target, folder -> viewModel.duplicateOrCopyFile(target.fileHash, folder) },
                onDuplicate = { target -> viewModel.duplicateOrCopyFile(target.fileHash, null) },
                onRename = { target, newName -> viewModel.renameFile(target.fileHash, newName) },
                onMoveToVault = { target -> viewModel.moveMediaToVault(target.fileHash) },
                onRestoreFromVault = { target -> viewModel.restoreMediaFromVault(target.fileHash) },
                onMoveToTrash = { target -> viewModel.moveMediaToTrash(target.fileHash) },
                onMissingMedia = { target -> viewModel.reportMissingMedia(target.fileHash) },
                liquidGlassConfig = uiState.liquidGlass
            )
        }

        if (showLiquidGlassStudio) {
            LiquidGlassStudioDialog(
                config = uiState.liquidGlass,
                onConfigChange = { cfg, persist -> viewModel.updateLiquidGlassConfig(cfg, persist) },
                onReset = { viewModel.resetLiquidGlassDefaults() },
                onDismiss = { showLiquidGlassStudio = false }
            )
        }

        // Auto-dismissing floating bottom toast (layered above bottom nav, selection bar, and viewer)
        var lastStatusMessage by remember { mutableStateOf("") }
        LaunchedEffect(uiState.statusBannerMessage) {
            val msg = uiState.statusBannerMessage
            if (msg != null) {
                lastStatusMessage = msg
                delay(2800L)
                viewModel.clearStatusBanner()
            }
        }

        AnimatedVisibility(
            visible = uiState.statusBannerMessage != null,
            enter = fadeIn(animationSpec = tween(180)) +
                slideInVertically(animationSpec = tween(220)) { it / 2 },
            exit = fadeOut(animationSpec = tween(240)) +
                slideOutVertically(animationSpec = tween(220)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = if (glassActive) {
                        uiState.liquidGlass.navHeightDp.dp + uiState.liquidGlass.navBottomMarginDp.dp + 18.dp
                    } else {
                        92.dp
                    }
                )
        ) {
            if (glassActive) {
                LiquidGlassContainer(
                    shape = RoundedCornerShape(24.dp),
                    backdrop = backdrop,
                    quality = effectiveGlassQuality,
                    config = uiState.liquidGlass,
                    extraTintOpacity = 0.16f,
                    refractionHeight = 12.dp,
                    refractionAmount = 18.dp,
                    shadowRadius = 14.dp,
                    modifier = Modifier.clickable { viewModel.clearStatusBanner() }
                ) {
                    Text(
                        text = lastStatusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (com.smartgallery.ui.components.isLightGlassSurface(uiState.liquidGlass, extraOpacity = 0.16f)) {
                            Color(0xFF0F172A)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.96f),
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier
                        .shadow(8.dp, RoundedCornerShape(24.dp))
                        .clickable { viewModel.clearStatusBanner() }
                ) {
                    Text(
                        text = lastStatusMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }

    // Keep unused reference clean for lifecycle re-reads
    @Suppress("UNUSED_EXPRESSION")
    resumeTick

    if (showBatchMoveSheet) {
        val realDestinations = folders.map { it.folderName }
            .distinct()
            .filter { it != uiState.selectedFolder && it != "Vault (.nomedia)" }
            .sorted()

        ModalBottomSheet(
            onDismissRequest = { showBatchMoveSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Move ${uiState.selectedHashes.size} item${if (uiState.selectedHashes.size == 1) "" else "s"} to album",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = batchMoveFolderInput,
                        onValueChange = { batchMoveFolderInput = it },
                        label = { Text("New album name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = batchMoveFolderInput.isNotBlank(),
                        onClick = {
                            val name = batchMoveFolderInput.trim()
                            showBatchMoveSheet = false
                            viewModel.moveSelectedToFolder(name)
                        }
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                if (realDestinations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Existing albums",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    realDestinations.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showBatchMoveSheet = false
                                    viewModel.moveSelectedToFolder(folder)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = folder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmBatchMoveToVault) {
        val count = uiState.selectedHashes.size
        AlertDialog(
            onDismissRequest = { confirmBatchMoveToVault = false },
            title = { Text("Move to Private Vault?") },
            text = {
                Text("Move $count selected item${if (count == 1) "" else "s"} to Private Vault? They will be hidden from the gallery and other apps until restored.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmBatchMoveToVault = false
                        viewModel.moveSelectedToVault()
                    }
                ) {
                    Text("Move to Vault")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchMoveToVault = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmBatchMoveToTrash) {
        val count = uiState.selectedHashes.size
        AlertDialog(
            onDismissRequest = { confirmBatchMoveToTrash = false },
            title = { Text("Move to Trash?") },
            text = {
                Text("Move $count selected item${if (count == 1) "" else "s"} to Trash? You can restore within 30 days from Library → Trash.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmBatchMoveToTrash = false
                        viewModel.moveSelectedToTrash()
                    }
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchMoveToTrash = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmBatchDeleteTrash) {
        AlertDialog(
            onDismissRequest = { confirmBatchDeleteTrash = false },
            title = { Text("Delete permanently?") },
            text = {
                Text("This permanently deletes ${uiState.selectedHashes.size} item${if (uiState.selectedHashes.size == 1) "" else "s"}. This can't be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmBatchDeleteTrash = false
                        viewModel.purgeSelectedFromTrash()
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmBatchDeleteTrash = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (confirmDeselectAll) {
        val count = uiState.selectedHashes.size
        AlertDialog(
            onDismissRequest = { confirmDeselectAll = false },
            title = { Text("Deselect all?") },
            text = {
                Text("This will deselect $count selected item${if (count == 1) "" else "s"}.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeselectAll = false
                        viewModel.clearSelection()
                    }
                ) {
                    Text("Deselect")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeselectAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAlbumRenameDialog && uiState.selectedFolders.size == 1) {
        AlertDialog(
            onDismissRequest = { showAlbumRenameDialog = false },
            title = { Text("Rename album") },
            text = {
                OutlinedTextField(
                    value = albumRenameInput,
                    onValueChange = { albumRenameInput = it },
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
                        showAlbumRenameDialog = false
                        viewModel.renameSelectedAlbum(name)
                    }
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAlbumRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showAlbumMoveSheet && uiState.selectedFolders.isNotEmpty()) {
        val realDestinations = folders.map { it.folderName }
            .distinct()
            .filter { it !in uiState.selectedFolders && it != "Vault (.nomedia)" }
            .sorted()
        val albumCount = uiState.selectedFolders.size

        ModalBottomSheet(
            onDismissRequest = { showAlbumMoveSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Move items from $albumCount album${if (albumCount == 1) "" else "s"} to",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = albumMoveFolderInput,
                        onValueChange = { albumMoveFolderInput = it },
                        label = { Text("New album name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = albumMoveFolderInput.isNotBlank(),
                        onClick = {
                            val name = albumMoveFolderInput.trim()
                            showAlbumMoveSheet = false
                            viewModel.moveSelectedAlbumsToFolder(name)
                        }
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                }
                if (realDestinations.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Existing albums",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                    realDestinations.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showAlbumMoveSheet = false
                                    viewModel.moveSelectedAlbumsToFolder(folder)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = folder,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmAlbumTrash && uiState.selectedFolders.isNotEmpty()) {
        val selectedFolderCount = uiState.selectedFolders.size
        val selectedMediaTotal = folders
            .filter { it.folderName in uiState.selectedFolders }
            .sumOf { it.mediaCount }
        AlertDialog(
            onDismissRequest = { confirmAlbumTrash = false },
            title = { Text("Move album items to Trash?") },
            text = {
                Text(
                    "Move $selectedMediaTotal item${if (selectedMediaTotal == 1) "" else "s"} from " +
                        "$selectedFolderCount selected album${if (selectedFolderCount == 1) "" else "s"} to Trash? " +
                        "You can restore them within 30 days from Library → Trash."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmAlbumTrash = false
                        viewModel.trashSelectedAlbums()
                    }
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAlbumTrash = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AlbumActionBar(
    canRename: Boolean,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SelectionActionButton(
                icon = Icons.Default.DriveFileRenameOutline,
                label = "Rename",
                enabled = canRename,
                onClick = onRename,
                modifier = Modifier.weight(1f)
            )
            SelectionActionButton(
                icon = Icons.AutoMirrored.Filled.DriveFileMove,
                label = "Move",
                onClick = onMove,
                modifier = Modifier.weight(1f)
            )
            SelectionActionButton(
                icon = Icons.Default.DeleteOutline,
                label = "Delete",
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = onDelete,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun SelectionActionBar(
    inTrash: Boolean,
    inVault: Boolean,
    allFavorited: Boolean,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onVaultToggle: () -> Unit,
    onTrashOrDelete: () -> Unit,
    onRestoreTrash: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (inTrash) {
                SelectionActionButton(
                    icon = Icons.Default.RestoreFromTrash,
                    label = "Restore",
                    onClick = onRestoreTrash,
                    modifier = Modifier.weight(1f)
                )
                SelectionActionButton(
                    icon = Icons.Default.DeleteForever,
                    label = "Delete",
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = onTrashOrDelete,
                    modifier = Modifier.weight(1f)
                )
            } else {
                SelectionActionButton(
                    icon = Icons.Default.Share,
                    label = "Share",
                    onClick = onShare,
                    modifier = Modifier.weight(1f)
                )
                SelectionActionButton(
                    icon = if (allFavorited) Icons.Default.Favorite else Icons.Outlined.FavoriteBorder,
                    label = if (allFavorited) "Unfav" else "Fav",
                    onClick = onToggleFavorite,
                    modifier = Modifier.weight(1f)
                )
                if (!inVault) {
                    SelectionActionButton(
                        icon = Icons.AutoMirrored.Filled.DriveFileMove,
                        label = "Move",
                        onClick = onMove,
                        modifier = Modifier.weight(1f)
                    )
                }
                SelectionActionButton(
                    icon = if (inVault) Icons.Default.LockOpen else Icons.Default.Lock,
                    label = if (inVault) "Unhide" else "Vault",
                    onClick = onVaultToggle,
                    modifier = Modifier.weight(1f)
                )
                SelectionActionButton(
                    icon = Icons.Default.DeleteOutline,
                    label = "Trash",
                    tint = MaterialTheme.colorScheme.tertiary,
                    onClick = onTrashOrDelete,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SelectionActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true
) {
    Column(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(modifier = Modifier.height(3.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun StoragePermissionsDialog(
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onRequestAllFiles: () -> Unit,
    onRequestManageMedia: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Allow file management") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Without these permissions, deleting or hiding photos can't actually move files on your device.",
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
            Button(onClick = onDismiss) {
                Text(if (hasAllFiles && hasManageMedia) "Done" else "Not now")
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AlbumsGrid(
    folders: List<FolderSummary>,
    gridState: LazyGridState,
    selectedFolders: Set<String>,
    onFolderClick: (FolderSummary) -> Unit,
    onFolderLongClick: (FolderSummary) -> Unit,
    topContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 12.dp
) {
    val haptics = LocalHapticFeedback.current
    val selectionMode = selectedFolders.isNotEmpty()

    if (folders.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "No albums yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Device folders containing photos or videos will show up here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = topContentPadding,
            bottom = bottomContentPadding
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(folders, key = { it.folderName }) { folder ->
            val coverFile = remember(folder.coverPath) { File(folder.coverPath) }
            val isSelected = folder.folderName in selectedFolders
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onFolderClick(folder) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onFolderLongClick(folder)
                        }
                    )
                    .testTag("folder_card_${folder.folderName}")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .then(
                            if (isSelected) {
                                Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                            } else {
                                Modifier
                            }
                        )
                ) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = folder.folderName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (isSelected) Modifier.alpha(0.82f) else Modifier)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(36.dp)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f))
                                )
                            )
                    )
                    if (selectionMode) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else Color.Black.copy(alpha = 0.38f)
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.9f),
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = folder.folderName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${folder.mediaCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LibraryHomeContent(
    trashedCount: Int,
    vaultCount: Int?,
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenSettings: () -> Unit,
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
            title = "Smart search & people",
            subtitle = "On-device grouping and search coming soon",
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

@Composable
private fun StorageProfilingContent(
    summary: StorageProfileSummary,
    trashItemsCount: Int,
    onRefresh: () -> Unit,
    onClearBucket: (StorageBucket) -> Unit,
    onClearAllCaches: () -> Unit,
    onEmptyTrash: () -> Unit
) {
    var confirmEmptyTrash by remember { mutableStateOf(false) }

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
                            text = "App storage • ${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)} can be cleared",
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

                // Segmented horizontal usage bar
                val nonZeroTotal = summary.totalBytes.coerceAtLeast(1L).toFloat()
                val activeSegments = summary.buckets.filter { it.bytes > 0L }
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
                            "Clear temporary files (${StorageProfiler.formatBytes(summary.reclaimableCacheBytes)})"
                        } else {
                            "No temporary files to clear"
                        }
                    )
                }
            }
        }

        // Individual category rows with one-tap delete buttons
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
                        val countLabel = bucket.itemCount?.let { "$it file${if (it == 1) "" else "s"} • " } ?: ""
                        Text(
                            text = "$countLabel${bucket.subtitle}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = StorageProfiler.formatBytes(bucket.bytes),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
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
}

@Composable
private fun SettingsContent(
    autoLockVaultOnMinimize: Boolean,
    defaultGridColumns: Int,
    themesSummary: String,
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onAutoLockChanged: (Boolean) -> Unit,
    onDefaultColumnsChanged: (Int) -> Unit,
    onOpenThemes: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onRequestManageMedia: () -> Unit,
    onOpenStorage: () -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Security",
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
            subtitle = "See app storage and clear temporary files",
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
            subtitle = "Save theme, layout, and appearance preferences",
            onClick = onExportSettings
        )
        LibraryRowCard(
            icon = Icons.Default.FileDownload,
            title = "Import settings (JSON)",
            subtitle = "Restore preferences from a saved JSON file",
            onClick = onImportSettings
        )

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

@Composable
private fun ThemesAndCustomizationsContent(
    themeMode: AppThemeMode,
    trueDarkAmoled: Boolean,
    hideBarsOnScroll: Boolean,
    liquidGlass: LiquidGlassConfig,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onTrueDarkChanged: (Boolean) -> Unit,
    onHideBarsOnScrollChanged: (Boolean) -> Unit,
    onLiquidGlassChanged: (LiquidGlassConfig, Boolean) -> Unit,
    onOpenStudio: () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Background theme",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = themeMode == mode,
                            onClick = { onThemeModeChanged(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (effectiveDark) 1f else 0.45f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "True dark (AMOLED)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (effectiveDark) {
                                "Uses pure #000000 black backgrounds for OLED displays."
                            } else {
                                "Available when Dark theme is active."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = trueDarkAmoled,
                        enabled = effectiveDark,
                        onCheckedChange = onTrueDarkChanged
                    )
                }
            }
        }

        Text(
            text = "Liquid Glass",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Liquid Glass",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (liquidGlass.enabled) {
                                "Active on floating bars & overflow menu (${liquidGlass.quality.label})."
                            } else {
                                "Off — standard Material 3 (zero extra GPU cost)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = liquidGlass.enabled,
                        onCheckedChange = { onLiquidGlassChanged(liquidGlass.copy(enabled = it), true) }
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (liquidGlass.enabled) 1f else 0.45f)
                        .clickable(enabled = liquidGlass.enabled, onClick = onOpenStudio)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Customize Liquid Glass",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (liquidGlass.enabled) {
                                "Open live studio with pinned preview, tint, blur & nav bar size"
                            } else {
                                "Turn on Liquid Glass to customize"
                            },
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

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (liquidGlass.enabled) 1f else 0.45f)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Glass on viewer bottom bar",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Applies Liquid Glass to Share/Edit/Info/Trash/More pill only. Keeps the More menu plain for readability.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = liquidGlass.viewerControlsLiquidGlass,
                        enabled = liquidGlass.enabled,
                        onCheckedChange = {
                            onLiquidGlassChanged(liquidGlass.copy(viewerControlsLiquidGlass = it), true)
                        }
                    )
                }
            }
        }

        Text(
            text = "Navigation & bars",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Hide bars while scrolling",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Slides top and bottom bars away when scrolling down quickly.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hideBarsOnScroll,
                        onCheckedChange = onHideBarsOnScrollChanged
                    )
                }

                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (liquidGlass.enabled) 1f else 0.45f)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Detach search button",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (liquidGlass.enabled) {
                                "Shows Search as a separate floating circular glass button. When off, tapping anywhere on the top bar opens search."
                            } else {
                                "Requires Liquid Glass. Tapping anywhere on the top bar still opens search."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = liquidGlass.detachSearchButton,
                        enabled = liquidGlass.enabled,
                        onCheckedChange = {
                            onLiquidGlassChanged(liquidGlass.copy(detachSearchButton = it), true)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (enabled) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAllow: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Security,
            contentDescription = null,
            tint = if (granted) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Text(
                text = "Allowed",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF4ADE80)
            )
        } else {
            FilledTonalButton(onClick = onAllow) {
                Text("Allow")
            }
        }
    }
}

@Composable
private fun PrivateVaultContent(
    activity: FragmentActivity,
    vaultAuthManager: VaultAuthManager,
    isUnlocked: Boolean,
    isCustomPinConfigured: Boolean,
    pinError: String?,
    vaultItems: List<MediaFileEntity>,
    columns: Int,
    gridState: LazyGridState,
    selectedHashes: Set<String>,
    onSelectionChanged: (Set<String>) -> Unit,
    onBiometricSuccess: () -> Unit,
    onVerifyPin: (String) -> Unit,
    onUpdatePin: (String) -> Unit,
    onLockVault: () -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }

    if (!isUnlocked) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Fingerprint,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Unlock Private Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Auto-locks whenever you leave the app. Photos here are hidden from your main gallery and other apps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    vaultAuthManager.promptBiometricUnlock(
                        activity = activity,
                        onSuccess = onBiometricSuccess,
                        onFallbackToPin = {}
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_biometric_unlock_button")
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlock with biometrics")
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it },
                label = {
                    Text(if (isCustomPinConfigured) "PIN" else "PIN (set a custom PIN after unlocking)")
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_input")
            )
            pinError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { onVerifyPin(pinInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_submit_button")
            ) {
                Text("Unlock with PIN")
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${vaultItems.size} item${if (vaultItems.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showChangePinDialog = true }) {
                        Icon(Icons.Default.Password, contentDescription = "Change PIN")
                    }
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("vault_lock_button")
                    ) {
                        Text("Lock")
                    }
                }
            }
            PinchZoomMediaGrid(
                mediaItems = vaultItems,
                columns = columns,
                highlightedFileHash = null,
                onColumnsChanged = onColumnsChanged,
                onMediaClick = onMediaClick,
                gridState = gridState,
                selectedHashes = selectedHashes,
                onSelectionChanged = onSelectionChanged,
                emptyTitle = "Vault is empty",
                emptySubtitle = "Open any photo and choose More → Move to Private Vault."
            )
        }

        if (showChangePinDialog) {
            AlertDialog(
                onDismissRequest = { showChangePinDialog = false },
                title = { Text("Change Vault PIN") },
                text = {
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { newPinInput = it },
                        label = { Text("New PIN (4+ digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdatePin(newPinInput)
                            newPinInput = ""
                            showChangePinDialog = false
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePinDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun TrashBinContent(
    trashedItems: List<MediaFileEntity>,
    columns: Int,
    gridState: LazyGridState,
    selectedHashes: Set<String>,
    onSelectionChanged: (Set<String>) -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onRestoreItem: (MediaFileEntity) -> Unit,
    onDeleteItemPermanently: (MediaFileEntity) -> Unit,
    onPurgeAll: () -> Unit
) {
    var selectedTrashItem by remember { mutableStateOf<MediaFileEntity?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Items are deleted after 30 days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (trashedItems.isNotEmpty()) {
                TextButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.testTag("trash_purge_all_button")
                ) {
                    Icon(
                        Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Empty", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        PinchZoomMediaGrid(
            mediaItems = trashedItems,
            columns = columns,
            highlightedFileHash = null,
            onColumnsChanged = onColumnsChanged,
            onMediaClick = { selectedTrashItem = it },
            gridState = gridState,
            selectedHashes = selectedHashes,
            onSelectionChanged = onSelectionChanged,
            emptyTitle = "Trash is empty",
            emptySubtitle = "Deleted photos and videos stay here for 30 days before removal."
        )
    }

    selectedTrashItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedTrashItem = null },
            title = { Text("Trashed item") },
            text = { Text("Restore this item back to your gallery or delete it permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRestoreItem(item)
                        selectedTrashItem = null
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onDeleteItemPermanently(item)
                            selectedTrashItem = null
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.tertiary)
                    }
                    TextButton(onClick = { selectedTrashItem = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This permanently deletes ${trashedItems.size} item${if (trashedItems.size == 1) "" else "s"}. This can't be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        onPurgeAll()
                    }
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
