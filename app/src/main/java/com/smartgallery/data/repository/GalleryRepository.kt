package com.smartgallery.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.room.withTransaction
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.core.storage.TrashOperationResult
import com.smartgallery.data.local.SmartGalleryDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.IndexStatusBitmask
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class GalleryRepository(
    private val context: Context,
    private val database: SmartGalleryDatabase,
    private val dao: GalleryDao = database.galleryDao(),
    private val trashManager: TrashManager = TrashManager(context, dao)
) {

    private companion object {
        const val DB_PAGE_SIZE = 400
    }

    private val mediaTableInvalidation: Flow<Set<String>> =
        database.invalidationTracker.createFlow("media_files", emitInitialState = true).conflate()

    private val mediaAndTagsInvalidation: Flow<Set<String>> =
        database.invalidationTracker.createFlow("media_files", "media_tags", emitInitialState = true).conflate()

    val timelineMedia: Flow<List<MediaFileEntity>> = observeChunked(mediaTableInvalidation) { limit, offset ->
        dao.getTimelineMediaPage(limit, offset)
    }

    val folders: Flow<List<FolderSummary>> = dao.observeFolders()

    val favoriteMedia: Flow<List<MediaFileEntity>> = observeChunked(mediaTableInvalidation) { limit, offset ->
        dao.getFavoriteMediaPage(limit, offset)
    }

    val trashedMedia: Flow<List<MediaFileEntity>> = observeChunked(mediaTableInvalidation) { limit, offset ->
        dao.getTrashedMediaPage(limit, offset)
    }

    val allTrashedMedia: Flow<List<MediaFileEntity>> = observeChunked(mediaTableInvalidation) { limit, offset ->
        dao.getAllTrashedMediaPage(limit, offset)
    }

    val vaultMedia: Flow<List<MediaFileEntity>> = observeChunked(mediaTableInvalidation) { limit, offset ->
        dao.getVaultMediaPage(limit, offset)
    }

    fun observeFolderMedia(folderName: String): Flow<List<MediaFileEntity>> =
        observeChunked(mediaTableInvalidation) { limit, offset ->
            dao.getFolderMediaPage(folderName, limit, offset)
        }

    fun searchPublicMedia(query: String): Flow<List<MediaFileEntity>> =
        observeChunked(mediaAndTagsInvalidation) { limit, offset ->
            dao.searchPublicMediaPage(query, limit, offset)
        }

    /**
     * Reads all rows in small 400-row CursorWindow-safe chunks inside a single read transaction,
     * triggered whenever Room invalidates the observed tables.
     */
    private fun observeChunked(
        invalidationFlow: Flow<Set<String>>,
        loadPage: suspend (limit: Int, offset: Int) -> List<MediaFileEntity>
    ): Flow<List<MediaFileEntity>> = invalidationFlow
        .map {
            database.withTransaction {
                val all = ArrayList<MediaFileEntity>(DB_PAGE_SIZE)
                var offset = 0
                while (true) {
                    val page = loadPage(DB_PAGE_SIZE, offset)
                    if (page.isEmpty()) break
                    all.addAll(page)
                    if (page.size < DB_PAGE_SIZE) break
                    offset += DB_PAGE_SIZE
                }
                all
            }
        }
        .flowOn(Dispatchers.IO)

    /**
     * Scans MediaStore Images & Videos, computes Fast xxHash64 (First 64KB + Middle 64KB + Size),
     * and upserts into Room:
     * - Existing path -> updates metadata only.
     * - Moved/renamed file (old path gone, same contentHash) -> updates path in place (0 AI re-index).
     * - True duplicate copy (original path still exists on disk) -> inserts unique row so both show up!
     */
    suspend fun scanAndSyncMediaStore(): Int = withContext(Dispatchers.IO) {
        var newFilesCount = 0
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.SIZE
        )

        val collections = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        )

        for (collectionUri in collections) {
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

                    while (cursor.moveToNext()) {
                        val filePath = cursor.getString(dataCol) ?: continue
                        val file = File(filePath)
                        if (!file.exists() || file.name.startsWith(".")) continue

                        val mediaStoreId = cursor.getLong(idCol)
                        val folderName = cursor.getString(bucketCol) ?: file.parentFile?.name ?: "Internal"
                        val mimeType = cursor.getString(mimeCol) ?: "image/jpeg"
                        val width = cursor.getInt(widthCol).coerceAtLeast(1)
                        val height = cursor.getInt(heightCol).coerceAtLeast(1)
                        val dateModified = cursor.getLong(dateCol) * 1000L
                        val fileSize = cursor.getLong(sizeCol)

                        val existingByPath = dao.getMediaByPath(filePath)
                        if (existingByPath != null) {
                            if (existingByPath.dateModified != dateModified ||
                                existingByPath.mediaStoreId != mediaStoreId ||
                                existingByPath.folderName != folderName
                            ) {
                                dao.updateMovedFileMetadataOnly(
                                    fileHash = existingByPath.fileHash,
                                    filePath = filePath,
                                    folderName = folderName,
                                    mediaStoreId = mediaStoreId,
                                    dateModified = dateModified,
                                    isPrivate = existingByPath.isPrivate
                                )
                            }
                            continue
                        }

                        val contentHash = XxHash64.computeFastFileHash(file)
                        val exifOrientation = readExifOrientationSafe(file)
                        val isMotion = !mimeType.startsWith("video/") && MotionPhotoHelper.isMotionPhoto(file)

                        val matchesByContent = dao.getMediaByContentHash(contentHash)
                        val movedOriginal = matchesByContent.firstOrNull { candidate ->
                            candidate.isPrivate == 0 &&
                                candidate.isTrashed == 0 &&
                                !File(candidate.filePath).exists()
                        }

                        if (movedOriginal != null) {
                            // Moved or renamed file -> update path in place, keeping AI index & tags!
                            dao.updateMovedFileMetadataOnly(
                                fileHash = movedOriginal.fileHash,
                                filePath = filePath,
                                folderName = folderName,
                                mediaStoreId = mediaStoreId,
                                dateModified = dateModified,
                                isPrivate = movedOriginal.isPrivate
                            )
                        } else {
                            // New file or genuine duplicate copy whose original still exists on disk
                            val rowKey = if (matchesByContent.any { it.fileHash == contentHash }) {
                                deriveCopyRowKey(contentHash, filePath)
                            } else {
                                contentHash
                            }
                            val entity = MediaFileEntity(
                                fileHash = rowKey,
                                contentHash = contentHash,
                                mediaStoreId = mediaStoreId,
                                filePath = filePath,
                                folderName = folderName,
                                mimeType = mimeType,
                                width = width,
                                height = height,
                                exifOrientation = exifOrientation,
                                dateModified = dateModified,
                                isPrivate = 0,
                                isTrashed = 0,
                                fileSize = fileSize,
                                isMotionPhoto = if (isMotion) 1 else 0
                            )
                            if (dao.insertMediaIgnore(entity) != -1L) {
                                newFilesCount++
                            }
                        }
                    }
                }
            }
        }
        newFilesCount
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

    suspend fun moveFileToFolder(fileHash: String, targetFolderName: String): Boolean =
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
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(srcFile.absolutePath, destFile.absolutePath),
                        null,
                        null
                    )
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

    suspend fun moveFilesToFolderBatch(fileHashes: List<String>, targetFolderName: String): Int =
        withContext(Dispatchers.IO) {
            var movedCount = 0
            for (hash in fileHashes) {
                if (moveFileToFolder(hash, targetFolderName)) {
                    movedCount++
                }
            }
            movedCount
        }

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
        targetFolderName: String? = null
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
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(destFile.absolutePath),
                    arrayOf(media.mimeType),
                    null
                )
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
