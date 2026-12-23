package com.smartgallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class GalleryTab {
    TIMELINE,
    FOLDERS,
    FAVORITES,
    LIBRARY
}

enum class LibrarySection {
    HOME,
    VAULT,
    TRASH
}

enum class ViewerSource {
    TIMELINE,
    FOLDER,
    FAVORITES,
    VAULT
}

data class GalleryUiState(
    val activeTab: GalleryTab = GalleryTab.TIMELINE,
    val librarySection: LibrarySection = LibrarySection.HOME,
    val gridColumns: Int = 3,                     // Pinch-to-zoom 2..6 columns
    val selectedFolder: String? = null,           // Inside Albums tab
    val highlightedFileHash: String? = null,      // Set by "Show in album"
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val activeViewerMedia: MediaFileEntity? = null,
    val activeViewerSource: ViewerSource? = null,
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
    private val vaultAuthManager: VaultAuthManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    val timelineMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .map { it.searchQuery }
        .distinctUntilChanged()
        .flatMapLatest { query ->
            if (query.isBlank()) {
                repository.timelineMedia
            } else {
                repository.searchPublicMedia(query)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderSummary>> = repository.folders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeFolderMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .map { it.selectedFolder }
        .distinctUntilChanged()
        .flatMapLatest { folder ->
            if (folder != null) {
                repository.observeFolderMedia(folder)
            } else {
                repository.timelineMedia
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteMedia: StateFlow<List<MediaFileEntity>> = repository.favoriteMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaultMedia: StateFlow<List<MediaFileEntity>> = repository.vaultMedia
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Only include trashed Vault items when the Private Vault is currently unlocked
    val trashedMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .map { it.isVaultUnlocked }
        .distinctUntilChanged()
        .flatMapLatest { unlocked ->
            if (unlocked) {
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
        syncMediaStore()
    }

    fun selectTab(tab: GalleryTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                librarySection = if (tab == GalleryTab.LIBRARY) LibrarySection.HOME else it.librarySection,
                selectedFolder = if (tab != GalleryTab.FOLDERS) null else it.selectedFolder,
                highlightedFileHash = null,
                isSearchActive = if (tab != GalleryTab.TIMELINE) false else it.isSearchActive
            )
        }
    }

    fun openLibrarySection(section: LibrarySection) {
        _uiState.update {
            it.copy(
                activeTab = GalleryTab.LIBRARY,
                librarySection = section,
                highlightedFileHash = null
            )
        }
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery
            )
        }
    }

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

    fun openMediaViewer(
        media: MediaFileEntity,
        mediaList: List<MediaFileEntity> = listOf(media),
        source: ViewerSource? = null
    ) {
        val list = if (mediaList.any { it.fileHash == media.fileHash }) mediaList else listOf(media)
        _uiState.update {
            it.copy(
                activeViewerMedia = media,
                activeViewerSource = source,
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
                activeViewerSource = null,
                activeViewerList = emptyList(),
                activeExifMetadata = null
            )
        }
    }

    fun locateInFolder(media: MediaFileEntity) {
        _uiState.update {
            it.copy(
                activeViewerMedia = null,
                activeViewerSource = null,
                activeViewerList = emptyList(),
                activeExifMetadata = null,
                activeTab = GalleryTab.FOLDERS,
                selectedFolder = media.folderName,
                highlightedFileHash = media.fileHash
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

    fun moveFileToFolder(fileHash: String, targetFolderName: String) {
        val cleanFolder = targetFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (cleanFolder.isEmpty()) return
        viewModelScope.launch {
            if (repository.moveFileToFolder(fileHash, cleanFolder)) {
                _uiState.update { state ->
                    val updatedList = state.activeViewerList.map {
                        if (it.fileHash == fileHash) it.copy(folderName = cleanFolder) else it
                    }
                    state.copy(
                        activeViewerMedia = if (state.activeViewerMedia?.fileHash == fileHash) {
                            state.activeViewerMedia.copy(folderName = cleanFolder)
                        } else {
                            state.activeViewerMedia
                        },
                        activeViewerList = updatedList,
                        statusBannerMessage = "Moved to $cleanFolder"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Couldn't move file. Check storage permissions.")
                }
            }
        }
    }

    fun renameFile(fileHash: String, newName: String) {
        viewModelScope.launch {
            if (repository.renameFile(fileHash, newName)) {
                _uiState.update {
                    it.copy(statusBannerMessage = "Renamed to $newName")
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Couldn't rename file. Name may already exist.")
                }
            }
        }
    }

    fun duplicateOrCopyFile(fileHash: String, targetFolderName: String? = null) {
        val cleanFolder = targetFolderName?.trim()?.replace(Regex("[\\\\/:*?\"<>|]"), "_")
            ?.takeIf { it.isNotEmpty() }
        viewModelScope.launch {
            val newHash = repository.copyOrDuplicateFile(fileHash, cleanFolder)
            if (newHash != null) {
                _uiState.update {
                    it.copy(
                        statusBannerMessage = if (cleanFolder != null) {
                            "Copied to $cleanFolder"
                        } else {
                            "Saved a copy"
                        }
                    )
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Couldn't copy file.")
                }
            }
        }
    }

    fun moveMediaToTrash(fileHash: String) {
        viewModelScope.launch {
            repository.moveToTrash(listOf(fileHash))
            _uiState.update { state ->
                val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                state.copy(
                    activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                    activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                    statusBannerMessage = "Moved to Trash"
                )
            }
        }
    }

    fun restoreFromTrash(fileHash: String) {
        viewModelScope.launch {
            repository.restoreFromTrash(listOf(fileHash))
            _uiState.update {
                it.copy(statusBannerMessage = "Restored from Trash")
            }
        }
    }

    fun purgeTrashPermanently(fileHashes: List<String>) {
        viewModelScope.launch {
            repository.deletePermanently(fileHashes)
            _uiState.update {
                it.copy(statusBannerMessage = "Deleted permanently")
            }
        }
    }

    fun moveMediaToVault(fileHash: String) {
        viewModelScope.launch {
            repository.moveMediaToVault(listOf(fileHash))
            _uiState.update { state ->
                val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                state.copy(
                    activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                    activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                    statusBannerMessage = "Moved to Private Vault"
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
                    statusBannerMessage = "Removed from Private Vault"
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
                    it.copy(vaultPinError = "Incorrect PIN")
                }
            }
        }
    }

    fun updateVaultPin(newPin: String) {
        viewModelScope.launch {
            if (newPin.trim().length < 4) {
                _uiState.update { it.copy(statusBannerMessage = "PIN must be at least 4 digits.") }
                return@launch
            }
            vaultAuthManager.updateVaultPin(newPin)
            _uiState.update { it.copy(statusBannerMessage = "Vault PIN updated") }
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
                        "Added $added new item${if (added == 1) "" else "s"}"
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
        private val vaultAuthManager: VaultAuthManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GalleryViewModel(repository, vaultAuthManager) as T
        }
    }
}
