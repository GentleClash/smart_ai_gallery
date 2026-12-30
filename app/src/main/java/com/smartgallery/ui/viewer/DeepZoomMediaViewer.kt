package com.smartgallery.ui.viewer

import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MotionPhotosOn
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import coil3.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.settings.UiChromeElement
import com.smartgallery.core.settings.UiSurfaceConfig
import com.smartgallery.core.storage.StorageConstants
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import com.smartgallery.ui.components.AlbumPickerSheet
import com.smartgallery.ui.components.ImageTagsEditor
import com.smartgallery.ui.components.LiquidGlassContainer
import com.smartgallery.ui.components.isLightGlassSurface
import com.smartgallery.ui.components.resolveEffectiveGlassQuality
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FolderPickerMode {
    MOVE,
    COPY
}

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
    canIndexForAi: Boolean = false,
    isCurrentMediaIndexedForAi: Boolean = false,
    isIndexingSingleMedia: Boolean = false,
    onIndexForSmartSearch: ((MediaFileEntity) -> Unit)? = null,
    activeMediaTags: List<MediaTagEntity> = emptyList(),
    allTagSummaries: List<TagSummary> = emptyList(),
    perTagColors: Map<String, String> = emptyMap(),
    defaultTagColorKey: String = com.smartgallery.core.tags.TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    tagFeedbackMessage: String? = null,
    onAddTag: ((MediaFileEntity, String) -> Unit)? = null,
    onRemoveTag: ((MediaFileEntity, String) -> Unit)? = null,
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
        enabled = UiSurfaceConfig.usesLiquidGlass(
            element = UiChromeElement.VIEWER_BOTTOM_BAR,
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
                if (canIndexForAi && !isCurrentVideo && media.isPrivate == 0 && media.isTrashed == 0 && onIndexForSmartSearch != null) {
                    SheetActionRow(
                        icon = Icons.Default.AutoAwesome,
                        label = when {
                            isIndexingSingleMedia -> "Indexing for Smart Search…"
                            isCurrentMediaIndexedForAi -> "Re-index for Smart Search"
                            else -> "Index for Smart Search"
                        },
                        onClick = {
                            if (!isIndexingSingleMedia) {
                                showMoreSheet = false
                                onIndexForSmartSearch(media)
                            }
                        }
                    )
                }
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

                Spacer(modifier = Modifier.height(12.dp))
                if (onAddTag != null && onRemoveTag != null) {
                    ImageTagsEditor(
                        tags = activeMediaTags,
                        allTagSummaries = allTagSummaries,
                        onAddTag = { raw -> onAddTag(media, raw) },
                        onRemoveTag = { tagName -> onRemoveTag(media, tagName) },
                        perTagColors = perTagColors,
                        defaultTagColorKey = defaultTagColorKey,
                        feedbackMessage = tagFeedbackMessage
                    )
                } else if (exifMetadata.tags.isNotEmpty()) {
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

    // Real Album Picker Sheet for Move / Copy (searchable, case-insensitive sort)
    folderPickerMode?.let { mode ->
        val realDestinations = availableFolders
            .filter { it != media.folderName && it != StorageConstants.VAULT_FOLDER_NAME }

        AlbumPickerSheet(
            title = if (mode == FolderPickerMode.MOVE) "Move to album" else "Copy to album",
            destinations = realDestinations,
            onSelectAlbum = { folder ->
                folderPickerMode = null
                if (mode == FolderPickerMode.MOVE) onMoveToFolder(media, folder)
                else onCopyToFolder(media, folder)
            },
            onDismiss = { folderPickerMode = null }
        )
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
