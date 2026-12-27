package com.smartgallery.data.repository

import android.content.Context
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.room.withTransaction
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.settings.AppPreferences
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.dao.ExistingMediaScanRow
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Derives a unique path-salted primary key for duplicate copies so they do not collide with the
 * original file's canonical [MediaFileEntity.contentHash].
 */
internal fun deriveCopyRowKey(contentHash: String, filePath: String): String {
    return XxHash64.formatHex(XxHash64.hashBytes("$contentHash:$filePath".encodeToByteArray()))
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
class MediaStoreSyncEngine(
    private val context: Context,
    private val database: SmartGalleryDatabase,
    private val dao: GalleryDao,
    private val appPreferences: AppPreferences? = null,
    private val onNewImagesInserted: ((List<String>) -> Unit)? = null
) {

    private companion object {
        const val SNAPSHOT_PAGE_SIZE = 1000
        const val FIRST_SCAN_BATCH_SIZE = 100
        const val SCAN_BATCH_SIZE = 400
        const val HASH_SCRATCH_BUFFER_BYTES = 128 * 1024 + Long.SIZE_BYTES
        const val MOTION_SCRATCH_BYTES = 64 * 1024
    }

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

    private val scanMutex = Mutex()
    private val _isScanActive = MutableStateFlow(false)
    val isScanActive: StateFlow<Boolean> = _isScanActive.asStateFlow()

    private val _scanCompletedSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val scanCompletedSignal: SharedFlow<Unit> = _scanCompletedSignal.asSharedFlow()

    suspend fun scanAndSyncMediaStore(): Int = withContext(Dispatchers.IO) {
        if (!scanMutex.tryLock()) return@withContext 0
        _isScanActive.value = true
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

            val ignoredFolders = appPreferences?.settings?.first()?.ignoredFolders.orEmpty()
            val cpuCores = Runtime.getRuntime().availableProcessors()
            val workerCount = (cpuCores - 2).coerceIn(2, 6).coerceAtMost(newCandidates.size)
            val nextIndex = AtomicInteger(0)
            val resultsChannel = Channel<ProcessedNewFile>(capacity = 512)
            var newFilesCount = 0
            val newImageHashes = ArrayList<String>()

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
                            for (i in rowIds.indices) {
                                if (rowIds[i] != -1L) {
                                    newFilesCount++
                                    val inserted = pendingInserts[i]
                                    if (inserted.mimeType.startsWith("image/", ignoreCase = true) &&
                                        inserted.folderName !in ignoredFolders
                                    ) {
                                        newImageHashes.add(inserted.fileHash)
                                    }
                                }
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

            if (newImageHashes.isNotEmpty()) {
                runCatching { onNewImagesInserted?.invoke(newImageHashes) }
            }
            backfillMotionPhotosIfNeeded(existingByPath.values)
            newFilesCount
        } finally {
            _isScanActive.value = false
            _scanCompletedSignal.tryEmit(Unit)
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

    private fun readExifOrientationSafe(file: File): Int {
        return runCatching {
            ExifInterface(file).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }
}
