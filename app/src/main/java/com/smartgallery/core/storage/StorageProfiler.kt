package com.smartgallery.core.storage

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class StorageBucketId {
    MOTION_CLIPS,
    TEMP_CACHE,
    TRASH,
    // Extensible: future on-demand clearable AI/smart-search embeddings bucket can be added here
    OTHER
}

enum class StorageBucketAction {
    CLEAR_CACHE,
    EMPTY_TRASH,
    INFO_ONLY
}

data class StorageBucket(
    val id: StorageBucketId,
    val title: String,
    val subtitle: String,
    val bytes: Long,
    val itemCount: Int?,
    val colorArgb: Long,
    val action: StorageBucketAction
)

data class StorageProfileSummary(
    val totalBytes: Long = 0L,
    val reclaimableCacheBytes: Long = 0L,
    val buckets: List<StorageBucket> = emptyList(),
    val isLoading: Boolean = false
)

/**
 * User-friendly storage profiler with one-tap cleanup for temporary files and trash.
 * Non-clearable internal data (library index, app settings, and hidden Vault items) is
 * grouped cleanly under a single [StorageBucketId.OTHER] category.
 */
class StorageProfiler(
    private val context: Context,
    private val trashManager: TrashManager
) {

    @Suppress("DEPRECATION")
    suspend fun computeProfile(isVaultUnlocked: Boolean): StorageProfileSummary =
        withContext(Dispatchers.IO) {
            val motionCacheDir = File(context.cacheDir, "motion_photos")
            val trashDir = trashManager.getOrCreateTrashDirectory()
            val mediaBase = context.externalMediaDirs.firstOrNull() ?: context.filesDir
            val vaultDir = File(mediaBase, "vault/.nomedia")
            val dbDir = context.getDatabasePath("smart_ai_gallery.db").parentFile

            val (motionBytes, motionCount) = measureDirectory(motionCacheDir)
            val (tempBytes, tempCount) = measureOtherCache(excluded = setOf("motion_photos"))
            val (trashBytes, trashCount) = measureDirectory(trashDir, excludeNames = setOf(".nomedia"))

            // Group all non-clearable data into a single "Other" bucket (never leaks hidden Vault count)
            val (vaultBytes, _) = measureDirectory(vaultDir, excludeNames = setOf(".nomedia"))
            val (dbBytes, _) = if (dbDir != null) measureDirectory(dbDir) else 0L to 0
            val sharedPrefsDir = File(context.dataDir, "shared_prefs")
            val excludedFromFiles = buildSet {
                if (mediaBase == context.filesDir) {
                    add("vault")
                    add("trash")
                }
            }
            val (filesBytes, _) = measureDirectory(context.filesDir, excludeDirNames = excludedFromFiles)
            val (noBackupBytes, _) = measureDirectory(context.noBackupFilesDir)
            val (prefsBytes, _) = measureDirectory(sharedPrefsDir)
            val otherBytes = vaultBytes + dbBytes + filesBytes + noBackupBytes + prefsBytes

            val buckets = listOf(
                StorageBucket(
                    id = StorageBucketId.MOTION_CLIPS,
                    title = "Motion photo clips",
                    subtitle = "Temporary video clips saved while playing motion photos",
                    bytes = motionBytes,
                    itemCount = motionCount,
                    colorArgb = 0xFF34D399,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.TEMP_CACHE,
                    title = "Temporary files",
                    subtitle = "Short-term files created during browsing. Safe to clear.",
                    bytes = tempBytes,
                    itemCount = tempCount,
                    colorArgb = 0xFFFBBF24,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.TRASH,
                    title = "Trash",
                    subtitle = "Deleted photos and videos kept for 30 days",
                    bytes = trashBytes,
                    itemCount = trashCount,
                    colorArgb = 0xFFFB7185,
                    action = StorageBucketAction.EMPTY_TRASH
                ),
                StorageBucket(
                    id = StorageBucketId.OTHER,
                    title = "Other",
                    subtitle = if (isVaultUnlocked) {
                        "App data, library index, and Private Vault items"
                    } else {
                        "App data, library index, and hidden items"
                    },
                    bytes = otherBytes,
                    itemCount = null,
                    colorArgb = 0xFF94A3B8,
                    action = StorageBucketAction.INFO_ONLY
                )
            )

            val total = buckets.sumOf { it.bytes }
            val reclaimable = motionBytes + tempBytes
            StorageProfileSummary(
                totalBytes = total,
                reclaimableCacheBytes = reclaimable,
                buckets = buckets,
                isLoading = false
            )
        }

    suspend fun clearBucket(id: StorageBucketId): Long = withContext(Dispatchers.IO) {
        when (id) {
            StorageBucketId.MOTION_CLIPS -> {
                val dir = File(context.cacheDir, "motion_photos")
                val (bytes, _) = measureDirectory(dir)
                deleteDirectoryContents(dir)
                bytes
            }
            StorageBucketId.TEMP_CACHE -> {
                val (bytes, _) = measureOtherCache(setOf("motion_photos"))
                deleteOtherCache(setOf("motion_photos"))
                bytes
            }
            else -> 0L
        }
    }

    suspend fun clearAllCaches(): Long = withContext(Dispatchers.IO) {
        clearBucket(StorageBucketId.MOTION_CLIPS) +
            clearBucket(StorageBucketId.TEMP_CACHE)
    }

    private fun measureDirectory(
        dir: File,
        excludeNames: Set<String> = emptySet(),
        excludeDirNames: Set<String> = emptySet()
    ): Pair<Long, Int> {
        if (!dir.exists()) return 0L to 0
        var totalBytes = 0L
        var fileCount = 0
        dir.walkTopDown()
            .onEnter { sub -> sub == dir || sub.name !in excludeDirNames }
            .forEach { file ->
                if (file.isFile && file.name !in excludeNames) {
                    totalBytes += file.length()
                    fileCount++
                }
            }
        return totalBytes to fileCount
    }

    private fun measureOtherCache(excluded: Set<String>): Pair<Long, Int> {
        var totalBytes = 0L
        var count = 0
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { root ->
            root.listFiles()?.forEach { child ->
                if (root == context.cacheDir && child.name in excluded) return@forEach
                if (child.isDirectory) {
                    val (b, c) = measureDirectory(child)
                    totalBytes += b
                    count += c
                } else if (child.isFile) {
                    totalBytes += child.length()
                    count++
                }
            }
        }
        return totalBytes to count
    }

    private fun deleteDirectoryContents(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }

    private fun deleteOtherCache(excluded: Set<String>) {
        listOfNotNull(context.cacheDir, context.externalCacheDir).forEach { root ->
            root.listFiles()?.forEach { child ->
                if (root == context.cacheDir && child.name in excluded) return@forEach
                runCatching { child.deleteRecursively() }
            }
        }
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
                mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
                kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
                else -> "$bytes B"
            }
        }
    }
}
