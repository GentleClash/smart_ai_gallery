package com.smartgallery.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import androidx.room.withTransaction
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.ExifMetadataReader
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.core.storage.TrashOperationResult
import com.smartgallery.core.storage.VaultManager
import com.smartgallery.core.storage.moveFileSafely
import com.smartgallery.core.tags.AddTagResult
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.dao.TagDao
import com.smartgallery.data.local.dao.TagSummary
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/**
 * Coordinates Room observation (keyset-paginated flows + bounded LRU search cache),
 * file/album operations, and delegates syncing ([MediaStoreSyncEngine]), EXIF reading
 * ([ExifMetadataReader]), Trash ([TrashManager]), and Private Vault ([VaultManager]).
 */
class GalleryRepository(
    private val context: Context,
    private val database: SmartGalleryDatabase,
    private val dao: GalleryDao = database.galleryDao(),
    private val trashManager: TrashManager = TrashManager(context, dao),
    private val appPreferences: AppPreferences? = null,
    private val vaultManager: VaultManager = VaultManager(context, dao),
    private val tagDao: TagDao = database.tagDao()
) {

    private companion object {
        const val DB_PAGE_SIZE = 400
        const val SCAN_FLOW_THROTTLE_MS = 1000L
        const val MAX_CACHED_SEARCH_QUERIES = 5
        const val MAX_CACHED_SEARCH_ROWS = 1000
        val SEARCH_INITIAL_EMIT = Any()
    }

    private data class CachedSearchEntry(
        val mutationVersion: Long,
        val rows: List<MediaFileEntity>
    )

    private val syncEngine = MediaStoreSyncEngine(
        context = context,
        database = database,
        dao = dao,
        appPreferences = appPreferences,
        onNewImagesInserted = { newImageHashes ->
            com.smartgallery.core.ai.AiIndexingWorker.enqueueAutoDeltaIndexing(context, newImageHashes)
        }
    )

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mediaMutationVersion = AtomicLong(0L)
    private val searchResultCache = object : LinkedHashMap<String, CachedSearchEntry>(
        MAX_CACHED_SEARCH_QUERIES,
        0.75f,
        true
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedSearchEntry>?): Boolean {
            return size > MAX_CACHED_SEARCH_QUERIES
        }
    }

    private val mediaTableInvalidation: Flow<Any> =
        merge(
            database.invalidationTracker.createFlow("media_files", emitInitialState = true),
            syncEngine.scanCompletedSignal
        ).conflate()

    private val mediaAndTagsMutations: Flow<Any> =
        merge(
            database.invalidationTracker.createFlow("media_files", "media_tags", emitInitialState = false),
            syncEngine.scanCompletedSignal
        ).conflate()

    init {
        repositoryScope.launch {
            mediaAndTagsMutations.collect {
                invalidateSearchCache()
            }
        }
    }

    private fun invalidateSearchCache() {
        mediaMutationVersion.incrementAndGet()
        synchronized(searchResultCache) {
            searchResultCache.clear()
        }
    }

    val timelineMedia: Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getTimelineMediaFirstPage(DB_PAGE_SIZE) },
        nextPage = { last -> dao.getTimelineMediaAfter(last.dateModified, last.fileHash, DB_PAGE_SIZE) }
    )

    val folders: Flow<List<FolderSummary>> = dao.observeFolders().conflate()

    val favoriteMedia: Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getFavoriteMediaFirstPage(DB_PAGE_SIZE) },
        nextPage = { last -> dao.getFavoriteMediaAfter(last.dateModified, last.fileHash, DB_PAGE_SIZE) }
    )

    val trashedMedia: Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getTrashedMediaFirstPage(DB_PAGE_SIZE) },
        nextPage = { last -> dao.getTrashedMediaAfter(last.trashedAt ?: 0L, last.fileHash, DB_PAGE_SIZE) }
    )

    val allTrashedMedia: Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getAllTrashedMediaFirstPage(DB_PAGE_SIZE) },
        nextPage = { last -> dao.getAllTrashedMediaAfter(last.trashedAt ?: 0L, last.fileHash, DB_PAGE_SIZE) }
    )

    val vaultMedia: Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getVaultMediaFirstPage(DB_PAGE_SIZE) },
        nextPage = { last -> dao.getVaultMediaAfter(last.dateModified, last.fileHash, DB_PAGE_SIZE) }
    )

    fun observeFolderMedia(folderName: String): Flow<List<MediaFileEntity>> = observeKeysetChunked(
        invalidationFlow = mediaTableInvalidation,
        firstPage = { dao.getFolderMediaFirstPage(folderName, DB_PAGE_SIZE) },
        nextPage = { last -> dao.getFolderMediaAfter(folderName, last.dateModified, last.fileHash, DB_PAGE_SIZE) }
    )

    /**
     * Searches public media with a bounded 5-query LRU in-memory result cache (capped at 1,000 rows
     * per query). Any write to `media_files` or `media_tags`, or scan completion, immediately
     * invalidates the cache so stale results are never shown.
     */
    fun searchPublicMedia(query: String): Flow<List<MediaFileEntity>> {
        val trimmed = query.trim()
        val cacheKey = trimmed.lowercase(Locale.US)
        var lastReadAtMs = 0L
        return mediaAndTagsMutations
            .onStart { emit(SEARCH_INITIAL_EMIT) }
            .map { trigger ->
                if (trigger !== SEARCH_INITIAL_EMIT) {
                    invalidateSearchCache()
                    if (syncEngine.isScanActive.value && lastReadAtMs > 0L && trigger !is Unit) {
                        val elapsed = System.currentTimeMillis() - lastReadAtMs
                        if (elapsed < SCAN_FLOW_THROTTLE_MS) {
                            delay(SCAN_FLOW_THROTTLE_MS - elapsed)
                        }
                    }
                } else {
                    val versionNow = mediaMutationVersion.get()
                    val cached = synchronized(searchResultCache) {
                        searchResultCache[cacheKey]?.takeIf { it.mutationVersion == versionNow }
                    }
                    if (cached != null) {
                        lastReadAtMs = System.currentTimeMillis()
                        return@map cached.rows
                    }
                }

                val versionBefore = mediaMutationVersion.get()
                val rows = loadAllKeysetChunked(
                    firstPage = { dao.searchPublicMediaFirstPage(trimmed, DB_PAGE_SIZE) },
                    nextPage = { last -> dao.searchPublicMediaAfter(trimmed, last.dateModified, last.fileHash, DB_PAGE_SIZE) }
                )
                if (rows.size <= MAX_CACHED_SEARCH_ROWS && mediaMutationVersion.get() == versionBefore) {
                    synchronized(searchResultCache) {
                        searchResultCache[cacheKey] = CachedSearchEntry(versionBefore, rows)
                    }
                }
                lastReadAtMs = System.currentTimeMillis()
                rows
            }
            .flowOn(Dispatchers.IO)
    }

    /**
     * Reads all rows in CursorWindow-safe 400-row chunks using O(N) keyset pagination inside a
     * single read transaction. During bulk scans, emissions are throttled to at most once per
     * second after the initial load (plus an immediate final refresh on completion) to eliminate
     * read/write lock contention.
     */
    private fun observeKeysetChunked(
        invalidationFlow: Flow<Any>,
        firstPage: suspend () -> List<MediaFileEntity>,
        nextPage: suspend (last: MediaFileEntity) -> List<MediaFileEntity>
    ): Flow<List<MediaFileEntity>> {
        var lastReadAtMs = 0L
        return invalidationFlow
            .map { trigger ->
                if (syncEngine.isScanActive.value && lastReadAtMs > 0L && trigger !is Unit) {
                    val elapsed = System.currentTimeMillis() - lastReadAtMs
                    if (elapsed < SCAN_FLOW_THROTTLE_MS) {
                        delay(SCAN_FLOW_THROTTLE_MS - elapsed)
                    }
                }
                val rows = loadAllKeysetChunked(firstPage, nextPage)
                lastReadAtMs = System.currentTimeMillis()
                rows
            }
            .flowOn(Dispatchers.IO)
    }

    private suspend fun loadAllKeysetChunked(
        firstPage: suspend () -> List<MediaFileEntity>,
        nextPage: suspend (last: MediaFileEntity) -> List<MediaFileEntity>
    ): List<MediaFileEntity> = database.withTransaction {
        val all = ArrayList<MediaFileEntity>(DB_PAGE_SIZE)
        var page = firstPage()
        while (page.isNotEmpty()) {
            all.addAll(page)
            if (page.size < DB_PAGE_SIZE) break
            page = nextPage(page.last())
        }
        all
    }

    suspend fun scanAndSyncMediaStore(): Int = syncEngine.scanAndSyncMediaStore()

    // =========================================================================
    // FR-1.3: Source Navigation & File Operations (Copy, Move, Rename, Duplicate)
    // =========================================================================

    suspend fun toggleFavorite(fileHash: String) = withContext(Dispatchers.IO) {
        val current = dao.getMediaByHash(fileHash) ?: return@withContext
        val next = if (current.isFavorite == 1) 0 else 1
        dao.setFavorite(fileHash, next)
    }

    suspend fun setFavoritesBatch(fileHashes: List<String>, isFavorite: Boolean) =
        withContext(Dispatchers.IO) {
            if (fileHashes.isEmpty()) return@withContext
            dao.setFavoritesBatch(fileHashes, if (isFavorite) 1 else 0)
        }

    suspend fun moveFileToFolder(
        fileHash: String,
        targetFolderName: String,
        scanPathsCollector: MutableList<String>? = null
    ): Boolean =
        withContext(Dispatchers.IO) {
            val media = dao.getMediaByHash(fileHash) ?: return@withContext false
            val srcFile = File(media.filePath)
            val destPath = if (srcFile.exists()) {
                val parentRoot = srcFile.parentFile?.parentFile
                    ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val targetDir = File(parentRoot, targetFolderName).apply { mkdirs() }
                val destFile = File(targetDir, srcFile.name)
                if (destFile.absolutePath == srcFile.absolutePath) return@withContext true
                if (!moveFileSafely(srcFile, destFile)) return@withContext false

                if (media.isPrivate == 0) {
                    if (scanPathsCollector != null) {
                        scanPathsCollector.add(srcFile.absolutePath)
                        scanPathsCollector.add(destFile.absolutePath)
                    } else {
                        MediaScannerConnection.scanFile(
                            context,
                            arrayOf(srcFile.absolutePath, destFile.absolutePath),
                            null,
                            null
                        )
                    }
                }
                destFile.absolutePath
            } else {
                "/storage/emulated/0/Pictures/$targetFolderName/${srcFile.name}"
            }

            dao.updateMovedFileMetadataOnly(
                fileHash = media.fileHash,
                filePath = destPath,
                folderName = targetFolderName,
                mediaStoreId = media.mediaStoreId,
                dateModified = System.currentTimeMillis(),
                isPrivate = media.isPrivate
            )
            true
        }

    suspend fun getFolderMapForHashes(fileHashes: List<String>): Map<String, String> =
        withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, String>()
            for (hash in fileHashes) {
                dao.getMediaByHash(hash)?.let { map[hash] = it.folderName }
            }
            map
        }

    suspend fun getMediaHashesInFolders(folderNames: List<String>): List<String> =
        withContext(Dispatchers.IO) {
            if (folderNames.isEmpty()) emptyList() else dao.getMediaHashesInFolders(folderNames)
        }

    suspend fun undoMoveToPreviousFolders(previousFoldersByHash: Map<String, String>): Int =
        withContext(Dispatchers.IO) {
            var restored = 0
            val pathsToScan = ArrayList<String>(previousFoldersByHash.size * 2)
            for ((hash, folder) in previousFoldersByHash) {
                if (moveFileToFolder(hash, folder, pathsToScan)) {
                    restored++
                }
            }
            if (pathsToScan.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, pathsToScan.toTypedArray(), null, null)
            }
            restored
        }

    /**
     * Deletes exact newly-created copy files/rows when the user taps Undo right after Copy/Duplicate.
     * Never modifies original files.
     */
    suspend fun deleteCreatedCopiesUndo(copyRowKeys: List<String>): Int =
        withContext(Dispatchers.IO) {
            if (copyRowKeys.isEmpty()) return@withContext 0
            val removedPaths = ArrayList<String>(copyRowKeys.size)
            val removedKeys = ArrayList<String>(copyRowKeys.size)
            for (key in copyRowKeys) {
                val media = dao.getMediaByHash(key) ?: continue
                val file = File(media.filePath)
                if (!file.exists() || runCatching { file.delete() }.getOrDefault(false)) {
                    removedPaths.add(file.absolutePath)
                    removedKeys.add(key)
                }
            }
            if (removedKeys.isNotEmpty()) {
                dao.deletePermanentlyByHashes(removedKeys)
            }
            if (removedPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, removedPaths.toTypedArray(), null, null)
            }
            removedKeys.size
        }

    suspend fun moveFilesToFolderBatch(fileHashes: List<String>, targetFolderName: String): Int =
        withContext(Dispatchers.IO) {
            var movedCount = 0
            val pathsToScan = ArrayList<String>(fileHashes.size * 2)
            for (hash in fileHashes) {
                if (moveFileToFolder(hash, targetFolderName, pathsToScan)) {
                    movedCount++
                }
            }
            if (pathsToScan.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, pathsToScan.toTypedArray(), null, null)
            }
            movedCount
        }

    suspend fun copyFilesToFolderBatch(fileHashes: List<String>, targetFolderName: String): List<String> =
        withContext(Dispatchers.IO) {
            val sanitized = targetFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (sanitized.isEmpty() || sanitized == "." || sanitized == ".." || fileHashes.isEmpty()) {
                return@withContext emptyList()
            }
            val pathsToScan = ArrayList<String>(fileHashes.size)
            val mimesToScan = ArrayList<String>(fileHashes.size)
            val createdKeys = ArrayList<String>(fileHashes.size)
            for (hash in fileHashes) {
                val created = copyOrDuplicateFile(
                    fileHash = hash,
                    targetFolderName = sanitized,
                    scanPathsCollector = pathsToScan,
                    scanMimesCollector = mimesToScan
                )
                if (created != null) createdKeys.add(created)
            }
            if (pathsToScan.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    pathsToScan.toTypedArray(),
                    mimesToScan.toTypedArray(),
                    null
                )
            }
            createdKeys
        }

    suspend fun copyAlbumsToFolder(sourceFolders: List<String>, targetFolderName: String): List<String> =
        withContext(Dispatchers.IO) {
            val hashes = dao.getMediaHashesInFolders(sourceFolders)
            copyFilesToFolderBatch(hashes, targetFolderName)
        }

    suspend fun renameAlbum(oldFolderName: String, newFolderName: String): List<String> =
        withContext(Dispatchers.IO) {
            val sanitized = newFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (sanitized.isEmpty() || sanitized == "." || sanitized == ".." || sanitized == oldFolderName) {
                return@withContext emptyList()
            }
            val hashes = dao.getMediaHashesInFolders(listOf(oldFolderName))
            if (hashes.isEmpty()) return@withContext emptyList()
            val sampleParentDir = dao.getSampleFilePathInFolder(oldFolderName)?.let { File(it).parentFile }
            val moved = moveFilesToFolderBatch(hashes, sanitized)
            if (sampleParentDir != null && sampleParentDir.exists() && sampleParentDir.isDirectory) {
                runCatching {
                    if (sampleParentDir.listFiles()?.isEmpty() == true) {
                        sampleParentDir.delete()
                    }
                }
            }
            if (moved > 0) hashes else emptyList()
        }

    suspend fun moveAlbumsToFolder(sourceFolders: List<String>, targetFolderName: String): Map<String, String> =
        withContext(Dispatchers.IO) {
            val sanitized = targetFolderName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (sanitized.isEmpty() || sanitized == "." || sanitized == "..") return@withContext emptyMap()
            val filtered = sourceFolders.filter { it != sanitized }
            if (filtered.isEmpty()) return@withContext emptyMap()
            val parentDirs = filtered.mapNotNull { dao.getSampleFilePathInFolder(it)?.let { p -> File(p).parentFile } }
            val hashes = dao.getMediaHashesInFolders(filtered)
            if (hashes.isEmpty()) return@withContext emptyMap()
            val prevFolders = getFolderMapForHashes(hashes)
            val moved = moveFilesToFolderBatch(hashes, sanitized)
            parentDirs.forEach { dir ->
                if (dir.exists() && dir.isDirectory) {
                    runCatching {
                        if (dir.listFiles()?.isEmpty() == true) dir.delete()
                    }
                }
            }
            if (moved > 0) prevFolders else emptyMap()
        }

    suspend fun trashAlbums(folderNames: List<String>): Pair<TrashOperationResult, List<String>> =
        withContext(Dispatchers.IO) {
            if (folderNames.isEmpty()) return@withContext TrashOperationResult.Success(0) to emptyList()
            val parentDirs = folderNames.mapNotNull { dao.getSampleFilePathInFolder(it)?.let { p -> File(p).parentFile } }
            val hashes = dao.getMediaHashesInFolders(folderNames)
            if (hashes.isEmpty()) return@withContext TrashOperationResult.Success(0) to emptyList()
            val result = trashManager.moveToTrash(hashes)
            if (result is TrashOperationResult.Success && result.affectedCount > 0) {
                parentDirs.forEach { dir ->
                    if (dir.exists() && dir.isDirectory) {
                        runCatching {
                            if (dir.listFiles()?.isEmpty() == true) dir.delete()
                        }
                    }
                }
            }
            result to hashes
        }

    suspend fun emptyTrash(fileHashes: List<String>): TrashOperationResult =
        trashManager.emptyTrash(fileHashes)

    suspend fun renameFile(fileHash: String, newFileName: String): Boolean =
        withContext(Dispatchers.IO) {
            val sanitized = newFileName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
            if (sanitized.isEmpty()) return@withContext false
            val media = dao.getMediaByHash(fileHash) ?: return@withContext false
            val srcFile = File(media.filePath)
            val ext = srcFile.extension
            val finalName = if (ext.isNotEmpty() && !sanitized.endsWith(".$ext", ignoreCase = true)) {
                "$sanitized.$ext"
            } else {
                sanitized
            }

            val destPath = if (srcFile.exists()) {
                val destFile = File(srcFile.parentFile, finalName)
                if (destFile.exists() && destFile.absolutePath != srcFile.absolutePath) {
                    return@withContext false
                }
                if (!srcFile.renameTo(destFile)) {
                    return@withContext false
                }
                if (media.isPrivate == 0) {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(srcFile.absolutePath, destFile.absolutePath),
                        null,
                        null
                    )
                }
                destFile.absolutePath
            } else {
                "${srcFile.parent ?: "/storage/emulated/0/DCIM/Camera"}/$finalName"
            }

            dao.updateMovedFileMetadataOnly(
                fileHash = media.fileHash,
                filePath = destPath,
                folderName = media.folderName,
                mediaStoreId = media.mediaStoreId,
                dateModified = System.currentTimeMillis(),
                isPrivate = media.isPrivate
            )
            true
        }

    /**
     * Copies/duplicates a file and inserts a UNIQUE row keyed by path-salted xxHash64
     * while preserving canonical [MediaFileEntity.contentHash] so the new copy shows up
     * immediately inside the app AND remains distinct from the original!
     */
    suspend fun copyOrDuplicateFile(
        fileHash: String,
        targetFolderName: String? = null,
        scanPathsCollector: MutableList<String>? = null,
        scanMimesCollector: MutableList<String>? = null
    ): String? = withContext(Dispatchers.IO) {
        val media = dao.getMediaByHash(fileHash) ?: return@withContext null
        val srcFile = File(media.filePath)
        val folder = targetFolderName ?: media.folderName
        val copyTimestamp = System.currentTimeMillis()
        val baseName = srcFile.nameWithoutExtension
        val ext = srcFile.extension.ifEmpty { "jpg" }
        val newFileName = "${baseName}_copy_${copyTimestamp % 100000}.$ext"

        val (newPath, contentHash) = if (srcFile.exists()) {
            val targetDir = if (targetFolderName != null) {
                File(srcFile.parentFile?.parentFile ?: srcFile.parentFile, targetFolderName).apply { mkdirs() }
            } else {
                srcFile.parentFile ?: context.filesDir
            }
            val destFile = File(targetDir, newFileName)
            val copied = runCatching {
                srcFile.copyTo(destFile, overwrite = false)
                true
            }.getOrDefault(false)
            if (!copied) return@withContext null

            if (media.isPrivate == 0) {
                if (scanPathsCollector != null && scanMimesCollector != null) {
                    scanPathsCollector.add(destFile.absolutePath)
                    scanMimesCollector.add(media.mimeType)
                } else {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(destFile.absolutePath),
                        arrayOf(media.mimeType),
                        null
                    )
                }
            }
            destFile.absolutePath to XxHash64.computeFastFileHash(destFile)
        } else {
            return@withContext null
        }

        // Always derive a unique path-salted row key so the copy doesn't collide with the original PK
        val copyRowKey = deriveCopyRowKey(contentHash, newPath)

        val duplicateEntity = media.copy(
            fileHash = copyRowKey,
            contentHash = contentHash,
            mediaStoreId = null,
            filePath = newPath,
            folderName = folder,
            dateModified = copyTimestamp,
            isFavorite = 0
        )
        val inserted = dao.insertMediaIgnore(duplicateEntity)
        if (inserted != -1L) {
            val existingTags = dao.getTagsForFile(fileHash)
            if (existingTags.isNotEmpty()) {
                dao.insertTags(existingTags.map { it.copy(fileHash = copyRowKey) })
            }
            copyRowKey
        } else {
            null
        }
    }

    suspend fun inspectExifMetadata(fileHash: String): ExifMetadata? =
        ExifMetadataReader.inspect(dao, fileHash)

    // =========================================================================
    // Manual Tags (media_tags.tag_category = 1, max 6 manual tags per image)
    // =========================================================================

    fun observeTagsForFile(fileHash: String): Flow<List<MediaTagEntity>> =
        tagDao.observeTagsForFile(fileHash)

    fun observeManualTagSummaries(): Flow<List<TagSummary>> =
        tagDao.observeTagSummaries(TagNormalizer.MANUAL_TAG_CATEGORY).conflate()

    fun observePublicMediaForTag(tagName: String): Flow<List<MediaFileEntity>> {
        val normalized = TagNormalizer.normalize(tagName) ?: return kotlinx.coroutines.flow.flowOf(emptyList())
        return mediaAndTagsMutations
            .onStart { emit(SEARCH_INITIAL_EMIT) }
            .map { tagDao.getPublicMediaForTag(normalized) }
            .flowOn(Dispatchers.IO)
    }

    suspend fun addManualTag(fileHash: String, rawTag: String): AddTagResult = withContext(Dispatchers.IO) {
        val normalized = TagNormalizer.normalize(rawTag) ?: return@withContext AddTagResult.Invalid
        database.withTransaction {
            val existingManual = tagDao.getTagsForFileByCategory(
                fileHash = fileHash,
                category = TagNormalizer.MANUAL_TAG_CATEGORY
            )
            if (existingManual.any { it.tagName == normalized }) {
                return@withTransaction AddTagResult.AlreadyExists(normalized)
            }
            if (existingManual.size >= TagNormalizer.MAX_MANUAL_TAGS_PER_IMAGE) {
                return@withTransaction AddTagResult.LimitReached
            }
            val rowId = tagDao.insertTagIgnore(
                MediaTagEntity(
                    fileHash = fileHash,
                    tagName = normalized,
                    tagCategory = TagNormalizer.MANUAL_TAG_CATEGORY,
                    confidence = 1.0f
                )
            )
            if (rowId == -1L) AddTagResult.AlreadyExists(normalized) else AddTagResult.Added(normalized)
        }
    }

    suspend fun removeManualTag(fileHash: String, tagName: String) = withContext(Dispatchers.IO) {
        val normalized = TagNormalizer.normalize(tagName) ?: return@withContext
        tagDao.deleteTagForFile(fileHash, normalized, TagNormalizer.MANUAL_TAG_CATEGORY)
    }

    suspend fun renameManualTag(oldName: String, rawNewName: String): String? = withContext(Dispatchers.IO) {
        val normalizedNew = TagNormalizer.normalize(rawNewName) ?: return@withContext null
        val normalizedOld = TagNormalizer.normalize(oldName) ?: oldName
        tagDao.renameTag(normalizedOld, normalizedNew, TagNormalizer.MANUAL_TAG_CATEGORY)
        normalizedNew
    }

    suspend fun deleteManualTagGlobally(tagName: String) = withContext(Dispatchers.IO) {
        tagDao.deleteTagGlobally(tagName, TagNormalizer.MANUAL_TAG_CATEGORY)
    }

    /**
     * Resolves public non-trashed media matching a tag prefix, prioritizing exact tag matches
     * ahead of prefix matches, along with matched tag names for thumbnail pills.
     */
    suspend fun searchMediaByTagPrefix(
        rawPrefix: String,
        limit: Int = TagNormalizer.MAX_TAG_SEARCH_RESULTS
    ): Pair<List<MediaFileEntity>, Map<String, List<String>>> = withContext(Dispatchers.IO) {
        val prefix = TagNormalizer.normalizePrefix(rawPrefix) ?: return@withContext emptyList<MediaFileEntity>() to emptyMap()
        val exactHashes = tagDao.getPublicHashesForExactTag(prefix)
        val prefixHashes = tagDao.getPublicHashesByTagPrefix(
            escapedPrefix = TagNormalizer.escapeLikePrefix(prefix),
            limit = limit
        )
        val orderedHashes = LinkedHashSet<String>(exactHashes.size + prefixHashes.size).apply {
            addAll(exactHashes)
            addAll(prefixHashes)
        }.take(limit)
        if (orderedHashes.isEmpty()) return@withContext emptyList<MediaFileEntity>() to emptyMap()

        val mediaByHash = fetchPublicMediaByHashesChunked(orderedHashes).associateBy { it.fileHash }
        val orderedMedia = orderedHashes.mapNotNull { mediaByHash[it] }
        val matchedTags = fetchTagNamesChunked(orderedMedia.map { it.fileHash }) { tagName ->
            tagName.startsWith(prefix)
        }.mapValues { (_, tags) ->
            // Show exact match first in the pill
            tags.sortedBy { if (it == prefix) 0 else 1 }
        }
        orderedMedia to matchedTags
    }

    /**
     * Resolves multi-hashtag queries (`#goa #rec`) using AND semantics:
     * - 1 token: exact + prefix match (same as [searchMediaByTagPrefix])
     * - 2+ tokens: exact-match all completed earlier tokens and prefix-match the final token,
     *   intersecting all sets while keeping exact matches on the final token first.
     */
    suspend fun searchMediaByHashtagTokens(
        tokens: List<String>,
        limit: Int = TagNormalizer.MAX_TAG_SEARCH_RESULTS
    ): Pair<List<MediaFileEntity>, Map<String, List<String>>> = withContext(Dispatchers.IO) {
        val cleanTokens = tokens
            .mapNotNull { TagNormalizer.normalizePrefix(it) }
            .take(TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET)
        if (cleanTokens.isEmpty()) return@withContext emptyList<MediaFileEntity>() to emptyMap()
        if (cleanTokens.size == 1) {
            return@withContext searchMediaByTagPrefix(cleanTokens[0], limit)
        }

        val completed = cleanTokens.dropLast(1).distinct()
        val lastToken = cleanTokens.last()
        val completedHashes = tagDao.getHashesMatchingMustTags(completed, completed.size).toSet()
        if (completedHashes.isEmpty()) return@withContext emptyList<MediaFileEntity>() to emptyMap()

        val lastExact = tagDao.getPublicHashesForExactTag(lastToken)
        val lastPrefix = tagDao.getPublicHashesByTagPrefix(
            escapedPrefix = TagNormalizer.escapeLikePrefix(lastToken),
            limit = limit
        )
        val orderedHashes = LinkedHashSet<String>()
        for (h in lastExact) {
            if (h in completedHashes) orderedHashes.add(h)
        }
        for (h in lastPrefix) {
            if (h in completedHashes) orderedHashes.add(h)
            if (orderedHashes.size >= limit) break
        }
        val finalHashes = orderedHashes.take(limit)
        if (finalHashes.isEmpty()) return@withContext emptyList<MediaFileEntity>() to emptyMap()

        val mediaByHash = fetchPublicMediaByHashesChunked(finalHashes).associateBy { it.fileHash }
        val orderedMedia = finalHashes.mapNotNull { mediaByHash[it] }
        val completedSet = completed.toSet()
        val matchedTags = fetchTagNamesChunked(orderedMedia.map { it.fileHash }) { tagName ->
            tagName in completedSet || tagName.startsWith(lastToken)
        }.mapValues { (_, tags) ->
            tags.sortedBy {
                when {
                    it == lastToken -> 0
                    it in completedSet -> 1
                    else -> 2
                }
            }
        }
        orderedMedia to matchedTags
    }

    /**
     * Resolves the allowed hash set for Must (AND) and May (OR) tag filter buckets.
     * Returns `null` when both buckets are empty (no filter active).
     */
    suspend fun resolveTagFilterHashes(
        mustTags: Set<String>,
        mayTags: Set<String>
    ): Set<String>? = withContext(Dispatchers.IO) {
        val cleanMust = mustTags.mapNotNull { TagNormalizer.normalize(it) }
            .distinct()
            .take(TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET)
        val cleanMay = mayTags.mapNotNull { TagNormalizer.normalize(it) }
            .distinct()
            .take(TagNormalizer.MAX_FILTER_TAGS_PER_BUCKET)
        if (cleanMust.isEmpty() && cleanMay.isEmpty()) return@withContext null

        val mustHashes = if (cleanMust.isNotEmpty()) {
            tagDao.getHashesMatchingMustTags(cleanMust, cleanMust.size).toSet()
        } else {
            null
        }
        val mayHashes = if (cleanMay.isNotEmpty()) {
            tagDao.getHashesMatchingMayTags(cleanMay).toSet()
        } else {
            null
        }
        when {
            mustHashes != null && mayHashes != null -> mustHashes intersect mayHashes
            mustHashes != null -> mustHashes
            else -> mayHashes
        }
    }

    suspend fun getPublicMediaByHashesOrdered(hashes: Collection<String>): List<MediaFileEntity> =
        withContext(Dispatchers.IO) {
            if (hashes.isEmpty()) return@withContext emptyList()
            fetchPublicMediaByHashesChunked(hashes)
                .sortedWith(compareByDescending<MediaFileEntity> { it.dateModified }.thenBy { it.fileHash })
        }

    suspend fun getMatchedTagsForHashes(
        hashes: Collection<String>,
        filterTags: Set<String> = emptySet(),
        prefix: String? = null
    ): Map<String, List<String>> = withContext(Dispatchers.IO) {
        if (hashes.isEmpty()) return@withContext emptyMap()
        val normalizedPrefix = prefix?.let { TagNormalizer.normalizePrefix(it) }
        val normalizedFilter = filterTags.mapNotNull { TagNormalizer.normalize(it) }.toSet()
        fetchTagNamesChunked(hashes.toList()) { tagName ->
            when {
                !normalizedPrefix.isNullOrEmpty() && normalizedFilter.isNotEmpty() ->
                    tagName.startsWith(normalizedPrefix) || tagName in normalizedFilter
                !normalizedPrefix.isNullOrEmpty() -> tagName.startsWith(normalizedPrefix)
                normalizedFilter.isNotEmpty() -> tagName in normalizedFilter
                else -> true
            }
        }
    }

    private suspend fun fetchPublicMediaByHashesChunked(hashes: Collection<String>): List<MediaFileEntity> {
        val result = ArrayList<MediaFileEntity>(hashes.size)
        hashes.distinct().chunked(400).forEach { chunk ->
            result.addAll(dao.getPublicMediaByHashes(chunk))
        }
        return result
    }

    private suspend fun fetchTagNamesChunked(
        hashes: List<String>,
        predicate: (String) -> Boolean
    ): Map<String, List<String>> {
        val grouped = LinkedHashMap<String, MutableList<String>>()
        hashes.distinct().chunked(400).forEach { chunk ->
            tagDao.getTagNamesMatching(chunk).forEach { row ->
                if (predicate(row.tagName)) {
                    grouped.getOrPut(row.fileHash) { ArrayList(2) }.add(row.tagName)
                }
            }
        }
        return grouped
    }

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin (delegated to TrashManager)
    // =========================================================================

    suspend fun moveToTrash(fileHashes: List<String>) = trashManager.moveToTrash(fileHashes)

    suspend fun restoreFromTrash(fileHashes: List<String>) = trashManager.restoreFromTrash(fileHashes)

    suspend fun purgeExpiredTrash(retentionDays: Int = 30): Int =
        trashManager.purgeExpiredTrash(retentionDays)

    suspend fun deletePermanently(fileHashes: List<String>) = trashManager.deletePermanently(fileHashes)

    // =========================================================================
    // FR-1.5: Biometric Private Vault (delegated to VaultManager)
    // =========================================================================

    fun getOrCreateVaultDirectory(): File = vaultManager.getOrCreateVaultDirectory()

    suspend fun moveMediaToVault(fileHashes: List<String>): TrashOperationResult =
        vaultManager.moveMediaToVault(fileHashes)

    suspend fun restoreMediaFromVault(fileHashes: List<String>): TrashOperationResult =
        vaultManager.restoreMediaFromVault(fileHashes)

    /**
     * Lazily removes stale Room DB rows ONLY after verifying the underlying file is genuinely
     * gone from disk (or removed from MediaStore when all-files access isn't granted).
     * Never deletes files on disk, and never touches Private Vault or Trash rows.
     */
    suspend fun pruneMissingDbEntries(fileHashes: Collection<String>): List<String> =
        withContext(Dispatchers.IO) {
            if (fileHashes.isEmpty()) return@withContext emptyList()
            val storageMounted = Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED
            val hasAllFiles = SystemIntentHandler.hasAllFilesAccess()
            val confirmedMissing = ArrayList<String>(fileHashes.size)

            for (hash in fileHashes.distinct()) {
                val media = dao.getMediaByHash(hash) ?: continue
                if (media.isPrivate != 0 || media.isTrashed != 0) continue
                if (media.filePath.isBlank()) continue

                val isPrimaryStorage = media.filePath.startsWith("/storage/emulated/")
                val verifiedGone = when {
                    isPrimaryStorage && storageMounted && hasAllFiles -> {
                        !File(media.filePath).exists()
                    }
                    media.mediaStoreId != null -> {
                        !mediaStoreEntryExists(media.mediaStoreId, media.mimeType)
                    }
                    else -> false
                }
                if (verifiedGone) {
                    confirmedMissing.add(hash)
                }
            }

            if (confirmedMissing.isNotEmpty()) {
                database.withTransaction {
                    confirmedMissing.chunked(400).forEach { chunk ->
                        dao.deletePermanentlyByHashes(chunk)
                    }
                }
            }
            confirmedMissing
        }

    private fun mediaStoreEntryExists(mediaStoreId: Long, mimeType: String): Boolean {
        val uri = ContentUris.withAppendedId(
            SystemIntentHandler.mediaStoreCollectionUri(mimeType),
            mediaStoreId
        )
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(MediaStore.MediaColumns._ID),
                null,
                null,
                null
            )?.use { cursor -> cursor.moveToFirst() } ?: false
        }.getOrDefault(true) // Assume present on query error to prevent false pruning
    }
}
