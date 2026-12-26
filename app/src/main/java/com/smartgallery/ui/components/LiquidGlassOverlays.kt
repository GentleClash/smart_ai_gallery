package com.smartgallery.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.LiquidGlassQuality

private val GlassActivePill = Color(0xFF93C5FD).copy(alpha = 0.28f)
private const val SHEET_EXTRA_TINT_OPACITY = 0.24f

@Composable
private fun isLightAppBackdrop(): Boolean = MaterialTheme.colorScheme.background.luminance() > 0.5f

/**
 * Floating Liquid Glass top navigation / toolbar / search pill.
 *
 * - Unified mode (`detachSearchButton == false`): on Photos tab, tapping anywhere from the left
 *   edge up to the 3-dot menu button opens search.
 * - Detached mode (`detachSearchButton == true`): separates the Search button into its own
 *   floating circular Liquid Glass pill beside the main pill.
 */
@Composable
fun LiquidGlassTopBarPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    config: LiquidGlassConfig,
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
    onSubmitSearch: (String) -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = isLightGlassSurface(config, isLightBackdrop = isLightBackdrop)
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color(0xFFF4F4F5)
    val mutedFgColor = if (useDarkFg) Color(0xFF334155) else Color(0xFFD4D4D8)
    val pillShape = RoundedCornerShape(percent = if (config.navCornerRound) 50 else 30)
    val showDetachedCircle = config.detachSearchButton && showSearchButton && !selectionMode && !isSearchActive

    Row(
        modifier = modifier
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(56.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LiquidGlassContainer(
            shape = pillShape,
            backdrop = backdrop,
            quality = quality,
            config = config,
            refractionHeight = 16.dp,
            refractionAmount = 26.dp,
            shadowRadius = 18.dp,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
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
                            Icon(Icons.Default.Close, contentDescription = "Clear selection", tint = fgColor)
                        }
                        Text(
                            text = "$selectedCount selected",
                            style = MaterialTheme.typography.titleMedium,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Default.SelectAll, contentDescription = "Select all", tint = fgColor)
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search", tint = fgColor)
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
                                    color = mutedFgColor
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = fgColor),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(searchQuery) }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("timeline_search_input")
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", tint = fgColor)
                            }
                        }
                    }
                }

                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (showBack) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.padding(start = 6.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = fgColor)
                            }
                        }
                        // On Photos tab, entire area from left edge up to 3-dot menu opens search
                        val searchHitModifier = if (showSearchButton && !showDetachedCircle) {
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(onClick = onOpenSearch)
                        } else if (showSearchButton) {
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(onClick = onOpenSearch)
                        } else {
                            Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        }
                        Row(
                            modifier = searchHitModifier.padding(start = if (showBack) 4.dp else 20.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (showSearchButton && !showDetachedCircle) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = fgColor,
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp)
                                        .size(22.dp)
                                )
                            }
                        }
                        IconButton(onClick = onOpenMenu) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = fgColor)
                        }
                    }
                }
            }
        }

        if (showDetachedCircle) {
            LiquidGlassContainer(
                shape = CircleShape,
                backdrop = backdrop,
                quality = quality,
                config = config,
                refractionHeight = 16.dp,
                refractionAmount = 24.dp,
                shadowRadius = 18.dp,
                modifier = Modifier
                    .size(56.dp)
                    .clickable(onClick = onOpenSearch)
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = fgColor,
                        modifier = Modifier.size(23.dp)
                    )
                }
            }
        }
    }
}

/**
 * Compact horizontal recent search keywords strip (max 5 cached keywords).
 * Uses Liquid Glass pills when active, or standard Material 3 chips otherwise.
 */
@Composable
fun RecentSearchChipsStrip(
    recentSearches: List<String>,
    onSelectQuery: (String) -> Unit,
    onRemoveQuery: (String) -> Unit,
    onClearAll: () -> Unit,
    backdrop: Backdrop?,
    quality: LiquidGlassQuality?,
    config: LiquidGlassConfig,
    modifier: Modifier = Modifier
) {
    if (recentSearches.isEmpty()) return
    val useGlass = backdrop != null && quality != null
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = if (useGlass) {
        isLightGlassSurface(config, extraOpacity = 0.08f, isLightBackdrop = isLightBackdrop)
    } else {
        isLightBackdrop
    }
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color(0xFFF4F4F5)
    val mutedColor = if (useDarkFg) Color(0xFF334155) else Color(0xFFD4D4D8)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        recentSearches.forEach { keyword ->
            if (useGlass) {
                LiquidGlassContainer(
                    shape = CircleShape,
                    backdrop = backdrop,
                    quality = quality,
                    config = config,
                    extraTintOpacity = 0.08f,
                    refractionHeight = 10.dp,
                    refractionAmount = 14.dp,
                    shadowRadius = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { onSelectQuery(keyword) }
                            .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.History,
                            contentDescription = null,
                            tint = mutedColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = keyword,
                            style = MaterialTheme.typography.labelMedium,
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove $keyword",
                            tint = mutedColor,
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .clickable { onRemoveQuery(keyword) }
                        )
                    }
                }
            } else {
                InputChip(
                    selected = false,
                    onClick = { onSelectQuery(keyword) },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Remove $keyword",
                            modifier = Modifier
                                .size(15.dp)
                                .clickable { onRemoveQuery(keyword) }
                        )
                    },
                    label = { Text(keyword, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
        TextButton(onClick = onClearAll) {
            Text("Clear", style = MaterialTheme.typography.labelMedium)
        }
    }
}

/**
 * Floating Liquid Glass selection action pill (replaces bottom nav while multi-selecting).
 */
