package com.smartgallery.core.storage

import java.io.File

/**
 * Shared storage identifiers and directory helpers.
 */
object StorageConstants {
    const val VAULT_FOLDER_NAME = "Vault (.nomedia)"
}

/**
 * Ensures [dir] exists and contains a `.nomedia` sentinel file so Android MediaStore skips it.
 */
fun ensureNoMediaDir(dir: File): File {
    if (!dir.exists()) {
        dir.mkdirs()
    }
    val sentinel = File(dir, ".nomedia")
    if (!sentinel.exists()) {
        runCatching { sentinel.createNewFile() }
    }
    return dir
}

/**
 * Moves [source] to [destination] via [File.renameTo], falling back to `copyTo(overwrite = true)`
 * + `delete()` for cross-volume moves. Cleans up [destination] if deleting [source] fails so the
 * file is never duplicated. Returns `false` on any failure without throwing.
 *
 * Do NOT use for in-place renames (must fail on collision) or copy/duplicate operations
 * (must use `overwrite = false` and never delete the source).
 */
fun moveFileSafely(source: File, destination: File): Boolean = runCatching {
    source.renameTo(destination) || run {
        source.copyTo(destination, overwrite = true)
        val deleted = source.delete()
        if (!deleted) {
            // Clean up copy to avoid duplicating the user's file
            destination.delete()
        }
        deleted
    }
}.getOrDefault(false)
