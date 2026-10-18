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
    val activeExifMetadata: ExifMetadata? = null,
    val isVaultUnlocked: Boolean = false,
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

    val trashedMedia: StateFlow<List<MediaFileEntity>> = repository.trashedMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            SmartGalleryDatabase.ensureInitialSeedIfEmpty(database.galleryDao())
            repository.purgeExpiredTrash(retentionDays = 30)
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

    fun openMediaViewer(media: MediaFileEntity) {
        _uiState.update { it.copy(activeViewerMedia = media, activeExifMetadata = null) }
    }

    fun closeMediaViewer() {
        _uiState.update { it.copy(activeViewerMedia = null, activeExifMetadata = null) }
    }

    /**
     * FR-1.3: "Locate in Folder" — jumps directly to the physical directory containing
     * the image from any AI search, timeline, or face cluster and highlights the item.
     */
    fun locateInFolder(media: MediaFileEntity) {
        _uiState.update {
            it.copy(
                activeViewerMedia = null,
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
            _uiState.update { state ->
                if (state.activeViewerMedia?.fileHash == media.fileHash) {
                    state.copy(activeViewerMedia = media.copy(isFavorite = updatedFav))
                } else {
                    state
                }
            }
        }
    }

    // =========================================================================
    // FR-1.3: File Operations (Move, Copy, Rename, Duplicate)
    // =========================================================================

    fun moveFileToFolder(fileHash: String, targetFolderName: String) {
        viewModelScope.launch {
            if (repository.moveFileToFolder(fileHash, targetFolderName)) {
                _uiState.update {
                    it.copy(
                        activeViewerMedia = it.activeViewerMedia?.copy(folderName = targetFolderName),
                        statusBannerMessage = "Moved to $targetFolderName • xxHash64 preserved (0 AI re-index)"
                    )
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
            }
        }
    }

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin
    // =========================================================================

    fun moveMediaToTrash(fileHash: String) {
        viewModelScope.launch {
            repository.moveToTrash(listOf(fileHash))
            _uiState.update {
                it.copy(
                    activeViewerMedia = null,
                    statusBannerMessage = "Moved to Trash (30-day auto-purge). Embeddings preserved."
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
            _uiState.update {
                it.copy(
                    activeViewerMedia = null,
                    statusBannerMessage = "Moved to .nomedia Vault • Public MediaStore cleared • AI tags preserved"
                )
            }
        }
    }

    fun restoreMediaFromVault(fileHash: String) {
        viewModelScope.launch {
            repository.restoreMediaFromVault(listOf(fileHash))
            _uiState.update {
                it.copy(
                    activeViewerMedia = null,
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
                _uiState.update { it.copy(vaultPinError = "Invalid Vault PIN (Default fallback: 2580)") }
            }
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
