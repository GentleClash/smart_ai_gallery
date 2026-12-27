package com.smartgallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartgallery.core.security.VaultAuthManager
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.settings.AppThemeMode
import com.smartgallery.core.settings.LiquidGlassConfig
import com.smartgallery.core.storage.StorageBucketId
import com.smartgallery.core.storage.StorageProfileSummary
import com.smartgallery.core.storage.StorageProfiler
import com.smartgallery.core.storage.TrashOperationResult
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.repository.GalleryRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    TRASH,
    STORAGE,
    SETTINGS,
    THEMES,
    MODELS
}

enum class ViewerSource {
    TIMELINE,
    FOLDER,
    FAVORITES,
    VAULT
}

data class BannerUndoAction(
    val label: String = "Undo",
    val onUndo: () -> Unit
)

data class GalleryUiState(
    val activeTab: GalleryTab = GalleryTab.TIMELINE,
    val librarySection: LibrarySection = LibrarySection.HOME,
    val gridColumns: Int = 3,
    val autoLockVaultOnMinimize: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val trueDarkAmoled: Boolean = false,
    val hideBarsOnScroll: Boolean = false,
    val liquidGlass: LiquidGlassConfig = LiquidGlassConfig(),
    val selectedFolder: String? = null,
    val selectedFolders: Set<String> = emptySet(),
    val highlightedFileHash: String? = null,
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val recentSearches: List<String> = emptyList(),
    val ignoredFolders: Set<String> = emptySet(),
    val autoCheckUpdates: Boolean = true,
    val smartSearchPromoDismissed: Boolean = false,
    val hasLoadedPreferences: Boolean = false,
    val activeViewerMedia: MediaFileEntity? = null,
    val activeViewerSource: ViewerSource? = null,
    val activeViewerList: List<MediaFileEntity> = emptyList(),
    val activeExifMetadata: ExifMetadata? = null,
    val selectedHashes: Set<String> = emptySet(),
    val isVaultUnlocked: Boolean = false,
    val isCustomPinConfigured: Boolean = false,
    val vaultPinError: String? = null,
    val isScanning: Boolean = false,
    val isPullRefreshing: Boolean = false,
    val permissionPromptRequested: Boolean = false,
    val storageProfile: StorageProfileSummary = StorageProfileSummary(),
    val statusBannerMessage: String? = null,
    val statusBannerUndo: BannerUndoAction? = null,
    val activeAiModelId: String? = null,
    val aiIndexingScheduleMode: String = "IDLE_CHARGING",
    val aiVisionBackend: String = "DEFAULT_CPU",
    val aiTextBackend: String = "XNNPACK",
    val aiVisionOptProfile: String = "NO_OPT_NO_ARENA",
    val aiTextOptProfile: String = "BASIC_OPT"
)

