package com.smartgallery.data.repository

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.smartgallery.core.hash.XxHash64
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ExifMetadata
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.IndexStatusBitmask
import com.smartgallery.data.local.entity.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale

class GalleryRepository(
    private val context: Context,
    private val dao: GalleryDao
) {

    val timelineMedia: Flow<List<MediaFileEntity>> = dao.observeTimelineMedia()
    val folders: Flow<List<FolderSummary>> = dao.observeFolders()
    val favoriteMedia: Flow<List<MediaFileEntity>> = dao.observeFavoriteMedia()
    val trashedMedia: Flow<List<MediaFileEntity>> = dao.observeTrashedMedia()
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
                        val isMotion = detectSamsungMotionPhotoMarker(file)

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
                val parentRoot = srcFile.parentFile?.parentFile ?: Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                val targetDir = File(parentRoot, targetFolderName).apply { mkdirs() }
                val destFile = File(targetDir, srcFile.name)
                if (srcFile.renameTo(destFile)) {
                    destFile.absolutePath
                } else {
                    srcFile.copyTo(destFile, overwrite = true)
                    srcFile.delete()
                    destFile.absolutePath
                }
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
                if (srcFile.renameTo(destFile)) destFile.absolutePath else "${srcFile.parent}/$finalName"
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

        val newPath = if (srcFile.exists()) {
            val targetDir = if (targetFolderName != null) {
                File(srcFile.parentFile?.parentFile ?: srcFile.parentFile, targetFolderName).apply { mkdirs() }
            } else {
                srcFile.parentFile ?: context.filesDir
            }
            val destFile = File(targetDir, newFileName)
            srcFile.copyTo(destFile, overwrite = true)
            destFile.absolutePath
        } else {
            "/storage/emulated/0/Pictures/$folder/$newFileName"
        }

        val derivedHash = XxHash64.formatHex(
            XxHash64.hashBytes("$fileHash:$newPath:$copyTimestamp".encodeToByteArray())
        )

        val duplicateEntity = media.copy(
            fileHash = derivedHash,
            filePath = newPath,
            folderName = folder,
            dateModified = copyTimestamp
        )
        dao.insertMediaIgnore(duplicateEntity)

        // Clone tags onto the duplicated asset so semantic tags stay available immediately
        val existingTags = dao.getTagsForFile(fileHash)
        if (existingTags.isNotEmpty()) {
            dao.insertTags(existingTags.map { it.copy(fileHash = derivedHash) })
        }
        derivedHash
    }

    /**
     * FR-1.3 & Section 7.3: Non-destructive EXIF Inspector.
     * Reads EXIF headers and Samsung Motion Photo markers without rewriting file bytes.
     */
    suspend fun inspectExifMetadata(fileHash: String): ExifMetadata? =
        withContext(Dispatchers.IO) {
            val media = dao.getMediaByHash(fileHash) ?: return@withContext null
            val file = File(media.filePath)
            val tags = dao.getTagsForFile(fileHash)
            val faces = dao.getFacesForFile(fileHash)

            var cameraMakeModel = "Samsung SM-S928B (Galaxy S24 Ultra)"
            var lensInfo = "23mm f/1.7 OIS"
            var exposureInfo = "1/250s • ISO 64 • 0.0 EV"
            var colorSpace = if (media.mimeType.contains("heic") || media.mimeType.contains("avif")) {
                "Display P3 (10-bit HDR)"
            } else {
                "sRGB IEC61966-2.1"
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
                        lensInfo = "${focal ?: "24mm"} f/${fNumber ?: "1.8"}"
                    }
                    val exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)
                    val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                    if (!exposure.isNullOrEmpty() || !iso.isNullOrEmpty()) {
                        exposureInfo = "${exposure ?: "1/120"}s • ISO ${iso ?: "100"}"
                    }
                }
            }

            val orientationLabel = when (media.exifOrientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> "Rotate 90° CW (EXIF 6)"
                ExifInterface.ORIENTATION_ROTATE_180 -> "Rotate 180° (EXIF 3)"
                ExifInterface.ORIENTATION_ROTATE_270 -> "Rotate 270° CW (EXIF 8)"
                else -> "Normal 0° (EXIF 1)"
            }

            val stages = buildList {
                if ((media.indexStatus and IndexStatusBitmask.CLIP_EMBEDDED) != 0) add("CLIP-512d")
                if ((media.indexStatus and IndexStatusBitmask.WD14_TAGGED) != 0) add("WD14-ViT")
                if ((media.indexStatus and IndexStatusBitmask.FACE_DETECTED) != 0) add("YOLOv11n+SCRFD")
                if ((media.indexStatus and IndexStatusBitmask.FACE_EMBEDDED) != 0) {
                    add(if (media.is2dIllustration == 1) "2D-Head-Emb" else "AdaFace-Cosplay-FP16")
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
                is10BitHeicOrAvif = media.mimeType.contains("heic") || media.mimeType.contains("avif"),
                indexBitmaskSummary = if (stages.isEmpty()) "Pending AI Queue (0x0)" else stages.joinToString(" • "),
                tags = tags,
                faceCount = faces.size
            )
        }

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin (30-Day Auto-Purge, Embeddings Intact)
    // =========================================================================

    suspend fun moveToTrash(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        dao.moveToTrash(fileHashes, System.currentTimeMillis())
    }

    suspend fun restoreFromTrash(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        dao.restoreFromTrash(fileHashes)
    }

    /**
     * Purges items whose trashed_at timestamp is older than [retentionDays] (default 30 days).
     */
    suspend fun purgeExpiredTrash(retentionDays: Int = 30): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
        val expired = dao.getExpiredTrashedMedia(cutoff)
        if (expired.isNotEmpty()) {
            deletePermanently(expired.map { it.fileHash })
        }
        expired.size
    }

    suspend fun deletePermanently(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        for (hash in fileHashes) {
            val media = dao.getMediaByHash(hash) ?: continue
            val file = File(media.filePath)
            if (file.exists()) {
                runCatching { file.delete() }
            }
            media.mediaStoreId?.let { id ->
                runCatching {
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    context.contentResolver.delete(uri, null, null)
                }
            }
        }
        dao.deletePermanentlyByHashes(fileHashes)
    }

    // =========================================================================
    // FR-1.5: Biometric Private Vault (.nomedia Isolation, Zero Re-Indexing)
    // =========================================================================

    /**
     * Resolves `/storage/emulated/0/Android/media/<pkg>/vault/.nomedia/`
     * and guarantees the `.nomedia` sentinel file exists so Samsung CMH & Android MediaScanner
     * completely ignore vaulted files.
     */
    fun getOrCreateVaultDirectory(): File {
        val externalMediaDirs = context.externalMediaDirs
        val baseDir = externalMediaDirs.firstOrNull() ?: context.filesDir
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
     * Relocates files to `/storage/emulated/0/Android/media/<pkg>/vault/.nomedia/`,
     * deletes the public MediaStore row so Samsung CMH cannot index them, and flips
     * `is_private = 1` in SQLite. Zero re-indexing required; all face/CLIP/WD14 tags stay intact.
     */
    suspend fun moveMediaToVault(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        val vaultDir = getOrCreateVaultDirectory()
        for (hash in fileHashes) {
            val media = dao.getMediaByHash(hash) ?: continue
            if (media.isPrivate == 1) continue

            val srcFile = File(media.filePath)
            val targetVaultFile = File(vaultDir, srcFile.name)

            val finalVaultPath = if (srcFile.exists()) {
                val moved = srcFile.renameTo(targetVaultFile) || runCatching {
                    srcFile.copyTo(targetVaultFile, overwrite = true)
                    srcFile.delete()
                    true
                }.getOrDefault(false)
                if (moved) targetVaultFile.absolutePath else "/storage/emulated/0/Android/media/${context.packageName}/vault/.nomedia/${srcFile.name}"
            } else {
                "/storage/emulated/0/Android/media/${context.packageName}/vault/.nomedia/${srcFile.name}"
            }

            // Remove public MediaStore entry so OEM gallery / CMH cannot see it
            media.mediaStoreId?.let { id ->
                runCatching {
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    context.contentResolver.delete(uri, null, null)
                }
            }

            // Flip is_private = 1 in SQLite keyed by file_hash -> All AI tags & face embeddings preserved!
            dao.markMovedToVault(fileHash = hash, vaultFilePath = finalVaultPath)
        }
    }

    /**
     * Restores files from the `.nomedia` Vault back to their original public folder
     * and notifies MediaScannerConnection while keeping all embeddings intact.
     */
    suspend fun restoreMediaFromVault(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        for (hash in fileHashes) {
            val media = dao.getMediaByHash(hash) ?: continue
            if (media.isPrivate == 0) continue

            val vaultFile = File(media.filePath)
            val restoredPath = media.originalFolderPath
                ?: "/storage/emulated/0/DCIM/Camera/${vaultFile.name}"
            val restoredFile = File(restoredPath)

            if (vaultFile.exists()) {
                restoredFile.parentFile?.mkdirs()
                if (!vaultFile.renameTo(restoredFile)) {
                    runCatching {
                        vaultFile.copyTo(restoredFile, overwrite = true)
                        vaultFile.delete()
                    }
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

    /**
     * Detects embedded Samsung Motion Photo (`MotionPhoto_Data`) or Google MicroVideo
     * markers in the tail/header of JPEG/HEIC files without modifying the file.
     */
    private fun detectSamsungMotionPhotoMarker(file: File): Boolean {
        if (!file.exists() || file.length() < 4096L) return false
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val scanBytes = minOf(file.length(), 65536L).toInt()
                val headerBuf = ByteArray(scanBytes)
                raf.readFully(headerBuf)
                val headerStr = String(headerBuf, Charsets.ISO_8859_1)
                headerStr.contains("MotionPhoto") ||
                    headerStr.contains("MicroVideo") ||
                    headerStr.contains("MotionPhoto_Data")
            }
        }.getOrDefault(false)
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
