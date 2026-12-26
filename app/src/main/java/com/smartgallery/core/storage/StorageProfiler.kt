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
    VAULT,
    AI_MODELS,
    OTHER
}

enum class StorageBucketAction {
    CLEAR_CACHE,
    EMPTY_TRASH,
    UNLOCK_VAULT,
    DELETE_MODELS,
    INFO_ONLY
}

data class StorageBucket(
    val id: StorageBucketId,
    val title: String,
    val subtitle: String,
    val bytes: Long,
    val itemCount: Int?,
    val colorArgb: Long,
    val action: StorageBucketAction,
    val isLocked: Boolean = false
)

data class StorageProfileSummary(
    val totalBytes: Long = 0L,
    val reclaimableCacheBytes: Long = 0L,
    val buckets: List<StorageBucket> = emptyList(),
    val isLoading: Boolean = false
)

/**
 * User-friendly storage overview with one-tap cache cleanup, Trash emptying, and
 * privacy-safe Private Vault reporting (shows locked state until unlocked).
 */
class StorageProfiler(
    private val context: Context,
    private val trashManager: TrashManager,
    private val clearImageCachesCallback: (() -> Unit)? = null
) {

    @Suppress("DEPRECATION")
    suspend fun computeProfile(isVaultUnlocked: Boolean): StorageProfileSummary =
        withContext(Dispatchers.IO) {
            val motionCacheDir = File(context.cacheDir, "motion_photos")
            val trashDir = trashManager.getOrCreateTrashDirectory()
            val mediaBase = context.externalMediaDirs.firstOrNull() ?: context.filesDir
            val vaultDir = File(mediaBase, "vault/.nomedia")
            val aiPluginsDir = File(context.filesDir, "ai_plugins")
            val dbDir = context.getDatabasePath("smart_ai_gallery.db").parentFile

            val (motionBytes, motionCount) = measureDirectory(motionCacheDir)
            val (tempBytes, tempCount) = measureOtherCache(excluded = setOf("motion_photos"))
            val (trashBytes, trashCount) = measureDirectory(trashDir, excludeNames = setOf(".nomedia"))
            val (aiBytes, aiCount) = measureDirectory(aiPluginsDir)

            // Only measure & expose Vault size/count while unlocked
            val (vaultBytes, vaultCount) = if (isVaultUnlocked) {
                measureDirectory(vaultDir, excludeNames = setOf(".nomedia"))
            } else {
                0L to 0
            }

            // Internal app database, index, and settings
            val (dbBytes, _) = if (dbDir != null) measureDirectory(dbDir) else 0L to 0
            val sharedPrefsDir = File(context.dataDir, "shared_prefs")
            val excludedFromFiles = buildSet {
                add("ai_plugins")
                if (mediaBase == context.filesDir) {
                    add("vault")
                    add("trash")
                    add(".trash")
                }
            }
            val (filesBytes, _) = measureDirectory(context.filesDir, excludeDirNames = excludedFromFiles)
            val (noBackupBytes, _) = measureDirectory(context.noBackupFilesDir)
            val (prefsBytes, _) = measureDirectory(sharedPrefsDir)
            val otherBytes = dbBytes + filesBytes + noBackupBytes + prefsBytes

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
                    title = "Image & app cache",
                    subtitle = "Cached thumbnails and temp files. Android manages shader cache separately.",
                    bytes = tempBytes,
                    itemCount = tempCount,
                    colorArgb = 0xFFFBBF24,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.AI_MODELS,
                    title = "AI models & plugins",
                    subtitle = "Downloaded offline models and partial download files",
                    bytes = aiBytes,
                    itemCount = aiCount.takeIf { it > 0 },
                    colorArgb = 0xFF38BDF8,
                    action = StorageBucketAction.DELETE_MODELS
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
                    id = StorageBucketId.VAULT,
                    title = "Private Vault",
                    subtitle = if (isVaultUnlocked) {
                        "Hidden photos and videos stored in Private Vault"
                    } else {
                        "Unlock Private Vault to view storage details"
                    },
                    bytes = vaultBytes,
                    itemCount = if (isVaultUnlocked) vaultCount else null,
                    colorArgb = 0xFF818CF8,
                    action = if (isVaultUnlocked) StorageBucketAction.INFO_ONLY else StorageBucketAction.UNLOCK_VAULT,
                    isLocked = !isVaultUnlocked
                ),
                StorageBucket(
                    id = StorageBucketId.OTHER,
                    title = "Other",
                    subtitle = "Library index, embeddings, app settings, and background data",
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
                // Properly clear Coil's memory & disk cache before removing remaining temp files
                runCatching { clearImageCachesCallback?.invoke() }
                deleteOtherCache(setOf("motion_photos"))
                bytes
            }
            StorageBucketId.AI_MODELS -> {
                val dir = File(context.filesDir, "ai_plugins")
                val (bytes, _) = measureDirectory(dir)
                deleteDirectoryContents(dir)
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
