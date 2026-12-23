package com.smartgallery.ui.viewer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.MediaFileEntity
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
    onMoveToTrash: (MediaFileEntity) -> Unit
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
    val dateText = remember(media.dateModified) {
        SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault()).format(Date(media.dateModified))
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var playMotionPhoto by remember(media.fileHash) { mutableStateOf(false) }
    var motionPhotoStatus by remember(media.fileHash) { mutableStateOf<String?>(null) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var folderPickerMode by remember { mutableStateOf<FolderPickerMode?>(null) }
    var newFolderInput by remember { mutableStateOf("") }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(media.filePath) { mutableStateOf(file.nameWithoutExtension) }
    var showTechnicalDetails by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("deep_zoom_media_viewer")
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            key = { index -> items[index].fileHash }
        ) { page ->
            val pageMedia = items[page]
            val isCurrentPage = page == pagerState.currentPage
            MediaPageSurface(
                media = pageMedia,
                playMotionPhoto = isCurrentPage && playMotionPhoto,
                onTapToggleChrome = { chromeVisible = !chromeVisible },
                onMotionPhotoStatus = { msg ->
                    if (isCurrentPage) motionPhotoStatus = msg
                }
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

                if (media.isMotionPhoto == 1 && !media.mimeType.startsWith("video/", ignoreCase = true)) {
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

        // Single clean bottom bar (5 even icon + label actions)
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.80f))
                        )
                    )
                    .navigationBarsPadding()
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
                    onClick = { onMoveToTrash(media) },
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
                        if (media.isPrivate == 0) onMoveToVault(media) else onRestoreFromVault(media)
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

    // Details bottom sheet (clean info first, technical fields collapsed)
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

    // Real Album Picker Sheet for Move / Copy (no hardcoded fake folders)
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
    playMotionPhoto: Boolean,
    onTapToggleChrome: () -> Unit,
    onMotionPhotoStatus: (String?) -> Unit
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

    Box(modifier = Modifier.fillMaxSize()) {
        when {
            (isVideo && file.exists()) || (playMotionPhoto && extractedMotionMp4 != null) -> {
                val playTarget = if (isVideo) file else extractedMotionMp4!!
                ExoPlayerSurface(uri = Uri.fromFile(playTarget))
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
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTapToggleChrome
                        )
                )
            }

            file.exists() -> {
                AndroidView(
                    factory = { ctx ->
                        SubsamplingScaleImageView(ctx).apply {
                            orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                            setMinimumDpi(40)
                            setDoubleTapZoomDpi(120)
                            setImage(ImageSource.uri(Uri.fromFile(file)))
                            setOnClickListener { onTapToggleChrome() }
                            tag = file.absolutePath
                        }
                    },
                    update = { view ->
                        view.setOnClickListener { onTapToggleChrome() }
                        if (view.tag != file.absolutePath) {
                            view.orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                            view.setImage(ImageSource.uri(Uri.fromFile(file)))
                            view.tag = file.absolutePath
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            else -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onTapToggleChrome
                        )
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("external_media_viewer")
    ) {
        when {
            isVideo -> ExoPlayerSurface(uri = uri)
            isAnimated -> AsyncImage(
                model = uri,
                contentDescription = uri.lastPathSegment,
                modifier = Modifier.fillMaxSize()
            )
            else -> AndroidView(
                factory = { ctx ->
                    SubsamplingScaleImageView(ctx).apply {
                        orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                        setMinimumDpi(40)
                        setDoubleTapZoomDpi(120)
                        setImage(ImageSource.uri(uri))
                        tag = uri.toString()
                    }
                },
                update = { view ->
                    if (view.tag != uri.toString()) {
                        view.orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
                        view.setImage(ImageSource.uri(uri))
                        view.tag = uri.toString()
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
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
}

@Composable
private fun ExoPlayerSurface(uri: Uri) {
    val context = LocalContext.current
    val exoPlayer = remember(uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(exoPlayer) {
        onDispose { exoPlayer.release() }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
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
