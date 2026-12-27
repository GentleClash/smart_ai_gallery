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
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.core.settings.LiquidGlassQuality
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
    var lastSearchTextSnippets by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var ocrResult by remember { mutableStateOf(com.smartgallery.core.ai.UnifiedSearchResult()) }
    var semanticResult by remember { mutableStateOf(com.smartgallery.core.ai.UnifiedSearchResult()) }
    var semanticStatusHint by remember { mutableStateOf<String?>(null) }

    // Fast offline OCR search (FTS4 MATCH for Latin/English, LIKE fallback for Chinese/Japanese)
    LaunchedEffect(
        inSearch,
        uiState.activeTab,
        uiState.selectedFolder,
        uiState.searchQuery,
        uiState.ignoredFolders
    ) {
        val q = uiState.searchQuery.trim()
        val isAlbumNameSearch = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder == null
        val app = context.applicationContext as? SmartGalleryApplication
        if (!inSearch || isAlbumNameSearch || q.isEmpty() || app == null) {
            ocrResult = com.smartgallery.core.ai.UnifiedSearchResult()
            return@LaunchedEffect
        }
        delay(120L)
        val folderScope = if (inFolderDetail) uiState.selectedFolder else null
        val allowed = if (uiState.activeTab == GalleryTab.FAVORITES) {
            favoriteMedia.map { it.fileHash }.toSet()
        } else {
            null
        }
        ocrResult = app.unifiedSearchCoordinator.searchAiAndOcr(
            query = q,
            clipVariant = null,
            clipBackend = null,
            clipOptProfile = null,
            folderName = folderScope,
            ignoredFolders = uiState.ignoredFolders,
            allowedHashes = allowed,
            runSemantic = false
        )
    }

    // Semantic MobileCLIP2 search (debounced on Timeline when CLIP is installed)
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
        val variant = AiPluginRegistry.findClipVariant(uiState.activeAiModelId)
        val clip = variant?.clipConfig
        val app = context.applicationContext as? SmartGalleryApplication
        if (!inSearch || uiState.activeTab != GalleryTab.TIMELINE || q.length < 2 || variant == null || clip == null || app == null ||
            !app.modelPluginManager.isVariantInstalledQuick(variant)
        ) {
            semanticResult = com.smartgallery.core.ai.UnifiedSearchResult()
            semanticStatusHint = null
            return@LaunchedEffect
        }
        delay(450L)
        semanticStatusHint = if (BuildConfig.IS_DEV_BUILD) "AI search…" else "Smart search…"
        val backend = if (BuildConfig.IS_DEV_BUILD) {
            OrtBackend.entries.firstOrNull { it.name == uiState.aiTextBackend }
                ?: clip.fixedTextBackend
        } else {
            clip.fixedTextBackend
        }
        val opt = if (BuildConfig.IS_DEV_BUILD) {
            OrtOptProfile.entries.firstOrNull { it.name == uiState.aiTextOptProfile }
                ?: clip.fixedTextOptProfile
        } else {
            clip.fixedTextOptProfile
        }
        val res = app.unifiedSearchCoordinator.searchAiAndOcr(
            query = q,
            clipVariant = variant,
            clipBackend = backend,
            clipOptProfile = opt,
            ignoredFolders = uiState.ignoredFolders,
            runSemantic = true,
            semanticTopK = 24,
            semanticMinScore = 0.18f
        )
        semanticResult = res
        semanticStatusHint = when {
            res.semanticError != null && BuildConfig.IS_DEV_BUILD ->
                "AI search error: ${res.semanticError}"
            BuildConfig.IS_DEV_BUILD && res.semanticHits.isNotEmpty() -> {
                val topScore = String.format(Locale.US, "%.3f", res.semanticHits.first().score)
                "AI search (${variant.variantLabel}): ${res.semanticHits.size} match(es), top $topScore"
            }
            BuildConfig.IS_DEV_BUILD ->
                "AI search (${variant.variantLabel}): 0 matches ≥ 0.18"
            res.semanticHits.isNotEmpty() ->
                "Smart search: ${res.semanticHits.size} match(es)"
            else -> null
        }
    }

    val combinedHint = remember(ocrResult.totalOcrCount, ocrResult.ocrError, semanticStatusHint) {
        val textPart = when {
            ocrResult.totalOcrCount > 0 -> "Text match: ${ocrResult.totalOcrCount}"
            ocrResult.ocrError != null && BuildConfig.IS_DEV_BUILD -> "OCR search error: ${ocrResult.ocrError}"
            else -> null
        }
        listOfNotNull(textPart, semanticStatusHint).joinToString(" • ").ifEmpty { null }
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
        lastSearchTextSnippets = if (q.isEmpty() || isAlbumNameSearch) {
            emptyMap()
        } else {
            ocrResult.textMatchSnippets
        }
        lastSearchMedia = remember(
            uiState.activeTab,
            inFolderDetail,
            q,
            timelineSearchResults,
            ocrResult,
            semanticResult,
            activeFolderMedia,
            favoriteMedia
        ) {
            if (q.isEmpty() || isAlbumNameSearch) {
                emptyList()
            } else {
                val mergedOcrAndSemantic = com.smartgallery.core.ai.UnifiedSearchResult(
                    ocrExactMatches = ocrResult.ocrExactMatches,
                    ocrPrefixMatches = ocrResult.ocrPrefixMatches,
                    semanticHits = if (uiState.activeTab == GalleryTab.TIMELINE) semanticResult.semanticHits else emptyList(),
                    textMatchSnippets = ocrResult.textMatchSnippets
                )
                val lexical = when {
                    inFolderDetail -> activeFolderMedia.filter {
                        File(it.filePath).name.contains(q, ignoreCase = true)
                    }
                    uiState.activeTab == GalleryTab.FAVORITES -> favoriteMedia.filter {
                        File(it.filePath).name.contains(q, ignoreCase = true) ||
                            it.folderName.contains(q, ignoreCase = true)
                    }
                    else -> timelineSearchResults
                }
                mergedOcrAndSemantic.mergeWithLexical(lexical)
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
            statusHint = combinedHint,
            textMatchSnippets = lastSearchTextSnippets,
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
