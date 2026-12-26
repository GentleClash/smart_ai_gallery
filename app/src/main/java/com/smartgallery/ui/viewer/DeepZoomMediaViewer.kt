package com.smartgallery.ui.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import java.util.concurrent.Executors
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.ui.components.LiquidGlassContainer
import com.smartgallery.ui.components.isLightGlassSurface
import com.smartgallery.ui.components.resolveEffectiveGlassQuality
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private enum class FolderPickerMode {
    MOVE,
    COPY
}

private data class VideoPlaybackUiState(
    val isPlaying: Boolean = true,
    val isMuted: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val seekTo: (Long) -> Unit = {},
    val togglePlayPause: () -> Unit = {},
    val toggleMute: () -> Unit = {}
)

private const val SEEK_STEP_MS = 10_000L

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DeepZoomMediaViewer(
    mediaItems: List<MediaFileEntity>,
    activeMedia: MediaFileEntity,
    exifMetadata: ExifMetadata?,
    availableFolders: List<String>,
    onActiveMediaChanged: (MediaFileEntity) -> Unit,
    onBack: () -> Unit,
    onToggleFavorite: (MediaFileEntity) -> Unit,
    onLocateInFolder: (MediaFileEntity) -> Unit,
    onOpenExifInspector: (MediaFileEntity) -> Unit,
    onDismissExifInspector: () -> Unit,
    onMoveToFolder: (MediaFileEntity, String) -> Unit,
    onCopyToFolder: (MediaFileEntity, String) -> Unit,
    onDuplicate: (MediaFileEntity) -> Unit,
    onRename: (MediaFileEntity, String) -> Unit,
    onMoveToVault: (MediaFileEntity) -> Unit,
    onRestoreFromVault: (MediaFileEntity) -> Unit,
    onMoveToTrash: (MediaFileEntity) -> Unit,
    onMissingMedia: ((MediaFileEntity) -> Unit)? = null,
    liquidGlassConfig: LiquidGlassConfig = LiquidGlassConfig()
) {
    BackHandler(onBack = onBack)

    val items = remember(mediaItems, activeMedia) {
        if (mediaItems.isEmpty()) listOf(activeMedia) else mediaItems
    }
    val initialIndex = remember(items, activeMedia.fileHash) {
        items.indexOfFirst { it.fileHash == activeMedia.fileHash }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { items.size })

    LaunchedEffect(pagerState.currentPage, items) {
        val current = items.getOrNull(pagerState.currentPage)
        if (current != null && current.fileHash != activeMedia.fileHash) {
            onActiveMediaChanged(current)
        }
    }

    val media = items.getOrNull(pagerState.currentPage) ?: activeMedia
    val context = LocalContext.current
    val file = remember(media.filePath) { File(media.filePath) }
    val isCurrentVideo = media.mimeType.startsWith("video/", ignoreCase = true)
    val dateText = remember(media.dateModified) {
        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(media.dateModified))
    }

    val effectiveViewerGlassQuality = resolveEffectiveGlassQuality(
        context = context,
        enabled = com.smartgallery.core.settings.UiSurfaceConfig.usesLiquidGlass(
            element = com.smartgallery.core.settings.UiChromeElement.VIEWER_BOTTOM_BAR,
            liquidGlassEnabled = liquidGlassConfig.enabled,
            viewerControlsLiquidGlass = liquidGlassConfig.viewerControlsLiquidGlass
        ),
        requested = liquidGlassConfig.quality
    )
    val viewerGlassActive = effectiveViewerGlassQuality != null
    val viewerBackdrop = rememberLayerBackdrop()

    var chromeVisible by remember { mutableStateOf(true) }
    var playMotionPhoto by remember(media.fileHash) { mutableStateOf(false) }
    var motionPhotoStatus by remember(media.fileHash) { mutableStateOf<String?>(null) }
    var activeVideoState by remember(media.fileHash) { mutableStateOf<VideoPlaybackUiState?>(null) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var folderPickerMode by remember { mutableStateOf<FolderPickerMode?>(null) }
    var newFolderInput by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(media.filePath) { mutableStateOf(file.nameWithoutExtension) }
    var showTechnicalDetails by remember { mutableStateOf(false) }
    var showTrashConfirm by remember { mutableStateOf(false) }
    var showVaultConfirm by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("deep_zoom_media_viewer")
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .then(if (viewerGlassActive) Modifier.layerBackdrop(viewerBackdrop) else Modifier),
            key = { index -> items[index].fileHash }
        ) { page ->
            val pageMedia = items[page]
            val isCurrentPage = page == pagerState.currentPage
            MediaPageSurface(
                media = pageMedia,
                isCurrentPage = isCurrentPage,
                playMotionPhoto = isCurrentPage && playMotionPhoto,
                onTapToggleChrome = { chromeVisible = !chromeVisible },
                onVideoStateChanged = { state ->
                    if (isCurrentPage) activeVideoState = state
                },
                onMotionPhotoStatus = { msg ->
                    if (isCurrentPage) motionPhotoStatus = msg
                },
                onMissingMedia = onMissingMedia
            )
        }

        motionPhotoStatus?.let { status ->
            Surface(
                color = Color.Black.copy(alpha = 0.72f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        // Top overlay bar
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("viewer_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${media.folderName} • ${pagerState.currentPage + 1} / ${items.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (media.isMotionPhoto == 1 && !isCurrentVideo) {
                    IconButton(
                        onClick = {
                            motionPhotoStatus = null
                            playMotionPhoto = !playMotionPhoto
                        },
                        modifier = Modifier.testTag("viewer_motion_photo_toggle")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MotionPhotosOn,
                            contentDescription = "Motion photo",
                            tint = if (playMotionPhoto) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                }

                IconButton(
                    onClick = { onToggleFavorite(media) },
                    modifier = Modifier.testTag("viewer_favorite_button")
                ) {
                    Icon(
                        imageVector = if (media.isFavorite == 1) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (media.isFavorite == 1) MaterialTheme.colorScheme.tertiary else Color.White
                    )
                }
            }
        }

        // Stacked bottom dock: Video controls neatly ABOVE Share/Edit/Info/Trash/More (zero overlap!)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!viewerGlassActive) {
                            Modifier.background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f))
                                )
                            )
                        } else {
                            Modifier
                        }
                    )
                    .navigationBarsPadding()
            ) {
                val videoState = activeVideoState
                if ((isCurrentVideo || playMotionPhoto) && videoState != null) {
                    VideoControlBar(videoState = videoState)
                }

                if (viewerGlassActive) {
                    val useDarkFg = isLightGlassSurface(liquidGlassConfig, isLightBackdrop = false)
                    val actionTint = if (useDarkFg) Color(0xFF0F172A) else Color.White
                    LiquidGlassContainer(
                        shape = RoundedCornerShape(percent = if (liquidGlassConfig.navCornerRound) 50 else 30),
                        backdrop = viewerBackdrop,
                        quality = effectiveViewerGlassQuality,
                        config = liquidGlassConfig,
                        refractionHeight = 16.dp,
                        refractionAmount = 24.dp,
                        shadowRadius = 20.dp,
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewerActionItem(
                                icon = Icons.Default.Share,
                                label = "Share",
                                tint = actionTint,
                                onClick = { SystemIntentHandler.shareMedia(context, media) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("viewer_share_button")
                            )
                            ViewerActionItem(
                                icon = Icons.Default.Edit,
                                label = "Edit",
                                tint = actionTint,
                                onClick = { SystemIntentHandler.editMedia(context, media) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("viewer_edit_button")
                            )
                            ViewerActionItem(
                                icon = Icons.Default.Info,
                                label = "Info",
                                tint = actionTint,
                                onClick = {
                                    showTechnicalDetails = false
                                    onOpenExifInspector(media)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("viewer_exif_button")
                            )
                            ViewerActionItem(
                                icon = Icons.Default.DeleteOutline,
                                label = "Trash",
                                onClick = { showTrashConfirm = true },
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("viewer_trash_button")
                            )
                            ViewerActionItem(
                                icon = Icons.Default.MoreVert,
                                label = "More",
                                tint = actionTint,
                                onClick = { showMoreSheet = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("viewer_more_button")
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ViewerActionItem(
                            icon = Icons.Default.Share,
                            label = "Share",
                            onClick = { SystemIntentHandler.shareMedia(context, media) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("viewer_share_button")
                        )
                        ViewerActionItem(
                            icon = Icons.Default.Edit,
                            label = "Edit",
                            onClick = { SystemIntentHandler.editMedia(context, media) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("viewer_edit_button")
                        )
                        ViewerActionItem(
                            icon = Icons.Default.Info,
                            label = "Info",
                            onClick = {
                                showTechnicalDetails = false
                                onOpenExifInspector(media)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("viewer_exif_button")
                        )
                        ViewerActionItem(
                            icon = Icons.Default.DeleteOutline,
                            label = "Trash",
                            onClick = { showTrashConfirm = true },
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("viewer_trash_button")
                        )
                        ViewerActionItem(
                            icon = Icons.Default.MoreVert,
                            label = "More",
                            onClick = { showMoreSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("viewer_more_button")
                        )
                    }
                }
            }
        }
    }

    // "More" options bottom sheet
    if (showMoreSheet) {
        ModalBottomSheet(
            onDismissRequest = { showMoreSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))

                SheetActionRow(
                    icon = Icons.Default.FolderOpen,
                    label = "Show in album (${media.folderName})",
                    onClick = {
                        showMoreSheet = false
                        onLocateInFolder(media)
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.DriveFileMove,
                    label = "Move to album",
                    onClick = {
                        showMoreSheet = false
                        newFolderInput = ""
                        folderPickerMode = FolderPickerMode.MOVE
                    }
                )
                SheetActionRow(
                    icon = Icons.Default.ContentCopy,
                    label = "Copy to album",
                    onClick = {
                        showMoreSheet = false
                        newFolderInput = ""
                        folderPickerMode = FolderPickerMode.COPY
                    }
                )
                SheetActionRow(
                    icon = Icons.Default.ContentCopy,
                    label = "Save a copy",
                    onClick = {
                        showMoreSheet = false
                        onDuplicate(media)
                    }
                )
                SheetActionRow(
                    icon = Icons.Default.DriveFileRenameOutline,
                    label = "Rename",
                    onClick = {
                        showMoreSheet = false
                        showRenameDialog = true
                    }
                )
                SheetActionRow(
                    icon = if (media.isPrivate == 0) Icons.Default.Lock else Icons.Default.LockOpen,
                    label = if (media.isPrivate == 0) "Move to Private Vault" else "Remove from Private Vault",
                    onClick = {
                        showMoreSheet = false
                        if (media.isPrivate == 0) showVaultConfirm = true else onRestoreFromVault(media)
                    }
                )
                SheetActionRow(
                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                    label = "Open with…",
                    onClick = {
                        showMoreSheet = false
                        SystemIntentHandler.openWithExternalApp(context, media)
                    }
                )
            }
        }
    }

    // Details bottom sheet
    if (exifMetadata != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissExifInspector,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = "Details",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(12.dp))

                DetailRow("Name", exifMetadata.fileName)
                DetailRow("Album", exifMetadata.folderName)
                DetailRow("Size", "${exifMetadata.resolution} • ${exifMetadata.fileSizeFormatted}")
                if (exifMetadata.cameraMakeModel.isNotBlank()) {
                    DetailRow("Camera", exifMetadata.cameraMakeModel)
                }
                if (exifMetadata.lensAndFocalLength.isNotBlank()) {
                    DetailRow("Lens", exifMetadata.lensAndFocalLength)
                }
                if (exifMetadata.exposureDetails.isNotBlank()) {
                    DetailRow("Exposure", exifMetadata.exposureDetails)
                }
                if (exifMetadata.isMotionPhoto) {
                    DetailRow("Type", "Motion photo")
                }

                if (exifMetadata.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Tags",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        exifMetadata.tags.forEach { tag ->
                            AssistChip(
                                onClick = {},
                                label = { Text(tag.tagName.replace('_', ' ')) }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showTechnicalDetails = !showTechnicalDetails }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Technical details",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = if (showTechnicalDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (showTechnicalDetails) {
                    DetailRow("Path", exifMetadata.filePath)
                    DetailRow("Format", exifMetadata.mimeType)
                    DetailRow("Color", exifMetadata.colorSpace)
                    DetailRow("Orientation", exifMetadata.exifOrientationLabel)
                    DetailRow("Content hash", exifMetadata.fileHash)
                    DetailRow("Indexing", exifMetadata.indexBitmaskSummary)
                }
            }
        }
    }

    // Real Album Picker Sheet for Move / Copy
    folderPickerMode?.let { mode ->
        val realDestinations = availableFolders
            .distinct()
            .filter { it != media.folderName && it != "Vault (.nomedia)" }
            .sorted()

        ModalBottomSheet(
            onDismissRequest = { folderPickerMode = null },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    text = if (mode == FolderPickerMode.MOVE) "Move to album" else "Copy to album",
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
                        value = newFolderInput,
                        onValueChange = { newFolderInput = it },
                        label = { Text("New album name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        enabled = newFolderInput.isNotBlank(),
                        onClick = {
                            val name = newFolderInput.trim()
                            folderPickerMode = null
                            if (mode == FolderPickerMode.MOVE) onMoveToFolder(media, name)
                            else onCopyToFolder(media, name)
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
                                    folderPickerMode = null
                                    if (mode == FolderPickerMode.MOVE) onMoveToFolder(media, folder)
                                    else onCopyToFolder(media, folder)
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

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRenameDialog = false
                        onRename(media, renameInput)
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showTrashConfirm) {
        AlertDialog(
            onDismissRequest = { showTrashConfirm = false },
            title = { Text("Move to Trash?") },
            text = { Text("You can restore this item within 30 days from Library → Trash.") },
            confirmButton = {
                Button(
                    onClick = {
                        showTrashConfirm = false
                        onMoveToTrash(media)
                    }
                ) {
                    Text("Move to Trash")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTrashConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showVaultConfirm) {
        AlertDialog(
            onDismissRequest = { showVaultConfirm = false },
            title = { Text("Move to Private Vault?") },
            text = { Text("This item will be hidden from the gallery and other apps until you restore it from Private Vault.") },
            confirmButton = {
                Button(
                    onClick = {
                        showVaultConfirm = false
                        onMoveToVault(media)
                    }
                ) {
                    Text("Move to Vault")
                }
            },
            dismissButton = {
                TextButton(onClick = { showVaultConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun VideoControlBar(videoState: VideoPlaybackUiState) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val duration = videoState.durationMs.coerceAtLeast(1L)
    val liveFraction = (videoState.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val sliderValue = if (isScrubbing) scrubFraction else liveFraction
    val displayPosMs = if (isScrubbing) (scrubFraction * duration).toLong() else videoState.positionMs

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = videoState.togglePlayPause, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (videoState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (videoState.isPlaying) "Pause" else "Play",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Text(
            text = formatDuration(displayPosMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
        Slider(
            value = sliderValue,
            onValueChange = { frac ->
                isScrubbing = true
                scrubFraction = frac
            },
            onValueChangeFinished = {
                videoState.seekTo((scrubFraction * duration).toLong())
                isScrubbing = false
            },
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.28f)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = formatDuration(videoState.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f)
        )
        IconButton(onClick = videoState.toggleMute, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (videoState.isMuted) Icons.AutoMirrored.Filled.VolumeOff
                else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = if (videoState.isMuted) "Unmute" else "Mute",
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}

@Composable
private fun ViewerActionItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.White
) {
    Column(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1
        )
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun MediaPageSurface(
    media: MediaFileEntity,
    isCurrentPage: Boolean,
    playMotionPhoto: Boolean,
    onTapToggleChrome: () -> Unit,
    onVideoStateChanged: (VideoPlaybackUiState?) -> Unit,
    onMotionPhotoStatus: (String?) -> Unit,
    onMissingMedia: ((MediaFileEntity) -> Unit)? = null
) {
    val context = LocalContext.current
    val file = remember(media.filePath) { File(media.filePath) }
    val isVideo = media.mimeType.startsWith("video/", ignoreCase = true)
    var extractedMotionMp4 by remember(media.fileHash) { mutableStateOf<File?>(null) }

    LaunchedEffect(playMotionPhoto, media.filePath) {
        if (playMotionPhoto && !isVideo && file.exists()) {
            val mp4 = MotionPhotoHelper.extractMotionPhotoVideo(context, file, media.fileHash)
            extractedMotionMp4 = mp4
            onMotionPhotoStatus(if (mp4 == null) "Couldn't play motion photo clip." else null)
        } else {
            extractedMotionMp4 = null
            onMotionPhotoStatus(null)
        }
    }

    LaunchedEffect(isVideo, playMotionPhoto, extractedMotionMp4, isCurrentPage) {
        if (!isCurrentPage || (!isVideo && extractedMotionMp4 == null)) {
            onVideoStateChanged(null)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            (isVideo && file.exists()) || (playMotionPhoto && extractedMotionMp4 != null) -> {
                val playTarget = if (isVideo) file else extractedMotionMp4!!
                ExoPlayerSurface(
                    uri = Uri.fromFile(playTarget),
                    isActive = isCurrentPage,
                    onTapToggleChrome = onTapToggleChrome,
                    onVideoStateChanged = onVideoStateChanged
                )
            }

            file.exists() && (
                media.mimeType.contains("gif", ignoreCase = true) ||
                    media.mimeType.contains("webp", ignoreCase = true) ||
                    media.mimeType.contains("avif", ignoreCase = true)
                ) -> {
                AsyncImage(
                    model = file,
                    contentDescription = file.name,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onTapToggleChrome() })
                        }
                )
            }

            file.exists() -> {
                AndroidView(
                    factory = { ctx ->
                        createPagerImageContainer(ctx, Uri.fromFile(file), file.absolutePath, onTapToggleChrome)
                    },
                    update = { container ->
                        updatePagerImageContainer(container, Uri.fromFile(file), file.absolutePath, onTapToggleChrome)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                LaunchedEffect(media.fileHash) {
                    if (media.isPrivate == 0 && media.isTrashed == 0) {
                        onMissingMedia?.invoke(media)
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .pointerInput(Unit) {
                            detectTapGestures(onTap = { onTapToggleChrome() })
                        }
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "File not available",
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "It may have been moved or deleted outside the app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}

private val SharedTileDecoderExecutor = Executors.newFixedThreadPool(
    Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
)

private fun createPagerImageContainer(
    context: Context,
    uri: Uri,
    cacheTag: String,
    onSingleTap: () -> Unit
): PagerTouchBridgeLayout {
    val imageView = PagerFriendlySubsamplingImageView(context).apply {
        orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        setExecutor(SharedTileDecoderExecutor)
        setEagerLoadingEnabled(true)
        setDoubleTapZoomDuration(220)
        setPanLimit(SubsamplingScaleImageView.PAN_LIMIT_INSIDE)
        setQuickScaleEnabled(true)
        this.onSingleTap = onSingleTap
        setImage(ImageSource.uri(uri))
        tag = cacheTag
    }
    return PagerTouchBridgeLayout(context).apply {
        addView(
            imageView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        allowDisallowIntercept = { imageView.shouldOwnGesture() }
    }
}

private fun updatePagerImageContainer(
    container: PagerTouchBridgeLayout,
    uri: Uri,
    cacheTag: String,
    onSingleTap: () -> Unit
) {
    val imageView = container.getChildAt(0) as? PagerFriendlySubsamplingImageView ?: return
    imageView.onSingleTap = onSingleTap
    container.allowDisallowIntercept = { imageView.shouldOwnGesture() }
    if (imageView.tag != cacheTag) {
        imageView.orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        imageView.setImage(ImageSource.uri(uri))
        imageView.tag = cacheTag
    }
}

/**
 * Intercepts SubsamplingScaleImageView's internal `parent.requestDisallowInterceptTouchEvent(true)`
 * calls so Compose's HorizontalPager can smoothly intercept horizontal swipes when the image
 * is zoomed out (or panned to a horizontal edge), while preserving pinch-zoom & double-tap zoom.
 */
private class PagerTouchBridgeLayout(context: Context) : FrameLayout(context) {
    var allowDisallowIntercept: () -> Boolean = { false }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept && !allowDisallowIntercept()) {
            super.requestDisallowInterceptTouchEvent(false)
            return
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }
}

/**
 * SubsamplingScaleImageView subclass tuned for smooth Compose HorizontalPager interop.
 */
@SuppressLint("ViewConstructor")
private class PagerFriendlySubsamplingImageView(context: Context) : SubsamplingScaleImageView(context) {
    var onSingleTap: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isMultiTouch = false
    private var gestureLockedToPager = false
    private var gestureLockedToImage = false

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }
        }
    )

    override fun onReady() {
        super.onReady()
        applyDynamicZoomLimits()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        applyDynamicZoomLimits()
    }

    /**
     * Prevents small/low-resolution images from hitting SSIV's DPI-based maxScale or
     * doubleTapZoomScale at fit-to-screen size (which previously disabled zoom completely).
     */
    private fun applyDynamicZoomLimits() {
        if (!isReady || sWidth <= 0 || sHeight <= 0 || width <= 0 || height <= 0) return
        val effW = if (appliedOrientation == 90 || appliedOrientation == 270) sHeight else sWidth
        val effH = if (appliedOrientation == 90 || appliedOrientation == 270) sWidth else sHeight
        val fitScale = minOf(width.toFloat() / effW.toFloat(), height.toFloat() / effH.toFloat())
            .takeIf { it > 0f } ?: minScale.takeIf { it > 0f } ?: 1f

        val densityDpi = resources.displayMetrics.densityDpi.toFloat().coerceAtLeast(160f)
        val dpiMaxScale = densityDpi / 40f
        val dpiDoubleTapScale = densityDpi / 120f

        val targetMaxScale = maxOf(dpiMaxScale, fitScale * 6f)
        val targetDoubleTapScale = maxOf(dpiDoubleTapScale, fitScale * 2.5f)
            .coerceAtMost(targetMaxScale)

        setMaxScale(targetMaxScale)
        setDoubleTapZoomScale(targetDoubleTapScale)
    }

    fun shouldOwnGesture(): Boolean {
        if (isMultiTouch) return true
        if (gestureLockedToPager) return false
        if (gestureLockedToImage) return true
        return isZoomedIn()
    }

    override fun canScrollHorizontally(direction: Int): Boolean {
        if (!isZoomedIn()) return false
        val c = center ?: return false
        val visibleHalfWidthInSource = (width / 2f) / scale
        return if (direction < 0) {
            c.x - visibleHalfWidthInSource > 2f
        } else {
            c.x + visibleHalfWidthInSource < sWidth - 2f
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                isMultiTouch = false
                gestureLockedToPager = false
                gestureLockedToImage = false
                // Disable single-finger pan when zoomed out so swipes never jitter the image
                isPanEnabled = isZoomedIn()
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                isMultiTouch = true
                gestureLockedToPager = false
                gestureLockedToImage = true
                isPanEnabled = true
                parent?.requestDisallowInterceptTouchEvent(true)
            }

            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2 || isMultiTouch) {
                    isMultiTouch = true
                    isPanEnabled = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                } else {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val moved = abs(dx) > touchSlop || abs(dy) > touchSlop
                    if (moved && !gestureLockedToPager && !gestureLockedToImage) {
                        val isHorizontal = abs(dx) > abs(dy) * 0.9f
                        if (!isZoomedIn() && isHorizontal) {
                            gestureLockedToPager = true
                        } else if (isZoomedIn() && isHorizontal && isAtHorizontalEdge(dx)) {
                            gestureLockedToPager = true
                        } else {
                            gestureLockedToImage = true
                        }
                    }
                    isPanEnabled = isZoomedIn() && !gestureLockedToPager
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isMultiTouch = false
                gestureLockedToPager = false
                gestureLockedToImage = false
                isPanEnabled = true
            }
        }

        val handled = super.onTouchEvent(event)
        // Re-assert disallowIntercept=false AFTER super.onTouchEvent so SSIV never overrides it
        if (!shouldOwnGesture()) {
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        return handled
    }

    private fun isZoomedIn(): Boolean {
        return isReady && minScale > 0f && scale > minScale * 1.04f
    }

    private fun isAtHorizontalEdge(dragDx: Float): Boolean {
        val c = center ?: return true
        val visibleHalfWidthInSource = (width / 2f) / scale
        return if (dragDx > 0f) {
            c.x - visibleHalfWidthInSource <= 2f
        } else {
            c.x + visibleHalfWidthInSource >= sWidth - 2f
        }
    }
}

@Composable
fun ExternalMediaViewerScreen(
    uri: Uri,
    mimeType: String?,
    onBack: () -> Unit,
    onOpenGallery: () -> Unit
) {
    BackHandler(onBack = onBack)
    val isVideo = mimeType?.startsWith("video/", ignoreCase = true) == true
    val isAnimated = mimeType?.contains("gif", ignoreCase = true) == true ||
        mimeType?.contains("webp", ignoreCase = true) == true ||
        mimeType?.contains("avif", ignoreCase = true) == true

    var chromeVisible by remember { mutableStateOf(true) }
    var videoState by remember { mutableStateOf<VideoPlaybackUiState?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("external_media_viewer")
    ) {
        when {
            isVideo -> ExoPlayerSurface(
                uri = uri,
                isActive = true,
                onTapToggleChrome = { chromeVisible = !chromeVisible },
                onVideoStateChanged = { videoState = it }
            )
            isAnimated -> AsyncImage(
                model = uri,
                contentDescription = uri.lastPathSegment,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { chromeVisible = !chromeVisible })
                    }
            )
            else -> AndroidView(
                factory = { ctx ->
                    createPagerImageContainer(ctx, uri, uri.toString()) {
                        chromeVisible = !chromeVisible
                    }
                },
                update = { container ->
                    updatePagerImageContainer(container, uri, uri.toString()) {
                        chromeVisible = !chromeVisible
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Close",
                        tint = Color.White
                    )
                }
                Text(
                    text = uri.lastPathSegment ?: "Media",
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onOpenGallery) {
                    Text("Gallery", color = Color.White)
                }
            }
        }

        AnimatedVisibility(
            visible = chromeVisible && isVideo && videoState != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            videoState?.let { state ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                            )
                        )
                        .navigationBarsPadding()
                        .padding(vertical = 8.dp)
                ) {
                    VideoControlBar(videoState = state)
                }
            }
        }
    }
}

@Composable
private fun ExoPlayerSurface(
    uri: Uri,
    isActive: Boolean,
    onTapToggleChrome: () -> Unit,
    onVideoStateChanged: (VideoPlaybackUiState?) -> Unit
) {
    val context = LocalContext.current
    var seekBadgeDirection by remember { mutableIntStateOf(0) } // -1 = rewind, +1 = forward
    var seekBadgeSeq by remember { mutableIntStateOf(0) }

    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = isActive
        }
    }

    LaunchedEffect(isActive, exoPlayer) {
        exoPlayer.playWhenReady = isActive
        if (!isActive) exoPlayer.pause()
    }

    var isPlaying by remember(exoPlayer) { mutableStateOf(exoPlayer.isPlaying) }
    var isMuted by remember(exoPlayer) { mutableStateOf(exoPlayer.volume == 0f) }
    var positionMs by remember(exoPlayer) { mutableLongStateOf(0L) }
    var durationMs by remember(exoPlayer) { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                durationMs = exoPlayer.duration.coerceAtLeast(0L)
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Poll playback position smoothly while visible and active
    LaunchedEffect(exoPlayer, isActive) {
        while (isActive) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            durationMs = exoPlayer.duration.coerceAtLeast(0L)
            isPlaying = exoPlayer.isPlaying
            delay(250L)
        }
    }

    // Auto-hide double-tap seek indicator after 700ms
    LaunchedEffect(seekBadgeSeq) {
        if (seekBadgeDirection != 0) {
            delay(700L)
            seekBadgeDirection = 0
        }
    }

    LaunchedEffect(isActive, isPlaying, isMuted, positionMs, durationMs) {
        if (isActive) {
            onVideoStateChanged(
                VideoPlaybackUiState(
                    isPlaying = isPlaying,
                    isMuted = isMuted,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    seekTo = { target ->
                        val clamped = target.coerceIn(0L, exoPlayer.duration.coerceAtLeast(0L))
                        exoPlayer.seekTo(clamped)
                        positionMs = clamped
                    },
                    togglePlayPause = {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        isPlaying = exoPlayer.isPlaying
                    },
                    toggleMute = {
                        val nextMuted = !isMuted
                        exoPlayer.volume = if (nextMuted) 0f else 1f
                        isMuted = nextMuted
                    }
                )
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    player = exoPlayer
                }
            },
            update = { view ->
                if (view.player !== exoPlayer) {
                    view.player = exoPlayer
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Gesture layer: single tap toggles chrome, double-tap left/right seeks ±10s, horizontal drag passes to pager
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(exoPlayer) {
                    detectTapGestures(
                        onTap = { onTapToggleChrome() },
                        onDoubleTap = { offset ->
                            val dur = exoPlayer.duration.coerceAtLeast(0L)
                            when {
                                offset.x < size.width * 0.35f -> {
                                    val target = (exoPlayer.currentPosition - SEEK_STEP_MS).coerceAtLeast(0L)
                                    exoPlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeDirection = -1
                                    seekBadgeSeq++
                                }
                                offset.x > size.width * 0.65f -> {
                                    val target = (exoPlayer.currentPosition + SEEK_STEP_MS).coerceAtMost(dur)
                                    exoPlayer.seekTo(target)
                                    positionMs = target
                                    seekBadgeDirection = 1
                                    seekBadgeSeq++
                                }
                                else -> {
                                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    isPlaying = exoPlayer.isPlaying
                                }
                            }
                        }
                    )
                }
        )

        // Double-tap seek feedback pills
        AnimatedVisibility(
            visible = seekBadgeDirection == -1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 36.dp)
        ) {
            SeekFeedbackPill(icon = Icons.Default.FastRewind, label = "10s")
        }

        AnimatedVisibility(
            visible = seekBadgeDirection == 1,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 36.dp)
        ) {
            SeekFeedbackPill(icon = Icons.Default.FastForward, label = "10s")
        }
    }
}

@Composable
private fun SeekFeedbackPill(
    icon: ImageVector,
    label: String
) {
    Column(
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.58f), CircleShape)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(28.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.32f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.68f)
        )
    }
}
