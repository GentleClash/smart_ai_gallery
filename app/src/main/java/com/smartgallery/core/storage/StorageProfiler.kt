package com.smartgallery.core.storage

import android.content.Context
import com.smartgallery.SmartGalleryApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class StorageBucketId {
    THUMBNAILS,
    MOTION_CLIPS,
    TEMP_CACHE,
    TRASH,
    VAULT,
    DATABASE,
    APP_DATA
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
 * Storage profiler inspired by Morphe-style granular breakdown & one-tap cleanup.
 *
 * Extensible: future AI models, embeddings, and query caches can be added as additional
 * [StorageBucket] entries without changing the UI layer.
 */
class StorageProfiler(
    private val context: Context,
    private val trashManager: TrashManager
) {

    @Suppress("DEPRECATION")
    suspend fun computeProfile(isVaultUnlocked: Boolean): StorageProfileSummary =
        withContext(Dispatchers.IO) {
            val imageCacheDir = File(context.cacheDir, "image_cache")
            val motionCacheDir = File(context.cacheDir, "motion_photos")
            val trashDir = trashManager.getOrCreateTrashDirectory()
            val mediaBase = context.externalMediaDirs.firstOrNull() ?: context.filesDir
            val vaultDir = File(mediaBase, "vault/.nomedia")
            val dbDir = context.getDatabasePath("smart_ai_gallery.db").parentFile

            val (thumbBytes, thumbCount) = measureDirectory(imageCacheDir)
            val (motionBytes, motionCount) = measureDirectory(motionCacheDir)

            // Remaining cache files (excluding image_cache & motion_photos)
            val (tempBytes, tempCount) = measureOtherCache(
                excluded = setOf("image_cache", "motion_photos")
            )

            val (trashBytes, trashCount) = measureDirectory(trashDir, excludeNames = setOf(".nomedia"))
            val (vaultBytes, vaultCount) = measureDirectory(vaultDir, excludeNames = setOf(".nomedia"))
            val (dbBytes, dbCount) = if (dbDir != null) {
                measureDirectory(dbDir)
            } else {
                0L to 0
            }

            // Internal app settings/jobs (DataStore, WorkManager no_backup DB, shared_prefs)
            val sharedPrefsDir = File(context.dataDir, "shared_prefs")
            val excludedFromFiles = buildSet {
                if (mediaBase == context.filesDir) {
                    add("vault")
                    add("trash")
                }
            }
            val (filesBytes, filesCount) = measureDirectory(context.filesDir, excludeDirNames = excludedFromFiles)
            val (noBackupBytes, noBackupCount) = measureDirectory(context.noBackupFilesDir)
            val (prefsBytes, prefsCount) = measureDirectory(sharedPrefsDir)
            val appDataBytes = filesBytes + noBackupBytes + prefsBytes
            val appDataCount = filesCount + noBackupCount + prefsCount

            val buckets = listOf(
                StorageBucket(
                    id = StorageBucketId.THUMBNAILS,
                    title = "Thumbnail cache",
                    subtitle = "Rebuilt automatically as you scroll",
                    bytes = thumbBytes,
                    itemCount = thumbCount,
                    colorArgb = 0xFF60A5FA,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.MOTION_CLIPS,
                    title = "Motion photo clips",
                    subtitle = "Temporary extracted playback videos",
                    bytes = motionBytes,
                    itemCount = motionCount,
                    colorArgb = 0xFF34D399,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.TEMP_CACHE,
                    title = "Other temp cache",
                    subtitle = "App cache (OS Settings also adds code_cache & rounds)",
                    bytes = tempBytes,
                    itemCount = tempCount,
                    colorArgb = 0xFFFBBF24,
                    action = StorageBucketAction.CLEAR_CACHE
                ),
                StorageBucket(
                    id = StorageBucketId.TRASH,
                    title = "Trash bin",
                    subtitle = "Deleted permanently after 30 days",
                    bytes = trashBytes,
                    itemCount = trashCount,
                    colorArgb = 0xFFFB7185,
                    action = StorageBucketAction.EMPTY_TRASH
                ),
                StorageBucket(
                    id = StorageBucketId.VAULT,
                    title = "Private Vault",
                    subtitle = if (isVaultUnlocked) "Hidden photos & videos" else "Unlock Vault to view item count",
                    bytes = vaultBytes,
                    itemCount = if (isVaultUnlocked) vaultCount else null,
                    colorArgb = 0xFFA78BFA,
                    action = StorageBucketAction.INFO_ONLY
                ),
                StorageBucket(
                    id = StorageBucketId.DATABASE,
                    title = "Database & index",
                    subtitle = "Library metadata & WAL (future AI index appears here)",
                    bytes = dbBytes,
                    itemCount = dbCount,
                    colorArgb = 0xFF94A3B8,
                    action = StorageBucketAction.INFO_ONLY
                ),
                StorageBucket(
                    id = StorageBucketId.APP_DATA,
                    title = "App settings & jobs",
                    subtitle = "Preferences, shared_prefs & background job DB",
                    bytes = appDataBytes,
                    itemCount = appDataCount,
                    colorArgb = 0xFF38BDF8,
                    action = StorageBucketAction.INFO_ONLY
                )
            )

            val total = buckets.sumOf { it.bytes }
            val reclaimable = thumbBytes + motionBytes + tempBytes
            StorageProfileSummary(
                totalBytes = total,
                reclaimableCacheBytes = reclaimable,
                buckets = buckets,
                isLoading = false
            )
        }

    suspend fun clearBucket(id: StorageBucketId): Long = withContext(Dispatchers.IO) {
        when (id) {
            StorageBucketId.THUMBNAILS -> {
                val (bytes, _) = measureDirectory(File(context.cacheDir, "image_cache"))
                (context.applicationContext as? SmartGalleryApplication)?.clearImageCaches()
                deleteDirectoryContents(File(context.cacheDir, "image_cache"))
                bytes
            }
            StorageBucketId.MOTION_CLIPS -> {
                val dir = File(context.cacheDir, "motion_photos")
                val (bytes, _) = measureDirectory(dir)
                deleteDirectoryContents(dir)
                bytes
            }
            StorageBucketId.TEMP_CACHE -> {
                val (bytes, _) = measureOtherCache(setOf("image_cache", "motion_photos"))
                deleteOtherCache(setOf("image_cache", "motion_photos"))
                bytes
            }
            else -> 0L
        }
    }

    suspend fun clearAllCaches(): Long = withContext(Dispatchers.IO) {
        clearBucket(StorageBucketId.THUMBNAILS) +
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
