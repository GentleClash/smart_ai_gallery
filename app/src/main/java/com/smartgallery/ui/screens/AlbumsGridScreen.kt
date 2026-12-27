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
fun AlbumsGrid(
    folders: List<FolderSummary>,
    gridState: LazyGridState,
    selectedFolders: Set<String>,
    onFolderClick: (FolderSummary) -> Unit,
    onFolderLongClick: (FolderSummary) -> Unit,
    onSelectionChanged: ((Set<String>) -> Unit)? = null,
    enableGlideSelect: Boolean = true,
    topContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    emptyTitle: String = "No albums yet",
    emptySubtitle: String = "Device folders containing photos or videos will show up here."
) {
    val haptics = LocalHapticFeedback.current
    val viewConfig = LocalViewConfiguration.current
    val longPressTimeoutMs = viewConfig.longPressTimeoutMillis
    val touchSlopPx = viewConfig.touchSlop
    val currentFolders by androidx.compose.runtime.rememberUpdatedState(folders)
    val currentSelected by androidx.compose.runtime.rememberUpdatedState(selectedFolders)
    val currentOnSelectionChanged by androidx.compose.runtime.rememberUpdatedState(onSelectionChanged)
    var isDragSelecting by remember { mutableStateOf(false) }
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
                text = emptyTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = emptySubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    val glideModifier = if (enableGlideSelect && onSelectionChanged != null) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPos = down.position
                var longPressTriggered = false
                val earlyExit = withTimeoutOrNull(longPressTimeoutMs) {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount == 0 || pressedCount >= 2) return@withTimeoutOrNull true
                        val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.first()
                        if ((change.position - downPos).getDistance() > touchSlopPx) {
                            return@withTimeoutOrNull true
                        }
                    }
                }
                if (earlyExit == null) {
                    val liveFolders = currentFolders
                    val hitIdx = findFolderIndexAt(gridState, liveFolders.size, downPos)
                    if (hitIdx != null) {
                        longPressTriggered = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        val base = currentSelected
                        val shouldSelect = liveFolders[hitIdx].folderName !in base
                        var lastIdx = hitIdx
                        isDragSelecting = true
                        currentOnSelectionChanged?.invoke(
                            computeFolderRangeSelection(liveFolders, base, hitIdx, hitIdx, shouldSelect)
                        )
                        try {
                            while (true) {
                                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                                val pressed = event.changes.firstOrNull { it.pressed }
                                event.changes.forEach { it.consume() }
                                if (pressed == null) break
                                val nextIdx = findFolderIndexAt(gridState, currentFolders.size, pressed.position)
                                if (nextIdx != null && nextIdx != lastIdx) {
                                    lastIdx = nextIdx
                                    currentOnSelectionChanged?.invoke(
                                        computeFolderRangeSelection(currentFolders, base, hitIdx, nextIdx, shouldSelect)
                                    )
                                }
                            }
                        } finally {
                            isDragSelecting = false
                        }
                    }
                }
                if (longPressTriggered) return@awaitEachGesture
            }
        }
    } else {
        Modifier
    }

    Box(modifier = Modifier.fillMaxSize().then(glideModifier)) {
        LazyVerticalGrid(
            state = gridState,
            userScrollEnabled = !isDragSelecting,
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
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (enableGlideSelect && onSelectionChanged != null) {
                                Modifier.clickable { onFolderClick(folder) }
                            } else {
                                Modifier.combinedClickable(
                                    onClick = { onFolderClick(folder) },
                                    onLongClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onFolderLongClick(folder)
                                    }
                                )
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
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                    Text(
                        text = "${folder.mediaCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 2.dp)
                    )
                }
            }
        }
    }
}

private fun findFolderIndexAt(
    gridState: LazyGridState,
    count: Int,
    position: Offset
): Int? {
    val layoutInfo = gridState.layoutInfo
    val px = position.x.toInt()
    val py = position.y.toInt() - layoutInfo.beforeContentPadding
    val visible = layoutInfo.visibleItemsInfo
    if (visible.isEmpty()) return null
    val exact = visible.firstOrNull { info ->
        px in info.offset.x until (info.offset.x + info.size.width) &&
            py in info.offset.y until (info.offset.y + info.size.height)
    }
    if (exact != null && exact.index in 0 until count) return exact.index
    return null
}

private fun computeFolderRangeSelection(
    folders: List<FolderSummary>,
    base: Set<String>,
    anchorIdx: Int,
    currentIdx: Int,
    shouldSelect: Boolean
): Set<String> {
    if (folders.isEmpty()) return base
    val start = minOf(anchorIdx, currentIdx).coerceIn(0, folders.lastIndex)
    val end = maxOf(anchorIdx, currentIdx).coerceIn(0, folders.lastIndex)
    val result = base.toMutableSet()
    for (i in start..end) {
        if (shouldSelect) result.add(folders[i].folderName) else result.remove(folders[i].folderName)
    }
    return result
}
