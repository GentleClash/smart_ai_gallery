package com.smartgallery.ui.viewer

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MotionPhotosOn
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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

/**
 * FR-1.2 & FR-1.3: Deep-Zoom Media Viewer with HorizontalPager swiping.
 *
 * - High-resolution tiled region decoding via SubsamplingScaleImageView (ORIENTATION_USE_EXIF)
 * - Animated GIF / WebP / AVIF loops via Coil 3
 * - Video & extracted Android Motion Photo MP4 playback via AndroidX Media3 ExoPlayer
 * - Source Navigation ("Locate in Folder"), Copy, Move, Rename, Duplicate, EXIF Inspector,
 *   Two-Stage Trash Bin, and Biometric Private Vault transfer.
 */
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
    var playMotionPhoto by remember(media.fileHash) { mutableStateOf(false) }
    var motionPhotoStatus by remember(media.fileHash) { mutableStateOf<String?>(null) }
    var showFileOpsDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameInput by remember(media.filePath) { mutableStateOf(file.nameWithoutExtension) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF050608))
            .testTag("deep_zoom_media_viewer")
    ) {
        // 1. HorizontalPager swiping through the active media collection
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
                onMotionPhotoStatus = { msg ->
                    if (isCurrentPage) motionPhotoStatus = msg
                }
            )
        }

        // Motion Photo status toast when extraction fails or is preparing
        motionPhotoStatus?.let { status ->
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFFBBF24),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
        }

        // 2. Top Overlay Controls (Back, Title, Motion Photo Toggle, Favorite, EXIF Inspector)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.65f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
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
                    text = file.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1
                )
                Text(
                    text = "${pagerState.currentPage + 1}/${items.size} • ${media.width}×${media.height} • /${media.folderName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF9CA3AF)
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
                        contentDescription = "Toggle Motion Photo",
                        tint = if (playMotionPhoto) Color(0xFFFBBF24) else Color.White
                    )
                }
            }

            IconButton(
                onClick = { onToggleFavorite(media) },
                modifier = Modifier.testTag("viewer_favorite_button")
            ) {
                Icon(
                    imageVector = if (media.isFavorite == 1) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Toggle Favorite",
                    tint = if (media.isFavorite == 1) Color(0xFFF43F5E) else Color.White
                )
            }

            IconButton(
                onClick = { onOpenExifInspector(media) },
                modifier = Modifier.testTag("viewer_exif_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = "EXIF & Hash Inspector",
                    tint = Color(0xFF38BDF8)
                )
            }
        }

        // 3. Bottom Action Bar (Locate in Folder, File Ops, Vault, Share/Open With, Trash)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.78f))
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = { onLocateInFolder(media) },
                    modifier = Modifier.testTag("viewer_locate_in_folder_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Text(" Locate in Folder", style = MaterialTheme.typography.labelSmall)
                }

                FilledTonalButton(
                    onClick = { showFileOpsDialog = true },
                    modifier = Modifier.testTag("viewer_file_ops_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null)
                    Text(" File Ops", style = MaterialTheme.typography.labelSmall)
                }

                if (media.isPrivate == 0) {
                    FilledTonalButton(
                        onClick = { onMoveToVault(media) },
                        modifier = Modifier.testTag("viewer_move_to_vault_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null)
                        Text(" Move to Vault", style = MaterialTheme.typography.labelSmall)
                    }
                } else {
                    FilledTonalButton(
                        onClick = { onRestoreFromVault(media) },
                        modifier = Modifier.testTag("viewer_restore_vault_button")
                    ) {
                        Icon(Icons.Default.LockOpen, contentDescription = null)
                        Text(" Restore Public", style = MaterialTheme.typography.labelSmall)
                    }
                }

                IconButton(
                    onClick = { SystemIntentHandler.shareMedia(context, media) },
                    modifier = Modifier.testTag("viewer_share_button")
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share", tint = Color.White)
                }

                IconButton(
                    onClick = { SystemIntentHandler.editMedia(context, media) },
                    modifier = Modifier.testTag("viewer_edit_button")
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit", tint = Color.White)
                }

                IconButton(
                    onClick = { SystemIntentHandler.openWithExternalApp(context, media) },
                    modifier = Modifier.testTag("viewer_open_with_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = "Open With", tint = Color.White)
                }

                IconButton(
                    onClick = { onMoveToTrash(media) },
                    modifier = Modifier.testTag("viewer_trash_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Move to Trash",
                        tint = Color(0xFFF43F5E)
                    )
                }
            }
        }
    }

    // EXIF & Content Hash Inspector Bottom Sheet (FR-1.3 & Section 7.3)
    if (exifMetadata != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissExifInspector,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Non-Destructive EXIF & xxHash64 Inspector",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Spacer(modifier = Modifier.height(10.dp))
                ExifRow("xxHash64 (Primary Key)", exifMetadata.fileHash)
                ExifRow("File Name", exifMetadata.fileName)
                ExifRow("Folder Path", exifMetadata.filePath)
                ExifRow("Resolution & Size", "${exifMetadata.resolution} • ${exifMetadata.fileSizeFormatted}")
                ExifRow("EXIF Orientation", exifMetadata.exifOrientationLabel)
                ExifRow("Camera Body", exifMetadata.cameraMakeModel)
                ExifRow("Lens & Focal Length", exifMetadata.lensAndFocalLength)
                ExifRow("Exposure", exifMetadata.exposureDetails)
                ExifRow("Color Profile", exifMetadata.colorSpace)
                ExifRow("Motion Photo Stream", if (exifMetadata.isMotionPhoto) "Embedded MP4 Present" else "Static Frame")
                ExifRow("AI Index Status Bitmask", exifMetadata.indexBitmaskSummary)

                if (exifMetadata.tags.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Preserved WD14 Character & General Tags:",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF38BDF8)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        exifMetadata.tags.forEach { tag ->
                            AssistChip(
                                onClick = {},
                                label = {
                                    Text("${tag.tagName} (${(tag.confidence * 100).toInt()}%)")
                                }
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // File Operations Dialog (Copy, Move, Rename, Duplicate)
    if (showFileOpsDialog) {
        val targetFolders = (availableFolders + listOf("Camera", "CosplayShoots", "Illustrations_2D", "ReferenceBoard"))
            .distinct()
            .filter { it != media.folderName }

        AlertDialog(
            onDismissRequest = { showFileOpsDialog = false },
            title = { Text("File Operations (Zero AI Re-Index)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "xxHash64 (${media.fileHash.take(12)}…) links embeddings by content hash. Moving or renaming updates SQLite paths instantaneously.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedButton(
                        onClick = {
                            showFileOpsDialog = false
                            showRenameDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DriveFileRenameOutline, contentDescription = null)
                        Text(" Rename File")
                    }
                    OutlinedButton(
                        onClick = {
                            showFileOpsDialog = false
                            onDuplicate(media)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null)
                        Text(" Duplicate in Current Folder")
                    }
                    Text(
                        text = "Move or Copy to Folder:",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    targetFolders.forEach { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    showFileOpsDialog = false
                                    onMoveToFolder(media, folder)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Move → $folder")
                            }
                            OutlinedButton(
                                onClick = {
                                    showFileOpsDialog = false
                                    onCopyToFolder(media, folder)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Copy → $folder")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFileOpsDialog = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Media File") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("New file name") },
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
                    Text("Save Rename")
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
private fun MediaPageSurface(
    media: MediaFileEntity,
    playMotionPhoto: Boolean,
    onMotionPhotoStatus: (String?) -> Unit
) {
    val context = LocalContext.current
    val file = remember(media.filePath) { File(media.filePath) }
    val isVideo = media.mimeType.startsWith("video/", ignoreCase = true)
    var extractedMotionMp4 by remember(media.fileHash) { mutableStateOf<File?>(null) }

    LaunchedEffect(playMotionPhoto, media.filePath) {
        if (playMotionPhoto && !isVideo && file.exists()) {
            onMotionPhotoStatus("Extracting embedded Motion Photo stream…")
            val mp4 = MotionPhotoHelper.extractMotionPhotoVideo(context, file, media.fileHash)
            extractedMotionMp4 = mp4
            onMotionPhotoStatus(if (mp4 == null) "No embedded MP4 stream found in this file." else null)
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
                    modifier = Modifier.fillMaxSize()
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
                            tag = file.absolutePath
                        }
                    },
                    update = { view ->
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
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.headlineMedium,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Tiled Region Decoder (SubsamplingScaleImageView) • ${media.width}×${media.height}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF38BDF8)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "xxHash64: ${media.fileHash}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF9CA3AF)
                            )
                            Text(
                                text = "Path: ${media.filePath}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF9CA3AF)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * FR-1.6 Inbound: External ACTION_VIEW media viewer for content:// or file:// URIs.
 */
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
            .background(Color(0xFF050608))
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
                .background(Color.Black.copy(alpha = 0.65f))
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 6.dp),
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
                text = uri.lastPathSegment ?: "External Media",
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onOpenGallery) {
                Text("Open Gallery")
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
private fun ExifRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF9CA3AF),
            modifier = Modifier.weight(0.42f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            modifier = Modifier.weight(0.58f)
        )
    }
}
