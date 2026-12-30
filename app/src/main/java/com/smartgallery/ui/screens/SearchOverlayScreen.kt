package com.smartgallery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.UiSurfaceConfig
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.BarActionSpec
import com.smartgallery.ui.components.MaterialActionBar
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.components.RecentSearchChipsStrip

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
    smartSearchEnabled: Boolean = false,
    showSmartSearchToggle: Boolean = false,
    onToggleSmartSearch: () -> Unit = {},
    activeFilterCount: Int = 0,
    showFilterButton: Boolean = false,
    onOpenFilterSheet: () -> Unit = {},
    isTagMode: Boolean = false,
    isFilterActive: Boolean = false,
    hasMoreSemantic: Boolean = false,
    isLoadingMoreSemantic: Boolean = false,
    semanticLoadedCount: Int = 0,
    semanticTotalCount: Int = 0,
    onLoadMoreSemantic: () -> Unit = {},
    statusHint: String? = null,
    textMatchSnippets: Map<String, String> = emptyMap(),
    tagPillLabels: Map<String, String> = emptyMap(),
    tagPillPrimaryTags: Map<String, String> = emptyMap(),
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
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
                            .padding(end = if (showFilterButton && !isAlbumNameSearch) 2.dp else 8.dp)
                            .focusRequester(focusRequester)
                            .testTag("timeline_search_input")
                    )
                    if (showFilterButton && !isAlbumNameSearch) {
                        IconButton(onClick = onOpenFilterSheet) {
                            BadgedBox(
                                badge = {
                                    if (activeFilterCount > 0) {
                                        Badge { Text(activeFilterCount.toString()) }
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Filter by tags",
                                    tint = if (activeFilterCount > 0) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                if (!isAlbumNameSearch && (showSmartSearchToggle || isTagMode || isFilterActive)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showSmartSearchToggle) {
                            val toggleAlpha = if (isTagMode) 0.45f else 1f
                            val tintColor = if (smartSearchEnabled && !isTagMode) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.alpha(toggleAlpha)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = tintColor,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Smart Search",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (smartSearchEnabled && !isTagMode) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1
                                )
                                Switch(
                                    checked = smartSearchEnabled,
                                    onCheckedChange = { if (!isTagMode) onToggleSmartSearch() },
                                    enabled = !isTagMode,
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        uncheckedBorderColor = MaterialTheme.colorScheme.outline
                                    )
                                )
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (isTagMode) {
                            Text(
                                text = "Tags only",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        } else if (isFilterActive) {
                            FilterChip(
                                selected = true,
                                onClick = onOpenFilterSheet,
                                label = {
                                    Text("$activeFilterCount tag filter${if (activeFilterCount == 1) "" else "s"}")
                                }
                            )
                        }
                    }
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
                    trimmed.isEmpty() && !isFilterActive -> {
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
                        val emptySubtitle = when {
                            trimmed.isEmpty() && isFilterActive -> "No photos match the selected tag filters."
                            isTagMode -> "No photos match tag \"$trimmed\"."
                            else -> "Nothing matches \"$trimmed\"."
                        }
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
                            tagPillLabels = tagPillLabels,
                            tagPillPrimaryTags = tagPillPrimaryTags,
                            perTagColors = perTagColors,
                            defaultTagColorKey = defaultTagColorKey,
                            topContentPadding = 4.dp,
                            bottomContentPadding = 16.dp,
                            emptyTitle = "No results",
                            emptySubtitle = emptySubtitle,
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
