package com.smartgallery

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartgallery.core.intent.LaunchIntentMode
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import com.smartgallery.ui.GalleryTab
import com.smartgallery.ui.GalleryViewModel
import com.smartgallery.ui.components.PinchZoomMediaGrid
import com.smartgallery.ui.theme.SmartAIGalleryTheme
import com.smartgallery.ui.viewer.DeepZoomMediaViewer
import com.smartgallery.ui.viewer.ExternalMediaViewerScreen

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
                    factory = GalleryViewModel.Factory(repository, vaultAuthManager, database)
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
    val virtualAlbumMedia by viewModel.virtualAlbumMedia.collectAsStateWithLifecycle()
    val vaultMedia by viewModel.vaultMedia.collectAsStateWithLifecycle()
    val trashedMedia by viewModel.trashedMedia.collectAsStateWithLifecycle()

    var showExternalViewer by remember(launchMode) {
        mutableStateOf(launchMode is LaunchIntentMode.ExternalViewMode)
    }

    // Request media read permissions on launch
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

    // FR-1.6 Inbound: ACTION_VIEW external image/video viewer
    if (showExternalViewer && launchMode is LaunchIntentMode.ExternalViewMode) {
        ExternalMediaViewerScreen(
            uri = launchMode.targetUri,
            mimeType = launchMode.mimeType,
            onBack = { activity.finish() },
            onOpenGallery = { showExternalViewer = false }
        )
        return
    }

    // Full-screen Deep-Zoom Viewer overlay with HorizontalPager when a photo is selected
    val activeViewerMedia = uiState.activeViewerMedia
    if (activeViewerMedia != null) {
        DeepZoomMediaViewer(
            mediaItems = uiState.activeViewerList.ifEmpty { listOf(activeViewerMedia) },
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

    val handleMediaClick: (MediaFileEntity, List<MediaFileEntity>) -> Unit = { media, list ->
        when (launchMode) {
            is LaunchIntentMode.PickerMode -> {
                SystemIntentHandler.finishPickerWithSelection(activity, media)
            }
            else -> viewModel.openMediaViewer(media, list)
        }
    }

    val needsAllFiles = !SystemIntentHandler.hasAllFilesAccess()
    val needsManageMedia = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !SystemIntentHandler.canManageMedia(context)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Smart AI Gallery",
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = "Local-First • xxHash64 • ${uiState.gridColumns}-Col Grid",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = {
                            val next = if (uiState.gridColumns >= 6) 2 else uiState.gridColumns + 1
                            viewModel.setGridColumns(next)
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("column_count_toggle_button")
                    ) {
                        Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${uiState.gridColumns}×")
                    }

                    IconButton(
                        onClick = { viewModel.syncMediaStore() },
                        modifier = Modifier.testTag("sync_media_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Sync & Hash Media")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.TIMELINE,
                    onClick = { viewModel.selectTab(GalleryTab.TIMELINE) },
                    icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = "Timeline") },
                    label = { Text("Photos", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_timeline")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.FOLDERS,
                    onClick = { viewModel.selectTab(GalleryTab.FOLDERS) },
                    icon = { Icon(Icons.Default.Folder, contentDescription = "Folders") },
                    label = { Text("Folders", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_folders")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.FAVORITES,
                    onClick = { viewModel.selectTab(GalleryTab.FAVORITES) },
                    icon = { Icon(Icons.Default.Favorite, contentDescription = "Favorites") },
                    label = { Text("Favs", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_favorites")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.AI_VIRTUAL_ALBUMS,
                    onClick = { viewModel.selectTab(GalleryTab.AI_VIRTUAL_ALBUMS) },
                    icon = { Icon(Icons.Default.AutoAwesome, contentDescription = "AI Albums") },
                    label = { Text("AI", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_ai_albums")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.VAULT,
                    onClick = { viewModel.selectTab(GalleryTab.VAULT) },
                    icon = { Icon(Icons.Default.Lock, contentDescription = "Vault") },
                    label = { Text("Vault", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_vault")
                )
                NavigationBarItem(
                    selected = uiState.activeTab == GalleryTab.TRASH,
                    onClick = { viewModel.selectTab(GalleryTab.TRASH) },
                    icon = { Icon(Icons.Default.DeleteSweep, contentDescription = "Trash") },
                    label = { Text("Trash", maxLines = 1, softWrap = false) },
                    modifier = Modifier.testTag("nav_tab_trash")
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Inbound Picker Mode Banner (FR-1.6)
            if (launchMode is LaunchIntentMode.PickerMode) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Inbound Intent Picker Mode (${launchMode.mimeFilter}) — Tap any photo to return URI",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // Storage & Manage Media Quick-Grant Banner (Android 11-16+)
            if (needsAllFiles || needsManageMedia) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column {
                            Text(
                                text = "Silent Vault & Trash Storage Access",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Grant All-Files and/or Manage Media access to move files without system confirmation popups.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (needsAllFiles) {
                                FilledTonalButton(
                                    onClick = { SystemIntentHandler.requestManageExternalStorage(context) },
                                    modifier = Modifier.testTag("grant_manage_storage_button")
                                ) {
                                    Text("All Files")
                                }
                            }
                            if (needsManageMedia) {
                                OutlinedButton(
                                    onClick = { SystemIntentHandler.requestManageMediaPermission(context) },
                                    modifier = Modifier.testTag("grant_manage_media_button")
                                ) {
                                    Text("Manage Media")
                                }
                            }
                        }
                    }
                }
            }

            // Status Banner Toast
            uiState.statusBannerMessage?.let { msg ->
                Surface(
                    color = Color(0xFF164E63),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clickable { viewModel.clearStatusBanner() },
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFCFFAFE),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Active Tab Content
            when (uiState.activeTab) {
                GalleryTab.TIMELINE -> {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { viewModel.updateSearchQuery(it) },
                        placeholder = { Text("Filter by filename, folder, or WD14 tag…") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag("timeline_search_input")
                    )

                    PinchZoomMediaGrid(
                        mediaItems = timelineMedia,
                        columns = uiState.gridColumns,
                        highlightedFileHash = uiState.highlightedFileHash,
                        onColumnsChanged = { viewModel.setGridColumns(it) },
                        onMediaClick = { handleMediaClick(it, timelineMedia) },
                        groupByDate = true
                    )
                }

                GalleryTab.FOLDERS -> {
                    val selectedFolder = uiState.selectedFolder
                    if (selectedFolder == null) {
                        FolderBucketsGrid(
                            folders = folders,
                            onFolderClick = { viewModel.selectFolder(it.folderName) }
                        )
                    } else {
                        BackHandler { viewModel.selectFolder(null) }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Folder: /$selectedFolder (${activeFolderMedia.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            OutlinedButton(onClick = { viewModel.selectFolder(null) }) {
                                Text("All Folders")
                            }
                        }
                        PinchZoomMediaGrid(
                            mediaItems = activeFolderMedia,
                            columns = uiState.gridColumns,
                            highlightedFileHash = uiState.highlightedFileHash,
                            onColumnsChanged = { viewModel.setGridColumns(it) },
                            onMediaClick = { handleMediaClick(it, activeFolderMedia) }
                        )
                    }
                }

                GalleryTab.FAVORITES -> {
                    PinchZoomMediaGrid(
                        mediaItems = favoriteMedia,
                        columns = uiState.gridColumns,
                        highlightedFileHash = uiState.highlightedFileHash,
                        onColumnsChanged = { viewModel.setGridColumns(it) },
                        onMediaClick = { handleMediaClick(it, favoriteMedia) }
                    )
                }

                GalleryTab.AI_VIRTUAL_ALBUMS -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.virtualAlbumDomain == 0,
                            onClick = { viewModel.setVirtualAlbumDomain(0) },
                            label = { Text("3D Humans & Cosplayers") }
                        )
                        FilterChip(
                            selected = uiState.virtualAlbumDomain == 1,
                            onClick = { viewModel.setVirtualAlbumDomain(1) },
                            label = { Text("2D Illustrations & OCs") }
                        )
                    }
                    PinchZoomMediaGrid(
                        mediaItems = virtualAlbumMedia,
                        columns = uiState.gridColumns,
                        highlightedFileHash = uiState.highlightedFileHash,
                        onColumnsChanged = { viewModel.setGridColumns(it) },
                        onMediaClick = { handleMediaClick(it, virtualAlbumMedia) }
                    )
                }

                GalleryTab.VAULT -> {
                    PrivateVaultTabContent(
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
                        onMediaClick = { handleMediaClick(it, vaultMedia) }
                    )
                }

                GalleryTab.TRASH -> {
                    TrashBinTabContent(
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

@Composable
private fun FolderBucketsGrid(
    folders: List<FolderSummary>,
    onFolderClick: (FolderSummary) -> Unit
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(folders, key = { it.folderName }) { folder ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onFolderClick(folder) }
                    .testTag("folder_card_${folder.folderName}")
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "${folder.mediaCount} items",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = folder.folderName,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Cover hash: ${folder.coverHash.take(10)}…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PrivateVaultTabContent(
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
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Fingerprint,
                contentDescription = "Biometric Vault",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Biometric Private Vault (.nomedia)",
                style = MaterialTheme.typography.headlineMedium
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Files in /Android/media/<pkg>/vault/.nomedia/ are hidden from system & OEM media indexers while preserving xxHash64, face clusters, and tags.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(20.dp))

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
                Icon(Icons.Default.Fingerprint, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Authenticate with Biometrics")
            }

            Spacer(modifier = Modifier.height(16.dp))
            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it },
                label = {
                    Text(
                        if (isCustomPinConfigured) "Vault PIN" else "Vault PIN (change after unlocking)"
                    )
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
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            FilledTonalButton(
                onClick = { onVerifyPin(pinInput) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_pin_submit_button")
            ) {
                Text("Unlock with Vault PIN")
            }
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unlocked .nomedia Vault (${vaultItems.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Zero re-indexing active • xxHash64 intact",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF34D399)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { showChangePinDialog = true }) {
                        Icon(Icons.Default.Password, contentDescription = "Set/Change Vault PIN")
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
                onMediaClick = onMediaClick
            )
        }

        if (showChangePinDialog) {
            AlertDialog(
                onDismissRequest = { showChangePinDialog = false },
                title = { Text("Set Custom Vault PIN") },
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
                        Text("Save PIN")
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
private fun TrashBinTabContent(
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
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Two-Stage Trash Bin (${trashedItems.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = ".trash/.nomedia • Auto-purges after 30 days • Tap item for options",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (trashedItems.isNotEmpty()) {
                FilledTonalButton(
                    onClick = { showEmptyConfirm = true },
                    modifier = Modifier.testTag("trash_purge_all_button")
                ) {
                    Icon(Icons.Default.DeleteForever, contentDescription = null)
                    Text(" Empty Trash")
                }
            }
        }
        PinchZoomMediaGrid(
            mediaItems = trashedItems,
            columns = columns,
            highlightedFileHash = null,
            onColumnsChanged = onColumnsChanged,
            onMediaClick = { selectedTrashItem = it }
        )
    }

    selectedTrashItem?.let { item ->
        AlertDialog(
            onDismissRequest = { selectedTrashItem = null },
            title = { Text("Trashed Item") },
            text = {
                Text("Restore this item with its AI tags & clusters, or delete it permanently?")
            },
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
                        Text("Delete Permanently", color = MaterialTheme.colorScheme.tertiary)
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
            title = { Text("Empty Trash Permanently?") },
            text = {
                Text("This permanently deletes ${trashedItems.size} item(s) and their saved tags/embeddings. This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEmptyConfirm = false
                        onPurgeAll()
                    }
                ) {
                    Text("Delete All")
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
