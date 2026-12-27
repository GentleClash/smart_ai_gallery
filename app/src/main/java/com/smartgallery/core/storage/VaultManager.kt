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
 * FR-1.5: Private Vault Manager (`.nomedia` isolation).
 *
 * Mirrors [TrashManager]: moves hidden media into app-managed `vault/.nomedia/<file_hash>.<ext>`,
 * removes the public MediaStore entry, and flips `is_private = 1` in Room without altering
 * embeddings or tags. Strictly avoids pseudo-moves if all-files access or the physical move fails.
 */
class VaultManager(
    private val context: Context,
    private val dao: GalleryDao
) {

    @Suppress("DEPRECATION")
    fun getOrCreateVaultDirectory(): File {
        val baseDir = context.externalMediaDirs.firstOrNull() ?: context.filesDir
        return ensureNoMediaDir(File(baseDir, "vault/.nomedia"))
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
                    if (!moveFileSafely(srcFile, targetVaultFile)) {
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
                    if (!moveFileSafely(vaultFile, restoredFile)) {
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
}
