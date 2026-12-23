package com.smartgallery.core.storage

import android.content.ContentUris
import android.content.Context
import android.media.MediaScannerConnection
import com.smartgallery.core.intent.SystemIntentHandler
import com.smartgallery.data.local.dao.GalleryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * FR-1.4: Two-Stage Trash Manager.
 *
 * Moves trashed media into an app-managed `.trash/.nomedia/<file_hash>.<ext>` directory,
 * removes the public MediaStore row (handling both image & video collections), and sets
 * `is_trashed = 1` + `trashed_at = now` in Room without deleting embeddings or tags.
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

    suspend fun moveToTrash(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        val trashDir = getOrCreateTrashDirectory()
        val now = System.currentTimeMillis()
        for (hash in fileHashes) {
            val media = dao.getMediaByHash(hash) ?: continue
            if (media.isTrashed == 1) continue

            val srcFile = File(media.filePath)
            val ext = srcFile.extension.ifEmpty { "bin" }
            val targetTrashFile = File(trashDir, "$hash.$ext")

            val finalTrashPath = if (srcFile.exists()) {
                val moved = srcFile.renameTo(targetTrashFile) || runCatching {
                    srcFile.copyTo(targetTrashFile, overwrite = true)
                    srcFile.delete()
                    true
                }.getOrDefault(false)
                if (moved) targetTrashFile.absolutePath else media.filePath
            } else {
                media.filePath
            }

            if (media.isPrivate == 0) {
                media.mediaStoreId?.let { id ->
                    runCatching {
                        val uri = ContentUris.withAppendedId(
                            SystemIntentHandler.mediaStoreCollectionUri(media.mimeType),
                            id
                        )
                        context.contentResolver.delete(uri, null, null)
                    }
                }
            }

            dao.markMovedToTrash(
                fileHash = hash,
                trashFilePath = finalTrashPath,
                timestamp = now
            )
        }
    }

    suspend fun restoreFromTrash(fileHashes: List<String>) = withContext(Dispatchers.IO) {
        for (hash in fileHashes) {
            val media = dao.getMediaByHash(hash) ?: continue
            if (media.isTrashed == 0) continue

            val currentFile = File(media.filePath)
            val targetPath = if (media.isPrivate == 1) {
                // Keep private vaulted files inside the Vault directory on restore
                media.filePath
            } else {
                media.originalFolderPath ?: media.filePath
            }
            val targetFile = File(targetPath)

            if (media.isPrivate == 0 && currentFile.exists() && currentFile.absolutePath != targetFile.absolutePath) {
                targetFile.parentFile?.mkdirs()
                val restored = currentFile.renameTo(targetFile) || runCatching {
                    currentFile.copyTo(targetFile, overwrite = true)
                    currentFile.delete()
                    true
                }.getOrDefault(false)

                if (restored) {
                    MediaScannerConnection.scanFile(
                        context,
                        arrayOf(targetFile.absolutePath),
                        arrayOf(media.mimeType),
                        null
                    )
                }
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
        }
    }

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
                        SystemIntentHandler.mediaStoreCollectionUri(media.mimeType),
                        id
                    )
                    context.contentResolver.delete(uri, null, null)
                }
            }
            // Remove any extracted Motion Photo cache file
            val cachedMotion = File(context.cacheDir, "motion_photos/$hash.mp4")
            if (cachedMotion.exists()) {
                runCatching { cachedMotion.delete() }
            }
        }
        dao.deletePermanentlyByHashes(fileHashes)
    }
}