@OptIn(ExperimentalCoroutinesApi::class)
class GalleryViewModel(
    private val repository: GalleryRepository,
    private val vaultAuthManager: VaultAuthManager,
    private val appPreferences: AppPreferences,
    private val storageProfiler: StorageProfiler
) : ViewModel() {

    private val _uiState = MutableStateFlow(GalleryUiState())
    val uiState: StateFlow<GalleryUiState> = _uiState.asStateFlow()

    private val pendingPruneHashes = LinkedHashSet<String>()
    private val checkedMissingHashes = HashSet<String>()
    private var pruneBatchJob: Job? = null

    private val ignoredFoldersFlow = _uiState
        .map { it.ignoredFolders }
        .distinctUntilChanged()

    val timelineMedia: StateFlow<List<MediaFileEntity>> = kotlinx.coroutines.flow.combine(
        repository.timelineMedia,
        ignoredFoldersFlow
    ) { items, ignored ->
        if (ignored.isEmpty()) items else items.filter { it.folderName !in ignored }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val timelineSearchResults: StateFlow<List<MediaFileEntity>> = kotlinx.coroutines.flow.combine(
        _uiState
            .map { it.searchQuery }
            .distinctUntilChanged()
            .flatMapLatest { query ->
                if (query.isBlank()) {
                    kotlinx.coroutines.flow.flowOf(emptyList())
                } else {
                    repository.searchPublicMedia(query)
                }
            },
        ignoredFoldersFlow
    ) { items, ignored ->
        if (ignored.isEmpty()) items else items.filter { it.folderName !in ignored }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val folders: StateFlow<List<FolderSummary>> = kotlinx.coroutines.flow.combine(
        repository.folders,
        ignoredFoldersFlow
    ) { list, ignored ->
        if (ignored.isEmpty()) list else list.filter { it.folderName !in ignored }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeFolderMedia: StateFlow<List<MediaFileEntity>> = _uiState
        .map { it.selectedFolder }
        .distinctUntilChanged()
        .flatMapLatest { folder ->
            if (folder != null) {
                repository.observeFolderMedia(folder)
            } else {
                timelineMedia
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteMedia: StateFlow<List<MediaFileEntity>> = kotlinx.coroutines.flow.combine(
        repository.favoriteMedia,
        ignoredFoldersFlow
    ) { items, ignored ->
        if (ignored.isEmpty()) items else items.filter { it.folderName !in ignored }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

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
        viewModelScope.launch {
            appPreferences.settings.collect { prefs ->
                _uiState.update {
                    it.copy(
                        autoLockVaultOnMinimize = prefs.autoLockVaultOnMinimize,
                        gridColumns = prefs.defaultGridColumns,
                        themeMode = prefs.themeMode,
                        trueDarkAmoled = prefs.trueDarkAmoled,
                        hideBarsOnScroll = prefs.hideBarsOnScroll,
                        liquidGlass = prefs.liquidGlass,
                        recentSearches = prefs.recentSearches,
                        ignoredFolders = prefs.ignoredFolders,
                        autoCheckUpdates = prefs.autoCheckUpdates,
                        smartSearchPromoDismissed = prefs.smartSearchPromoDismissed,
                        hasLoadedPreferences = true,
                        selectedFolder = it.selectedFolder?.takeIf { f -> f !in prefs.ignoredFolders },
                        activeAiModelId = prefs.activeAiModelId,
                        aiIndexingScheduleMode = prefs.aiIndexingScheduleMode,
                        aiVisionBackend = prefs.aiVisionBackend,
                        aiTextBackend = prefs.aiTextBackend,
                        aiVisionOptProfile = prefs.aiVisionOptProfile,
                        aiTextOptProfile = prefs.aiTextOptProfile
                    )
                }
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
                selectedFolders = emptySet(),
                highlightedFileHash = null,
                selectedHashes = emptySet(),
                isSearchActive = false,
                searchQuery = ""
            )
        }
    }

    fun openLibrarySection(section: LibrarySection) {
        _uiState.update {
            it.copy(
                activeTab = GalleryTab.LIBRARY,
                librarySection = section,
                selectedFolders = emptySet(),
                highlightedFileHash = null,
                selectedHashes = emptySet(),
                isSearchActive = false,
                searchQuery = ""
            )
        }
        if (section == LibrarySection.STORAGE) {
            refreshStorageProfile()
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

    fun setGridColumns(columns: Int, persistDefault: Boolean = false) {
        val clamped = columns.coerceIn(2, 6)
        _uiState.update { it.copy(gridColumns = clamped) }
        if (persistDefault) {
            viewModelScope.launch { appPreferences.setDefaultGridColumns(clamped) }
        }
    }

    fun setAutoLockVaultOnMinimize(enabled: Boolean) {
        _uiState.update { it.copy(autoLockVaultOnMinimize = enabled) }
        viewModelScope.launch { appPreferences.setAutoLockVaultOnMinimize(enabled) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        viewModelScope.launch { appPreferences.setThemeMode(mode) }
    }

    fun setTrueDarkAmoled(enabled: Boolean) {
        _uiState.update { it.copy(trueDarkAmoled = enabled) }
        viewModelScope.launch { appPreferences.setTrueDarkAmoled(enabled) }
    }

    fun setHideBarsOnScroll(enabled: Boolean) {
        _uiState.update { it.copy(hideBarsOnScroll = enabled) }
        viewModelScope.launch { appPreferences.setHideBarsOnScroll(enabled) }
    }

    fun updateLiquidGlassConfig(config: LiquidGlassConfig, persist: Boolean = true) {
        val normalized = config.normalized()
        _uiState.update { it.copy(liquidGlass = normalized) }
        if (persist) {
            viewModelScope.launch { appPreferences.saveLiquidGlassConfig(normalized) }
        }
    }

    fun resetLiquidGlassDefaults() {
        updateLiquidGlassConfig(LiquidGlassConfig(), persist = true)
    }

    fun setActiveAiModelId(modelId: String?) {
        _uiState.update { it.copy(activeAiModelId = modelId) }
        viewModelScope.launch { appPreferences.setActiveAiModelId(modelId) }
    }

    fun setAiIndexingScheduleMode(mode: String) {
        _uiState.update { it.copy(aiIndexingScheduleMode = mode) }
        viewModelScope.launch { appPreferences.setAiIndexingScheduleMode(mode) }
    }

    fun setAiVisionBackend(backend: String) {
        _uiState.update { it.copy(aiVisionBackend = backend) }
        viewModelScope.launch { appPreferences.setAiVisionBackend(backend) }
    }

    fun setAiTextBackend(backend: String) {
        _uiState.update { it.copy(aiTextBackend = backend) }
        viewModelScope.launch { appPreferences.setAiTextBackend(backend) }
    }

    fun setAiVisionOptProfile(profile: String) {
        _uiState.update { it.copy(aiVisionOptProfile = profile) }
        viewModelScope.launch { appPreferences.setAiVisionOptProfile(profile) }
    }

    fun setAiTextOptProfile(profile: String) {
        _uiState.update { it.copy(aiTextOptProfile = profile) }
        viewModelScope.launch { appPreferences.setAiTextOptProfile(profile) }
    }

    fun setAutoCheckUpdates(enabled: Boolean) {
        _uiState.update { it.copy(autoCheckUpdates = enabled) }
        viewModelScope.launch { appPreferences.setAutoCheckUpdates(enabled) }
    }

    fun dismissSmartSearchPromo() {
        _uiState.update { it.copy(smartSearchPromoDismissed = true) }
        viewModelScope.launch { appPreferences.setSmartSearchPromoDismissed(true) }
    }

    fun ignoreSelectedAlbums() {
        val toIgnore = _uiState.value.selectedFolders
        if (toIgnore.isEmpty()) return
        val next = (_uiState.value.ignoredFolders + toIgnore)
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .toSet()
        _uiState.update { state ->
            state.copy(
                ignoredFolders = next,
                selectedFolders = emptySet(),
                selectedFolder = state.selectedFolder?.takeIf { it !in next },
                statusBannerMessage = if (toIgnore.size == 1) {
                    "Ignored \"${toIgnore.first()}\""
                } else {
                    "Ignored ${toIgnore.size} albums"
                },
                statusBannerUndo = BannerUndoAction("Undo") {
                    val restored = (_uiState.value.ignoredFolders - toIgnore)
                    _uiState.update { s ->
                        s.copy(
                            ignoredFolders = restored,
                            statusBannerMessage = "Restored ignored album${if (toIgnore.size == 1) "" else "s"}",
                            statusBannerUndo = null
                        )
                    }
                    viewModelScope.launch { appPreferences.setIgnoredFolders(restored) }
                }
            )
        }
        viewModelScope.launch { appPreferences.setIgnoredFolders(next) }
    }

    fun unignoreFolder(folderName: String) {
        val next = _uiState.value.ignoredFolders - folderName
        _uiState.update {
            it.copy(
                ignoredFolders = next,
                statusBannerMessage = "Restored \"$folderName\"",
                statusBannerUndo = null
            )
        }
        viewModelScope.launch { appPreferences.setIgnoredFolders(next) }
    }

    fun clearIgnoredFolders() {
        _uiState.update {
            it.copy(
                ignoredFolders = emptySet(),
                statusBannerMessage = "All ignored albums restored",
                statusBannerUndo = null
            )
        }
        viewModelScope.launch { appPreferences.setIgnoredFolders(emptySet()) }
    }

    suspend fun exportSettingsJson(): String = appPreferences.exportSettingsJson()

    fun importSettingsJson(rawJson: String) {
        viewModelScope.launch {
            val result = appPreferences.importSettingsJson(rawJson)
            result.onSuccess { imported ->
                _uiState.update {
                    it.copy(
                        autoLockVaultOnMinimize = imported.autoLockVaultOnMinimize,
                        gridColumns = imported.defaultGridColumns,
                        themeMode = imported.themeMode,
                        trueDarkAmoled = imported.trueDarkAmoled,
                        hideBarsOnScroll = imported.hideBarsOnScroll,
                        liquidGlass = imported.liquidGlass,
                        ignoredFolders = imported.ignoredFolders,
                        autoCheckUpdates = imported.autoCheckUpdates,
                        statusBannerMessage = "Settings imported"
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(statusBannerMessage = "Could not import settings file")
                }
            }
        }
    }

    fun showStatusMessage(message: String) {
        _uiState.update { it.copy(statusBannerMessage = message, statusBannerUndo = null) }
    }

    fun toggleFolderSelection(folderName: String) {
        _uiState.update { state ->
            val next = if (folderName in state.selectedFolders) {
                state.selectedFolders - folderName
            } else {
                state.selectedFolders + folderName
            }
            state.copy(selectedFolders = next, selectedHashes = emptySet())
        }
    }

    fun setSelectedFolders(folders: Set<String>) {
        _uiState.update { it.copy(selectedFolders = folders, selectedHashes = emptySet()) }
    }

    fun selectAllFolders(allFolders: List<FolderSummary>) {
        val allNames = allFolders.map { it.folderName }.toSet()
        _uiState.update { state ->
            val next = if (state.selectedFolders.size == allNames.size && allNames.isNotEmpty()) {
                emptySet()
            } else {
                allNames
            }
            state.copy(selectedFolders = next)
        }
    }

    fun clearFolderSelection() {
        _uiState.update { it.copy(selectedFolders = emptySet()) }
    }

    fun renameSelectedAlbum(newName: String) {
        val oldName = _uiState.value.selectedFolders.singleOrNull() ?: return
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val movedHashes = repository.renameAlbum(oldName, clean)
            val undo = if (movedHashes.isNotEmpty()) {
                BannerUndoAction {
                    viewModelScope.launch {
                        repository.renameAlbum(clean, oldName)
                        _uiState.update { it.copy(statusBannerMessage = "Restored album name to $oldName", statusBannerUndo = null) }
                    }
                }
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedFolders = emptySet(),
                    statusBannerMessage = if (movedHashes.isNotEmpty()) "Renamed album to $clean" else "Could not rename album",
                    statusBannerUndo = undo
                )
            }
        }
    }

    fun moveSelectedAlbumsToFolder(targetFolder: String) {
        val sources = _uiState.value.selectedFolders.toList()
        val clean = targetFolder.trim()
        if (sources.isEmpty() || clean.isEmpty()) return
        viewModelScope.launch {
            val prevFolders = repository.moveAlbumsToFolder(sources, clean)
            val count = prevFolders.size
            val undo = if (count > 0) {
                BannerUndoAction {
                    viewModelScope.launch {
                        val undone = repository.undoMoveToPreviousFolders(prevFolders)
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = "Undid move ($undone item${if (undone == 1) "" else "s"})",
                                statusBannerUndo = null
                            )
                        }
                    }
                }
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedFolders = emptySet(),
                    statusBannerMessage = if (count > 0) {
                        "Moved $count item${if (count == 1) "" else "s"} to $clean"
                    } else {
                        "Nothing moved"
                    },
                    statusBannerUndo = undo
                )
            }
        }
    }

    fun copySelectedAlbumsToFolder(targetFolder: String) {
        val sources = _uiState.value.selectedFolders.toList()
        val clean = targetFolder.trim()
        if (sources.isEmpty() || clean.isEmpty()) return
        viewModelScope.launch {
            val createdKeys = repository.copyAlbumsToFolder(sources, clean)
            val count = createdKeys.size
            val undo = if (count > 0) {
                BannerUndoAction {
                    viewModelScope.launch {
                        val removed = repository.deleteCreatedCopiesUndo(createdKeys)
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = "Removed $removed copied item${if (removed == 1) "" else "s"}",
                                statusBannerUndo = null
                            )
                        }
                    }
                }
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedFolders = emptySet(),
                    statusBannerMessage = if (count > 0) {
                        "Copied $count item${if (count == 1) "" else "s"} to $clean"
                    } else {
                        "Nothing copied"
                    },
                    statusBannerUndo = undo
                )
            }
        }
    }

    fun trashSelectedAlbums() {
        val targets = _uiState.value.selectedFolders.toList()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val (result, hashes) = repository.trashAlbums(targets)
            when (result) {
                is TrashOperationResult.Success -> {
                    val undo = if (result.affectedCount > 0 && hashes.isNotEmpty()) {
                        BannerUndoAction {
                            viewModelScope.launch {
                                repository.restoreFromTrash(hashes)
                                _uiState.update {
                                    it.copy(
                                        statusBannerMessage = "Restored ${hashes.size} item${if (hashes.size == 1) "" else "s"}",
                                        statusBannerUndo = null
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    }
                    _uiState.update {
                        it.copy(
                            selectedFolders = emptySet(),
                            statusBannerMessage = if (result.affectedCount > 0) {
                                "Moved ${result.affectedCount} item${if (result.affectedCount == 1) "" else "s"} to Trash"
                            } else {
                                "No album items moved to Trash"
                            },
                            statusBannerUndo = undo
                        )
                    }
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to delete files.",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason, statusBannerUndo = null)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun recordRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        val updated = (listOf(trimmed) + _uiState.value.recentSearches.filterNot {
            it.equals(trimmed, ignoreCase = true)
        }).take(AppPreferences.MAX_RECENT_SEARCHES)
        _uiState.update { it.copy(recentSearches = updated) }
        viewModelScope.launch { appPreferences.setRecentSearches(updated) }
    }

    fun removeRecentSearch(query: String) {
        val updated = _uiState.value.recentSearches.filterNot { it.equals(query, ignoreCase = true) }
        _uiState.update { it.copy(recentSearches = updated) }
        viewModelScope.launch { appPreferences.setRecentSearches(updated) }
    }

    fun clearRecentSearches() {
        _uiState.update { it.copy(recentSearches = emptyList()) }
        viewModelScope.launch { appPreferences.setRecentSearches(emptyList()) }
    }

    fun selectFolder(folderName: String?) {
        _uiState.update {
            it.copy(
                activeTab = GalleryTab.FOLDERS,
                selectedFolder = folderName,
                selectedFolders = emptySet(),
                highlightedFileHash = null,
                selectedHashes = emptySet()
            )
        }
    }

    fun setSelectedHashes(hashes: Set<String>) {
        _uiState.update { it.copy(selectedHashes = hashes) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedHashes = emptySet()) }
    }

    fun selectAll(items: List<MediaFileEntity>, maxCount: Int? = null) {
        val window = computeSelectAllWindow(
            items = items,
            selectedHashes = _uiState.value.selectedHashes,
            maxCount = maxCount
        )
        if (window.hashes.isEmpty()) return
        val selectedCount = window.endExclusive - window.startIndex
        _uiState.update { state ->
            state.copy(
                selectedHashes = state.selectedHashes + window.hashes,
                statusBannerMessage = if (maxCount != null && items.size > selectedCount) {
                    "Selected $selectedCount items (#${window.startIndex + 1}–#${window.endExclusive})"
                } else {
                    state.statusBannerMessage
                }
            )
        }
    }

    data class SelectAllWindow(
        val startIndex: Int,
        val endExclusive: Int,
        val hashes: Set<String>,
        val isAlreadySelected: Boolean
    )

    companion object {
        fun computeSelectAllWindow(
            items: List<MediaFileEntity>,
            selectedHashes: Set<String>,
            maxCount: Int?
        ): SelectAllWindow {
            if (items.isEmpty()) return SelectAllWindow(0, 0, emptySet(), false)
            val startIndex = if (maxCount != null && selectedHashes.isNotEmpty()) {
                items.indexOfFirst { it.fileHash in selectedHashes }.coerceAtLeast(0)
            } else {
                0
            }
            val endExclusive = if (maxCount != null) {
                minOf(items.size, startIndex + maxCount)
            } else {
                items.size
            }
            val windowHashes = items.subList(startIndex, endExclusive).map { it.fileHash }.toSet()
            val alreadySelected = windowHashes.isNotEmpty() && selectedHashes.containsAll(windowHashes)
            return SelectAllWindow(
                startIndex = startIndex,
                endExclusive = endExclusive,
                hashes = windowHashes,
                isAlreadySelected = alreadySelected
            )
        }
    }

    fun favoriteSelected(isFavorite: Boolean) {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            repository.setFavoritesBatch(hashes, isFavorite)
            _uiState.update {
                it.copy(
                    selectedHashes = emptySet(),
                    statusBannerMessage = if (isFavorite) {
                        "Added ${hashes.size} to Favorites"
                    } else {
                        "Removed ${hashes.size} from Favorites"
                    }
                )
            }
        }
    }

    fun moveSelectedToFolder(targetFolderName: String) {
        val cleanFolder = targetFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val hashes = _uiState.value.selectedHashes.toList()
        if (cleanFolder.isEmpty() || hashes.isEmpty()) return
        viewModelScope.launch {
            val prevFolders = repository.getFolderMapForHashes(hashes)
            val moved = repository.moveFilesToFolderBatch(hashes, cleanFolder)
            val undo = if (moved > 0 && prevFolders.isNotEmpty()) {
                BannerUndoAction {
                    viewModelScope.launch {
                        val undone = repository.undoMoveToPreviousFolders(prevFolders)
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = "Undid move ($undone item${if (undone == 1) "" else "s"})",
                                statusBannerUndo = null
                            )
                        }
                    }
                }
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedHashes = emptySet(),
                    permissionPromptRequested = moved == 0,
                    statusBannerMessage = if (moved > 0) {
                        "Moved $moved item${if (moved == 1) "" else "s"} to $cleanFolder"
                    } else {
                        "Couldn't move selected items. Check storage access."
                    },
                    statusBannerUndo = undo
                )
            }
        }
    }

    fun copySelectedToFolder(targetFolderName: String) {
        val cleanFolder = targetFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val hashes = _uiState.value.selectedHashes.toList()
        if (cleanFolder.isEmpty() || hashes.isEmpty()) return
        viewModelScope.launch {
            val createdKeys = repository.copyFilesToFolderBatch(hashes, cleanFolder)
            val count = createdKeys.size
            val undo = if (count > 0) {
                BannerUndoAction {
                    viewModelScope.launch {
                        val removed = repository.deleteCreatedCopiesUndo(createdKeys)
                        _uiState.update {
                            it.copy(
                                statusBannerMessage = "Removed $removed copied item${if (removed == 1) "" else "s"}",
                                statusBannerUndo = null
                            )
                        }
                    }
                }
            } else {
                null
            }
            _uiState.update {
                it.copy(
                    selectedHashes = emptySet(),
                    permissionPromptRequested = count == 0,
                    statusBannerMessage = if (count > 0) {
                        "Copied $count item${if (count == 1) "" else "s"} to $cleanFolder"
                    } else {
                        "Couldn't copy selected items. Check storage access."
                    },
                    statusBannerUndo = undo
                )
            }
        }
    }

    fun moveSelectedToVault() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.moveMediaToVault(hashes)) {
                is TrashOperationResult.Success -> _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Moved ${result.affectedCount} to Private Vault",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to move files to Private Vault.",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason, statusBannerUndo = null)
                }
            }
        }
    }

    fun restoreSelectedFromVault() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.restoreMediaFromVault(hashes)) {
                is TrashOperationResult.Success -> _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Removed ${result.affectedCount} from Private Vault",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to restore files from Vault.",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason, statusBannerUndo = null)
                }
            }
        }
    }

    fun moveSelectedToTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.moveToTrash(hashes)) {
                is TrashOperationResult.Success -> {
                    val undo = if (result.affectedCount > 0) {
                        BannerUndoAction {
                            viewModelScope.launch {
                                repository.restoreFromTrash(hashes)
                                _uiState.update {
                                    it.copy(
                                        statusBannerMessage = "Restored ${hashes.size} item${if (hashes.size == 1) "" else "s"}",
                                        statusBannerUndo = null
                                    )
                                }
                            }
                        }
                    } else {
                        null
                    }
                    _uiState.update {
                        it.copy(
                            selectedHashes = emptySet(),
                            statusBannerMessage = "Moved ${result.affectedCount} to Trash",
                            statusBannerUndo = undo
                        )
                    }
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to delete files.",
                        statusBannerUndo = null
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason, statusBannerUndo = null)
                }
            }
        }
    }

    fun restoreSelectedFromTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.restoreFromTrash(hashes)) {
                is TrashOperationResult.Success -> _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Restored ${result.affectedCount} from Trash"
                    )
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to restore files."
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason)
                }
            }
        }
    }

    fun purgeSelectedFromTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            when (val result = repository.deletePermanently(hashes)) {
                is TrashOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedHashes = emptySet(),
                            statusBannerMessage = "Deleted ${result.affectedCount} permanently"
                        )
                    }
                    refreshStorageProfile()
                }
                is TrashOperationResult.PermissionRequired -> _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Allow storage access to permanently delete files."
                    )
                }
                is TrashOperationResult.Failed -> _uiState.update {
                    it.copy(statusBannerMessage = result.reason)
                }
            }
        }
    }

    fun dismissPermissionPrompt() {
        _uiState.update { it.copy(permissionPromptRequested = false) }
    }

    fun requestPermissionPrompt() {
        _uiState.update { it.copy(permissionPromptRequested = true) }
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
            val prevFolder = repository.getFolderMapForHashes(listOf(fileHash))[fileHash]
            if (repository.moveFileToFolder(fileHash, cleanFolder)) {
                val undo = prevFolder?.let { oldFolder ->
                    BannerUndoAction {
                        viewModelScope.launch {
                            if (repository.moveFileToFolder(fileHash, oldFolder)) {
                                _uiState.update { state ->
                                    state.copy(
                                        activeViewerMedia = if (state.activeViewerMedia?.fileHash == fileHash) {
                                            state.activeViewerMedia.copy(folderName = oldFolder)
                                        } else {
                                            state.activeViewerMedia
                                        },
                                        activeViewerList = state.activeViewerList.map {
                                            if (it.fileHash == fileHash) it.copy(folderName = oldFolder) else it
                                        },
                                        statusBannerMessage = "Moved back to $oldFolder",
                                        statusBannerUndo = null
                                    )
                                }
                            }
                        }
                    }
                }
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
                        statusBannerMessage = "Moved to $cleanFolder",
                        statusBannerUndo = undo
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Storage access required to move files.",
                        statusBannerUndo = null
                    )
                }
            }
        }
    }

    fun renameFile(fileHash: String, newName: String) {
        viewModelScope.launch {
            if (repository.renameFile(fileHash, newName)) {
                _uiState.update {
                    it.copy(statusBannerMessage = "Renamed to $newName", statusBannerUndo = null)
                }
            } else {
                _uiState.update {
                    it.copy(statusBannerMessage = "Couldn't rename file. Check permissions or duplicate name.", statusBannerUndo = null)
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
                val undo = BannerUndoAction {
                    viewModelScope.launch {
                        repository.deleteCreatedCopiesUndo(listOf(newHash))
                        _uiState.update {
                            it.copy(statusBannerMessage = "Removed copy", statusBannerUndo = null)
                        }
                    }
                }
                _uiState.update {
                    it.copy(
                        statusBannerMessage = if (cleanFolder != null) {
                            "Copied to $cleanFolder"
                        } else {
                            "Saved a copy"
                        },
                        statusBannerUndo = undo
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = "Couldn't copy file. Check storage access.",
                        statusBannerUndo = null
                    )
                }
            }
        }
    }

    fun moveMediaToTrash(fileHash: String) {
        viewModelScope.launch {
            when (val result = repository.moveToTrash(listOf(fileHash))) {
                is TrashOperationResult.Success -> {
                    val undo = BannerUndoAction {
                        viewModelScope.launch {
                            repository.restoreFromTrash(listOf(fileHash))
                            _uiState.update {
                                it.copy(statusBannerMessage = "Restored from Trash", statusBannerUndo = null)
                            }
                        }
                    }
                    _uiState.update { state ->
                        val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                        state.copy(
                            activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                            activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                            statusBannerMessage = "Moved to Trash",
                            statusBannerUndo = undo
                        )
                    }
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to delete files."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun restoreFromTrash(fileHash: String) {
        viewModelScope.launch {
            when (val result = repository.restoreFromTrash(listOf(fileHash))) {
                is TrashOperationResult.Success -> {
                    _uiState.update { it.copy(statusBannerMessage = "Restored from Trash") }
                    refreshStorageProfile()
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to restore files."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun purgeTrashPermanently(fileHashes: List<String>) {
        viewModelScope.launch {
            when (val result = repository.deletePermanently(fileHashes)) {
                is TrashOperationResult.Success -> {
                    _uiState.update { it.copy(statusBannerMessage = "Deleted permanently") }
                    refreshStorageProfile()
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to permanently delete files."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun emptyAllTrash(fileHashes: List<String>) {
        viewModelScope.launch {
            when (val result = repository.emptyTrash(fileHashes)) {
                is TrashOperationResult.Success -> {
                    _uiState.update {
                        it.copy(
                            selectedHashes = emptySet(),
                            statusBannerMessage = if (result.affectedCount > 0) "Trash emptied" else "Trash is already empty"
                        )
                    }
                    refreshStorageProfile()
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to empty Trash."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun moveMediaToVault(fileHash: String) {
        viewModelScope.launch {
            when (val result = repository.moveMediaToVault(listOf(fileHash))) {
                is TrashOperationResult.Success -> {
                    _uiState.update { state ->
                        val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                        state.copy(
                            activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                            activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                            statusBannerMessage = "Moved to Private Vault"
                        )
                    }
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to move files to Private Vault."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun restoreMediaFromVault(fileHash: String) {
        viewModelScope.launch {
            when (val result = repository.restoreMediaFromVault(listOf(fileHash))) {
                is TrashOperationResult.Success -> {
                    _uiState.update { state ->
                        val remaining = state.activeViewerList.filterNot { it.fileHash == fileHash }
                        state.copy(
                            activeViewerMedia = remaining.firstOrNull()?.takeIf { state.activeViewerList.size > 1 },
                            activeViewerList = if (state.activeViewerList.size > 1) remaining else emptyList(),
                            statusBannerMessage = "Removed from Private Vault"
                        )
                    }
                }
                is TrashOperationResult.PermissionRequired -> {
                    _uiState.update {
                        it.copy(
                            permissionPromptRequested = true,
                            statusBannerMessage = "Allow storage access to restore files from Vault."
                        )
                    }
                }
                is TrashOperationResult.Failed -> {
                    _uiState.update { it.copy(statusBannerMessage = result.reason) }
                }
            }
        }
    }

    fun onBiometricUnlockSuccess() {
        _uiState.update { it.copy(isVaultUnlocked = true, vaultPinError = null) }
        refreshStorageProfile()
    }

    fun verifyVaultPin(pin: String) {
        viewModelScope.launch {
            val valid = vaultAuthManager.verifyPin(pin)
            if (valid) {
                _uiState.update { it.copy(isVaultUnlocked = true, vaultPinError = null) }
                refreshStorageProfile()
            } else {
                _uiState.update { it.copy(vaultPinError = "Incorrect PIN") }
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
        _uiState.update { state ->
            val viewingPrivate = state.activeViewerMedia?.isPrivate == 1 ||
                state.activeViewerSource == ViewerSource.VAULT
            state.copy(
                isVaultUnlocked = false,
                selectedHashes = if (state.librarySection == LibrarySection.VAULT) emptySet() else state.selectedHashes,
                activeViewerMedia = if (viewingPrivate) null else state.activeViewerMedia,
                activeViewerSource = if (viewingPrivate) null else state.activeViewerSource,
                activeViewerList = if (viewingPrivate) emptyList() else state.activeViewerList
            )
        }
        refreshStorageProfile()
    }

    fun refreshStorageProfile() {
        viewModelScope.launch {
            _uiState.update { it.copy(storageProfile = it.storageProfile.copy(isLoading = true)) }
            val profile = storageProfiler.computeProfile(isVaultUnlocked = _uiState.value.isVaultUnlocked)
            _uiState.update { it.copy(storageProfile = profile) }
        }
    }

    fun clearStorageBucket(id: StorageBucketId) {
        viewModelScope.launch {
            val freed = storageProfiler.clearBucket(id)
            _uiState.update {
                it.copy(
                    statusBannerMessage = if (freed > 0L) {
                        "Freed ${StorageProfiler.formatBytes(freed)}"
                    } else {
                        "Already clear"
                    }
                )
            }
            refreshStorageProfile()
        }
    }

    fun clearAllCaches() {
        viewModelScope.launch {
            val freed = storageProfiler.clearAllCaches()
            _uiState.update {
                it.copy(
                    statusBannerMessage = if (freed > 0L) {
                        "Cleared ${StorageProfiler.formatBytes(freed)} of cache"
                    } else {
                        "Caches are already clear"
                    }
                )
            }
            refreshStorageProfile()
        }
    }

    fun syncMediaStore(fromUserPull: Boolean = false) {
        if (_uiState.value.isScanning) {
            if (fromUserPull) {
                viewModelScope.launch {
                    _uiState.update { it.copy(isPullRefreshing = true) }
                    delay(420L)
                    _uiState.update { it.copy(isPullRefreshing = false) }
                }
            }
            return
        }
        synchronized(pendingPruneHashes) {
            checkedMissingHashes.clear()
        }
        viewModelScope.launch {
            val startedAt = System.currentTimeMillis()
            _uiState.update {
                it.copy(
                    isScanning = true,
                    isPullRefreshing = fromUserPull
                )
            }
            val added = repository.scanAndSyncMediaStore()
            if (fromUserPull) {
                val elapsed = System.currentTimeMillis() - startedAt
                if (elapsed < 420L) delay(420L - elapsed)
            }
            _uiState.update {
                it.copy(
                    isScanning = false,
                    isPullRefreshing = false,
                    statusBannerMessage = when {
                        added > 0 -> "Added $added new item${if (added == 1) "" else "s"}"
                        fromUserPull -> "Library is up to date"
                        else -> it.statusBannerMessage
                    }
                )
            }
        }
    }

    /**
     * Option 2 lazy pruning: batches thumbnail/viewer load failures over 250ms,
     * verifies each file is genuinely missing on disk (or removed from MediaStore),
     * and deletes only the stale Room DB rows in a single transaction.
     */
    fun reportMissingMedia(fileHash: String) {
        if (fileHash.isBlank()) return
        synchronized(pendingPruneHashes) {
            if (!checkedMissingHashes.add(fileHash)) return
            pendingPruneHashes.add(fileHash)
            if (pruneBatchJob?.isActive == true) return
            pruneBatchJob = viewModelScope.launch {
                while (true) {
                    delay(250L)
                    val batch = synchronized(pendingPruneHashes) {
                        if (pendingPruneHashes.isEmpty()) {
                            pruneBatchJob = null
                            return@launch
                        }
                        pendingPruneHashes.toList().also { pendingPruneHashes.clear() }
                    }
                    val removed = repository.pruneMissingDbEntries(batch)
                    if (removed.isNotEmpty()) {
                        val removedSet = removed.toSet()
                        _uiState.update { state ->
                            val remainingViewerList = state.activeViewerList.filterNot { it.fileHash in removedSet }
                            val activeRemoved = state.activeViewerMedia?.fileHash in removedSet
                            state.copy(
                                selectedHashes = state.selectedHashes - removedSet,
                                activeViewerList = remainingViewerList,
                                activeViewerMedia = if (activeRemoved) {
                                    remainingViewerList.firstOrNull()
                                } else {
                                    state.activeViewerMedia
                                },
                                activeViewerSource = if (activeRemoved && remainingViewerList.isEmpty()) {
                                    null
                                } else {
                                    state.activeViewerSource
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    fun clearStatusBanner() {
        _uiState.update { it.copy(statusBannerMessage = null, statusBannerUndo = null) }
    }

    fun runStatusBannerUndo() {
        val action = _uiState.value.statusBannerUndo ?: return
        _uiState.update { it.copy(statusBannerMessage = null, statusBannerUndo = null) }
        action.onUndo()
    }

    class Factory(
        private val repository: GalleryRepository,
        private val vaultAuthManager: VaultAuthManager,
        private val appPreferences: AppPreferences,
        private val storageProfiler: StorageProfiler
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GalleryViewModel(repository, vaultAuthManager, appPreferences, storageProfiler) as T
        }
    }
}
