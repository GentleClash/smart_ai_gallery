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
