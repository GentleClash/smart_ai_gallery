package com.smartgallery.core.storage

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class TrashOperationResult {
    data class Success(val affectedCount: Int) : TrashOperationResult()
    data object PermissionRequired : TrashOperationResult()
    data class Failed(val reason: String) : TrashOperationResult()
}

/**
 * FR-1.4: Two-Stage Trash Manager.
 *
 * Moves trashed media into an app-managed `.trash/.nomedia/<file_hash>.<ext>` directory,
 * removes the public MediaStore row (handling both image & video collections), and sets
 * `is_trashed = 1` + `trashed_at = now` in Room without deleting embeddings or tags.
 *
 * Strictly avoids pseudo-deletes: never marks an existing file as trashed in Room if the
 * physical file move / MediaStore removal fails due to missing storage permissions.
 */
class TrashManager(
    private val context: Context,
    private val dao: GalleryDao
) {

    @Suppress("DEPRECATION")
    fun getOrCreateTrashDirectory(): File {
        val baseDir = context.externalMediaDirs.firstOrNull() ?: context.filesDir
        val trashDir = File(baseDir, ".trash/.nomedia")
        if (!trashDir.exists()) {
            trashDir.mkdirs()
        }
        val sentinel = File(trashDir, ".nomedia")
        if (!sentinel.exists()) {
            runCatching { sentinel.createNewFile() }
        }
        return trashDir
    }

    suspend fun moveToTrash(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            if (!SystemIntentHandler.hasAllFilesAccess()) {
                return@withContext TrashOperationResult.PermissionRequired
            }

            val trashDir = getOrCreateTrashDirectory()
            val now = System.currentTimeMillis()
            var affected = 0
            var permissionDenied = false

            val pendingScanPaths = ArrayList<String>()

            for (hash in fileHashes) {
                val media = dao.getMediaByHash(hash) ?: continue
                if (media.isTrashed == 1) continue

                val srcFile = File(media.filePath)
                val ext = srcFile.extension.ifEmpty { "bin" }
                val targetTrashFile = File(trashDir, "$hash.$ext")

                var mediaStoreRemoved = false
                val finalTrashPath = if (srcFile.exists()) {
                    val moved = runCatching {
                        srcFile.renameTo(targetTrashFile) || run {
                            srcFile.copyTo(targetTrashFile, overwrite = true)
                            val deleted = srcFile.delete()
                            if (!deleted) {
                                // Clean up partial copy to avoid duplicating the user's file
                                targetTrashFile.delete()
                            }
                            deleted
                        }
                    }.getOrElse {
                        permissionDenied = true
                        false
                    }

                    if (!moved) {
                        // Do NOT pseudo-delete in DB if the file is still sitting in its original folder
                        permissionDenied = true
                        continue
                    }

                    if (media.isPrivate == 0) {
                        media.mediaStoreId?.let { id ->
                            runCatching {
                                val uri = ContentUris.withAppendedId(
                                    SystemIntentHandler.mediaStoreCollectionUri(media.mimeType),
                                    id
                                )
                                mediaStoreRemoved = context.contentResolver.delete(uri, null, null) > 0
                            }
                        }
                        if (!mediaStoreRemoved) {
                            pendingScanPaths.add(srcFile.absolutePath)
                        }
                    }

                    targetTrashFile.absolutePath
                } else {
                    // Already gone on disk — clean up MediaStore reference and mark trashed
                    media.filePath
                }

                dao.markMovedToTrash(
                    fileHash = hash,
                    trashFilePath = finalTrashPath,
                    timestamp = now
                )
                affected++
            }

            if (pendingScanPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    pendingScanPaths.toTypedArray(),
                    null,
                    null
                )
            }

            when {
                affected > 0 -> TrashOperationResult.Success(affected)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Failed("Couldn't move item to Trash.")
            }
        }

    suspend fun restoreFromTrash(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            var affected = 0
            var permissionDenied = false
            val restoredScanPaths = ArrayList<String>()
            val restoredMimeTypes = ArrayList<String>()

            for (hash in fileHashes) {
                val media = dao.getMediaByHash(hash) ?: continue
                if (media.isTrashed == 0) continue

                val currentFile = File(media.filePath)
                val targetPath = if (media.isPrivate == 1) {
                    media.filePath
                } else {
                    media.originalFolderPath ?: media.filePath
                }
                val targetFile = File(targetPath)

                if (media.isPrivate == 0 && currentFile.exists() && currentFile.absolutePath != targetFile.absolutePath) {
                    if (!SystemIntentHandler.hasAllFilesAccess()) {
                        permissionDenied = true
                        continue
                    }
                    targetFile.parentFile?.mkdirs()
                    val restored = runCatching {
                        currentFile.renameTo(targetFile) || run {
                            currentFile.copyTo(targetFile, overwrite = true)
                            val deleted = currentFile.delete()
                            if (!deleted) targetFile.delete()
                            deleted
                        }
                    }.getOrDefault(false)

                    if (!restored) {
                        permissionDenied = true
                        continue
                    }

                    restoredScanPaths.add(targetFile.absolutePath)
                    restoredMimeTypes.add(media.mimeType)
                }

                val restoredFolder = if (media.isPrivate == 1) {
                    "Vault (.nomedia)"
                } else {
                    targetFile.parentFile?.name ?: media.folderName
                }

                dao.markRestoredFromTrash(
                    fileHash = hash,
                    restoredFilePath = if (media.isPrivate == 1) media.filePath else targetPath,
                    restoredFolderName = restoredFolder
                )
                affected++
            }

            if (restoredScanPaths.isNotEmpty()) {
                MediaScannerConnection.scanFile(
                    context,
                    restoredScanPaths.toTypedArray(),
                    restoredMimeTypes.toTypedArray(),
                    null
                )
            }

            when {
                affected > 0 -> TrashOperationResult.Success(affected)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Failed("Couldn't restore item.")
            }
        }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - (retentionDays * 24L * 60L * 60L * 1000L)
        val expired = dao.getExpiredTrashedMedia(cutoff)
        if (expired.isNotEmpty()) {
            when (val res = deletePermanently(expired.map { it.fileHash })) {
                is TrashOperationResult.Success -> res.affectedCount
                else -> 0
            }
        } else {
            0
        }
    }

    /**
     * Empties tracked Trash items AND removes any orphaned files left in `.trash/.nomedia`
     * (e.g., if database rows were reset separately from external media storage).
     */
    suspend fun emptyTrash(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            var deletedCount = 0
            var permissionDenied = false

            if (fileHashes.isNotEmpty()) {
                when (val res = deletePermanently(fileHashes)) {
                    is TrashOperationResult.Success -> deletedCount += res.affectedCount
                    is TrashOperationResult.PermissionRequired -> permissionDenied = true
                    is TrashOperationResult.Failed -> Unit
                }
            }

            val trashDir = getOrCreateTrashDirectory()
            var removedOrphans = 0
            trashDir.listFiles()?.forEach { child ->
                if (child.name == ".nomedia") return@forEach
                val deleted = runCatching { child.deleteRecursively() }.getOrDefault(false)
                if (deleted) {
                    removedOrphans++
                } else {
                    permissionDenied = true
                }
            }

            val total = deletedCount + removedOrphans
            when {
                total > 0 -> TrashOperationResult.Success(total)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Success(0)
            }
        }

    suspend fun deletePermanently(fileHashes: List<String>): TrashOperationResult =
        withContext(Dispatchers.IO) {
            val deletedHashes = mutableListOf<String>()
            var permissionDenied = false

            for (hash in fileHashes) {
                val media = dao.getMediaByHash(hash) ?: continue
                val file = File(media.filePath)
                var removedFromDisk = !file.exists()

                if (!removedFromDisk) {
                    removedFromDisk = runCatching { file.delete() }.getOrDefault(false)
                }

                if (!removedFromDisk && media.mediaStoreId != null) {
                    removedFromDisk = runCatching {
                        val uri = ContentUris.withAppendedId(
                            SystemIntentHandler.mediaStoreCollectionUri(media.mimeType),
                            media.mediaStoreId
                        )
                        context.contentResolver.delete(uri, null, null) > 0
                    }.getOrDefault(false)
                }

                if (!removedFromDisk) {
                    permissionDenied = true
                    continue
                }

                // Remove any extracted Motion Photo cache file
                val cachedMotion = File(context.cacheDir, "motion_photos/$hash.mp4")
                if (cachedMotion.exists()) {
                    runCatching { cachedMotion.delete() }
                }
                deletedHashes.add(hash)
            }

            if (deletedHashes.isNotEmpty()) {
                dao.deletePermanentlyByHashes(deletedHashes)
            }

            when {
                deletedHashes.isNotEmpty() -> TrashOperationResult.Success(deletedHashes.size)
                permissionDenied -> TrashOperationResult.PermissionRequired
                else -> TrashOperationResult.Failed("Couldn't delete item permanently.")
            }
        }
}
