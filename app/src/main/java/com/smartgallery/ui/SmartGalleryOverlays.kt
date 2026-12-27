package com.smartgallery.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.core.ai.AiPluginRegistry
import com.smartgallery.core.ai.DevVerificationRunner
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.core.settings.LiquidGlassQuality
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.BarActionSpec
import com.smartgallery.ui.components.LiquidGlassActionBarPill
import com.smartgallery.ui.components.LiquidGlassBottomNavPill
import com.smartgallery.ui.components.LiquidGlassTopBarPill
import com.smartgallery.ui.screens.SearchOverlayScreen
import com.smartgallery.ui.theme.AppMotion
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale

/**
 * Floating Liquid Glass top and bottom bars. Kept mounted behind opaque [SearchOverlayScreen]
 * so `drawBackdrop` never loses its [LayerBackdrop] subscription.
 */
@Composable
fun BoxScope.GalleryGlassOverlays(
    backdrop: LayerBackdrop,
    quality: LiquidGlassQuality,
    uiState: GalleryUiState,
    topTitle: String,
    anySelectionMode: Boolean,
    albumSelectionMode: Boolean,
    selectionMode: Boolean,
    inFolderDetail: Boolean,
    inSearch: Boolean,
    barsHideProgress: Float,
    topBarHidePx: Float,
    bottomBarHidePx: Float,
    showTopMenu: Boolean,
    onShowTopMenuChange: (Boolean) -> Unit,
    folders: List<FolderSummary>,
    albumSelectionActions: List<BarActionSpec>,
    mediaSelectionActions: List<BarActionSpec>,
    onSelectAllMedia: () -> Unit,
    onTimelineReselected: () -> Unit,
    onFoldersReselected: () -> Unit,
    onFavoritesReselected: () -> Unit,
    onLibraryReselected: () -> Unit,
    viewModel: GalleryViewModel
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    Column(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .graphicsLayer {
                translationY = -topBarHidePx * barsHideProgress
                alpha = if (inSearch) 0f else (1f - barsHideProgress * 1.15f).coerceIn(0f, 1f)
            }
    ) {
        LiquidGlassTopBarPill(
            backdrop = backdrop,
            quality = quality,
            config = uiState.liquidGlass,
            title = topTitle,
            selectionMode = anySelectionMode,
            selectedCount = if (albumSelectionMode) uiState.selectedFolders.size else uiState.selectedHashes.size,
            isSearchActive = false,
            searchQuery = uiState.searchQuery,
            showBack = inFolderDetail,
            showSearchButton = uiState.activeTab == GalleryTab.TIMELINE ||
                uiState.activeTab == GalleryTab.FOLDERS ||
                uiState.activeTab == GalleryTab.FAVORITES,
            onBack = { viewModel.selectFolder(null) },
            onClearSelection = {
                if (albumSelectionMode) viewModel.clearFolderSelection() else viewModel.clearSelection()
            },
            onSelectAll = {
                if (albumSelectionMode) viewModel.selectAllFolders(folders) else onSelectAllMedia()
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
            onOpenMenu = { onShowTopMenuChange(true) },
            overflowMenuContent = {
                // Overflow menu stays plain Material 3 per UiSurfaceConfig.TOP_OVERFLOW_MENU
                DropdownMenu(
                    expanded = showTopMenu,
                    onDismissRequest = { onShowTopMenuChange(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text("Refresh media") },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                        onClick = {
                            onShowTopMenuChange(false)
                            viewModel.syncMediaStore(fromUserPull = true)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        onClick = {
                            onShowTopMenuChange(false)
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
                                onShowTopMenuChange(false)
                                viewModel.setGridColumns(cols, persistDefault = true)
                            }
                        )
                    }
                }
            }
        )
    }

    if (albumSelectionMode) {
        LiquidGlassActionBarPill(
            actions = albumSelectionActions,
            backdrop = backdrop,
            quality = quality,
            config = uiState.liquidGlass,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { alpha = if (inSearch) 0f else 1f }
        )
    } else if (selectionMode) {
        LiquidGlassActionBarPill(
            actions = mediaSelectionActions,
            backdrop = backdrop,
            quality = quality,
            config = uiState.liquidGlass,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer { alpha = if (inSearch) 0f else 1f }
        )
    } else {
        LiquidGlassBottomNavPill(
            backdrop = backdrop,
            quality = quality,
            config = uiState.liquidGlass,
            activeTab = uiState.activeTab,
            onTabSelected = { tab -> viewModel.selectTab(tab) },
            onTabReselected = { tab ->
                when (tab) {
                    GalleryTab.TIMELINE -> onTimelineReselected()
                    GalleryTab.FOLDERS -> onFoldersReselected()
                    GalleryTab.FAVORITES -> onFavoritesReselected()
                    GalleryTab.LIBRARY -> onLibraryReselected()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .graphicsLayer {
                    translationY = bottomBarHidePx * barsHideProgress
                    alpha = if (inSearch) 0f else (1f - barsHideProgress * 1.15f).coerceIn(0f, 1f)
                }
        )
    }
}

/**
 * Full-screen plain Material 3 search overlay with debounced on-device Smart Search wiring.
 */
@Composable
fun GallerySearchOverlayHost(
    inSearch: Boolean,
    inFolderDetail: Boolean,
    uiState: GalleryUiState,
    folders: List<FolderSummary>,
    timelineSearchResults: List<MediaFileEntity>,
    activeFolderMedia: List<MediaFileEntity>,
    favoriteMedia: List<MediaFileEntity>,
    viewModel: GalleryViewModel
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var lastSearchQuery by remember { mutableStateOf("") }
    var lastSearchPlaceholder by remember { mutableStateOf("Search photos or albums") }
    var lastSearchIsAlbumName by remember { mutableStateOf(false) }
    var lastSearchShowRecents by remember { mutableStateOf(false) }
    var lastSearchFolders by remember { mutableStateOf<List<FolderSummary>>(emptyList()) }
    var lastSearchMedia by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var semanticHits by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var semanticStatusHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(
        inSearch,
        uiState.activeTab,
        uiState.searchQuery,
        uiState.activeAiModelId,
        uiState.aiTextBackend,
        uiState.aiTextOptProfile,
        uiState.ignoredFolders
    ) {
        val q = uiState.searchQuery.trim()
        val variant = AiPluginRegistry.findVariant(uiState.activeAiModelId)
        val app = context.applicationContext as? SmartGalleryApplication
        if (!inSearch || uiState.activeTab != GalleryTab.TIMELINE || q.length < 2 || variant == null || app == null ||
            !app.modelPluginManager.isVariantInstalledQuick(variant)
        ) {
            semanticHits = emptyList()
            semanticStatusHint = null
            return@LaunchedEffect
        }
        delay(450L)
        semanticStatusHint = if (BuildConfig.IS_DEV_BUILD) "AI search…" else "Smart search…"
        val backend = if (BuildConfig.IS_DEV_BUILD) {
            OrtBackend.entries.firstOrNull { it.name == uiState.aiTextBackend }
                ?: variant.fixedTextBackend
        } else {
            variant.fixedTextBackend
        }
        val opt = if (BuildConfig.IS_DEV_BUILD) {
            OrtOptProfile.entries.firstOrNull { it.name == uiState.aiTextOptProfile }
                ?: variant.fixedTextOptProfile
        } else {
            variant.fixedTextOptProfile
        }
        val dao = SmartGalleryDatabase.getInstance(context).galleryDao()
        val result = runCatching {
            val runner = DevVerificationRunner(
                context = context,
                pluginManager = app.modelPluginManager,
                runtime = app.mobileClipRuntime,
                dao = dao
            )
            runner.semanticSearch(
                variant = variant,
                query = q,
                backend = backend,
                optProfile = opt,
                topK = 24,
                minScore = 0.18f,
                ignoredFolders = uiState.ignoredFolders
            )
        }
        result.onSuccess { scoredHits ->
            semanticHits = scoredHits.map { it.media }
            semanticStatusHint = if (BuildConfig.IS_DEV_BUILD) {
                if (scoredHits.isNotEmpty()) {
                    val topScore = String.format(Locale.US, "%.3f", scoredHits.first().score)
                    "AI search (${variant.variantLabel}): ${scoredHits.size} match(es), top $topScore"
                } else {
                    "AI search (${variant.variantLabel}): 0 matches ≥ 0.18"
                }
            } else if (scoredHits.isNotEmpty()) {
                "Smart search: ${scoredHits.size} match(es)"
            } else {
                null
            }
        }.onFailure { err ->
            semanticHits = emptyList()
            semanticStatusHint = if (BuildConfig.IS_DEV_BUILD) {
                "AI search error: ${err.message ?: err.javaClass.simpleName}"
            } else {
                null
            }
        }
    }

    if (inSearch) {
        val q = uiState.searchQuery.trim()
        val isAlbumNameSearch = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder == null
        lastSearchQuery = uiState.searchQuery
        lastSearchIsAlbumName = isAlbumNameSearch
        lastSearchShowRecents = uiState.activeTab == GalleryTab.TIMELINE
        lastSearchPlaceholder = when {
            isAlbumNameSearch -> "Search album names"
            inFolderDetail -> "Search in ${uiState.selectedFolder}"
            uiState.activeTab == GalleryTab.FAVORITES -> "Search favorites"
            else -> "Search photos or albums"
        }
        lastSearchFolders = remember(folders, q, isAlbumNameSearch) {
            if (!isAlbumNameSearch || q.isEmpty()) emptyList()
            else folders.filter { it.folderName.contains(q, ignoreCase = true) }
        }
        lastSearchMedia = remember(
            uiState.activeTab,
            inFolderDetail,
            q,
            timelineSearchResults,
            semanticHits,
            activeFolderMedia,
            favoriteMedia
        ) {
            if (q.isEmpty() || isAlbumNameSearch) {
                emptyList()
            } else when {
                inFolderDetail -> activeFolderMedia.filter {
                    File(it.filePath).name.contains(q, ignoreCase = true)
                }
                uiState.activeTab == GalleryTab.FAVORITES -> favoriteMedia.filter {
                    File(it.filePath).name.contains(q, ignoreCase = true) ||
                        it.folderName.contains(q, ignoreCase = true)
                }
                else -> {
                    if (semanticHits.isEmpty()) {
                        timelineSearchResults
                    } else {
                        val seen = HashSet<String>(timelineSearchResults.size + semanticHits.size)
                        buildList {
                            for (m in timelineSearchResults) {
                                if (seen.add(m.fileHash)) add(m)
                            }
                            for (m in semanticHits) {
                                if (seen.add(m.fileHash)) add(m)
                            }
                        }
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = inSearch,
        enter = AppMotion.searchOverlayEnter,
        exit = AppMotion.searchOverlayExit,
        modifier = Modifier.fillMaxSize()
    ) {
        SearchOverlayScreen(
            query = lastSearchQuery,
            placeholder = lastSearchPlaceholder,
            isAlbumNameSearch = lastSearchIsAlbumName,
            showRecentChips = lastSearchShowRecents,
            recentSearches = uiState.recentSearches,
            matchedFolders = lastSearchFolders,
            matchedMedia = lastSearchMedia,
            gridColumns = uiState.gridColumns,
            statusHint = semanticStatusHint,
            onQueryChange = { viewModel.updateSearchQuery(it) },
            onSubmitQuery = { query ->
                if (uiState.activeTab == GalleryTab.TIMELINE) {
                    viewModel.recordRecentSearch(query)
                }
                keyboardController?.hide()
            },
            onRemoveRecent = { viewModel.removeRecentSearch(it) },
            onClearRecents = { viewModel.clearRecentSearches() },
            onColumnsChanged = { viewModel.setGridColumns(it) },
            onFolderClick = { folder ->
                keyboardController?.hide()
                viewModel.setSearchActive(false)
                viewModel.selectFolder(folder.folderName)
            },
            onMediaClick = { media ->
                keyboardController?.hide()
                val q = lastSearchQuery.trim()
                if (uiState.activeTab == GalleryTab.TIMELINE && q.isNotEmpty()) {
                    viewModel.recordRecentSearch(q)
                }
                viewModel.openMediaViewer(media, lastSearchMedia, ViewerSource.TIMELINE)
            },
            onClose = {
                keyboardController?.hide()
                viewModel.setSearchActive(false)
            }
        )
    }
}
