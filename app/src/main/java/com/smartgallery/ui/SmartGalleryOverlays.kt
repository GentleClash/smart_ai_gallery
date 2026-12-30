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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.smartgallery.BuildConfig
import com.smartgallery.SmartGalleryApplication
import com.smartgallery.core.ai.AiPluginRegistry
import com.smartgallery.core.ai.OrtBackend
import com.smartgallery.core.ai.OrtOptProfile
import com.smartgallery.core.ai.AiSearchDefaults
import com.smartgallery.core.ai.RankedSemanticHit
import com.smartgallery.core.ai.SemanticSearchHit
import com.smartgallery.core.ai.UnifiedSearchResult
import com.smartgallery.core.settings.LiquidGlassQuality
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.BarActionSpec
import com.smartgallery.ui.components.LiquidGlassActionBarPill
import com.smartgallery.ui.components.LiquidGlassBottomNavPill
import com.smartgallery.ui.components.LiquidGlassTopBarPill
import com.smartgallery.ui.components.TagFilterSheet
import com.smartgallery.ui.screens.SearchOverlayScreen
import com.smartgallery.ui.theme.AppMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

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
 * Full-screen plain Material 3 search overlay with opt-in on-device Smart Search wiring,
 * exclusive `#tag` mode, Must/May tag filters, scroll-paginated CLIP results, live removal
 * of trashed/vaulted/deleted items, and Home-style selection/action bars.
 */
