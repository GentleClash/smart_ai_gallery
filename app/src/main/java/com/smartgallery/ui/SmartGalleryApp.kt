package com.smartgallery.ui

import android.Manifest
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartgallery.core.intent.LaunchIntentMode
import com.smartgallery.core.intent.SystemIntentHandler
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.core.settings.AppThemeMode
import com.smartgallery.core.settings.UiChromeElement
import com.smartgallery.core.settings.UiSurfaceConfig
import com.smartgallery.core.update.AppUpdateCheckResult
import com.smartgallery.core.update.AppUpdateChecker
import com.smartgallery.core.update.AppUpdateInfo
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.GalleryTab
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.LibrarySection
import com.smartgallery.ui.ViewerSource
import com.smartgallery.ui.components.LiquidGlassContainer
import com.smartgallery.ui.components.LiquidGlassStudioDialog
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.components.buildAlbumSelectionActions
import com.smartgallery.ui.components.buildMediaSelectionActions
import com.smartgallery.ui.components.resolveEffectiveGlassQuality
import com.smartgallery.ui.theme.AppMotion
import com.smartgallery.ui.viewer.DeepZoomMediaViewer
import com.smartgallery.ui.viewer.ExternalMediaViewerScreen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.ui.components.GalleryDialogState
import com.smartgallery.ui.components.MaterialActionBar
import com.smartgallery.ui.components.StoragePermissionsDialog
import com.smartgallery.ui.screens.AlbumsGrid
import com.smartgallery.ui.screens.LibraryHomeContent
import com.smartgallery.ui.screens.PrivateVaultContent
import com.smartgallery.ui.screens.SearchOverlayScreen
import com.smartgallery.ui.screens.SettingsContent
import com.smartgallery.ui.screens.StorageProfilingContent
import com.smartgallery.ui.screens.TagsScreen
import com.smartgallery.ui.screens.ThemesAndCustomizationsContent
import com.smartgallery.ui.screens.TrashBinContent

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
    val timelineSearchResults by viewModel.timelineSearchResults.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderMedia by viewModel.activeFolderMedia.collectAsStateWithLifecycle()
    val favoriteMedia by viewModel.favoriteMedia.collectAsStateWithLifecycle()
    val vaultMedia by viewModel.vaultMedia.collectAsStateWithLifecycle()
    val trashedMedia by viewModel.trashedMedia.collectAsStateWithLifecycle()
    val tagSummaries by viewModel.tagSummaries.collectAsStateWithLifecycle()
    val activeTagMedia by viewModel.activeTagMedia.collectAsStateWithLifecycle()
    val activeViewerTags by viewModel.activeViewerTags.collectAsStateWithLifecycle()

    // Hoisted grid states so closing the viewer NEVER resets scroll position
    val scope = rememberCoroutineScope()
    val timelineGridState = rememberLazyGridState()
    val albumsGridState = rememberLazyGridState()
    val folderGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()
    val tagsGridState = rememberLazyGridState()
    val tagDetailGridState = rememberLazyGridState()
    val vaultGridState = rememberLazyGridState()
    val trashGridState = rememberLazyGridState()

    var showExternalViewer by remember(launchMode) {
        mutableStateOf(launchMode is LaunchIntentMode.ExternalViewMode)
    }
    var showTopMenu by remember { mutableStateOf(false) }
    var showBatchMoveSheet by remember { mutableStateOf(false) }
    var showBatchCopySheet by remember { mutableStateOf(false) }
    var batchMoveFolderInput by remember { mutableStateOf("") }
    var backdropRefreshTick by remember { mutableIntStateOf(0) }
    var dialogState by remember { mutableStateOf<GalleryDialogState?>(null) }
    var showAlbumCopySheet by remember { mutableStateOf(false) }
    var albumCopyFolderInput by remember { mutableStateOf("") }
    var showAlbumMoveSheet by remember { mutableStateOf(false) }
    var albumMoveFolderInput by remember { mutableStateOf("") }
    var showAlbumRenameDialog by remember { mutableStateOf(false) }
    var albumRenameInput by remember { mutableStateOf("") }

    var showIgnoredAlbumsDialog by remember { mutableStateOf(false) }
    var expandedAiPluginId by remember { mutableStateOf<String?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusText by remember { mutableStateOf("Version ${BuildConfig.VERSION_NAME}") }
    var availableUpdateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var didAutoCheckUpdates by remember { mutableStateOf(false) }
    var hasInstalledAiModel by remember { mutableStateOf<Boolean?>(null) }
    var hasInstalledClipModel by remember { mutableStateOf(false) }
    var isCurrentViewerIndexedForAi by remember { mutableStateOf(false) }
    var isIndexingSingleViewerMedia by remember { mutableStateOf(false) }
    var settingsSearchActive by remember { mutableStateOf(false) }
    var settingsSearchQuery by remember { mutableStateOf("") }
    var resumeTick by remember { mutableIntStateOf(0) }

    val runUpdateCheck: (Boolean) -> Unit = { manual ->
        if (!isCheckingUpdate) {
            isCheckingUpdate = true
            if (manual) updateStatusText = "Checking for updates…"
            scope.launch {
                val res = AppUpdateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)
                isCheckingUpdate = false
                when (res) {
                    is AppUpdateCheckResult.UpdateAvailable -> {
                        availableUpdateInfo = res.info
                        updateStatusText = "Update available: ${res.info.latestTag}"
                    }
                    is AppUpdateCheckResult.UpToDate -> {
                        updateStatusText = "Up to date (v${BuildConfig.VERSION_NAME})"
                        if (manual) viewModel.showStatusMessage("You're on the latest version (v${BuildConfig.VERSION_NAME})")
                    }
                    is AppUpdateCheckResult.Error -> {
                        updateStatusText = "Version ${BuildConfig.VERSION_NAME}"
                        // Silent when auto-checking or offline; brief gentle note only on manual tap
                        if (manual) viewModel.showStatusMessage("Couldn't check for updates right now")
                    }
                }
            }
        }
    }

    LaunchedEffect(uiState.hasLoadedPreferences, uiState.activeAiModelId, uiState.librarySection) {
        if (!uiState.hasLoadedPreferences) return@LaunchedEffect
        val app = context.applicationContext as? SmartGalleryApplication
        val (anyInstalled, clipInstalled) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            if (app == null) {
                false to false
            } else {
                val installed = com.smartgallery.core.ai.AiPluginRegistry.getInstalledVariants(
                    app.modelPluginManager
                )
                val activeClip = com.smartgallery.core.ai.AiPluginRegistry.findClipVariant(uiState.activeAiModelId)
                val clipReady = activeClip != null && app.modelPluginManager.isVariantInstalledQuick(activeClip)
                installed.isNotEmpty() to clipReady
            }
        }
        hasInstalledAiModel = anyInstalled
        hasInstalledClipModel = clipInstalled
    }

    LaunchedEffect(uiState.hasLoadedPreferences, uiState.autoCheckUpdates) {
        if (uiState.hasLoadedPreferences && uiState.autoCheckUpdates && !didAutoCheckUpdates &&
            launchMode !is LaunchIntentMode.ExternalViewMode
        ) {
            didAutoCheckUpdates = true
            delay(1500L)
            runUpdateCheck(false)
        }
    }

    val aiIndexProgress by com.smartgallery.core.ai.AiIndexingStateHolder.state.collectAsStateWithLifecycle()

    val indexSingleMediaForSmartSearch: (MediaFileEntity) -> Unit = { target ->
        if (!isIndexingSingleViewerMedia && aiIndexProgress.phase != com.smartgallery.core.ai.AiIndexJobPhase.RUNNING) {
            val app = context.applicationContext as? SmartGalleryApplication
            if (app == null || hasInstalledAiModel != true) {
                viewModel.showStatusMessage("Download an AI plugin in Settings first")
            } else {
                val snap = com.smartgallery.core.ai.ThermalMonitor.readSnapshot(context)
                if (com.smartgallery.core.ai.ThermalMonitor.isTooHotForManualStart(snap)) {
                    viewModel.showStatusMessage("Phone is too hot (${String.format(Locale.US, "%.1f°C", snap.tempC)}). Wait until it cools below 38°C.")
                } else {
                    isIndexingSingleViewerMedia = true
                    viewModel.showStatusMessage("Indexing photo…")
                    com.smartgallery.core.ai.AiIndexingWorker.enqueueManualIndexing(
                        context = context,
                        modelId = null,
                        targetHashes = listOf(target.fileHash)
                    )
                }
            }
        }
    }

    LaunchedEffect(aiIndexProgress.phase) {
        if (isIndexingSingleViewerMedia && aiIndexProgress.phase != com.smartgallery.core.ai.AiIndexJobPhase.RUNNING) {
            isIndexingSingleViewerMedia = false
            aiIndexProgress.message?.let { viewModel.showStatusMessage(it) }
        }
    }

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
                    if (!activity.isChangingConfigurations) {
                        (context.applicationContext as? SmartGalleryApplication)?.mobileClipRuntime?.unloadTextSession()
                        if (uiState.autoLockVaultOnMinimize) {
                            viewModel.lockVault()
                        }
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
    val inModelsScreen = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.MODELS
    val inTags = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.TAGS
    val inFolderDetail = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder != null
    val inTrash = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.TRASH
    val inVault = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.VAULT
    val inSettings = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.SETTINGS
    val selectionMode = uiState.selectedHashes.isNotEmpty()
    val albumSelectionMode = uiState.activeTab == GalleryTab.FOLDERS &&
        uiState.selectedFolder == null &&
        uiState.selectedFolders.isNotEmpty()
    val anySelectionMode = selectionMode || albumSelectionMode
    val inSearch = uiState.isSearchActive && uiState.activeTab != GalleryTab.LIBRARY
    var searchDisplayedMedia by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var smartSearchEnabled by remember { mutableStateOf(false) }
    var openSearchWithSmartEnabled by remember { mutableStateOf(false) }
    var mustFilterTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var mayFilterTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showTagFilterSheet by remember { mutableStateOf(false) }
    var wasInSearch by remember { mutableStateOf(false) }
    var wasClipSearchActive by remember { mutableStateOf(false) }
    var resumeManualIndexingAfterSearch by remember {
        mutableStateOf<com.smartgallery.core.ai.AiIndexingWorker.Companion.ManualRunParams?>(null)
    }

    // Reset Smart Search toggle on Search exit; consume one-shot Library launch flag on open
    LaunchedEffect(inSearch) {
        if (!inSearch) {
            smartSearchEnabled = false
            mustFilterTags = emptySet()
            mayFilterTags = emptySet()
            showTagFilterSheet = false
            if (wasInSearch) {
                wasInSearch = false
                backdropRefreshTick++
            }
        } else if (!wasInSearch) {
            wasInSearch = true
            smartSearchEnabled = openSearchWithSmartEnabled
            openSearchWithSmartEnabled = false
        }
    }

    // Only pause manual indexing / block background indexing when Smart Search is explicitly ON
    // and not in exclusive `#tag` mode.
    val clipSearchActive = inSearch &&
        smartSearchEnabled &&
        hasInstalledClipModel &&
        com.smartgallery.core.tags.TagNormalizer.parseHashtagQuery(uiState.searchQuery) == null &&
        uiState.activeTab == GalleryTab.TIMELINE
    LaunchedEffect(clipSearchActive) {
        if (!wasClipSearchActive && clipSearchActive) {
            wasClipSearchActive = true
            com.smartgallery.core.ai.AiIndexingWorker.isSearchActive.set(true)
            val snap = com.smartgallery.core.ai.AiIndexingStateHolder.state.value
            if (snap.phase == com.smartgallery.core.ai.AiIndexJobPhase.RUNNING && snap.isManualRun) {
                val baseParams = com.smartgallery.core.ai.AiIndexingWorker.activeManualRun
                    ?: com.smartgallery.core.ai.AiIndexingWorker.Companion.ManualRunParams(
                        modelId = null,
                        maxImages = Int.MAX_VALUE,
                        folderName = null,
                        targetHashes = null
                    )
                val remainingMax = if (baseParams.maxImages == Int.MAX_VALUE) {
                    Int.MAX_VALUE
                } else {
                    (baseParams.maxImages - snap.processedInRun).coerceAtLeast(1)
                }
                resumeManualIndexingAfterSearch = baseParams.copy(maxImages = remainingMax)
                com.smartgallery.core.ai.AiIndexingWorker.cancelManualOnly(context, clearPendingAutoDelta = false)
                viewModel.showStatusMessage("Indexing paused while searching")
            }
        } else if (wasClipSearchActive && !clipSearchActive) {
            wasClipSearchActive = false
            // Release lazy text encoder right after Smart Search is toggled off or Search exits
            (context.applicationContext as? SmartGalleryApplication)?.mobileClipRuntime?.unloadTextSession()
            com.smartgallery.core.ai.AiIndexingWorker.isSearchActive.set(false)
            val pending = resumeManualIndexingAfterSearch
            if (pending != null) {
                com.smartgallery.core.ai.AiIndexingWorker.awaitWorkerIdle()
                if (!com.smartgallery.core.ai.AiIndexingWorker.isSearchActive.get()) {
                    resumeManualIndexingAfterSearch = null
                    com.smartgallery.core.ai.AiIndexingWorker.enqueueManualIndexing(
                        context = context,
                        modelId = pending.modelId,
                        maxImages = pending.maxImages,
                        folderName = pending.folderName,
                        targetHashes = pending.targetHashes
                    )
                    viewModel.showStatusMessage("Resuming photo indexing…")
                }
            }
        }
    }

    val tabPagerState = rememberPagerState(
        initialPage = uiState.activeTab.ordinal,
        pageCount = { GalleryTab.entries.size }
    )
    val currentActiveTab by androidx.compose.runtime.rememberUpdatedState(uiState.activeTab)
    val currentInLibrarySubScreen by androidx.compose.runtime.rememberUpdatedState(inLibrarySubScreen)
    val currentInFolderDetail by androidx.compose.runtime.rememberUpdatedState(inFolderDetail)

    LaunchedEffect(uiState.activeTab, inLibrarySubScreen) {
        val target = uiState.activeTab.ordinal
        if (tabPagerState.currentPage != target) {
            if (inLibrarySubScreen) tabPagerState.scrollToPage(target)
            else tabPagerState.animateScrollToPage(target)
        }
    }
    LaunchedEffect(tabPagerState) {
        snapshotFlow { tabPagerState.settledPage }
            .collect { page ->
                if (!tabPagerState.isScrollInProgress) {
                    val swipedTab = GalleryTab.entries.getOrNull(page) ?: return@collect
                    if (swipedTab != currentActiveTab && !currentInLibrarySubScreen && !currentInFolderDetail) {
                        viewModel.selectTab(swipedTab)
                    }
                }
            }
    }

    LaunchedEffect(uiState.activeTab, uiState.librarySection) {
        if (!inSettings && settingsSearchActive) {
            settingsSearchActive = false
            settingsSearchQuery = ""
        }
    }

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
        !showBatchCopySheet &&
        dialogState == null &&
        !showAlbumCopySheet &&
        !showAlbumMoveSheet &&
        !showAlbumRenameDialog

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
        inSearch -> searchDisplayedMedia
        uiState.activeTab == GalleryTab.TIMELINE -> timelineMedia
        inFolderDetail -> activeFolderMedia
        uiState.activeTab == GalleryTab.FAVORITES -> favoriteMedia
        inTags && uiState.selectedTag != null -> activeTagMedia
        inVault -> vaultMedia
        inTrash -> trashedMedia
        else -> emptyList()
    }

    if (selectionMode && uiState.activeViewerMedia == null) {
        BackHandler { viewModel.clearSelection() }
    } else if (albumSelectionMode && uiState.activeViewerMedia == null) {
        BackHandler { viewModel.clearFolderSelection() }
    } else if (inSettings && settingsSearchActive && uiState.activeViewerMedia == null) {
        BackHandler {
            keyboardController?.hide()
            settingsSearchActive = false
            settingsSearchQuery = ""
        }
    } else if (
        inSearch &&
        uiState.activeViewerMedia == null &&
        !showTagFilterSheet &&
        !showTopMenu &&
        !showBatchMoveSheet &&
        !showBatchCopySheet &&
        dialogState == null &&
        !showAlbumCopySheet &&
        !showAlbumMoveSheet &&
        !showAlbumRenameDialog
    ) {
        BackHandler {
            keyboardController?.hide()
            viewModel.setSearchActive(false)
        }
    }

    val topTitle = when {
        inFolderDetail -> uiState.selectedFolder.orEmpty()
        inTags && uiState.selectedTag != null -> "#${uiState.selectedTag}"
        inTags -> "Tags"
        inVault -> "Private Vault"
        inTrash -> "Trash"
        inThemesScreen -> "Themes & customizations"
        inModelsScreen && expandedAiPluginId != null -> if (BuildConfig.IS_DEV_BUILD) "Smart Search using AI (DEV)" else "Smart Search using AI"
        inModelsScreen -> if (BuildConfig.IS_DEV_BUILD) "AI models (DEV)" else "AI models"
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.STORAGE -> "Storage & cache"
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.SETTINGS -> "Settings"
        uiState.activeTab == GalleryTab.TIMELINE -> "Photos"
        uiState.activeTab == GalleryTab.FOLDERS -> "Albums"
        uiState.activeTab == GalleryTab.FAVORITES -> "Favorites"
        else -> "Library"
    }

    val effectiveGlassQuality = resolveEffectiveGlassQuality(
        context = context,
        enabled = UiSurfaceConfig.usesLiquidGlass(UiChromeElement.TOP_BAR, uiState.liquidGlass.enabled),
        requested = uiState.liquidGlass.quality
    )
    val glassActive = effectiveGlassQuality != null &&
        uiState.activeViewerMedia == null &&
        !inLibrarySubScreen
    val backdrop = rememberLayerBackdrop()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val showRecentChips = inSearch && uiState.activeTab == GalleryTab.TIMELINE && uiState.recentSearches.isNotEmpty()
    val glassContentTop = statusBarTop + 72.dp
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
            dialogState = GalleryDialogState.ConfirmDeselectAll(uiState.selectedHashes.size)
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

    // Single source of truth for both Material 3 and Liquid Glass action bars
    val favoriteHashSet = remember(favoriteMedia) {
        favoriteMedia.mapTo(HashSet(favoriteMedia.size)) { it.fileHash }
    }
    val selectedItems = remember(currentSelectableList, uiState.selectedHashes) {
        currentSelectableList.filter { it.fileHash in uiState.selectedHashes }
    }
    val allSelectedFavorited = selectedItems.isNotEmpty() && if (inVault) {
        selectedItems.all { it.isFavorite == 1 }
    } else {
        selectedItems.all { it.fileHash in favoriteHashSet }
    }
    val albumSelectionActions = buildAlbumSelectionActions(
        canRename = uiState.selectedFolders.size == 1,
        onRename = {
            albumRenameInput = uiState.selectedFolders.singleOrNull().orEmpty()
            showAlbumRenameDialog = true
        },
        onCopy = {
            albumCopyFolderInput = ""
            showAlbumCopySheet = true
        },
        onMove = {
            albumMoveFolderInput = ""
            showAlbumMoveSheet = true
        },
        onIgnore = {
            val count = uiState.selectedFolders.size
            val label = if (count == 1) "\"${uiState.selectedFolders.first()}\"" else "$count selected albums"
            dialogState = GalleryDialogState.ConfirmAlbumIgnore(label)
        },
        onDelete = {
            val folderCount = uiState.selectedFolders.size
            val mediaTotal = folders.filter { it.folderName in uiState.selectedFolders }.sumOf { it.mediaCount }
            dialogState = GalleryDialogState.ConfirmAlbumTrash(folderCount, mediaTotal)
        }
    )
    val mediaSelectionActions = buildMediaSelectionActions(
        inTrash = inTrash,
        inVault = inVault,
        allFavorited = allSelectedFavorited,
        onShare = { SystemIntentHandler.shareMultipleMedia(context, selectedItems) },
        onToggleFavorite = { viewModel.favoriteSelected(!allSelectedFavorited) },
        onCopy = {
            batchMoveFolderInput = ""
            showBatchCopySheet = true
        },
        onMove = {
            batchMoveFolderInput = ""
            showBatchMoveSheet = true
        },
        onVaultToggle = {
            if (inVault) viewModel.restoreSelectedFromVault()
            else dialogState = GalleryDialogState.ConfirmBatchMoveToVault(uiState.selectedHashes.size)
        },
        onTrashOrDelete = {
            if (inTrash) dialogState = GalleryDialogState.ConfirmBatchDeleteTrash(uiState.selectedHashes.size)
            else dialogState = GalleryDialogState.ConfirmBatchMoveToTrash(uiState.selectedHashes.size)
        },
        onRestoreTrash = { viewModel.restoreSelectedFromTrash() }
    )

    // Hoisted above AnimatedContent so outgoing screens never double-register BackHandler during transitions
    if (uiState.activeTab == GalleryTab.FOLDERS && inFolderDetail &&
        uiState.activeViewerMedia == null && !selectionMode && !inSearch
    ) {
        BackHandler {
            viewModel.selectFolder(null)
        }
    }
    if (uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection != LibrarySection.HOME &&
        uiState.activeViewerMedia == null && !selectionMode &&
        !(inSettings && settingsSearchActive) &&
        !(inThemesScreen && showLiquidGlassStudio)
    ) {
        BackHandler {
            if (inModelsScreen && expandedAiPluginId != null) {
                expandedAiPluginId = null
            } else if (inTags && uiState.selectedTag != null) {
                viewModel.selectTag(null)
            } else {
                val target = if (inThemesScreen || inModelsScreen) LibrarySection.SETTINGS else LibrarySection.HOME
                viewModel.openLibrarySection(target)
            }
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
                } else if (inSettings && settingsSearchActive) {
                    TopAppBar(
                        title = {
                            OutlinedTextField(
                                value = settingsSearchQuery,
                                onValueChange = { settingsSearchQuery = it },
                                placeholder = { Text("Search settings") },
                                singleLine = true,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp)
                                    .testTag("settings_search_input")
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    keyboardController?.hide()
                                    settingsSearchActive = false
                                    settingsSearchQuery = ""
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                            }
                        },
                        actions = {
                            if (settingsSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { settingsSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                } else {
                    val showSearchOnTab = uiState.activeTab == GalleryTab.TIMELINE ||
                        uiState.activeTab == GalleryTab.FOLDERS ||
                        uiState.activeTab == GalleryTab.FAVORITES
                    AnimatedVisibility(
                        visible = !shouldHideBars,
                        enter = AppMotion.barEnterTop,
                        exit = AppMotion.barExitTop
                    ) {
                        TopAppBar(
                            title = {
                                if (showSearchOnTab) {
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
                                } else if (inThemesScreen || inModelsScreen) {
                                    IconButton(onClick = {
                                        if (inModelsScreen && expandedAiPluginId != null) {
                                            expandedAiPluginId = null
                                        } else {
                                            viewModel.openLibrarySection(LibrarySection.SETTINGS)
                                        }
                                    }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                } else if (inLibrarySubScreen) {
                                    IconButton(onClick = {
                                        if (inTags && uiState.selectedTag != null) {
                                            viewModel.selectTag(null)
                                        } else {
                                            viewModel.openLibrarySection(LibrarySection.HOME)
                                        }
                                    }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                                    }
                                }
                            },
                            actions = {
                                if (inSettings) {
                                    IconButton(onClick = { settingsSearchActive = true }) {
                                        Icon(Icons.Default.Search, contentDescription = "Search settings")
                                    }
                                } else if (!inLibrarySubScreen) {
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
                    MaterialActionBar(actions = albumSelectionActions)
                } else if (selectionMode) {
                    MaterialActionBar(actions = mediaSelectionActions)
                } else if (!inLibrarySubScreen) {
                    AnimatedVisibility(
                        visible = !shouldHideBars,
                        enter = AppMotion.barEnterBottom,
                        exit = AppMotion.barExitBottom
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
                    .drawWithContent {
                        if (backdropRefreshTick >= 0) drawContent()
                    }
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

                HorizontalPager(
                    state = tabPagerState,
                    beyondViewportPageCount = 0,
                    userScrollEnabled = !anySelectionMode &&
                        !inFolderDetail &&
                        !inLibrarySubScreen &&
                        !inSearch &&
                        uiState.activeViewerMedia == null,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { page ->
                    when (GalleryTab.entries[page]) {
                    GalleryTab.TIMELINE -> {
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
                            AnimatedContent(
                                targetState = selectedFolder,
                                transitionSpec = {
                                    AppMotion.drillDownTransition(forward = targetState != null)
                                },
                                label = "folder_drill_down",
                                modifier = Modifier.fillMaxSize()
                            ) { activeFolder ->
                                if (activeFolder == null) {
                                    AlbumsGrid(
                                        folders = folders,
                                        gridState = albumsGridState,
                                        selectedFolders = uiState.selectedFolders,
                                        onFolderClick = {
                                            if (albumSelectionMode) viewModel.toggleFolderSelection(it.folderName)
                                            else viewModel.selectFolder(it.folderName)
                                        },
                                        onFolderLongClick = { viewModel.toggleFolderSelection(it.folderName) },
                                        onSelectionChanged = { viewModel.setSelectedFolders(it) },
                                        topContentPadding = if (glassActive) effectiveTopPad + 8.dp else 12.dp,
                                        bottomContentPadding = if (glassActive) effectiveBottomPad else 12.dp
                                    )
                                } else {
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
                                        emptySubtitle = "Photos and videos you add to $activeFolder will appear here."
                                    )
                                }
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
                        AnimatedContent(
                            targetState = uiState.librarySection,
                            transitionSpec = {
                                val depth = { section: LibrarySection ->
                                    when (section) {
                                        LibrarySection.HOME -> 0
                                        LibrarySection.THEMES, LibrarySection.MODELS -> 2
                                        else -> 1
                                    }
                                }
                                AppMotion.drillDownTransition(forward = depth(targetState) >= depth(initialState))
                            },
                            label = "library_section",
                            modifier = Modifier.fillMaxSize()
                        ) { section ->
                            when (section) {
                                LibrarySection.HOME -> {
                                    LibraryHomeContent(
                                        trashedCount = trashedMedia.size,
                                        vaultCount = if (uiState.isVaultUnlocked) vaultMedia.size else null,
                                        tagCount = tagSummaries.size,
                                        hasAllFiles = hasAllFiles,
                                        hasManageMedia = hasManageMedia,
                                        onOpenTags = { viewModel.openLibrarySection(LibrarySection.TAGS) },
                                        onOpenVault = { viewModel.openLibrarySection(LibrarySection.VAULT) },
                                        onOpenTrash = { viewModel.openLibrarySection(LibrarySection.TRASH) },
                                        onOpenStorage = { viewModel.openLibrarySection(LibrarySection.STORAGE) },
                                        onOpenSettings = { viewModel.openLibrarySection(LibrarySection.SETTINGS) },
                                        hasSmartSearchReady = hasInstalledAiModel == true && !uiState.activeAiModelId.isNullOrBlank(),
                                        onOpenSmartSearch = {
                                            if (hasInstalledAiModel == true && !uiState.activeAiModelId.isNullOrBlank()) {
                                                openSearchWithSmartEnabled = true
                                                viewModel.selectTab(GalleryTab.TIMELINE)
                                                viewModel.setSearchActive(true)
                                            } else {
                                                expandedAiPluginId = com.smartgallery.core.ai.AiPluginRegistry.MOBILECLIP2_PLUGIN_ID
                                                viewModel.openLibrarySection(LibrarySection.MODELS)
                                            }
                                        },
                                        onRequestPermissions = { viewModel.requestPermissionPrompt() },
                                        topContentPadding = if (glassActive) effectiveTopPad + 8.dp else 8.dp,
                                        bottomContentPadding = if (glassActive) effectiveBottomPad else 8.dp
                                    )
                                }

                                LibrarySection.TAGS -> {
                                    TagsScreen(
                                        tagSummaries = tagSummaries,
                                        selectedTag = uiState.selectedTag,
                                        tagMedia = activeTagMedia,
                                        gridColumns = uiState.gridColumns,
                                        tagsGridState = tagsGridState,
                                        detailGridState = tagDetailGridState,
                                        selectedHashes = uiState.selectedHashes,
                                        onTagClick = { viewModel.selectTag(it) },
                                        onRenameTag = { oldName, newName -> viewModel.renameManualTag(oldName, newName) },
                                        onDeleteTag = { tagName -> viewModel.deleteManualTagGlobally(tagName) },
                                        onColumnsChanged = { viewModel.setGridColumns(it) },
                                        onMediaClick = { handleMediaClick(it, activeTagMedia, ViewerSource.TAG) },
                                        onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                        onMediaLoadError = { viewModel.reportMissingMedia(it.fileHash) },
                                        defaultTagColorKey = uiState.defaultTagColorKey,
                                        perTagColors = uiState.perTagColors,
                                        onSetTagColor = { tagName, key -> viewModel.setTagColor(tagName, key) }
                                    )
                                }

                                LibrarySection.VAULT -> {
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
                                    TrashBinContent(
                                        trashedItems = trashedMedia,
                                        columns = uiState.gridColumns,
                                        gridState = trashGridState,
                                        selectedHashes = uiState.selectedHashes,
                                        onSelectionChanged = { viewModel.setSelectedHashes(it) },
                                        onColumnsChanged = { viewModel.setGridColumns(it) },
                                        onRestoreItem = { viewModel.restoreFromTrash(it.fileHash) },
                                        onDeleteItemPermanently = { viewModel.purgeTrashPermanently(listOf(it.fileHash)) },
                                        onPurgeAll = { viewModel.emptyAllTrash(trashedMedia.map { it.fileHash }) }
                                    )
                                }

                                LibrarySection.STORAGE -> {
                                    StorageProfilingContent(
                                        summary = uiState.storageProfile,
                                        trashItemsCount = trashedMedia.size,
                                        onRefresh = { viewModel.refreshStorageProfile() },
                                        onClearBucket = { viewModel.clearStorageBucket(it.id) },
                                        onClearAllCaches = { viewModel.clearAllCaches() },
                                        onEmptyTrash = { viewModel.emptyAllTrash(trashedMedia.map { it.fileHash }) },
                                        onUnlockVault = { viewModel.openLibrarySection(LibrarySection.VAULT) },
                                        onDeleteModels = {
                                            com.smartgallery.core.ai.AiIndexingWorker.cancelAll(context)
                                            val app = context.applicationContext as? SmartGalleryApplication
                                            app?.mobileClipRuntime?.unloadTextSession()
                                            app?.inferenceCrashGuard?.reset()
                                            viewModel.setActiveAiModelId(null)
                                            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                                val dao = SmartGalleryDatabase.getInstance(context).galleryDao()
                                                com.smartgallery.core.ai.AiPluginRegistry.ALL_PLUGINS
                                                    .flatMap { it.variants }
                                                    .forEach { v ->
                                                        if (v.config is com.smartgallery.core.ai.ClipModelConfig) {
                                                            dao.deleteEmbeddingsForModel(v.modelId)
                                                            dao.clearFailuresForModel(v.modelId)
                                                        } else if (v.config is com.smartgallery.core.ai.OcrModelConfig) {
                                                            dao.deleteOcrForModel(v.modelId)
                                                            dao.clearIndexStatusBit(v.indexBitmaskFlag)
                                                        }
                                                    }
                                            }
                                            viewModel.clearStorageBucket(com.smartgallery.core.storage.StorageBucketId.AI_MODELS)
                                        }
                                    )
                                }

                                LibrarySection.SETTINGS -> {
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
                                    val launchExport = {
                                        val ym = SimpleDateFormat("yyyy-MM", Locale.US).format(Date())
                                        exportSettingsLauncher.launch("smart-ai-gallery-settings-$ym.json")
                                    }
                                    val aiModelsSummary = com.smartgallery.core.ai.AiPluginRegistry
                                        .findVariant(uiState.activeAiModelId)?.variantLabel
                                        ?: "Not installed • Optional offline models"
                                    SettingsContent(
                                        autoLockVaultOnMinimize = uiState.autoLockVaultOnMinimize,
                                        defaultGridColumns = uiState.gridColumns,
                                        themesSummary = "$themeLabel • $glassSummary",
                                        aiModelsSummary = aiModelsSummary,
                                        ignoredAlbumsCount = uiState.ignoredFolders.size,
                                        autoCheckUpdates = uiState.autoCheckUpdates,
                                        isCheckingUpdate = isCheckingUpdate,
                                        updateStatusText = updateStatusText,
                                        hasAllFiles = hasAllFiles,
                                        hasManageMedia = hasManageMedia,
                                        searchActive = settingsSearchActive,
                                        searchQuery = settingsSearchQuery,
                                        liquidGlassEnabled = uiState.liquidGlass.enabled,
                                        defaultTagColorKey = uiState.defaultTagColorKey,
                                        onOpenTags = {
                                            settingsSearchActive = false
                                            settingsSearchQuery = ""
                                            viewModel.openLibrarySection(LibrarySection.TAGS)
                                        },
                                        onAutoLockChanged = { viewModel.setAutoLockVaultOnMinimize(it) },
                                        onDefaultColumnsChanged = { viewModel.setGridColumns(it, persistDefault = true) },
                                        onOpenIgnoredAlbums = { showIgnoredAlbumsDialog = true },
                                        onAutoCheckUpdatesChanged = { viewModel.setAutoCheckUpdates(it) },
                                        onCheckForUpdates = { runUpdateCheck(true) },
                                        onOpenThemes = {
                                            settingsSearchActive = false
                                            settingsSearchQuery = ""
                                            viewModel.openLibrarySection(LibrarySection.THEMES)
                                        },
                                        onOpenModels = {
                                            settingsSearchActive = false
                                            settingsSearchQuery = ""
                                            expandedAiPluginId = null
                                            viewModel.openLibrarySection(LibrarySection.MODELS)
                                        },
                                        onOpenLiquidGlassStudio = {
                                            if (uiState.liquidGlass.enabled) {
                                                showLiquidGlassStudio = true
                                            } else {
                                                settingsSearchActive = false
                                                settingsSearchQuery = ""
                                                viewModel.openLibrarySection(LibrarySection.THEMES)
                                            }
                                        },
                                        onRequestAllFiles = { SystemIntentHandler.requestManageExternalStorage(context) },
                                        onRequestManageMedia = { SystemIntentHandler.requestManageMediaPermission(context) },
                                        onOpenStorage = {
                                            settingsSearchActive = false
                                            settingsSearchQuery = ""
                                            viewModel.openLibrarySection(LibrarySection.STORAGE)
                                        },
                                        onExportSettings = launchExport,
                                        onImportSettings = {
                                            importSettingsLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        }
                                    )
                                }

                                LibrarySection.THEMES -> {
                                    ThemesAndCustomizationsContent(
                                        themeMode = uiState.themeMode,
                                        trueDarkAmoled = uiState.trueDarkAmoled,
                                        hideBarsOnScroll = uiState.hideBarsOnScroll,
                                        liquidGlass = uiState.liquidGlass,
                                        defaultTagColorKey = uiState.defaultTagColorKey,
                                        onDefaultTagColorChanged = { viewModel.setDefaultTagColorKey(it) },
                                        onOpenTags = { viewModel.openLibrarySection(LibrarySection.TAGS) },
                                        onThemeModeChanged = { viewModel.setThemeMode(it) },
                                        onTrueDarkChanged = { viewModel.setTrueDarkAmoled(it) },
                                        onHideBarsOnScrollChanged = { viewModel.setHideBarsOnScroll(it) },
                                        onLiquidGlassChanged = { cfg, persist -> viewModel.updateLiquidGlassConfig(cfg, persist) },
                                        onOpenStudio = { showLiquidGlassStudio = true }
                                    )
                                }

                                LibrarySection.MODELS -> {
                                    com.smartgallery.ui.ai.AiModelsScreen(
                                        activeModelId = uiState.activeAiModelId,
                                        scheduleMode = uiState.aiIndexingScheduleMode,
                                        visionBackendName = uiState.aiVisionBackend,
                                        textBackendName = uiState.aiTextBackend,
                                        visionOptProfileName = uiState.aiVisionOptProfile,
                                        textOptProfileName = uiState.aiTextOptProfile,
                                        availableFolders = folders.map { it.folderName },
                                        ignoredFolders = uiState.ignoredFolders,
                                        expandedPluginId = expandedAiPluginId,
                                        onExpandPlugin = { expandedAiPluginId = it },
                                        onSetActiveModel = { viewModel.setActiveAiModelId(it) },
                                        onSetScheduleMode = { viewModel.setAiIndexingScheduleMode(it) },
                                        onSetVisionBackend = { viewModel.setAiVisionBackend(it.name) },
                                        onSetTextBackend = { viewModel.setAiTextBackend(it.name) },
                                        onSetVisionOptProfile = { viewModel.setAiVisionOptProfile(it.name) },
                                        onSetTextOptProfile = { viewModel.setAiTextOptProfile(it.name) },
                                        onStatusMessage = { viewModel.showStatusMessage(it) }
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }


        // Keep Liquid Glass chrome mounted behind opaque SearchOverlayScreen so drawBackdrop never loses its LayerBackdrop subscription
        if (glassActive) {
            GalleryGlassOverlays(
                backdrop = backdrop,
                quality = effectiveGlassQuality,
                uiState = uiState,
                topTitle = topTitle,
                anySelectionMode = anySelectionMode,
                albumSelectionMode = albumSelectionMode,
                selectionMode = selectionMode,
                inFolderDetail = inFolderDetail,
                inSearch = inSearch,
                barsHideProgress = barsHideProgress,
                topBarHidePx = topBarHidePx,
                bottomBarHidePx = bottomBarHidePx,
                showTopMenu = showTopMenu,
                onShowTopMenuChange = { showTopMenu = it },
                folders = folders,
                albumSelectionActions = albumSelectionActions,
                mediaSelectionActions = mediaSelectionActions,
                onSelectAllMedia = handleSelectAllClick,
                onTimelineReselected = handleTimelineTabClick,
                onFoldersReselected = handleFoldersTabClick,
                onFavoritesReselected = handleFavoritesTabClick,
                onLibraryReselected = handleLibraryTabClick,
                viewModel = viewModel
            )
        }

        // Dedicated full-screen Search overlay (plain Material 3, scoped to active tab/album)
        GallerySearchOverlayHost(
            inSearch = inSearch,
            inFolderDetail = inFolderDetail,
            uiState = uiState,
            folders = folders,
            tagSummaries = tagSummaries,
            timelineSearchResults = timelineSearchResults,
            activeFolderMedia = activeFolderMedia,
            favoriteMedia = favoriteMedia,
            mediaSelectionActions = mediaSelectionActions,
            albumSelectionActions = albumSelectionActions,
            smartSearchEnabled = smartSearchEnabled,
            hasInstalledClipModel = hasInstalledClipModel,
            onToggleSmartSearch = { smartSearchEnabled = !smartSearchEnabled },
            mustFilterTags = mustFilterTags,
            mayFilterTags = mayFilterTags,
            onApplyTagFilters = { must, may ->
                mustFilterTags = must
                mayFilterTags = may
            },
            showFilterSheet = showTagFilterSheet,
            onOpenFilterSheet = { showTagFilterSheet = true },
            onDismissFilterSheet = { showTagFilterSheet = false },
            onSelectAllMedia = handleSelectAllClick,
            onDisplayedMediaChanged = { searchDisplayedMedia = it },
            viewModel = viewModel
        )


        // Full-screen Viewer overlay with smooth expand/collapse transition (preserves exact scroll position!)
        val activeViewerMedia = uiState.activeViewerMedia
        var lastViewerMedia by remember { mutableStateOf<MediaFileEntity?>(null) }
        var lastViewerList by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
        if (activeViewerMedia != null) {
            lastViewerMedia = activeViewerMedia
            lastViewerList = if (inSearch) {
                uiState.activeViewerList
            } else {
                when (uiState.activeViewerSource) {
                    ViewerSource.TIMELINE -> timelineMedia
                    ViewerSource.FOLDER -> activeFolderMedia
                    ViewerSource.FAVORITES -> favoriteMedia
                    ViewerSource.TAG -> activeTagMedia
                    ViewerSource.VAULT -> vaultMedia
                    null -> uiState.activeViewerList
                }
            }.ifEmpty { uiState.activeViewerList.ifEmpty { listOf(activeViewerMedia) } }
        }
        AnimatedVisibility(
            visible = activeViewerMedia != null,
            enter = AppMotion.viewerEnter,
            exit = AppMotion.viewerExit,
            modifier = Modifier.fillMaxSize()
        ) {
            val viewerMedia = activeViewerMedia ?: lastViewerMedia
            if (viewerMedia != null) {
                LaunchedEffect(
                    viewerMedia.fileHash,
                    uiState.activeAiModelId,
                    hasInstalledAiModel,
                    aiIndexProgress.phase,
                    aiIndexProgress.modelProgressMap
                ) {
                    val app = context.applicationContext as? SmartGalleryApplication
                    if (app == null || hasInstalledAiModel != true ||
                        viewerMedia.isPrivate != 0 || viewerMedia.isTrashed != 0 ||
                        viewerMedia.mimeType.startsWith("video/", ignoreCase = true)
                    ) {
                        isCurrentViewerIndexedForAi = false
                    } else {
                        val dao = SmartGalleryDatabase.getInstance(context).galleryDao()
                        isCurrentViewerIndexedForAi = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val installed = com.smartgallery.core.ai.AiPluginRegistry.getInstalledVariants(
                                app.modelPluginManager
                            )
                            installed.isNotEmpty() && installed.all { v ->
                                when (v.config) {
                                    is com.smartgallery.core.ai.ClipModelConfig ->
                                        dao.getEmbedding(viewerMedia.fileHash, v.modelId) != null
                                    is com.smartgallery.core.ai.OcrModelConfig ->
                                        dao.getOcrByHash(viewerMedia.fileHash) != null
                                }
                            }
                        }
                    }
                }
                val viewerList = lastViewerList.ifEmpty { listOf(viewerMedia) }
                DeepZoomMediaViewer(
                    mediaItems = viewerList,
                    activeMedia = viewerMedia,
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
                    canIndexForAi = hasInstalledAiModel == true,
                    isCurrentMediaIndexedForAi = isCurrentViewerIndexedForAi,
                    isIndexingSingleMedia = isIndexingSingleViewerMedia,
                    onIndexForSmartSearch = indexSingleMediaForSmartSearch,
                    activeMediaTags = activeViewerTags,
                    allTagSummaries = tagSummaries,
                    perTagColors = uiState.perTagColors,
                    defaultTagColorKey = uiState.defaultTagColorKey,
                    tagFeedbackMessage = uiState.tagFeedbackMessage,
                    onAddTag = { target, rawTag -> viewModel.addManualTag(target.fileHash, rawTag) },
                    onRemoveTag = { target, tagName -> viewModel.removeManualTag(target.fileHash, tagName) },
                    liquidGlassConfig = uiState.liquidGlass
                )
            }
        }

        if (showLiquidGlassStudio) {
            LiquidGlassStudioDialog(
                config = uiState.liquidGlass,
                onConfigChange = { cfg, persist -> viewModel.updateLiquidGlassConfig(cfg, persist) },
                onReset = { viewModel.resetLiquidGlassDefaults() },
                onDismiss = { showLiquidGlassStudio = false }
            )
        }

        // Auto-dismissing floating bottom toast with optional Undo action
        var lastStatusMessage by remember { mutableStateOf("") }
        var lastUndoLabel by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(uiState.statusBannerMessage, uiState.statusBannerUndo) {
            val msg = uiState.statusBannerMessage
            if (msg != null) {
                lastStatusMessage = msg
                val undo = uiState.statusBannerUndo
                lastUndoLabel = undo?.label
                delay(if (undo != null) 4500L else 2800L)
                viewModel.clearStatusBanner()
            }
        }

        AnimatedVisibility(
            visible = uiState.statusBannerMessage != null,
            enter = AppMotion.toastEnter,
            exit = AppMotion.toastExit,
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
            val undoAction = uiState.statusBannerUndo
            if (glassActive && UiSurfaceConfig.usesLiquidGlass(UiChromeElement.TOAST, uiState.liquidGlass.enabled)) {
                val fgColor = if (com.smartgallery.ui.components.isLightGlassSurface(uiState.liquidGlass, extraOpacity = 0.16f)) {
                    Color(0xFF0F172A)
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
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
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = lastStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = fgColor,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (undoAction != null && lastUndoLabel != null) {
                            Text(
                                text = lastUndoLabel.orEmpty(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.runStatusBannerUndo() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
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
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = lastStatusMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (undoAction != null && lastUndoLabel != null) {
                            Text(
                                text = lastUndoLabel.orEmpty(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.inversePrimary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.runStatusBannerUndo() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    // Keep unused reference clean for lifecycle re-reads
    @Suppress("UNUSED_EXPRESSION")
    resumeTick


    val showSmartSearchPromo = uiState.hasLoadedPreferences &&
        !uiState.smartSearchPromoDismissed &&
        hasInstalledAiModel == false &&
        uiState.activeAiModelId.isNullOrBlank() &&
        hasAllFiles &&
        launchMode !is LaunchIntentMode.ExternalViewMode &&
        availableUpdateInfo == null &&
        uiState.activeViewerMedia == null &&
        !inModelsScreen

    GalleryDialogHost(
        uiState = uiState,
        folders = folders,
        dialogState = dialogState,
        onDismissDialog = { dialogState = null },
        showBatchMoveSheet = showBatchMoveSheet,
        onDismissBatchMoveSheet = { showBatchMoveSheet = false },
        showBatchCopySheet = showBatchCopySheet,
        onDismissBatchCopySheet = { showBatchCopySheet = false },
        showAlbumMoveSheet = showAlbumMoveSheet,
        onDismissAlbumMoveSheet = { showAlbumMoveSheet = false },
        showAlbumCopySheet = showAlbumCopySheet,
        onDismissAlbumCopySheet = { showAlbumCopySheet = false },
        showAlbumRenameDialog = showAlbumRenameDialog,
        albumRenameInput = albumRenameInput,
        onAlbumRenameInputChange = { albumRenameInput = it },
        onDismissAlbumRenameDialog = { showAlbumRenameDialog = false },
        showIgnoredAlbumsDialog = showIgnoredAlbumsDialog,
        onDismissIgnoredAlbumsDialog = { showIgnoredAlbumsDialog = false },
        availableUpdateInfo = availableUpdateInfo,
        onDismissUpdateInfo = { availableUpdateInfo = null },
        showSmartSearchPromo = showSmartSearchPromo,
        onCheckOutSmartSearch = {
            viewModel.dismissSmartSearchPromo()
            expandedAiPluginId = com.smartgallery.core.ai.AiPluginRegistry.MOBILECLIP2_PLUGIN_ID
            viewModel.openLibrarySection(LibrarySection.MODELS)
        },
        onDismissSmartSearchPromo = { viewModel.dismissSmartSearchPromo() },
        viewModel = viewModel
    )
}
