package com.smartgallery.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.room.withTransaction
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.core.storage.TrashOperationResult
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.dao.ExistingMediaScanRow
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.IndexStatusBitmask
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class GalleryRepository(
    private val context: Context,
    private val database: SmartGalleryDatabase,
    private val dao: GalleryDao = database.galleryDao(),
    private val trashManager: TrashManager = TrashManager(context, dao),
    private val appPreferences: AppPreferences? = null
) {

    private companion object {
        const val DB_PAGE_SIZE = 400
        const val SNAPSHOT_PAGE_SIZE = 1000
        const val FIRST_SCAN_BATCH_SIZE = 100
        const val SCAN_BATCH_SIZE = 400
        const val SCAN_FLOW_THROTTLE_MS = 1000L
        const val HASH_SCRATCH_BUFFER_BYTES = 128 * 1024 + Long.SIZE_BYTES
        const val MOTION_SCRATCH_BYTES = 64 * 1024
        const val MAX_CACHED_SEARCH_QUERIES = 5
        const val MAX_CACHED_SEARCH_ROWS = 1000
        val SEARCH_INITIAL_EMIT = Any()
    }

    private data class CachedSearchEntry(
        val mutationVersion: Long,
        val rows: List<MediaFileEntity>
    )

    private data class ScannedCursorEntry(
        val mediaStoreId: Long,
        val filePath: String,
        val folderName: String,
        val mimeType: String,
        val width: Int,
        val height: Int,
        val dateModified: Long,
        val fileSize: Long,
        val cursorOrientationDeg: Int?
    )

    private data class PendingMetadataUpdate(
        val fileHash: String,
        val filePath: String,
        val folderName: String,
        val mediaStoreId: Long,
        val dateModified: Long,
        val isPrivate: Int
    )

    private data class ProcessedNewFile(
        val entry: ScannedCursorEntry,
        val contentHash: String,
        val exifOrientation: Int,
        val isMotionPhoto: Boolean
    )

    private val repositoryScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()
    private val isScanActive = MutableStateFlow(false)
    private val scanCompletedSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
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
            scanCompletedSignal
        ).conflate()

    private val mediaAndTagsMutations: Flow<Any> =
        merge(
            database.invalidationTracker.createFlow("media_files", "media_tags", emitInitialState = false),
            scanCompletedSignal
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
                    if (isScanActive.value && lastReadAtMs > 0L && trigger !is Unit) {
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
                if (isScanActive.value && lastReadAtMs > 0L && trigger !is Unit) {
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

    /**
     * Scans MediaStore Images & Videos using a multi-core worker pool (sparing 2 cores for UI):
     * - Preloads existing DB rows once into HashMaps (zero per-row lookups).
     * - Skips unchanged existing paths immediately without extra FUSE/disk I/O.
     * - Computes xxHash64 + first-64KB XMP Motion Photo check in a single RandomAccessFile open
     *   with reusable per-worker scratch buffers.
     * - Uses MediaStore cursor orientation on API 29+ and skips ExifInterface for videos/PNG/GIF/BMP.
     * - Commits inserts & metadata updates in large Room transactions (100 first, then 400).
     */
    suspend fun scanAndSyncMediaStore(): Int = withContext(Dispatchers.IO) {
        if (!scanMutex.tryLock()) return@withContext 0
        isScanActive.value = true
        try {
            val (existingByPath, existingByContentHash) = loadExistingSnapshot()
            val cursorEntries = queryMediaStoreEntries()
            if (cursorEntries.isEmpty()) return@withContext 0

            val pendingUpdates = ArrayList<PendingMetadataUpdate>(64)
            val newCandidates = ArrayList<ScannedCursorEntry>(cursorEntries.size)

            for (entry in cursorEntries) {
                val existing = existingByPath[entry.filePath]
                if (existing != null) {
                    if (existing.dateModified != entry.dateModified ||
                        existing.mediaStoreId != entry.mediaStoreId ||
                        existing.folderName != entry.folderName
                    ) {
                        pendingUpdates.add(
                            PendingMetadataUpdate(
                                fileHash = existing.fileHash,
                                filePath = entry.filePath,
                                folderName = entry.folderName,
                                mediaStoreId = entry.mediaStoreId,
                                dateModified = entry.dateModified,
                                isPrivate = existing.isPrivate
                            )
                        )
                    }
                } else {
                    newCandidates.add(entry)
                }
            }

            // Flush metadata updates for already-indexed files right away in one transaction
            if (pendingUpdates.isNotEmpty()) {
                database.withTransaction {
                    for (update in pendingUpdates) {
                        dao.updateMovedFileMetadataOnly(
                            fileHash = update.fileHash,
                            filePath = update.filePath,
                            folderName = update.folderName,
                            mediaStoreId = update.mediaStoreId,
                            dateModified = update.dateModified,
                            isPrivate = update.isPrivate
                        )
                    }
                }
                pendingUpdates.clear()
            }

            if (newCandidates.isEmpty()) {
                backfillMotionPhotosIfNeeded(existingByPath.values)
                return@withContext 0
            }

            val cpuCores = Runtime.getRuntime().availableProcessors()
            val workerCount = (cpuCores - 2).coerceIn(2, 6).coerceAtMost(newCandidates.size)
            val nextIndex = AtomicInteger(0)
            val resultsChannel = Channel<ProcessedNewFile>(capacity = 512)
            var newFilesCount = 0

            coroutineScope {
                val producerJobs = List(workerCount) {
                    launch(Dispatchers.IO) {
                        val scratchBuffer = ByteArray(HASH_SCRATCH_BUFFER_BYTES)
                        val motionScratch = ByteArray(MOTION_SCRATCH_BYTES)
                        while (true) {
                            val idx = nextIndex.getAndIncrement()
                            if (idx >= newCandidates.size) break
                            val entry = newCandidates[idx]
                            val processed = inspectCandidateFile(entry, scratchBuffer, motionScratch) ?: continue
                            resultsChannel.send(processed)
                        }
                    }
                }

                // Close results channel once all worker coroutines finish
                launch {
                    producerJobs.forEach { it.join() }
                    resultsChannel.close()
                }

                // Single collector owns HashMap mutations & batched Room transactions (lock-free!)
                val pendingInserts = ArrayList<MediaFileEntity>(SCAN_BATCH_SIZE)
                var hasFlushedOnce = false

                suspend fun flushBatch() {
                    if (pendingInserts.isEmpty() && pendingUpdates.isEmpty()) return
                    database.withTransaction {
                        for (update in pendingUpdates) {
                            dao.updateMovedFileMetadataOnly(
                                fileHash = update.fileHash,
                                filePath = update.filePath,
                                folderName = update.folderName,
                                mediaStoreId = update.mediaStoreId,
                                dateModified = update.dateModified,
                                isPrivate = update.isPrivate
                            )
                        }
                        if (pendingInserts.isNotEmpty()) {
                            val rowIds = dao.insertMediaBatchIgnore(pendingInserts)
                            for (rowId in rowIds) {
                                if (rowId != -1L) newFilesCount++
                            }
                        }
                    }
                    pendingUpdates.clear()
                    pendingInserts.clear()
                    hasFlushedOnce = true
                }

                for (item in resultsChannel) {
                    val entry = item.entry
                    val matchesByContent = existingByContentHash[item.contentHash]
                    val movedOriginalIdx = matchesByContent?.indexOfFirst { candidate ->
                        candidate.isPrivate == 0 &&
                            candidate.isTrashed == 0 &&
                            !File(candidate.filePath).exists()
                    } ?: -1
                    val movedOriginal = if (movedOriginalIdx >= 0) matchesByContent?.get(movedOriginalIdx) else null

                    if (movedOriginal != null) {
                        // Moved or renamed file -> update path in place, keeping AI index & tags!
                        pendingUpdates.add(
                            PendingMetadataUpdate(
                                fileHash = movedOriginal.fileHash,
                                filePath = entry.filePath,
                                folderName = entry.folderName,
                                mediaStoreId = entry.mediaStoreId,
                                dateModified = entry.dateModified,
                                isPrivate = movedOriginal.isPrivate
                            )
                        )
                        val updatedRow = movedOriginal.copy(
                            filePath = entry.filePath,
                            folderName = entry.folderName,
                            mediaStoreId = entry.mediaStoreId,
                            dateModified = entry.dateModified
                        )
                        matchesByContent!![movedOriginalIdx] = updatedRow
                        existingByPath[entry.filePath] = updatedRow
                    } else {
                        val hasExactContentKey = matchesByContent?.any { it.fileHash == item.contentHash } == true
                        val rowKey = if (hasExactContentKey) {
                            deriveCopyRowKey(item.contentHash, entry.filePath)
                        } else {
                            item.contentHash
                        }
                        val entity = MediaFileEntity(
                            fileHash = rowKey,
                            contentHash = item.contentHash,
                            mediaStoreId = entry.mediaStoreId,
                            filePath = entry.filePath,
                            folderName = entry.folderName,
                            mimeType = entry.mimeType,
                            width = entry.width,
                            height = entry.height,
                            exifOrientation = item.exifOrientation,
                            dateModified = entry.dateModified,
                            isPrivate = 0,
                            isTrashed = 0,
                            fileSize = entry.fileSize,
                            isMotionPhoto = if (item.isMotionPhoto) 1 else 0
                        )
                        pendingInserts.add(entity)
                        val snapshotRow = ExistingMediaScanRow(
                            fileHash = rowKey,
                            contentHash = item.contentHash,
                            filePath = entry.filePath,
                            folderName = entry.folderName,
                            mimeType = entry.mimeType,
                            mediaStoreId = entry.mediaStoreId,
                            dateModified = entry.dateModified,
                            fileSize = entry.fileSize,
                            isPrivate = 0,
                            isTrashed = 0,
                            isMotionPhoto = if (item.isMotionPhoto) 1 else 0
                        )
                        existingByPath[entry.filePath] = snapshotRow
                        existingByContentHash.getOrPut(item.contentHash) { ArrayList(2) }.add(snapshotRow)
                    }

                    val targetBatch = if (hasFlushedOnce) SCAN_BATCH_SIZE else FIRST_SCAN_BATCH_SIZE
                    if (pendingInserts.size + pendingUpdates.size >= targetBatch) {
                        flushBatch()
                    }
                }

                flushBatch()
            }

            backfillMotionPhotosIfNeeded(existingByPath.values)
            newFilesCount
        } finally {
            isScanActive.value = false
            scanCompletedSignal.tryEmit(Unit)
            scanMutex.unlock()
        }
    }

    /**
     * One-time upgrade backfill (v0.1.1): re-checks already-indexed JPEG/HEIC rows that were
     * marked `is_motion_photo = 0` by the v0.1.0 header-only check, using the fast O(1) detector.
     * Skipped completely on subsequent launches once completed.
     */
    private suspend fun backfillMotionPhotosIfNeeded(existingRows: Collection<ExistingMediaScanRow>) {
        val prefs = appPreferences ?: return
        if (prefs.isMotionPhotoBackfillV1Done()) return

        val candidates = existingRows.filter { row ->
            row.isPrivate == 0 &&
                row.isTrashed == 0 &&
                row.isMotionPhoto == 0 &&
                isMotionPhotoCandidate(row.mimeType, row.filePath)
        }
        if (candidates.isEmpty()) {
            prefs.setMotionPhotoBackfillV1Done()
            return
        }

        val cpuCores = Runtime.getRuntime().availableProcessors()
        val workerCount = (cpuCores - 2).coerceIn(2, 6).coerceAtMost(candidates.size)
        val nextIndex = AtomicInteger(0)
        val foundHashes = Channel<String>(capacity = 256)

        coroutineScope {
            val workers = List(workerCount) {
                launch(Dispatchers.IO) {
                    val headerScratch = ByteArray(MOTION_SCRATCH_BYTES)
                    val extraScratch = ByteArray(MOTION_SCRATCH_BYTES)
                    while (true) {
                        val idx = nextIndex.getAndIncrement()
                        if (idx >= candidates.size) break
                        val row = candidates[idx]
                        val isHeic = isHeicOrHeifMedia(row.mimeType, row.filePath)
                        if (MotionPhotoHelper.isMotionPhotoFast(File(row.filePath), isHeic, headerScratch, extraScratch)) {
                            foundHashes.send(row.fileHash)
                        }
                    }
                }
            }
            launch {
                workers.forEach { it.join() }
                foundHashes.close()
            }

            val batch = ArrayList<String>(SCAN_BATCH_SIZE)
            for (hash in foundHashes) {
                batch.add(hash)
                if (batch.size >= SCAN_BATCH_SIZE) {
                    dao.markMotionPhotosBatch(batch)
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) {
                dao.markMotionPhotosBatch(batch)
            }
        }
        prefs.setMotionPhotoBackfillV1Done()
    }

    private suspend fun loadExistingSnapshot(): Pair<HashMap<String, ExistingMediaScanRow>, HashMap<String, MutableList<ExistingMediaScanRow>>> {
        val byPath = HashMap<String, ExistingMediaScanRow>(1024)
        val byContentHash = HashMap<String, MutableList<ExistingMediaScanRow>>(1024)
        database.withTransaction {
            var page = dao.getScanSnapshotFirstPage(SNAPSHOT_PAGE_SIZE)
            while (page.isNotEmpty()) {
                for (row in page) {
                    byPath[row.filePath] = row
                    val canonicalHash = row.contentHash.ifEmpty { row.fileHash }
                    byContentHash.getOrPut(canonicalHash) { ArrayList(1) }.add(row)
                }
                if (page.size < SNAPSHOT_PAGE_SIZE) break
                page = dao.getScanSnapshotAfter(page.last().fileHash, SNAPSHOT_PAGE_SIZE)
            }
        }
        return byPath to byContentHash
    }

    private fun queryMediaStoreEntries(): List<ScannedCursorEntry> {
        val results = ArrayList<ScannedCursorEntry>(2048)
        val hasCommonOrientationCol = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI to true,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI to false
        )

        for ((collectionUri, isImageCollection) in collections) {
            val includeOrientation = hasCommonOrientationCol || isImageCollection
            val projection = buildList {
                add(MediaStore.MediaColumns._ID)
                add(MediaStore.MediaColumns.DATA)
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.MIME_TYPE)
                add(MediaStore.MediaColumns.WIDTH)
                add(MediaStore.MediaColumns.HEIGHT)
                add(MediaStore.MediaColumns.DATE_MODIFIED)
                add(MediaStore.MediaColumns.SIZE)
                if (includeOrientation) {
                    add(MediaStore.MediaColumns.ORIENTATION)
                }
            }.toTypedArray()

            runCatching {
                context.contentResolver.query(
                    collectionUri,
                    projection,
                    null,
                    null,
                    "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                    val dataCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
                    val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
                    val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
                    val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                    val orientationCol = if (includeOrientation) {
                        cursor.getColumnIndex(MediaStore.MediaColumns.ORIENTATION)
                    } else {
                        -1
                    }

                    while (cursor.moveToNext()) {
                        val filePath = cursor.getString(dataCol) ?: continue
                        val fileName = filePath.substringAfterLast('/')
                        if (fileName.isEmpty() || fileName.startsWith(".")) continue

                        val parentName = filePath.substringBeforeLast('/', "").substringAfterLast('/')
                        val folderName = cursor.getString(bucketCol)
                            ?.takeIf { it.isNotEmpty() }
                            ?: parentName.ifEmpty { "Internal" }
                        val defaultMime = if (isImageCollection) "image/jpeg" else "video/mp4"
                        val orientationDeg = if (orientationCol >= 0 && !cursor.isNull(orientationCol)) {
                            cursor.getInt(orientationCol)
                        } else {
                            null
                        }

                        results.add(
                            ScannedCursorEntry(
                                mediaStoreId = cursor.getLong(idCol),
                                filePath = filePath,
                                folderName = folderName,
                                mimeType = cursor.getString(mimeCol) ?: defaultMime,
                                width = cursor.getInt(widthCol).coerceAtLeast(1),
                                height = cursor.getInt(heightCol).coerceAtLeast(1),
                                dateModified = cursor.getLong(dateCol) * 1000L,
                                fileSize = cursor.getLong(sizeCol),
                                cursorOrientationDeg = orientationDeg
                            )
                        )
                    }
                }
            }
        }
        return results
    }

    private fun inspectCandidateFile(
        entry: ScannedCursorEntry,
        scratchBuffer: ByteArray,
        motionScratch: ByteArray
    ): ProcessedNewFile? {
        val file = File(entry.filePath)
        if (!file.exists()) return null

        val mimeLower = entry.mimeType.lowercase(Locale.US)
        val shouldCheckMotionPhoto = isMotionPhotoCandidate(mimeLower, entry.filePath)
        val isHeic = isHeicOrHeifMedia(mimeLower, entry.filePath)

        var isMotion = false
        val contentHash = XxHash64.computeFastFileHashWithHeader(
            file = file,
            scratchBuffer = scratchBuffer,
            onOpenRaf = if (shouldCheckMotionPhoto) {
                { raf, actualFileLength, header, len ->
                    isMotion = MotionPhotoHelper.isMotionPhotoFast(
                        raf = raf,
                        fileLength = actualFileLength,
                        headerBytes = header,
                        headerLength = len,
                        isHeicOrHeif = isHeic,
                        extraScratch = motionScratch
                    )
                }
            } else {
                null
            }
        )

        val exifOrientation = when {
            entry.cursorOrientationDeg != null -> degreesToExifOrientation(entry.cursorOrientationDeg)
            shouldReadExifFallback(mimeLower) -> readExifOrientationSafe(file)
            else -> ExifInterface.ORIENTATION_NORMAL
        }

        return ProcessedNewFile(
            entry = entry,
            contentHash = contentHash,
            exifOrientation = exifOrientation,
            isMotionPhoto = isMotion
        )
    }

    private fun isMotionPhotoCandidate(mimeType: String, filePath: String): Boolean {
        val mimeLower = mimeType.lowercase(Locale.US)
        if (mimeLower.startsWith("video/")) return false
        if (mimeLower == "image/jpeg" ||
            mimeLower == "image/jpg" ||
            mimeLower == "image/heic" ||
            mimeLower == "image/heif"
        ) {
            return true
        }
        if (mimeLower.isBlank() || mimeLower == "application/octet-stream") {
            val ext = filePath.substringAfterLast('.', "").lowercase(Locale.US)
            return ext == "jpg" || ext == "jpeg" || ext == "heic" || ext == "heif"
        }
        return false
    }

    private fun isHeicOrHeifMedia(mimeType: String, filePath: String): Boolean {
        val mimeLower = mimeType.lowercase(Locale.US)
        if (mimeLower == "image/heic" || mimeLower == "image/heif") return true
        val ext = filePath.substringAfterLast('.', "").lowercase(Locale.US)
        return ext == "heic" || ext == "heif"
    }

    private fun degreesToExifOrientation(degrees: Int): Int = when (((degrees % 360) + 360) % 360) {
        90 -> ExifInterface.ORIENTATION_ROTATE_90
        180 -> ExifInterface.ORIENTATION_ROTATE_180
        270 -> ExifInterface.ORIENTATION_ROTATE_270
        else -> ExifInterface.ORIENTATION_NORMAL
    }

    private fun shouldReadExifFallback(mimeLower: String): Boolean {
        return mimeLower == "image/jpeg" ||
            mimeLower == "image/jpg" ||
            mimeLower == "image/heic" ||
            mimeLower == "image/heif" ||
            mimeLower == "image/webp" ||
            mimeLower == "image/avif"
    }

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
                val moved = runCatching {
                    srcFile.renameTo(destFile) || run {
                        srcFile.copyTo(destFile, overwrite = true)
                        val deleted = srcFile.delete()
                        if (!deleted) destFile.delete()
                        deleted
                    }
                }.getOrDefault(false)
                if (!moved) return@withContext false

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
        withContext(Dispatchers.IO) {
            val media = dao.getMediaByHash(fileHash) ?: return@withContext null
            val file = File(media.filePath)
            val tags = dao.getTagsForFile(fileHash)
            val faces = dao.getFacesForFile(fileHash)

            var cameraMakeModel = ""
            var lensInfo = ""
            var exposureInfo = ""
            val colorSpace = when {
                media.mimeType.contains("heic", ignoreCase = true) ||
                    media.mimeType.contains("avif", ignoreCase = true) -> "Display P3 / HDR"
                media.mimeType.startsWith("video/", ignoreCase = true) -> "Video"
                else -> "sRGB"
            }

            if (file.exists()) {
                runCatching {
                    val exif = ExifInterface(file)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty().trim()
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty().trim()
                    if (make.isNotEmpty() || model.isNotEmpty()) {
                        cameraMakeModel = "$make $model".trim()
                    }
                    val focal = exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)
                    val fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER)
                    if (!focal.isNullOrEmpty() || !fNumber.isNullOrEmpty()) {
                        lensInfo = listOfNotNull(
                            focal?.let { "${it}mm" },
                            fNumber?.let { "f/$it" }
                        ).joinToString(" ")
                    }
                    val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    if (!exposure.isNullOrEmpty() || !iso.isNullOrEmpty()) {
                        exposureInfo = listOfNotNull(
                            exposure?.let { "${it}s" },
                            iso?.let { "ISO $it" }
                        ).joinToString(" • ")
                    }
                }
            }

            val orientationLabel = when (media.exifOrientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> "Rotated 90°"
                ExifInterface.ORIENTATION_ROTATE_180 -> "Rotated 180°"
                ExifInterface.ORIENTATION_ROTATE_270 -> "Rotated 270°"
                else -> "Normal"
            }

            val stages = buildList {
                if ((media.indexStatus and IndexStatusBitmask.CLIP_EMBEDDED) != 0) add("Visual search")
                if ((media.indexStatus and IndexStatusBitmask.WD14_TAGGED) != 0) add("Tags")
                if ((media.indexStatus and IndexStatusBitmask.FACE_DETECTED) != 0) add("Face detection")
                if ((media.indexStatus and IndexStatusBitmask.FACE_EMBEDDED) != 0) {
                    add(if (media.is2dIllustration == 1) "Illustration identity" else "Face identity")
                }
            }

            ExifMetadata(
                fileHash = media.contentHash.ifEmpty { media.fileHash },
                fileName = file.name,
                filePath = media.filePath,
                folderName = media.folderName,
                mimeType = media.mimeType,
                resolution = "${media.width} × ${media.height} (${String.format(Locale.US, "%.1f", (media.width * media.height) / 1_000_000f)} MP)",
                fileSizeFormatted = formatFileSize(media.fileSize),
                exifOrientationLabel = orientationLabel,
                cameraMakeModel = cameraMakeModel,
                lensAndFocalLength = lensInfo,
                exposureDetails = exposureInfo,
                colorSpace = colorSpace,
                isMotionPhoto = media.isMotionPhoto == 1,
                is10BitHeicOrAvif = media.mimeType.contains("heic", ignoreCase = true) ||
                    media.mimeType.contains("avif", ignoreCase = true),
                indexBitmaskSummary = if (stages.isEmpty()) "Not indexed yet" else stages.joinToString(" • "),
                tags = tags,
                faceCount = faces.size
            )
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
    // FR-1.5: Biometric Private Vault (.nomedia Isolation)
    // =========================================================================

    @Suppress("DEPRECATION")
    fun getOrCreateVaultDirectory(): File {
        val baseDir = context.externalMediaDirs.firstOrNull() ?: context.filesDir
        val vaultDir = File(baseDir, "vault/.nomedia")
        if (!vaultDir.exists()) {
            vaultDir.mkdirs()
        }
        val noMediaSentinel = File(vaultDir, ".nomedia")
        if (!noMediaSentinel.exists()) {
            runCatching { noMediaSentinel.createNewFile() }
        }
        return vaultDir
    }

    suspend fun moveMediaToVault(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            if (!SystemIntentHandler.hasAllFilesAccess()) {
                return@withContext TrashOperationResult.PermissionRequired
            }
            val vaultDir = getOrCreateVaultDirectory()
            var affected = 0
            var permissionDenied = false

            for (hash in fileHashes) {
                val media = dao.getMediaByHash(hash) ?: continue
                if (media.isPrivate == 1) continue

                val srcFile = File(media.filePath)
                val ext = srcFile.extension.ifEmpty { "bin" }
                val vaultFileName = "$hash.$ext"
                val targetVaultFile = File(vaultDir, vaultFileName)

                val finalVaultPath = if (srcFile.exists()) {
                    val moved = runCatching {
                        srcFile.renameTo(targetVaultFile) || run {
                            srcFile.copyTo(targetVaultFile, overwrite = true)
                            val deleted = srcFile.delete()
                            if (!deleted) targetVaultFile.delete()
                            deleted
                        }
                    }.getOrDefault(false)
                    if (!moved) {
                        permissionDenied = true
                        continue
                    }
                    targetVaultFile.absolutePath
                } else {
                    File(vaultDir, vaultFileName).absolutePath
                }

                var removed = false
                media.mediaStoreId?.let { id ->
                    runCatching {
                        val uri = ContentUris.withAppendedId(
                            SystemIntentHandler.mediaStoreCollectionUri(media.mimeType),
                            id
                        )
                        removed = context.contentResolver.delete(uri, null, null) > 0
                    }
                }
                if (!removed && !srcFile.exists()) {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(srcFile.absolutePath),
                        null,
                        null
                    )
                }

                dao.markMovedToVault(fileHash = hash, vaultFilePath = finalVaultPath)
                affected++
            }

            when {
                affected > 0 -> TrashOperationResult.Success(affected)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Failed("Couldn't move item to Vault.")
            }
        }

    suspend fun restoreMediaFromVault(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            if (!SystemIntentHandler.hasAllFilesAccess()) {
                return@withContext TrashOperationResult.PermissionRequired
            }
            var affected = 0
            var permissionDenied = false

            for (hash in fileHashes) {
                val media = dao.getMediaByHash(hash) ?: continue
                if (media.isPrivate == 0) continue

                val vaultFile = File(media.filePath)
                val restoredPath = media.originalFolderPath
                    ?: "/storage/emulated/0/DCIM/Camera/${vaultFile.name}"
                val restoredFile = File(restoredPath)

                if (vaultFile.exists()) {
                    restoredFile.parentFile?.mkdirs()
                    val restored = runCatching {
                        vaultFile.renameTo(restoredFile) || run {
                            vaultFile.copyTo(restoredFile, overwrite = true)
                            val deleted = vaultFile.delete()
                            if (!deleted) restoredFile.delete()
                            deleted
                        }
                    }.getOrDefault(false)

                    if (!restored) {
                        permissionDenied = true
                        continue
                    }

                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(restoredFile.absolutePath),
                        arrayOf(media.mimeType),
                        null
                    )
                }

                val restoredFolder = restoredFile.parentFile?.name ?: "Camera"
                dao.markRestoredFromVault(
                    fileHash = hash,
                    restoredFilePath = restoredPath,
                    restoredFolderName = restoredFolder,
                    newMediaStoreId = null
                )
                affected++
            }

            when {
                affected > 0 -> TrashOperationResult.Success(affected)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Failed("Couldn't restore item from Vault.")
            }
        }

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

    private fun deriveCopyRowKey(contentHash: String, filePath: String): String {
        return XxHash64.formatHex(XxHash64.hashBytes("$contentHash:$filePath".encodeToByteArray()))
    }

    private fun readExifOrientationSafe(file: File): Int {
        return runCatching {
            ExifInterface(file).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        }
    }
}
