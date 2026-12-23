package com.smartgallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GalleryTab {
    TIMELINE,
    FOLDERS,
    FAVORITES,
    AI_VIRTUAL_ALBUMS,
    VAULT,
    TRASH
}

data class GalleryUiState(
    val activeTab: GalleryTab = GalleryTab.TIMELINE,
    val gridColumns: Int = 3,                     // FR-1.1: Pinch-to-zoom 2..6 columns
    val selectedFolder: String? = null,           // Inside Folders tab
    val highlightedFileHash: String? = null,      // Set by "Locate in Folder" (FR-1.3)
    val virtualAlbumDomain: Int = 0,              // 0 = 3D Human/Cosplay, 1 = 2D Illustrations
    val searchQuery: String = "",
    val activeViewerMedia: MediaFileEntity? = null,
    val activeViewerList: List<MediaFileEntity> = emptyList(),
    val activeExifMetadata: ExifMetadata? = null,
    val isVaultUnlocked: Boolean = false,
    val isCustomPinConfigured: Boolean = false,
    val vaultPinError: String? = null,
    val isScanning: Boolean = false,
    val statusBannerMessage: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModel(
    private val repository: GalleryRepository,
    private val vaultAuthManager: VaultAuthManager,
    private val database: SmartGalleryDatabase
) : ViewModel() {

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    val timelineMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .flatMapLatest { state ->
            if (state.searchQuery.isBlank()) {
                repository.timelineMedia
            } else {
                repository.searchPublicMedia(state.searchQuery)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderSummary>> = repository.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeFolderMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .flatMapLatest { state ->
            val folder = state.selectedFolder
            if (folder != null) {
                repository.observeFolderMedia(folder)
            } else {
                repository.timelineMedia
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteMedia: StateFlow<List<MediaFileEntity>> = repository.favoriteMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val virtualAlbumMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .flatMapLatest { state ->
            repository.observeMediaByDomain(state.virtualAlbumDomain)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaultMedia: StateFlow<List<MediaFileEntity>> = repository.vaultMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Only include trashed Vault items when the Private Vault is currently unlocked
    val trashedMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .flatMapLatest { state ->
            if (state.isVaultUnlocked) {
                repository.allTrashedMedia
            } else {
                repository.trashedMedia
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            vaultAuthManager.isCustomPinConfigured.collect { configured ->
                _uiState.update { it.copy(isCustomPinConfigured = configured) }
            }
        }
        viewModelScope.launch {
            SmartGalleryDatabase.ensureInitialSeedIfEmpty(database.galleryDao())
            syncMediaStore()
        }
    }

    fun selectTab(tab: GalleryTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                selectedFolder = if (tab != GalleryTab.FOLDERS) null else it.selectedFolder,
                highlightedFileHash = null
            )
        }
    }

    /**
     * FR-1.1: Pinch-to-change column counts bounded strictly to [2..6].
     */
    fun setGridColumns(columns: Int) {
        val clamped = columns.coerceIn(2, 6)
        _uiState.update { it.copy(gridColumns = clamped) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun selectFolder(folderName: String?) {
        _uiState.update {
            it.copy(
                activeTab = GalleryTab.FOLDERS,
                selectedFolder = folderName,
                highlightedFileHash = null
            )
        }
    }

    fun setVirtualAlbumDomain(domain: Int) {
        _uiState.update { it.copy(virtualAlbumDomain = domain) }
    }

    fun openMediaViewer(media: MediaFileEntity, mediaList: List<MediaFileEntity> = listOf(media)) {
        val list = if (mediaList.any { it.fileHash == media.fileHash }) mediaList else listOf(media)
        _uiState.update {
            it.copy(
                activeViewerMedia = media,
                activeViewerList = list,
                activeExifMetadata = null
            )
        }
    }

    fun updateActiveViewerMedia(media: MediaFileEntity) {
        _uiState.update {
            it.copy(
                activeViewerMedia = media,
                activeExifMetadata = null
            )
        }
    }

    fun closeMediaViewer() {
        _uiState.update {
            it.copy(
                activeViewerMedia = null,
                activeViewerList = emptyList(),
                activeExifMetadata = null
            )
        }
    }

    /**
     * FR-1.3: "Locate in Folder" — jumps directly to the physical directory containing
     * the image from any AI search, timeline, or face cluster, scrolls to it, and highlights it.
     */
    fun locateInFolder(media: MediaFileEntity) {
        _uiState.update {
            it.copy(
                activeViewerMedia = null,
                activeViewerList = emptyList(),
                activeExifMetadata = null,
                activeTab = GalleryTab.FOLDERS,
                selectedFolder = media.folderName,
                highlightedFileHash = media.fileHash,
                statusBannerMessage = "Located in /${media.folderName} (xxHash64: ${media.fileHash.take(8)}…)"
            )
        }
    }

    fun loadExifInspector(fileHash: String) {
        viewModelScope.launch {
            val exif = repository.inspectExifMetadata(fileHash)
            _uiState.update { it.copy(activeExifMetadata = exif) }
        }
    }

    fun dismissExifInspector() {
        _uiState.update { it.copy(activeExifMetadata = null) }
    }

    fun toggleFavorite(media: MediaFileEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(media.fileHash)
            val updatedFav = if (media.isFavorite == 1) 0 else 1
            val updated = media.copy(isFavorite = updatedFav)
            _uiState.update { state ->
                state.copy(
                    activeViewerMedia = if (state.activeViewerMedia?.fileHash == media.fileHash) {
                        updated
                    } else {
                        state.activeViewerMedia
                    },
                    activeViewerList = state.activeViewerList.map {
                        if (it.fileHash == media.fileHash) updated else it
                    }
                )
            }
        }
    }

    // =========================================================================
    // FR-1.3: File Operations (Move, Copy, Rename, Duplicate)
    // =========================================================================

    fun moveFileToFolder(fileHash: String, targetFolderName: String) {
        viewModelScope.launch {
            if (repository.moveFileToFolder(fileHash, targetFolderName)) {
                _uiState.update { state ->
                    val updatedList = state.activeViewerList.map {
                        if (it.fileHash == fileHash) it.copy(folderName = targetFolderName) else it
                    }
                    state.copy(
                        activeViewerMedia = if (state.activeViewerMedia?.fileHash == fileHash) {
                            state.activeViewerMedia.copy(folderName = targetFolderName)
                        } else {
                            state.activeViewerMedia
                        },
                        activeViewerList = updatedList,
                        statusBannerMessage = "Moved to $targetFolderName • xxHash64 preserved (0 AI re-index)"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Failed to move file — check storage permissions.")
                }
            }
        }
    }

    fun renameFile(fileHash: String, newName: String) {
        viewModelScope.launch {
            if (repository.renameFile(fileHash, newName)) {
                _uiState.update {
                    it.copy(statusBannerMessage = "Renamed to $newName • xxHash64 & embeddings intact")
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Could not rename file (name may already exist or permission denied).")
                }
            }
        }
    }

    fun duplicateOrCopyFile(fileHash: String, targetFolderName: String? = null) {
        viewModelScope.launch {
            val newHash = repository.copyOrDuplicateFile(fileHash, targetFolderName)
            if (newHash != null) {
                _uiState.update {
                    it.copy(
                        statusBannerMessage = if (targetFolderName != null) {
                            "Copied to $targetFolderName (Hash: ${newHash.take(8)}…)"
                        } else {
                            "Duplicated media (Hash: ${newHash.take(8)}…)"
                        }
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Failed to copy/duplicate file.")
                }
            }
        }
    }

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin
    // =========================================================================

    fun moveMediaToTrash(fileHash: String) {
        viewModelScope.launch {
            repository.moveToTrash(listOf(fileHash))
            _uiState.update { state ->
                val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                state.copy(
                    activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                    activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                    statusBannerMessage = "Moved to .trash (30-day auto-purge). Embeddings preserved."
                )
            }
        }
    }

    fun restoreFromTrash(fileHash: String) {
        viewModelScope.launch {
            repository.restoreFromTrash(listOf(fileHash))
            _uiState.update {
                it.copy(statusBannerMessage = "Restored from Trash with original AI tags & clusters.")
            }
        }
    }

    fun purgeTrashPermanently(fileHashes: List<String>) {
        viewModelScope.launch {
            repository.deletePermanently(fileHashes)
            _uiState.update {
                it.copy(statusBannerMessage = "Permanently purged ${fileHashes.size} item(s) and vectors.")
            }
        }
    }

    // =========================================================================
    // FR-1.5: Biometric Private Vault (.nomedia)
    // =========================================================================

    fun moveMediaToVault(fileHash: String) {
        viewModelScope.launch {
            repository.moveMediaToVault(listOf(fileHash))
            _uiState.update { state ->
                val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                state.copy(
                    activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                    activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                    statusBannerMessage = "Moved to .nomedia Vault • Public MediaStore cleared • AI tags preserved"
                )
            }
        }
    }

    fun restoreMediaFromVault(fileHash: String) {
        viewModelScope.launch {
            repository.restoreMediaFromVault(listOf(fileHash))
            _uiState.update { state ->
                val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                state.copy(
                    activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                    activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                    statusBannerMessage = "Restored from Vault to public folder • 0 re-indexing needed"
                )
            }
        }
    }

    fun onBiometricUnlockSuccess() {
        _uiState.update { it.copy(isVaultUnlocked = true, vaultPinError = null) }
    }

    fun verifyVaultPin(pin: String) {
        viewModelScope.launch {
            val valid = vaultAuthManager.verifyPin(pin)
            if (valid) {
                _uiState.update { it.copy(isVaultUnlocked = true, vaultPinError = null) }
            } else {
                _uiState.update {
                    it.copy(
                        vaultPinError = if (it.isCustomPinConfigured) {
                            "Invalid Vault PIN."
                        } else {
                            "Invalid Vault PIN. Set a custom PIN after unlocking."
                        }
                    )
                }
            }
        }
    }

    fun updateVaultPin(newPin: String) {
        viewModelScope.launch {
            if (newPin.trim().length < 4) {
                _uiState.update { it.copy(statusBannerMessage = "Vault PIN must be at least 4 digits.") }
                return@launch
            }
            vaultAuthManager.updateVaultPin(newPin)
            _uiState.update { it.copy(statusBannerMessage = "Vault PIN updated.") }
        }
    }

    fun lockVault() {
        _uiState.update { it.copy(isVaultUnlocked = false) }
    }

    fun syncMediaStore() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true) }
            val added = repository.scanAndSyncMediaStore()
            _uiState.update {
                it.copy(
                    isScanning = false,
                    statusBannerMessage = if (added > 0) {
                        "Indexed $added new device media file(s) via xxHash64"
                    } else {
                        it.statusBannerMessage
                    }
                )
            }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }

    class Factory(
        private val repository: GalleryRepository,
        private val vaultAuthManager: VaultAuthManager,
        private val database: SmartGalleryDatabase
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GalleryViewModel(repository, vaultAuthManager, database) as T
        }
    }
}
