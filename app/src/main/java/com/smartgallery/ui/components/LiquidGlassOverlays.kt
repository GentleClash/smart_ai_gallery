package com.smartgallery.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.smartgallery.core.settings.LiquidGlassQuality
import com.smartgallery.ui.GalleryTab

private val GlassDarkTint = Color(0xFF141418).copy(alpha = 0.56f)
private val GlassSheetTint = Color(0xFF16161B).copy(alpha = 0.72f)
private val GlassActivePill = Color(0xFF93C5FD).copy(alpha = 0.24f)

/**
 * Floating Liquid Glass top navigation / toolbar / search pill.
 * Used strictly on top-level gallery tabs when Liquid Glass is active.
 */
@Composable
fun LiquidGlassTopBarPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    title: String,
    selectionMode: Boolean,
    selectedCount: Int,
    isSearchActive: Boolean,
    searchQuery: String,
    showBack: Boolean,
    showSearchButton: Boolean,
    onBack: () -> Unit,
    onClearSelection: () -> Unit,
    onSelectAll: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassContainer(
        shape = RoundedCornerShape(29.dp),
        backdrop = backdrop,
        quality = quality,
        tintColor = GlassDarkTint,
        blurRadius = 12.dp,
        refractionHeight = 14.dp,
        refractionAmount = 20.dp,
        shadowRadius = 16.dp,
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(56.dp)
    ) {
        when {
            selectionMode -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onClearSelection) {
                        Icon(Icons.Default.Close, contentDescription = "Clear selection", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onSelectAll) {
                        Icon(Icons.Default.SelectAll, contentDescription = "Select all", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            isSearchActive -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onCloseSearch) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search photos or albums",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("timeline_search_input")
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = if (showBack) 6.dp else 20.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showBack) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (showSearchButton) {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    IconButton(onClick = onOpenMenu) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

/**
 * Floating Liquid Glass bottom navigation capsule.
 * Only 1 glass layer wraps the entire bar (never 1 per tab item).
 */
@Composable
fun LiquidGlassBottomNavPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    activeTab: GalleryTab,
    onTimelineClick: () -> Unit,
    onFoldersClick: () -> Unit,
    onFavoritesClick: () -> Unit,
    onLibraryClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassContainer(
        shape = RoundedCornerShape(32.dp),
        backdrop = backdrop,
        quality = quality,
        tintColor = GlassDarkTint,
        blurRadius = 12.dp,
        refractionHeight = 16.dp,
        refractionAmount = 22.dp,
        shadowRadius = 20.dp,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(64.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            GlassNavItem(
                selected = activeTab == GalleryTab.TIMELINE,
                icon = if (activeTab == GalleryTab.TIMELINE) Icons.Filled.PhotoLibrary else Icons.Outlined.PhotoLibrary,
                label = "Photos",
                onClick = onTimelineClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tab_timeline")
            )
            GlassNavItem(
                selected = activeTab == GalleryTab.FOLDERS,
                icon = if (activeTab == GalleryTab.FOLDERS) Icons.Filled.Folder else Icons.Outlined.Folder,
                label = "Albums",
                onClick = onFoldersClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tab_folders")
            )
            GlassNavItem(
                selected = activeTab == GalleryTab.FAVORITES,
                icon = if (activeTab == GalleryTab.FAVORITES) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = "Favorites",
                onClick = onFavoritesClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tab_favorites")
            )
            GlassNavItem(
                selected = activeTab == GalleryTab.LIBRARY,
                icon = Icons.Outlined.VideoLibrary,
                label = "Library",
                onClick = onLibraryClick,
                modifier = Modifier
                    .weight(1f)
                    .testTag("nav_tab_library")
            )
        }
    }
}

@Composable
private fun GlassNavItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) GlassActivePill else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Floating Liquid Glass selection action pill (replaces bottom nav while multi-selecting).
 */
@Composable
fun LiquidGlassSelectionActionPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    allFavorited: Boolean,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onVault: () -> Unit,
    onTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    LiquidGlassContainer(
        shape = RoundedCornerShape(32.dp),
        backdrop = backdrop,
        quality = quality,
        tintColor = GlassDarkTint,
        blurRadius = 12.dp,
        refractionHeight = 16.dp,
        refractionAmount = 22.dp,
        shadowRadius = 20.dp,
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .fillMaxWidth()
            .height(64.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            GlassNavItem(selected = false, icon = Icons.Default.Share, label = "Share", onClick = onShare, modifier = Modifier.weight(1f))
            GlassNavItem(
                selected = allFavorited,
                icon = if (allFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = if (allFavorited) "Unfav" else "Fav",
                onClick = onToggleFavorite,
                modifier = Modifier.weight(1f)
            )
            GlassNavItem(selected = false, icon = Icons.AutoMirrored.Filled.DriveFileMove, label = "Move", onClick = onMove, modifier = Modifier.weight(1f))
            GlassNavItem(selected = false, icon = Icons.Default.Lock, label = "Vault", onClick = onVault, modifier = Modifier.weight(1f))
            GlassNavItem(selected = false, icon = Icons.Default.DeleteOutline, label = "Trash", onClick = onTrash, modifier = Modifier.weight(1f))
        }
    }
}

/**
 * Contextual overflow menu rendered in-window over the shared [Backdrop] so it genuinely refracts
 * the gallery behind it (standard Android DropdownMenu popup windows cannot read LayerBackdrop).
 */
@Composable
fun LiquidGlassOverflowMenu(
    visible: Boolean,
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    currentGridColumns: Int,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectColumns: (Int) -> Unit
) {
    if (visible) {
        BackHandler(onBack = onDismiss)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (visible) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)) + scaleIn(tween(160), initialScale = 0.92f),
            exit = fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 68.dp, end = 14.dp)
        ) {
            LiquidGlassContainer(
                shape = RoundedCornerShape(22.dp),
                backdrop = backdrop,
                quality = quality,
                tintColor = GlassSheetTint,
                blurRadius = 14.dp,
                refractionHeight = 14.dp,
                refractionAmount = 18.dp,
                shadowRadius = 20.dp,
                modifier = Modifier.width(220.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    GlassMenuRow(
                        icon = Icons.Default.Refresh,
                        label = "Refresh media",
                        onClick = {
                            onDismiss()
                            onRefresh()
                        }
                    )
                    GlassMenuRow(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        onClick = {
                            onDismiss()
                            onOpenSettings()
                        }
                    )
                    HorizontalDivider(
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp)
                    )
                    Text(
                        text = "Grid columns",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(2, 3, 4, 5).forEach { cols ->
                            val selected = currentGridColumns == cols
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(if (selected) GlassActivePill else Color.White.copy(alpha = 0.08f))
                                    .clickable {
                                        onDismiss()
                                        onSelectColumns(cols)
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$cols",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * In-window Liquid Glass confirmation dialog (truly refracts the gallery behind it).
 */
@Composable
fun LiquidGlassConfirmDialog(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        LiquidGlassContainer(
            shape = RoundedCornerShape(26.dp),
            backdrop = backdrop,
            quality = quality,
            tintColor = GlassSheetTint,
            blurRadius = 16.dp,
            refractionHeight = 16.dp,
            refractionAmount = 22.dp,
            shadowRadius = 24.dp,
            modifier = Modifier
                .padding(horizontal = 28.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(onClick = onConfirm) {
                        Text(confirmLabel)
                    }
                }
            }
        }
    }
}

/**
 * In-window Liquid Glass bottom sheet for batch Move to album.
 */
@Composable
fun LiquidGlassMoveSheet(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    selectedCount: Int,
    folderInput: String,
    destinations: List<String>,
    onFolderInputChange: (String) -> Unit,
    onCreateAndMove: (String) -> Unit,
    onSelectDestination: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = true,
            enter = fadeIn(tween(150)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 }
        ) {
            LiquidGlassContainer(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                backdrop = backdrop,
                quality = quality,
                tintColor = GlassSheetTint,
                blurRadius = 16.dp,
                refractionHeight = 16.dp,
                refractionAmount = 22.dp,
                shadowRadius = 24.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 20.dp)
                ) {
                    Text(
                        text = "Move $selectedCount item${if (selectedCount == 1) "" else "s"} to album",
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
                            value = folderInput,
                            onValueChange = onFolderInputChange,
                            label = { Text("New album name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            enabled = folderInput.isNotBlank(),
                            onClick = { onCreateAndMove(folderInput.trim()) }
                        ) {
                            Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    if (destinations.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Existing albums",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        destinations.forEach { folder ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectDestination(folder) }
                                    .padding(vertical = 12.dp, horizontal = 4.dp),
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
    }
}
