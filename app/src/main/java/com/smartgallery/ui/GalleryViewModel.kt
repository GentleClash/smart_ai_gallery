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
import com.smartgallery.core.tags.AddTagResult
import com.smartgallery.core.tags.TagColorPalette
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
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
import kotlinx.coroutines.flow.flowOf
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
    TAGS,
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
    TAG,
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
    val selectedTag: String? = null,
    val tagFeedbackMessage: String? = null,
    val defaultTagColorKey: String = TagColorPalette.DEFAULT_TAG_COLOR_KEY,
    val perTagColors: Map<String, String> = emptyMap(),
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

    private val _removedSearchHashes = MutableStateFlow<Set<String>>(emptySet())
    val removedSearchHashes: StateFlow<Set<String>> = _removedSearchHashes.asStateFlow()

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

    val tagSummaries: StateFlow<List<TagSummary>> = repository.observeManualTagSummaries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeTagMedia: StateFlow<List<MediaFileEntity>> = kotlinx.coroutines.flow.combine(
        _uiState
            .map { it.selectedTag }
            .distinctUntilChanged()
            .flatMapLatest { tag ->
                if (tag != null) repository.observePublicMediaForTag(tag) else flowOf(emptyList())
            },
        ignoredFoldersFlow
    ) { items, ignored ->
        if (ignored.isEmpty()) items else items.filter { it.folderName !in ignored }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeViewerTags: StateFlow<List<MediaTagEntity>> = _uiState
        .map { it.activeViewerMedia?.fileHash }
        .distinctUntilChanged()
        .flatMapLatest { hash ->
            if (hash != null) repository.observeTagsForFile(hash) else flowOf(emptyList())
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
                        defaultTagColorKey = prefs.defaultTagColorKey,
                        perTagColors = prefs.perTagColors,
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
                selectedTag = null,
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
                selectedTag = if (section != LibrarySection.TAGS) null else it.selectedTag,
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
        if (!active) {
            _removedSearchHashes.value = emptySet()
        }
        _uiState.update {
            it.copy(
                isSearchActive = active,
                searchQuery = if (!active) "" else it.searchQuery,
                selectedHashes = if (!active) emptySet() else it.selectedHashes,
                selectedFolders = if (!active) emptySet() else it.selectedFolders
            )
        }
    }

    private fun updatePref(
        transform: (GalleryUiState) -> GalleryUiState,
        persist: suspend AppPreferences.() -> Unit
    ) {
        _uiState.update(transform)
        viewModelScope.launch { appPreferences.persist() }
    }

    fun setGridColumns(columns: Int, persistDefault: Boolean = false) {
        val clamped = columns.coerceIn(2, 6)
        _uiState.update { it.copy(gridColumns = clamped) }
        if (persistDefault) {
            viewModelScope.launch { appPreferences.setDefaultGridColumns(clamped) }
        }
    }

    fun setAutoLockVaultOnMinimize(enabled: Boolean) = updatePref(
        transform = { it.copy(autoLockVaultOnMinimize = enabled) },
        persist = { setAutoLockVaultOnMinimize(enabled) }
    )

    fun setThemeMode(mode: AppThemeMode) = updatePref(
        transform = { it.copy(themeMode = mode) },
        persist = { setThemeMode(mode) }
    )

    fun setTrueDarkAmoled(enabled: Boolean) = updatePref(
        transform = { it.copy(trueDarkAmoled = enabled) },
        persist = { setTrueDarkAmoled(enabled) }
    )

    fun setHideBarsOnScroll(enabled: Boolean) = updatePref(
        transform = { it.copy(hideBarsOnScroll = enabled) },
        persist = { setHideBarsOnScroll(enabled) }
    )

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

    fun setActiveAiModelId(modelId: String?) = updatePref(
        transform = { it.copy(activeAiModelId = modelId) },
        persist = { setActiveAiModelId(modelId) }
    )

    fun setAiIndexingScheduleMode(mode: String) = updatePref(
        transform = { it.copy(aiIndexingScheduleMode = mode) },
        persist = { setAiIndexingScheduleMode(mode) }
    )

    fun setAiVisionBackend(backend: String) = updatePref(
        transform = { it.copy(aiVisionBackend = backend) },
        persist = { setAiVisionBackend(backend) }
    )

    fun setAiTextBackend(backend: String) = updatePref(
        transform = { it.copy(aiTextBackend = backend) },
        persist = { setAiTextBackend(backend) }
    )

    fun setAiVisionOptProfile(profile: String) = updatePref(
        transform = { it.copy(aiVisionOptProfile = profile) },
        persist = { setAiVisionOptProfile(profile) }
    )

    fun setAiTextOptProfile(profile: String) = updatePref(
        transform = { it.copy(aiTextOptProfile = profile) },
        persist = { setAiTextOptProfile(profile) }
    )

    fun setAutoCheckUpdates(enabled: Boolean) = updatePref(
        transform = { it.copy(autoCheckUpdates = enabled) },
        persist = { setAutoCheckUpdates(enabled) }
    )

    fun dismissSmartSearchPromo() = updatePref(
        transform = { it.copy(smartSearchPromoDismissed = true) },
        persist = { setSmartSearchPromoDismissed(true) }
    )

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

    private fun handleTrashResult(
        result: TrashOperationResult,
        permissionMessage: String,
        clearUndoOnError: Boolean = false,
        onSuccess: (affectedCount: Int) -> Unit
    ) {
        when (result) {
            is TrashOperationResult.Success -> onSuccess(result.affectedCount)
            is TrashOperationResult.PermissionRequired -> _uiState.update { state ->
                if (clearUndoOnError) {
                    state.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = permissionMessage,
                        statusBannerUndo = null
                    )
                } else {
                    state.copy(
                        permissionPromptRequested = true,
                        statusBannerMessage = permissionMessage
                    )
                }
            }
            is TrashOperationResult.Failed -> _uiState.update { state ->
                if (clearUndoOnError) {
                    state.copy(statusBannerMessage = result.reason, statusBannerUndo = null)
                } else {
                    state.copy(statusBannerMessage = result.reason)
                }
            }
        }
    }

    private fun markRemovedFromSearch(hashes: Collection<String>) {
        if (hashes.isEmpty()) return
        _removedSearchHashes.update { it + hashes }
    }

    private fun unmarkRemovedFromSearch(hashes: Collection<String>) {
        if (hashes.isEmpty()) return
        _removedSearchHashes.update { it - hashes.toSet() }
    }

    private fun GalleryUiState.withRemovedViewerItem(
        fileHash: String,
        bannerMessage: String,
        undo: BannerUndoAction? = null,
        updateUndo: Boolean = false
    ): GalleryUiState {
        val remaining = activeViewerList.filterNot { it.fileHash == fileHash }
        val nextList = if (activeViewerList.size > 1) remaining else emptyList()
        val nextMedia = remaining.firstOrNull()?.takeIf { activeViewerList.size > 1 }
        return if (updateUndo) {
            copy(
                selectedHashes = selectedHashes - fileHash,
                activeViewerMedia = nextMedia,
                activeViewerList = nextList,
                statusBannerMessage = bannerMessage,
                statusBannerUndo = undo
            )
        } else {
            copy(
                selectedHashes = selectedHashes - fileHash,
                activeViewerMedia = nextMedia,
                activeViewerList = nextList,
                statusBannerMessage = bannerMessage
            )
        }
    }

    fun trashSelectedAlbums() {
        val targets = _uiState.value.selectedFolders.toList()
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val (result, hashes) = repository.trashAlbums(targets)
            handleTrashResult(
                result = result,
                permissionMessage = "Allow storage access to delete files.",
                clearUndoOnError = true
            ) { affected ->
                if (affected > 0 && hashes.isNotEmpty()) {
                    markRemovedFromSearch(hashes)
                }
                val undo = if (affected > 0 && hashes.isNotEmpty()) {
                    BannerUndoAction {
                        viewModelScope.launch {
                            repository.restoreFromTrash(hashes)
                            unmarkRemovedFromSearch(hashes)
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
                        statusBannerMessage = if (affected > 0) {
                            "Moved $affected item${if (affected == 1) "" else "s"} to Trash"
                        } else {
                            "No album items moved to Trash"
                        },
                        statusBannerUndo = undo
                    )
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        val changed = query != _uiState.value.searchQuery
        if (changed) {
            _removedSearchHashes.value = emptySet()
        }
        _uiState.update {
            it.copy(
                searchQuery = query,
                selectedHashes = if (changed) emptySet() else it.selectedHashes,
                selectedFolders = if (changed) emptySet() else it.selectedFolders
            )
        }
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
            handleTrashResult(
                result = repository.moveMediaToVault(hashes),
                permissionMessage = "Allow storage access to move files to Private Vault.",
                clearUndoOnError = true
            ) { affected ->
                if (affected > 0) markRemovedFromSearch(hashes)
                _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Moved $affected to Private Vault",
                        statusBannerUndo = null
                    )
                }
            }
        }
    }

    fun restoreSelectedFromVault() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            handleTrashResult(
                result = repository.restoreMediaFromVault(hashes),
                permissionMessage = "Allow storage access to restore files from Vault.",
                clearUndoOnError = true
            ) { affected ->
                if (affected > 0) unmarkRemovedFromSearch(hashes)
                _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Removed $affected from Private Vault",
                        statusBannerUndo = null
                    )
                }
            }
        }
    }

    fun moveSelectedToTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            handleTrashResult(
                result = repository.moveToTrash(hashes),
                permissionMessage = "Allow storage access to delete files.",
                clearUndoOnError = true
            ) { affected ->
                if (affected > 0) markRemovedFromSearch(hashes)
                val undo = if (affected > 0) {
                    BannerUndoAction {
                        viewModelScope.launch {
                            repository.restoreFromTrash(hashes)
                            unmarkRemovedFromSearch(hashes)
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
                        statusBannerMessage = "Moved $affected to Trash",
                        statusBannerUndo = undo
                    )
                }
            }
        }
    }

    fun restoreSelectedFromTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            handleTrashResult(
                result = repository.restoreFromTrash(hashes),
                permissionMessage = "Allow storage access to restore files."
            ) { affected ->
                if (affected > 0) unmarkRemovedFromSearch(hashes)
                _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Restored $affected from Trash"
                    )
                }
            }
        }
    }

    fun purgeSelectedFromTrash() {
        val hashes = _uiState.value.selectedHashes.toList()
        if (hashes.isEmpty()) return
        viewModelScope.launch {
            handleTrashResult(
                result = repository.deletePermanently(hashes),
                permissionMessage = "Allow storage access to permanently delete files."
            ) { affected ->
                if (affected > 0) markRemovedFromSearch(hashes)
                _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = "Deleted $affected permanently"
                    )
                }
                refreshStorageProfile()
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
                activeExifMetadata = null,
                tagFeedbackMessage = null
            )
        }
    }

    fun updateActiveViewerMedia(media: MediaFileEntity) {
        _uiState.update {
            it.copy(
                activeViewerMedia = media,
                activeExifMetadata = null,
                tagFeedbackMessage = null
            )
        }
    }

    fun closeMediaViewer() {
        _uiState.update {
            it.copy(
                activeViewerMedia = null,
                activeViewerSource = null,
                activeViewerList = emptyList(),
                activeExifMetadata = null,
                tagFeedbackMessage = null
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
                tagFeedbackMessage = null,
                activeTab = GalleryTab.FOLDERS,
                selectedFolder = media.folderName,
                highlightedFileHash = media.fileHash
            )
        }
    }

    fun loadExifInspector(fileHash: String) {
        viewModelScope.launch {
            val exif = repository.inspectExifMetadata(fileHash)
            _uiState.update { it.copy(activeExifMetadata = exif, tagFeedbackMessage = null) }
        }
    }

    fun dismissExifInspector() {
        _uiState.update { it.copy(activeExifMetadata = null, tagFeedbackMessage = null) }
    }

    fun selectTag(tagName: String?) {
        _uiState.update {
            it.copy(
                selectedTag = tagName,
                selectedHashes = emptySet()
            )
        }
    }

    fun addManualTag(fileHash: String, rawTag: String) {
        viewModelScope.launch {
            val feedback = when (val result = repository.addManualTag(fileHash, rawTag)) {
                is AddTagResult.Added -> "Added #${result.tagName}"
                is AddTagResult.AlreadyExists -> "#${result.tagName} is already on this photo"
                AddTagResult.LimitReached -> "Up to ${TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE} tags per photo"
                AddTagResult.Invalid -> "Enter a valid tag name"
            }
            _uiState.update { it.copy(tagFeedbackMessage = feedback) }
        }
    }

    fun removeManualTag(fileHash: String, tagName: String) {
        viewModelScope.launch {
            repository.removeManualTag(fileHash, tagName)
            _uiState.update { it.copy(tagFeedbackMessage = null) }
        }
    }

    fun setDefaultTagColorKey(colorKey: String) {
        val clean = TagColorPalette.normalizeColorKey(colorKey)
        updatePref(
            transform = { it.copy(defaultTagColorKey = clean) },
            persist = { setDefaultTagColorKey(clean) }
        )
    }

    fun setTagColor(tagName: String, colorKey: String) {
        val cleanTag = TagNormalizer.normalize(tagName) ?: return
        val cleanKey = TagColorPalette.normalizeColorKey(colorKey)
        updatePref(
            transform = { state ->
                val updated = state.perTagColors.toMutableMap()
                if (cleanKey == TagColorPalette.DEFAULT_TAG_COLOR_KEY) updated.remove(cleanTag)
                else updated[cleanTag] = cleanKey
                state.copy(perTagColors = updated)
            },
            persist = { setTagColor(cleanTag, cleanKey) }
        )
    }

    fun renameManualTag(oldName: String, rawNewName: String) {
        viewModelScope.launch {
            val normalizedNew = repository.renameManualTag(oldName, rawNewName)
            if (normalizedNew == null) {
                showStatusMessage("Enter a valid tag name")
                return@launch
            }
            if (normalizedNew != oldName) {
                appPreferences.renameTagColor(oldName, normalizedNew)
            }
            _uiState.update { state ->
                val updatedColors = if (normalizedNew != oldName && oldName in state.perTagColors) {
                    state.perTagColors.toMutableMap().apply {
                        val moved = remove(oldName)
                        if (moved != null && normalizedNew !in this) {
                            put(normalizedNew, moved)
                        }
                    }
                } else {
                    state.perTagColors
                }
                state.copy(
                    selectedTag = if (state.selectedTag == oldName) normalizedNew else state.selectedTag,
                    perTagColors = updatedColors,
                    statusBannerMessage = if (normalizedNew == oldName) {
                        "Tag unchanged"
                    } else {
                        "Renamed #$oldName to #$normalizedNew"
                    },
                    statusBannerUndo = null
                )
            }
        }
    }

    fun deleteManualTagGlobally(tagName: String) {
        viewModelScope.launch {
            repository.deleteManualTagGlobally(tagName)
            appPreferences.removeTagColor(tagName)
            _uiState.update { state ->
                state.copy(
                    selectedTag = if (state.selectedTag == tagName) null else state.selectedTag,
                    perTagColors = state.perTagColors - tagName,
                    statusBannerMessage = "Deleted #$tagName",
                    statusBannerUndo = null
                )
            }
        }
    }

    suspend fun searchMediaByTagPrefix(
        rawPrefix: String,
        limit: Int = TagNormalizer.MAX_TAG_SEARCH_RESULTS
    ): Pair<List<MediaFileEntity>, Map<String, List<String>>> =
        repository.searchMediaByTagPrefix(rawPrefix, limit)

    suspend fun searchMediaByHashtagTokens(
        tokens: List<String>,
        limit: Int = TagNormalizer.MAX_TAG_SEARCH_RESULTS
    ): Pair<List<MediaFileEntity>, Map<String, List<String>>> =
        repository.searchMediaByHashtagTokens(tokens, limit)

    suspend fun resolveTagFilterHashes(
        mustTags: Set<String>,
        mayTags: Set<String>
    ): Set<String>? = repository.resolveTagFilterHashes(mustTags, mayTags)

    suspend fun getPublicMediaByHashesOrdered(hashes: Collection<String>): List<MediaFileEntity> =
        repository.getPublicMediaByHashesOrdered(hashes)

    suspend fun getMatchedTagsForHashes(
        hashes: Collection<String>,
        filterTags: Set<String> = emptySet(),
        prefix: String? = null
    ): Map<String, List<String>> = repository.getMatchedTagsForHashes(hashes, filterTags, prefix)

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
            handleTrashResult(
                result = repository.moveToTrash(listOf(fileHash)),
                permissionMessage = "Allow storage access to delete files."
            ) {
                markRemovedFromSearch(listOf(fileHash))
                val undo = BannerUndoAction {
                    viewModelScope.launch {
                        repository.restoreFromTrash(listOf(fileHash))
                        unmarkRemovedFromSearch(listOf(fileHash))
                        _uiState.update {
                            it.copy(statusBannerMessage = "Restored from Trash", statusBannerUndo = null)
                        }
                    }
                }
                _uiState.update { state ->
                    state.withRemovedViewerItem(
                        fileHash = fileHash,
                        bannerMessage = "Moved to Trash",
                        undo = undo,
                        updateUndo = true
                    )
                }
            }
        }
    }

    fun restoreFromTrash(fileHash: String) {
        viewModelScope.launch {
            handleTrashResult(
                result = repository.restoreFromTrash(listOf(fileHash)),
                permissionMessage = "Allow storage access to restore files."
            ) {
                unmarkRemovedFromSearch(listOf(fileHash))
                _uiState.update { it.copy(statusBannerMessage = "Restored from Trash") }
                refreshStorageProfile()
            }
        }
    }

    fun purgeTrashPermanently(fileHashes: List<String>) {
        viewModelScope.launch {
            handleTrashResult(
                result = repository.deletePermanently(fileHashes),
                permissionMessage = "Allow storage access to permanently delete files."
            ) {
                markRemovedFromSearch(fileHashes)
                _uiState.update { it.copy(statusBannerMessage = "Deleted permanently") }
                refreshStorageProfile()
            }
        }
    }

    fun emptyAllTrash(fileHashes: List<String>) {
        viewModelScope.launch {
            handleTrashResult(
                result = repository.emptyTrash(fileHashes),
                permissionMessage = "Allow storage access to empty Trash."
            ) { affected ->
                if (affected > 0) markRemovedFromSearch(fileHashes)
                _uiState.update {
                    it.copy(
                        selectedHashes = emptySet(),
                        statusBannerMessage = if (affected > 0) "Trash emptied" else "Trash is already empty"
                    )
                }
                refreshStorageProfile()
            }
        }
    }

    fun moveMediaToVault(fileHash: String) {
        viewModelScope.launch {
            handleTrashResult(
                result = repository.moveMediaToVault(listOf(fileHash)),
                permissionMessage = "Allow storage access to move files to Private Vault."
            ) {
                markRemovedFromSearch(listOf(fileHash))
                _uiState.update { state ->
                    state.withRemovedViewerItem(
                        fileHash = fileHash,
                        bannerMessage = "Moved to Private Vault"
                    )
                }
            }
        }
    }

    fun restoreMediaFromVault(fileHash: String) {
        viewModelScope.launch {
            handleTrashResult(
                result = repository.restoreMediaFromVault(listOf(fileHash)),
                permissionMessage = "Allow storage access to restore files from Vault."
            ) {
                unmarkRemovedFromSearch(listOf(fileHash))
                _uiState.update { state ->
                    state.withRemovedViewerItem(
                        fileHash = fileHash,
                        bannerMessage = "Removed from Private Vault"
                    )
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
                        markRemovedFromSearch(removedSet)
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
