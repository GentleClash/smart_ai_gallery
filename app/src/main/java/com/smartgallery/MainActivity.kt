package com.smartgallery

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.smartgallery.core.intent.LaunchIntentMode
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import com.smartgallery.ui.GalleryTab
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.LibrarySection
import com.smartgallery.ui.ViewerSource
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.theme.SmartAIGalleryTheme
import com.smartgallery.ui.viewer.DeepZoomMediaViewer
import com.smartgallery.ui.viewer.ExternalMediaViewerScreen
import java.io.File

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val database = SmartGalleryDatabase.getInstance(applicationContext)
        val repository = GalleryRepository(applicationContext, database.galleryDao())
        val vaultAuthManager = VaultAuthManager(applicationContext)
        val launchMode = SystemIntentHandler.parseInboundIntent(intent)

        setContent {
            SmartAIGalleryTheme {
                val galleryViewModel: GalleryViewModel = viewModel(
                    factory = GalleryViewModel.Factory(repository, vaultAuthManager)
                )

                SmartGalleryApp(
                    activity = this,
                    viewModel = galleryViewModel,
                    vaultAuthManager = vaultAuthManager,
                    launchMode = launchMode
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartGalleryApp(
    activity: FragmentActivity,
    viewModel: GalleryViewModel,
    vaultAuthManager: VaultAuthManager,
    launchMode: LaunchIntentMode
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val timelineMedia by viewModel.timelineMedia.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val activeFolderMedia by viewModel.activeFolderMedia.collectAsStateWithLifecycle()
    val favoriteMedia by viewModel.favoriteMedia.collectAsStateWithLifecycle()
    val vaultMedia by viewModel.vaultMedia.collectAsStateWithLifecycle()
    val trashedMedia by viewModel.trashedMedia.collectAsStateWithLifecycle()

    var showExternalViewer by remember(launchMode) {
        mutableStateOf(launchMode is LaunchIntentMode.ExternalViewMode)
    }
    var showTopMenu by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.syncMediaStore()
    }

    LaunchedEffect(Unit) {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms)
    }

    if (showExternalViewer && launchMode is LaunchIntentMode.ExternalViewMode) {
        ExternalMediaViewerScreen(
            uri = launchMode.targetUri,
            mimeType = launchMode.mimeType,
            onBack = { activity.finish() },
            onOpenGallery = { showExternalViewer = false }
        )
        return
    }

    val activeViewerMedia = uiState.activeViewerMedia
    if (activeViewerMedia != null) {
        val liveViewerList = when (uiState.activeViewerSource) {
            ViewerSource.TIMELINE -> timelineMedia
            ViewerSource.FOLDER -> activeFolderMedia
            ViewerSource.FAVORITES -> favoriteMedia
            ViewerSource.VAULT -> vaultMedia
            null -> uiState.activeViewerList
        }.ifEmpty { uiState.activeViewerList.ifEmpty { listOf(activeViewerMedia) } }

        DeepZoomMediaViewer(
            mediaItems = liveViewerList,
            activeMedia = activeViewerMedia,
            exifMetadata = uiState.activeExifMetadata,
            availableFolders = folders.map { it.folderName },
            onActiveMediaChanged = { viewModel.updateActiveViewerMedia(it) },
            onBack = { viewModel.closeMediaViewer() },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onLocateInFolder = { viewModel.locateInFolder(it) },
            onOpenExifInspector = { viewModel.loadExifInspector(it.fileHash) },
            onDismissExifInspector = { viewModel.dismissExifInspector() },
            onMoveToFolder = { target, folder -> viewModel.moveFileToFolder(target.fileHash, folder) },
            onCopyToFolder = { target, folder -> viewModel.duplicateOrCopyFile(target.fileHash, folder) },
            onDuplicate = { target -> viewModel.duplicateOrCopyFile(target.fileHash, null) },
            onRename = { target, newName -> viewModel.renameFile(target.fileHash, newName) },
            onMoveToVault = { target -> viewModel.moveMediaToVault(target.fileHash) },
            onRestoreFromVault = { target -> viewModel.restoreMediaFromVault(target.fileHash) },
            onMoveToTrash = { target -> viewModel.moveMediaToTrash(target.fileHash) }
        )
        return
    }

    val handleMediaClick: (MediaFileEntity, List<MediaFileEntity>, ViewerSource) -> Unit = { media, list, source ->
        when (launchMode) {
            is LaunchIntentMode.PickerMode -> {
                SystemIntentHandler.finishPickerWithSelection(activity, media)
            }
            else -> viewModel.openMediaViewer(media, list, source)
        }
    }

    val inLibrarySubScreen = uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection != LibrarySection.HOME
    val inFolderDetail = uiState.activeTab == GalleryTab.FOLDERS && uiState.selectedFolder != null

    val topTitle = when {
        inFolderDetail -> uiState.selectedFolder.orEmpty()
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.VAULT -> "Private Vault"
        uiState.activeTab == GalleryTab.LIBRARY && uiState.librarySection == LibrarySection.TRASH -> "Trash"
        uiState.activeTab == GalleryTab.TIMELINE -> "Photos"
        uiState.activeTab == GalleryTab.FOLDERS -> "Albums"
        uiState.activeTab == GalleryTab.FAVORITES -> "Favorites"
        else -> "Library"
    }

    Scaffold(
        topBar = {
            if (uiState.activeTab == GalleryTab.TIMELINE && uiState.isSearchActive) {
                TopAppBar(
                    title = {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = { viewModel.updateSearchQuery(it) },
                            placeholder = { Text("Search photos or albums") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp)
                                .testTag("timeline_search_input")
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { viewModel.setSearchActive(false) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close search")
                        }
                    },
                    actions = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear")
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            text = topTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        if (inFolderDetail) {
                            IconButton(onClick = { viewModel.selectFolder(null) }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        } else if (inLibrarySubScreen) {
                            IconButton(onClick = { viewModel.openLibrarySection(LibrarySection.HOME) }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (uiState.activeTab == GalleryTab.TIMELINE) {
                            IconButton(onClick = { viewModel.setSearchActive(true) }) {
                                Icon(Icons.Default.Search, contentDescription = "Search")
                            }
                        }

                        if (!inLibrarySubScreen) {
                            Box {
                                IconButton(onClick = { showTopMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = "Menu")
                                }
                                DropdownMenu(
                                    expanded = showTopMenu,
                                    onDismissRequest = { showTopMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Refresh media") },
                                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                                        onClick = {
                                            showTopMenu = false
                                            viewModel.syncMediaStore()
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
                                                showTopMenu = false
                                                viewModel.setGridColumns(cols)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        bottomBar = {
            if (!inLibrarySubScreen) {
                val navColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    NavigationBarItem(
                        selected = uiState.activeTab == GalleryTab.TIMELINE,
                        onClick = { viewModel.selectTab(GalleryTab.TIMELINE) },
                        icon = {
                            Icon(
                                if (uiState.activeTab == GalleryTab.TIMELINE) Icons.Filled.PhotoLibrary
                                else Icons.Outlined.PhotoLibrary,
                                contentDescription = "Photos"
                            )
                        },
                        label = { Text("Photos", maxLines = 1, softWrap = false) },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_timeline")
                    )
                    NavigationBarItem(
                        selected = uiState.activeTab == GalleryTab.FOLDERS,
                        onClick = { viewModel.selectTab(GalleryTab.FOLDERS) },
                        icon = {
                            Icon(
                                if (uiState.activeTab == GalleryTab.FOLDERS) Icons.Filled.Folder
                                else Icons.Outlined.Folder,
                                contentDescription = "Albums"
                            )
                        },
                        label = { Text("Albums", maxLines = 1, softWrap = false) },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_folders")
                    )
                    NavigationBarItem(
                        selected = uiState.activeTab == GalleryTab.FAVORITES,
                        onClick = { viewModel.selectTab(GalleryTab.FAVORITES) },
                        icon = {
                            Icon(
                                if (uiState.activeTab == GalleryTab.FAVORITES) Icons.Filled.Favorite
                                else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Favorites"
                            )
                        },
                        label = { Text("Favorites", maxLines = 1, softWrap = false) },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_favorites")
                    )
                    NavigationBarItem(
                        selected = uiState.activeTab == GalleryTab.LIBRARY,
                        onClick = { viewModel.selectTab(GalleryTab.LIBRARY) },
                        icon = { Icon(Icons.Outlined.VideoLibrary, contentDescription = "Library") },
                        label = { Text("Library", maxLines = 1, softWrap = false) },
                        colors = navColors,
                        modifier = Modifier.testTag("nav_tab_library")
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (launchMode is LaunchIntentMode.PickerMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Select a photo or video to attach",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            uiState.statusBannerMessage?.let { msg ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clickable { viewModel.clearStatusBanner() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            when (uiState.activeTab) {
                GalleryTab.TIMELINE -> {
                    PinchZoomMediaGrid(
                        mediaItems = timelineMedia,
                        columns = uiState.gridColumns,
                        highlightedFileHash = uiState.highlightedFileHash,
                        onColumnsChanged = { viewModel.setGridColumns(it) },
                        onMediaClick = { handleMediaClick(it, timelineMedia, ViewerSource.TIMELINE) },
                        groupByDate = true,
                        emptyTitle = if (uiState.searchQuery.isNotBlank()) "No matches found" else "No photos or videos yet",
                        emptySubtitle = if (uiState.searchQuery.isNotBlank()) {
                            "Try a different filename or album name."
                        } else {
                            "Allow media access and tap Refresh from the menu."
                        }
                    )
                }

                GalleryTab.FOLDERS -> {
                    val selectedFolder = uiState.selectedFolder
                    if (selectedFolder == null) {
                        AlbumsGrid(
                            folders = folders,
                            onFolderClick = { viewModel.selectFolder(it.folderName) }
                        )
                    } else {
                        BackHandler { viewModel.selectFolder(null) }
                        PinchZoomMediaGrid(
                            mediaItems = activeFolderMedia,
                            columns = uiState.gridColumns,
                            highlightedFileHash = uiState.highlightedFileHash,
                            onColumnsChanged = { viewModel.setGridColumns(it) },
                            onMediaClick = { handleMediaClick(it, activeFolderMedia, ViewerSource.FOLDER) },
                            emptyTitle = "This album is empty",
                            emptySubtitle = "Photos and videos you add to $selectedFolder will appear here."
                        )
                    }
                }

                GalleryTab.FAVORITES -> {
                    PinchZoomMediaGrid(
                        mediaItems = favoriteMedia,
                        columns = uiState.gridColumns,
                        highlightedFileHash = uiState.highlightedFileHash,
                        onColumnsChanged = { viewModel.setGridColumns(it) },
                        onMediaClick = { handleMediaClick(it, favoriteMedia, ViewerSource.FAVORITES) },
                        emptyTitle = "No favorites yet",
                        emptySubtitle = "Tap the heart icon while viewing a photo to save it here."
                    )
                }

                GalleryTab.LIBRARY -> {
                    when (uiState.librarySection) {
                        LibrarySection.HOME -> {
                            LibraryHomeContent(
                                trashedCount = trashedMedia.size,
                                vaultCount = if (uiState.isVaultUnlocked) vaultMedia.size else null,
                                hasAllFiles = SystemIntentHandler.hasAllFilesAccess(),
                                hasManageMedia = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                                    SystemIntentHandler.canManageMedia(context),
                                onOpenVault = { viewModel.openLibrarySection(LibrarySection.VAULT) },
                                onOpenTrash = { viewModel.openLibrarySection(LibrarySection.TRASH) },
                                onRequestAllFiles = { SystemIntentHandler.requestManageExternalStorage(context) },
                                onRequestManageMedia = { SystemIntentHandler.requestManageMediaPermission(context) }
                            )
                        }

                        LibrarySection.VAULT -> {
                            BackHandler { viewModel.openLibrarySection(LibrarySection.HOME) }
                            PrivateVaultContent(
                                activity = activity,
                                vaultAuthManager = vaultAuthManager,
                                isUnlocked = uiState.isVaultUnlocked,
                                isCustomPinConfigured = uiState.isCustomPinConfigured,
                                pinError = uiState.vaultPinError,
                                vaultItems = vaultMedia,
                                columns = uiState.gridColumns,
                                onBiometricSuccess = { viewModel.onBiometricUnlockSuccess() },
                                onVerifyPin = { viewModel.verifyVaultPin(it) },
                                onUpdatePin = { viewModel.updateVaultPin(it) },
                                onLockVault = { viewModel.lockVault() },
                                onColumnsChanged = { viewModel.setGridColumns(it) },
                                onMediaClick = { handleMediaClick(it, vaultMedia, ViewerSource.VAULT) }
                            )
                        }

                        LibrarySection.TRASH -> {
                            BackHandler { viewModel.openLibrarySection(LibrarySection.HOME) }
                            TrashBinContent(
                                trashedItems = trashedMedia,
                                columns = uiState.gridColumns,
                                onColumnsChanged = { viewModel.setGridColumns(it) },
                                onRestoreItem = { viewModel.restoreFromTrash(it.fileHash) },
                                onDeleteItemPermanently = { viewModel.purgeTrashPermanently(listOf(it.fileHash)) },
                                onPurgeAll = { viewModel.purgeTrashPermanently(trashedMedia.map { it.fileHash }) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlbumsGrid(
    folders: List<FolderSummary>,
    onFolderClick: (FolderSummary) -> Unit
) {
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
                text = "No albums yet",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Device folders containing photos or videos will show up here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(folders, key = { it.folderName }) { folder ->
            val coverFile = remember(folder.coverPath) { File(folder.coverPath) }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onFolderClick(folder) }
                    .testTag("folder_card_${folder.folderName}")
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    AsyncImage(
                        model = coverFile,
                        contentDescription = folder.folderName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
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
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = folder.folderName,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${folder.mediaCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LibraryHomeContent(
    trashedCount: Int,
    vaultCount: Int?,
    hasAllFiles: Boolean,
    hasManageMedia: Boolean,
    onOpenVault: () -> Unit,
    onOpenTrash: () -> Unit,
    onRequestAllFiles: () -> Unit,
    onRequestManageMedia: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LibraryRowCard(
            icon = Icons.Default.Lock,
            title = "Private Vault",
            subtitle = if (vaultCount != null) "$vaultCount hidden item${if (vaultCount == 1) "" else "s"}" else "Protected by biometrics or PIN",
            onClick = onOpenVault
        )
        LibraryRowCard(
            icon = Icons.Default.DeleteOutline,
            title = "Trash",
            subtitle = if (trashedCount > 0) "$trashedCount item${if (trashedCount == 1) "" else "s"} • Deleted after 30 days" else "Empty",
            onClick = onOpenTrash
        )
        LibraryRowCard(
            icon = Icons.Default.AutoAwesome,
            title = "Smart search & people",
            subtitle = "On-device grouping and search coming soon",
            enabled = false,
            onClick = {}
        )

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Permissions",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp)
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PermissionRow(
                    title = "All files access",
                    subtitle = "Needed for silent moves to Vault and Trash",
                    granted = hasAllFiles,
                    onAllow = onRequestAllFiles
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    PermissionRow(
                        title = "Manage media",
                        subtitle = "Skip extra system delete confirmation prompts",
                        granted = hasManageMedia,
                        onAllow = onRequestManageMedia
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (enabled) {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    granted: Boolean,
    onAllow: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Security,
            contentDescription = null,
            tint = if (granted) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (granted) {
            Text(
                text = "Allowed",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF4ADE80)
            )
        } else {
            FilledTonalButton(onClick = onAllow) {
                Text("Allow")
            }
        }
    }
}

@Composable
private fun PrivateVaultContent(
    activity: FragmentActivity,
    vaultAuthManager: VaultAuthManager,
    isUnlocked: Boolean,
    isCustomPinConfigured: Boolean,
    pinError: String?,
    vaultItems: List<MediaFileEntity>,
    columns: Int,
    onBiometricSuccess: () -> Unit,
    onVerifyPin: (String) -> Unit,
    onUpdatePin: (String) -> Unit,
    onLockVault: () -> Unit,
    onColumnsChanged: (Int) -> Unit,
    onMediaClick: (MediaFileEntity) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPinInput by remember { mutableStateOf("") }

    if (!isUnlocked) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Fingerprint,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Unlock Private Vault",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Photos and videos here are hidden from your main gallery and other apps.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    vaultAuthManager.promptBiometricUnlock(
                        activity = activity,
                        onSuccess = onBiometricSuccess,
                        onFallbackToPin = {}
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_biometric_unlock_button")
            ) {
                Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Unlock with biometrics")
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it },
                label = {
                    Text(if (isCustomPinConfigured) "PIN" else "PIN (set a custom PIN after unlocking)")
                },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_input")
            )
            pinError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = { onVerifyPin(pinInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_submit_button")
            ) {
                Text("Unlock with PIN")
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${vaultItems.size} item${if (vaultItems.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showChangePinDialog = true }) {
                        Icon(Icons.Default.Password, contentDescription = "Change PIN")
                    }
                    OutlinedButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("vault_lock_button")
                    ) {
                        Text("Lock")
                    }
                }
            }
            PinchZoomMediaGrid(
                mediaItems = vaultItems,
                columns = columns,
                highlightedFileHash = null,
                onColumnsChanged = onColumnsChanged,
                onMediaClick = onMediaClick,
                emptyTitle = "Vault is empty",
                emptySubtitle = "Open any photo and choose More → Move to Private Vault."
            )
        }

        if (showChangePinDialog) {
            AlertDialog(
                onDismissRequest = { showChangePinDialog = false },
                title = { Text("Change Vault PIN") },
                text = {
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = { newPinInput = it },
                        label = { Text("New PIN (4+ digits)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUpdatePin(newPinInput)
                            newPinInput = ""
                            showChangePinDialog = false
                        }
                    ) {
                        Text("Save")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePinDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun TrashBinContent(
    trashedItems: List<MediaFileEntity>,
    columns: Int,
    onColumnsChanged: (Int) -> Unit,
    onRestoreItem: (MediaFileEntity) -> Unit,
    onDeleteItemPermanently: (MediaFileEntity) -> Unit,
    onPurgeAll: () -> Unit
) {
    var selectedTrashItem by remember { mutableStateOf<MediaFileEntity?>(null) }
    var showEmptyConfirm by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Items are deleted after 30 days",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            if (trashedItems.isNotEmpty()) {
                TextButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.testTag("trash_purge_all_button")
                ) {
                    Icon(
                        Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Empty", color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
        PinchZoomMediaGrid(
            mediaItems = trashedItems,
            columns = columns,
            highlightedFileHash = null,
            onColumnsChanged = onColumnsChanged,
            onMediaClick = { selectedTrashItem = it },
            emptyTitle = "Trash is empty",
            emptySubtitle = "Deleted photos and videos stay here for 30 days before removal."
        )
    }

    selectedTrashItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedTrashItem = null },
            title = { Text("Trashed item") },
            text = { Text("Restore this item back to your gallery or delete it permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRestoreItem(item)
                        selectedTrashItem = null
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            onDeleteItemPermanently(item)
                            selectedTrashItem = null
                        }
                    ) {
                        Text("Delete", color = MaterialTheme.colorScheme.tertiary)
                    }
                    TextButton(onClick = { selectedTrashItem = null }) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    if (showEmptyConfirm) {
        AlertDialog(
            onDismissRequest = { showEmptyConfirm = false },
            title = { Text("Empty Trash?") },
            text = {
                Text("This permanently deletes ${trashedItems.size} item${if (trashedItems.size == 1) "" else "s"}. This can't be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        onPurgeAll()
                    }
                ) {
                    Text("Delete all")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEmptyConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