@Composable
fun LiquidGlassSelectionActionPill(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    config: LiquidGlassConfig,
    allFavorited: Boolean,
    onShare: () -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: () -> Unit,
    onVault: () -> Unit,
    onTrash: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = isLightGlassSurface(config, isLightBackdrop = isLightBackdrop)
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color.White.copy(alpha = 0.88f)

    LiquidGlassContainer(
        shape = RoundedCornerShape(percent = if (config.navCornerRound) 50 else 30),
        backdrop = backdrop,
        quality = quality,
        config = config,
        refractionHeight = (config.navHeightDp * 0.28f).dp,
        refractionAmount = (config.navHeightDp * 0.44f).dp,
        shadowRadius = 20.dp,
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = config.navBottomMarginDp.dp)
            .fillMaxWidth(config.navWidthPercent)
            .height(config.navHeightDp.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(config.navButtonSpacingDp.dp)
        ) {
            GlassActionItem(selected = false, icon = Icons.Default.Share, label = "Share", fgColor = fgColor, onClick = onShare, modifier = Modifier.weight(1f))
            GlassActionItem(
                selected = allFavorited,
                icon = if (allFavorited) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                label = if (allFavorited) "Unfav" else "Fav",
                fgColor = fgColor,
                onClick = onToggleFavorite,
                modifier = Modifier.weight(1f)
            )
            GlassActionItem(selected = false, icon = Icons.AutoMirrored.Filled.DriveFileMove, label = "Move", fgColor = fgColor, onClick = onMove, modifier = Modifier.weight(1f))
            GlassActionItem(selected = false, icon = Icons.Default.Lock, label = "Vault", fgColor = fgColor, onClick = onVault, modifier = Modifier.weight(1f))
            GlassActionItem(selected = false, icon = Icons.Default.DeleteOutline, label = "Trash", fgColor = fgColor, onClick = onTrash, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun GlassActionItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    fgColor: Color,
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
            tint = if (selected) MaterialTheme.colorScheme.primary else fgColor,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) MaterialTheme.colorScheme.primary else fgColor,
            maxLines = 1,
            softWrap = false
        )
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
    config: LiquidGlassConfig,
    currentGridColumns: Int,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectColumns: (Int) -> Unit
) {
    if (visible) {
        BackHandler(onBack = onDismiss)
    }
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = isLightGlassSurface(config, extraOpacity = SHEET_EXTRA_TINT_OPACITY, isLightBackdrop = isLightBackdrop)
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color(0xFFF4F4F5)
    val mutedColor = if (useDarkFg) Color(0xFF334155) else Color(0xFFD4D4D8)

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
                config = config,
                extraTintOpacity = SHEET_EXTRA_TINT_OPACITY,
                refractionHeight = 16.dp,
                refractionAmount = 22.dp,
                shadowRadius = 22.dp,
                modifier = Modifier.width(220.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    GlassMenuRow(
                        icon = Icons.Default.Refresh,
                        label = "Refresh media",
                        fgColor = fgColor,
                        onClick = {
                            onDismiss()
                            onRefresh()
                        }
                    )
                    GlassMenuRow(
                        icon = Icons.Default.Settings,
                        label = "Settings",
                        fgColor = fgColor,
                        onClick = {
                            onDismiss()
                            onOpenSettings()
                        }
                    )
                    HorizontalDivider(
                        color = fgColor.copy(alpha = 0.14f),
                        modifier = Modifier.padding(vertical = 6.dp, horizontal = 14.dp)
                    )
                    Text(
                        text = "Grid columns",
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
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
                                    .background(if (selected) GlassActivePill else fgColor.copy(alpha = 0.08f))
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
                                    color = if (selected) MaterialTheme.colorScheme.primary else fgColor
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
    fgColor: Color,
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
            tint = fgColor,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = fgColor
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
    config: LiquidGlassConfig,
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = isLightGlassSurface(config, extraOpacity = SHEET_EXTRA_TINT_OPACITY, isLightBackdrop = isLightBackdrop)
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color(0xFFF4F4F5)
    val mutedColor = if (useDarkFg) Color(0xFF334155) else Color(0xFFD4D4D8)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.34f))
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
            config = config,
            extraTintOpacity = SHEET_EXTRA_TINT_OPACITY,
            refractionHeight = 18.dp,
            refractionAmount = 26.dp,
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
                    color = fgColor
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = mutedColor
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
 * In-window Liquid Glass bottom sheet for batch Move to album with animated entrance.
 */
@Composable
fun LiquidGlassMoveSheet(
    backdrop: Backdrop,
    quality: LiquidGlassQuality,
    config: LiquidGlassConfig,
    selectedCount: Int,
    folderInput: String,
    destinations: List<String>,
    onFolderInputChange: (String) -> Unit,
    onCreateAndMove: (String) -> Unit,
    onSelectDestination: (String) -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)
    val sheetState = remember { MutableTransitionState(false).apply { targetState = true } }
    val isLightBackdrop = isLightAppBackdrop()
    val useDarkFg = isLightGlassSurface(config, extraOpacity = SHEET_EXTRA_TINT_OPACITY, isLightBackdrop = isLightBackdrop)
    val fgColor = if (useDarkFg) Color(0xFF0F172A) else Color(0xFFF4F4F5)
    val mutedColor = if (useDarkFg) Color(0xFF334155) else Color(0xFFD4D4D8)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.34f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visibleState = sheetState,
            enter = fadeIn(tween(150)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 2 }
        ) {
            LiquidGlassContainer(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                backdrop = backdrop,
                quality = quality,
                config = config,
                extraTintOpacity = SHEET_EXTRA_TINT_OPACITY,
                refractionHeight = 18.dp,
                refractionAmount = 26.dp,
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
                        color = fgColor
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
                            color = mutedColor,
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
                                    tint = mutedColor
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = folder,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = fgColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
