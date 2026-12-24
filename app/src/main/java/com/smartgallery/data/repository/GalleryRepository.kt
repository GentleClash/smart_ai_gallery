package com.smartgallery.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.core.media.MotionPhotoHelper
import com.smartgallery.core.storage.TrashManager
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.IndexStatusBitmask
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class GalleryRepository(
    private val context: Context,
    private val dao: GalleryDao,
    private val trashManager: TrashManager = TrashManager(context, dao)
) {

    val timelineMedia: Flow<List<MediaFileEntity>> = dao.observeTimelineMedia()
    val folders: Flow<List<FolderSummary>> = dao.observeFolders()
    val favoriteMedia: Flow<List<MediaFileEntity>> = dao.observeFavoriteMedia()
    val trashedMedia: Flow<List<MediaFileEntity>> = dao.observeTrashedMedia()
    val allTrashedMedia: Flow<List<MediaFileEntity>> = dao.observeAllTrashedMedia()
    val vaultMedia: Flow<List<MediaFileEntity>> = dao.observeVaultMedia()

    fun observeFolderMedia(folderName: String): Flow<List<MediaFileEntity>> =
        dao.observeFolderMedia(folderName)

    fun observeMediaByDomain(is2dIllustration: Int): Flow<List<MediaFileEntity>> =
        dao.observeMediaByDomain(is2dIllustration)

    fun searchPublicMedia(query: String): Flow<List<MediaFileEntity>> =
        dao.searchPublicMedia(query)

    /**
     * Scans MediaStore Images & Videos, computes Fast xxHash64 (First 64KB + Middle 64KB + Size),
     * and upserts into Room while preserving any existing AI embeddings/clusters (Section 3.1).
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

                        val fastHash = XxHash64.computeFastFileHash(file)
                        val exifOrientation = readExifOrientationSafe(file)
                        val isMotion = !mimeType.startsWith("video/") && MotionPhotoHelper.isMotionPhoto(file)

                        val entity = MediaFileEntity(
                            fileHash = fastHash,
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

                        if (dao.upsertMediaPreservingAiIndex(entity)) {
                            newFilesCount++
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

    suspend fun moveFileToFolder(fileHash: String, targetFolderName: String): Boolean =
        withContext(Dispatchers.IO) {
            val media = dao.getMediaByHash(fileHash) ?: return@withContext false
            val srcFile = File(media.filePath)
            val destPath = if (srcFile.exists()) {
                val parentRoot = srcFile.parentFile?.parentFile
                    ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val targetDir = File(parentRoot, targetFolderName).apply { mkdirs() }
                val destFile = File(targetDir, srcFile.name)
                val moved = srcFile.renameTo(destFile) || runCatching {
                    srcFile.copyTo(destFile, overwrite = true)
                    srcFile.delete()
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

            // Hash remains identical; update file_path & folder_name without re-indexing!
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

            // Same xxHash64 -> Zero AI re-index required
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
        val newFileName = "${baseName}_copy_${copyTimestamp % 10000}.$ext"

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
            // Compute the canonical xxHash64 of the copied file for hash-persistent identity
            destFile.absolutePath to XxHash64.computeFastFileHash(destFile)
        } else {
            val virtualPath = "/storage/emulated/0/Pictures/$folder/$newFileName"
            val sampleHash = XxHash64.formatHex(
                XxHash64.hashBytes("$fileHash:$virtualPath:$copyTimestamp".encodeToByteArray())
            )
            virtualPath to sampleHash
        }

        val duplicateEntity = media.copy(
            fileHash = contentHash,
            mediaStoreId = null,
            filePath = newPath,
            folderName = folder,
            dateModified = copyTimestamp
        )
        val inserted = dao.insertMediaIgnore(duplicateEntity)
        if (inserted != -1L) {
            val existingTags = dao.getTagsForFile(fileHash)
            if (existingTags.isNotEmpty()) {
                dao.insertTags(existingTags.map { it.copy(fileHash = contentHash) })
            }
        }
        contentHash
    }

    /**
     * FR-1.3 & Section 7.3: Non-destructive EXIF Inspector.
     * Reads EXIF headers and Motion Photo markers without rewriting file bytes.
     */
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
                fileHash = media.fileHash,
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
    // FR-1.5: Biometric Private Vault (.nomedia Isolation, Zero Re-Indexing)
    // =========================================================================

    /**
     * Resolves `/storage/emulated/0/Android/media/<pkg>/vault/.nomedia/`
     * and guarantees the `.nomedia` sentinel file exists so system & OEM media indexers
     * ignore vaulted files.
     */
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

    /**
     * Relocates files to `/storage/emulated/0/Android/media/<pkg>/vault/.nomedia/<file_hash>.<ext>`,
     * deletes the public MediaStore row so system & OEM indexers cannot index them, and flips
     * `is_private = 1` in SQLite. Zero re-indexing required; all face/CLIP/WD14 tags stay intact.
     */
    suspend fun moveMediaToVault(fileHashes: List<String>): com.smartgallery.core.storage.TrashOperationResult =
        withContext(Dispatchers.IO) {
            if (!SystemIntentHandler.hasAllFilesAccess()) {
                return@withContext com.smartgallery.core.storage.TrashOperationResult.PermissionRequired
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

                // Remove public MediaStore entry using the proper image/video collection URI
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
                if (!removed && srcFile.exists().not()) {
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
                affected > 0 -> com.smartgallery.core.storage.TrashOperationResult.Success(affected)
                permissionDenied -> com.smartgallery.core.storage.TrashOperationResult.PermissionRequired
                else -> com.smartgallery.core.storage.TrashOperationResult.Failed("Couldn't move item to Vault.")
            }
        }

    /**
     * Restores files from the `.nomedia` Vault back to their original public folder
     * and notifies MediaScannerConnection while keeping all embeddings intact.
     */
    suspend fun restoreMediaFromVault(fileHashes: List<String>): com.smartgallery.core.storage.TrashOperationResult =
        withContext(Dispatchers.IO) {
            if (!SystemIntentHandler.hasAllFilesAccess()) {
                return@withContext com.smartgallery.core.storage.TrashOperationResult.PermissionRequired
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
                affected > 0 -> com.smartgallery.core.storage.TrashOperationResult.Success(affected)
                permissionDenied -> com.smartgallery.core.storage.TrashOperationResult.PermissionRequired
                else -> com.smartgallery.core.storage.TrashOperationResult.Failed("Couldn't restore item from Vault.")
            }
        }

    // =========================================================================
    // Helper Functions
    // =========================================================================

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