@Composable
fun GallerySearchOverlayHost(
    inSearch: Boolean,
    inFolderDetail: Boolean,
    uiState: GalleryUiState,
    folders: List<FolderSummary>,
    tagSummaries: List<TagSummary>,
    timelineSearchResults: List<MediaFileEntity>,
    activeFolderMedia: List<MediaFileEntity>,
    favoriteMedia: List<MediaFileEntity>,
    mediaSelectionActions: List<BarActionSpec>,
    albumSelectionActions: List<BarActionSpec>,
    smartSearchEnabled: Boolean,
    hasInstalledClipModel: Boolean,
    onToggleSmartSearch: () -> Unit,
    mustFilterTags: Set<String>,
    mayFilterTags: Set<String>,
    onApplyTagFilters: (Set<String>, Set<String>) -> Unit,
    showFilterSheet: Boolean,
    onOpenFilterSheet: () -> Unit,
    onDismissFilterSheet: () -> Unit,
    onSelectAllMedia: () -> Unit,
    onDisplayedMediaChanged: (List<MediaFileEntity>) -> Unit,
    viewModel: GalleryViewModel
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val removedSearchHashes by viewModel.removedSearchHashes.collectAsStateWithLifecycle()

    var lastSearchQuery by remember { mutableStateOf("") }
    var lastSearchPlaceholder by remember { mutableStateOf("Search photos or albums") }
    var lastSearchIsAlbumName by remember { mutableStateOf(false) }
    var lastSearchShowRecents by remember { mutableStateOf(false) }
    var lastSearchIsTagMode by remember { mutableStateOf(false) }
    var lastSearchFilterActive by remember { mutableStateOf(false) }
    var lastSearchFolders by remember { mutableStateOf<List<FolderSummary>>(emptyList()) }
    var lastSearchMedia by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var lastSearchTextSnippets by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lastSearchTagPills by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var lastSearchTagPrimaryNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var ocrResult by remember { mutableStateOf(UnifiedSearchResult()) }

    // Tag filter resolution (Must = AND, May = OR, intersected when both are present)
    val filterKey = remember(mustFilterTags, mayFilterTags) { mustFilterTags to mayFilterTags }
    val isFilterActive = mustFilterTags.isNotEmpty() || mayFilterTags.isNotEmpty()
    val activeFilterCount = mustFilterTags.size + mayFilterTags.size
    var resolvedFilterKey by remember { mutableStateOf<Pair<Set<String>, Set<String>>>(emptySet<String>() to emptySet()) }
    var resolvedFilterHashes by remember { mutableStateOf<Set<String>?>(null) }
    var zeroTextFilterMedia by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var zeroTextFilterTags by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }

    LaunchedEffect(inSearch, mustFilterTags, mayFilterTags) {
        if (!inSearch || (mustFilterTags.isEmpty() && mayFilterTags.isEmpty())) {
            resolvedFilterKey = filterKey
            resolvedFilterHashes = null
            zeroTextFilterMedia = emptyList()
            zeroTextFilterTags = emptyMap()
            return@LaunchedEffect
        }
        val hashes = viewModel.resolveTagFilterHashes(mustFilterTags, mayFilterTags)
        val filterMedia = if (!hashes.isNullOrEmpty()) {
            viewModel.getPublicMediaByHashesOrdered(hashes)
        } else {
            emptyList()
        }
        val filterTagMap = if (filterMedia.isNotEmpty()) {
            viewModel.getMatchedTagsForHashes(
                hashes = filterMedia.map { it.fileHash },
                filterTags = mustFilterTags + mayFilterTags
            )
        } else {
            emptyMap()
        }
        resolvedFilterHashes = hashes
        zeroTextFilterMedia = filterMedia
        zeroTextFilterTags = filterTagMap
        resolvedFilterKey = filterKey
    }

    // Avoid flashing unfiltered items during the brief SQLite lookup right after Apply
    val effectiveFilterHashes: Set<String>? = when {
        !isFilterActive -> null
        resolvedFilterKey == filterKey -> resolvedFilterHashes
        else -> emptySet()
    }

    // Tag matches (supports multi-hashtag `#goa #rec` AND mode + priority bucket #1 for normal queries)
    var tagMatchedMedia by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var tagMatchedNames by remember { mutableStateOf<Map<String, List<String>>>(emptyMap()) }

    LaunchedEffect(
        inSearch,
        uiState.activeTab,
        uiState.selectedFolder,
        uiState.searchQuery,
        uiState.ignoredFolders,
        effectiveFilterHashes
    ) {
        val q = uiState.searchQuery.trim()
        val isAlbumNameSearch = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder == null
        if (!inSearch || isAlbumNameSearch || q.isEmpty()) {
            tagMatchedMedia = emptyList()
            tagMatchedNames = emptyMap()
            return@LaunchedEffect
        }
        val hashtagTokens = TagNormalizer.parseHashtagQuery(q)
        val (rawMedia, rawTagMap) = when {
            hashtagTokens != null -> viewModel.searchMediaByHashtagTokens(hashtagTokens)
            else -> viewModel.searchMediaByTagPrefix(q)
        }
        val favoriteSet = if (uiState.activeTab == GalleryTab.FAVORITES) {
            favoriteMedia.mapTo(HashSet(favoriteMedia.size)) { it.fileHash }
        } else {
            null
        }
        val scopedMedia = rawMedia.filter { item ->
            (item.folderName !in uiState.ignoredFolders) &&
                (!inFolderDetail || item.folderName == uiState.selectedFolder) &&
                (favoriteSet == null || item.fileHash in favoriteSet) &&
                (effectiveFilterHashes == null || item.fileHash in effectiveFilterHashes)
        }
        val scopedHashes = scopedMedia.mapTo(HashSet(scopedMedia.size)) { it.fileHash }
        tagMatchedMedia = scopedMedia
        tagMatchedNames = rawTagMap.filterKeys { it in scopedHashes }
    }

    // Retained raw ranked CLIP hits so filter edits re-slice without re-running the Text encoder
    var rawRankedSemanticHits by remember { mutableStateOf<List<RankedSemanticHit>>(emptyList()) }
    var rankedSemanticHits by remember { mutableStateOf<List<RankedSemanticHit>>(emptyList()) }
    var semanticHits by remember { mutableStateOf<List<SemanticSearchHit>>(emptyList()) }
    var semanticLoadedCursor by remember { mutableIntStateOf(0) }
    var isLoadingMoreSemantic by remember { mutableStateOf(false) }
    var semanticError by remember { mutableStateOf<String?>(null) }
    var isSemanticSearching by remember { mutableStateOf(false) }
    var semanticQueryGeneration by remember { mutableIntStateOf(0) }

    // Fast offline OCR search (skipped in `#tag` exclusive mode)
    LaunchedEffect(
        inSearch,
        uiState.activeTab,
        uiState.selectedFolder,
        uiState.searchQuery,
        uiState.ignoredFolders,
        effectiveFilterHashes
    ) {
        val q = uiState.searchQuery.trim()
        val isTagMode = TagNormalizer.parseHashtagQuery(q) != null
        val isAlbumNameSearch = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder == null
        val app = context.applicationContext as? SmartGalleryApplication
        if (!inSearch || isAlbumNameSearch || isTagMode || q.isEmpty() || app == null) {
            ocrResult = UnifiedSearchResult()
            return@LaunchedEffect
        }
        delay(AiSearchDefaults.OCR_DEBOUNCE_MS)
        val folderScope = if (inFolderDetail) uiState.selectedFolder else null
        val favSet = if (uiState.activeTab == GalleryTab.FAVORITES) {
            favoriteMedia.mapTo(HashSet(favoriteMedia.size)) { it.fileHash }
        } else {
            null
        }
        val allowed = when {
            favSet != null && effectiveFilterHashes != null -> favSet intersect effectiveFilterHashes
            favSet != null -> favSet
            else -> effectiveFilterHashes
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

    // Semantic MobileCLIP2 search (opt-in via Smart Search toggle; skipped in `#tag` mode)
    LaunchedEffect(
        inSearch,
        smartSearchEnabled,
        uiState.activeTab,
        uiState.searchQuery,
        uiState.activeAiModelId,
        uiState.aiTextBackend,
        uiState.aiTextOptProfile,
        uiState.ignoredFolders
    ) {
        val gen = ++semanticQueryGeneration
        val q = uiState.searchQuery.trim()
        val isTagMode = TagNormalizer.parseHashtagQuery(q) != null
        val variant = AiPluginRegistry.findClipVariant(uiState.activeAiModelId)
        val clip = variant?.clipConfig
        val app = context.applicationContext as? SmartGalleryApplication
        if (!inSearch || !smartSearchEnabled || isTagMode || uiState.activeTab != GalleryTab.TIMELINE ||
            q.length < 2 || variant == null || clip == null || app == null ||
            !app.modelPluginManager.isVariantInstalledQuick(variant)
        ) {
            rawRankedSemanticHits = emptyList()
            rankedSemanticHits = emptyList()
            semanticHits = emptyList()
            semanticLoadedCursor = 0
            isLoadingMoreSemantic = false
            semanticError = null
            isSemanticSearching = false
            return@LaunchedEffect
        }
        delay(AiSearchDefaults.SEMANTIC_DEBOUNCE_MS)
        isSemanticSearching = true
        semanticError = null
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
        val (ranked, err) = app.unifiedSearchCoordinator.searchSemanticRanked(
            query = q,
            clipVariant = variant,
            clipBackend = backend,
            clipOptProfile = opt,
            ignoredFolders = uiState.ignoredFolders,
            maxHits = AiSearchDefaults.MAX_SEMANTIC_HITS,
            minScore = AiSearchDefaults.MIN_SEMANTIC_SCORE,
            relativeCutoff = AiSearchDefaults.SEMANTIC_RELATIVE_CUTOFF
        )
        if (gen != semanticQueryGeneration) return@LaunchedEffect
        rawRankedSemanticHits = ranked
        semanticError = err
        isSemanticSearching = false
    }

    // Apply tag filter allowed hash set BEFORE slicing pagination pages (36 initial / +24 on scroll)
    LaunchedEffect(rawRankedSemanticHits, effectiveFilterHashes, semanticQueryGeneration) {
        val gen = semanticQueryGeneration
        val app = context.applicationContext as? SmartGalleryApplication
        val filtered = if (effectiveFilterHashes == null) {
            rawRankedSemanticHits
        } else {
            rawRankedSemanticHits.filter { it.fileHash in effectiveFilterHashes }
        }
        rankedSemanticHits = filtered
        val firstEnd = minOf(AiSearchDefaults.INITIAL_SEMANTIC_PAGE, filtered.size)
        val firstPage = if (firstEnd > 0 && app != null) {
            app.unifiedSearchCoordinator.hydrateSemanticPage(filtered.subList(0, firstEnd))
        } else {
            emptyList()
        }
        if (gen == semanticQueryGeneration) {
            semanticHits = firstPage
            semanticLoadedCursor = firstEnd
            isLoadingMoreSemantic = false
        }
    }

    val loadMoreSemantic: () -> Unit = {
        val app = context.applicationContext as? SmartGalleryApplication
        val start = semanticLoadedCursor
        val total = rankedSemanticHits.size
        val gen = semanticQueryGeneration
        if (app != null && !isLoadingMoreSemantic && !isSemanticSearching && start < total) {
            isLoadingMoreSemantic = true
            val end = minOf(start + AiSearchDefaults.SEMANTIC_PAGE_SIZE, total)
            val slice = rankedSemanticHits.subList(start, end)
            scope.launch {
                val page = app.unifiedSearchCoordinator.hydrateSemanticPage(slice)
                if (gen == semanticQueryGeneration) {
                    val existing = semanticHits.mapTo(HashSet(semanticHits.size)) { it.media.fileHash }
                    semanticHits = semanticHits + page.filter { existing.add(it.media.fileHash) }
                    semanticLoadedCursor = end
                }
                if (gen == semanticQueryGeneration) {
                    isLoadingMoreSemantic = false
                }
            }
        }
    }

    val visibleRankedCount = remember(rankedSemanticHits, removedSearchHashes) {
        if (removedSearchHashes.isEmpty()) rankedSemanticHits.size
        else rankedSemanticHits.count { it.fileHash !in removedSearchHashes }
    }
    val visibleLoadedSemanticCount = remember(semanticHits, removedSearchHashes) {
        if (removedSearchHashes.isEmpty()) semanticHits.size
        else semanticHits.count { it.media.fileHash !in removedSearchHashes }
    }
    val visibleSemanticHits = remember(semanticHits, removedSearchHashes) {
        if (removedSearchHashes.isEmpty()) semanticHits
        else semanticHits.filterNot { it.media.fileHash in removedSearchHashes }
    }
    val visibleOcrExact = remember(ocrResult.ocrExactMatches, removedSearchHashes) {
        if (removedSearchHashes.isEmpty()) ocrResult.ocrExactMatches
        else ocrResult.ocrExactMatches.filterNot { it.fileHash in removedSearchHashes }
    }
    val visibleOcrPrefix = remember(ocrResult.ocrPrefixMatches, removedSearchHashes) {
        if (removedSearchHashes.isEmpty()) ocrResult.ocrPrefixMatches
        else ocrResult.ocrPrefixMatches.filterNot { it.fileHash in removedSearchHashes }
    }
    val visibleOcrCount = visibleOcrExact.size + visibleOcrPrefix.size

    val semanticStatusHint = remember(
        smartSearchEnabled,
        isSemanticSearching,
        semanticError,
        visibleRankedCount
    ) {
        if (!smartSearchEnabled) return@remember null
        when {
            isSemanticSearching -> "Smart search…"
            semanticError != null && BuildConfig.IS_DEV_BUILD -> "Smart search error: $semanticError"
            visibleRankedCount > 0 -> {
                val noun = if (visibleRankedCount == 1) "match" else "matches"
                "Smart search: $visibleRankedCount $noun"
            }
            else -> null
        }
    }

    val combinedHint = remember(
        lastSearchIsTagMode,
        visibleOcrCount,
        ocrResult.ocrError,
        semanticStatusHint
    ) {
        if (lastSearchIsTagMode) return@remember null
        val textPart = when {
            visibleOcrCount > 0 -> "Text match: $visibleOcrCount"
            ocrResult.ocrError != null && BuildConfig.IS_DEV_BUILD -> "OCR search error: ${ocrResult.ocrError}"
            else -> null
        }
        listOfNotNull(textPart, semanticStatusHint).joinToString(" • ").ifEmpty { null }
    }

    if (inSearch) {
        val q = uiState.searchQuery.trim()
        val isAlbumNameSearch = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder == null
        val isTagMode = !isAlbumNameSearch && TagNormalizer.parseHashtagQuery(q) != null
        lastSearchQuery = uiState.searchQuery
        lastSearchIsAlbumName = isAlbumNameSearch
        lastSearchIsTagMode = isTagMode
        lastSearchFilterActive = !isAlbumNameSearch && isFilterActive
        lastSearchShowRecents = uiState.activeTab == GalleryTab.TIMELINE
        lastSearchPlaceholder = when {
            isAlbumNameSearch -> "Search album names"
            inFolderDetail -> "Search in ${uiState.selectedFolder}"
            uiState.activeTab == GalleryTab.FAVORITES -> "Search favorites"
            else -> "Search photos, #tags, or albums"
        }
        lastSearchFolders = remember(folders, q, isAlbumNameSearch) {
            if (!isAlbumNameSearch || q.isEmpty()) emptyList()
            else folders.filter { it.folderName.contains(q, ignoreCase = true) }
        }
        lastSearchTextSnippets = if (q.isEmpty() || isAlbumNameSearch || isTagMode) {
            emptyMap()
        } else {
            ocrResult.textMatchSnippets
        }
        val pillPair = remember(
            isAlbumNameSearch,
            q,
            isFilterActive,
            tagMatchedNames,
            zeroTextFilterTags
        ) {
            if (isAlbumNameSearch) {
                emptyMap<String, String>() to emptyMap<String, String>()
            } else {
                val labels = LinkedHashMap<String, String>()
                val primaries = LinkedHashMap<String, String>()
                if (isFilterActive) {
                    zeroTextFilterTags.forEach { (hash, tags) ->
                        TagNormalizer.formatPillLabel(tags)?.let {
                            labels[hash] = it
                            primaries[hash] = tags.first()
                        }
                    }
                }
                if (q.isNotEmpty()) {
                    tagMatchedNames.forEach { (hash, tags) ->
                        TagNormalizer.formatPillLabel(tags)?.let {
                            labels[hash] = it
                            primaries[hash] = tags.first()
                        }
                    }
                }
                labels to primaries
            }
        }
        lastSearchTagPills = pillPair.first
        lastSearchTagPrimaryNames = pillPair.second
        lastSearchMedia = remember(
            uiState.activeTab,
            uiState.selectedFolder,
            uiState.ignoredFolders,
            inFolderDetail,
            q,
            isTagMode,
            isFilterActive,
            smartSearchEnabled,
            effectiveFilterHashes,
            zeroTextFilterMedia,
            tagMatchedMedia,
            timelineSearchResults,
            visibleOcrExact,
            visibleOcrPrefix,
            visibleSemanticHits,
            activeFolderMedia,
            favoriteMedia,
            removedSearchHashes
        ) {
            if (isAlbumNameSearch || (q.isEmpty() && !isFilterActive)) {
                emptyList()
            } else if (isTagMode) {
                if (removedSearchHashes.isEmpty()) tagMatchedMedia
                else tagMatchedMedia.filterNot { it.fileHash in removedSearchHashes }
            } else if (q.isEmpty()) {
                val favoriteSet = if (uiState.activeTab == GalleryTab.FAVORITES) {
                    favoriteMedia.mapTo(HashSet(favoriteMedia.size)) { it.fileHash }
                } else {
                    null
                }
                zeroTextFilterMedia.filter { item ->
                    item.fileHash !in removedSearchHashes &&
                        item.folderName !in uiState.ignoredFolders &&
                        (!inFolderDetail || item.folderName == uiState.selectedFolder) &&
                        (favoriteSet == null || item.fileHash in favoriteSet)
                }
            } else {
                // Strict normal query priority:
                // (1) Tag matches → (2) Filename/folder → (3) OCR text → (4) CLIP semantic (when ON)
                val filenameFolderMatches = when {
                    inFolderDetail -> activeFolderMedia.filter {
                        File(it.filePath).name.contains(q, ignoreCase = true)
                    }
                    uiState.activeTab == GalleryTab.FAVORITES -> favoriteMedia.filter {
                        File(it.filePath).name.contains(q, ignoreCase = true) ||
                            it.folderName.contains(q, ignoreCase = true)
                    }
                    else -> timelineSearchResults.filter {
                        File(it.filePath).name.contains(q, ignoreCase = true) ||
                            it.folderName.contains(q, ignoreCase = true)
                    }
                }
                val seen = HashSet<String>()
                val merged = ArrayList<MediaFileEntity>()
                fun appendList(list: List<MediaFileEntity>) {
                    for (item in list) {
                        if (effectiveFilterHashes != null && item.fileHash !in effectiveFilterHashes) continue
                        if (item.fileHash in removedSearchHashes) continue
                        if (seen.add(item.fileHash)) merged.add(item)
                    }
                }
                appendList(tagMatchedMedia)
                appendList(filenameFolderMatches)
                appendList(visibleOcrExact)
                appendList(visibleOcrPrefix)
                if (smartSearchEnabled && uiState.activeTab == GalleryTab.TIMELINE) {
                    appendList(visibleSemanticHits.map { it.media })
                }
                merged
            }
        }
    }

    LaunchedEffect(inSearch, lastSearchMedia) {
        onDisplayedMediaChanged(if (inSearch) lastSearchMedia else emptyList())
    }

    AnimatedVisibility(
        visible = inSearch,
        enter = AppMotion.searchOverlayEnter,
        exit = AppMotion.searchOverlayExit,
        modifier = Modifier.fillMaxSize()
    ) {
        val showSmartSearchToggle = !lastSearchIsAlbumName &&
            uiState.activeTab == GalleryTab.TIMELINE &&
            hasInstalledClipModel
        val hasMoreSemantic = showSmartSearchToggle &&
            smartSearchEnabled &&
            !lastSearchIsTagMode &&
            semanticLoadedCursor < rankedSemanticHits.size
        SearchOverlayScreen(
            query = lastSearchQuery,
            placeholder = lastSearchPlaceholder,
            isAlbumNameSearch = lastSearchIsAlbumName,
            showRecentChips = lastSearchShowRecents,
            recentSearches = uiState.recentSearches,
            matchedFolders = lastSearchFolders,
            matchedMedia = lastSearchMedia,
            gridColumns = uiState.gridColumns,
            selectedHashes = uiState.selectedHashes,
            selectedFolders = uiState.selectedFolders,
            mediaSelectionActions = mediaSelectionActions,
            albumSelectionActions = albumSelectionActions,
            onMediaSelectionChanged = { viewModel.setSelectedHashes(it) },
            onFolderSelectionChanged = { viewModel.setSelectedFolders(it) },
            onToggleFolderSelection = { viewModel.toggleFolderSelection(it) },
            onClearSelection = {
                if (lastSearchIsAlbumName) viewModel.clearFolderSelection() else viewModel.clearSelection()
            },
            onSelectAll = {
                if (lastSearchIsAlbumName) viewModel.selectAllFolders(lastSearchFolders) else onSelectAllMedia()
            },
            smartSearchEnabled = smartSearchEnabled,
            showSmartSearchToggle = showSmartSearchToggle,
            onToggleSmartSearch = onToggleSmartSearch,
            activeFilterCount = activeFilterCount,
            showFilterButton = !lastSearchIsAlbumName,
            onOpenFilterSheet = onOpenFilterSheet,
            isTagMode = lastSearchIsTagMode,
            isFilterActive = lastSearchFilterActive,
            hasMoreSemantic = hasMoreSemantic,
            isLoadingMoreSemantic = isLoadingMoreSemantic,
            semanticLoadedCount = visibleLoadedSemanticCount,
            semanticTotalCount = visibleRankedCount,
            onLoadMoreSemantic = loadMoreSemantic,
            statusHint = combinedHint,
            textMatchSnippets = lastSearchTextSnippets,
            tagPillLabels = lastSearchTagPills,
            tagPillPrimaryTags = lastSearchTagPrimaryNames,
            perTagColors = uiState.perTagColors,
            defaultTagColorKey = uiState.defaultTagColorKey,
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
                viewModel.clearSelection()
                viewModel.clearFolderSelection()
                viewModel.setSearchActive(false)
            }
        )
    }

    if (showFilterSheet && inSearch) {
        TagFilterSheet(
            allTags = tagSummaries,
            initialMustTags = mustFilterTags,
            initialMayTags = mayFilterTags,
            perTagColors = uiState.perTagColors,
            defaultTagColorKey = uiState.defaultTagColorKey,
            onApply = { must, may ->
                onApplyTagFilters(must, may)
                onDismissFilterSheet()
            },
            onDismiss = onDismissFilterSheet
        )
    }
}
