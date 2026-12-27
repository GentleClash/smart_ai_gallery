package com.smartgallery.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import com.smartgallery.data.local.entity.PersonClusterEntity
import kotlinx.coroutines.flow.Flow

/**
 * Lightweight projection for loading existing rows into memory once at the start of a media scan
 * without inflating full entity columns or exceeding Android's 2MB CursorWindow.
 */
data class ExistingMediaScanRow(
    @ColumnInfo(name = "file_hash") val fileHash: String,
    @ColumnInfo(name = "content_hash") val contentHash: String,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "folder_name") val folderName: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "media_store_id") val mediaStoreId: Long?,
    @ColumnInfo(name = "date_modified") val dateModified: Long,
    @ColumnInfo(name = "file_size") val fileSize: Long,
    @ColumnInfo(name = "is_private") val isPrivate: Int,
    @ColumnInfo(name = "is_trashed") val isTrashed: Int,
    @ColumnInfo(name = "is_motion_photo") val isMotionPhoto: Int
)

@Dao
interface GalleryDao {

    // =========================================================================
    // Keyset-paginated queries (O(N) total scan cost AND safely under 2MB CursorWindow)
    // =========================================================================

    @Query(
        """
        SELECT file_hash, content_hash, file_path, folder_name, mime_type, media_store_id,
               date_modified, file_size, is_private, is_trashed, is_motion_photo
        FROM media_files
        ORDER BY file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getScanSnapshotFirstPage(limit: Int): List<ExistingMediaScanRow>

    @Query(
        """
        SELECT file_hash, content_hash, file_path, folder_name, mime_type, media_store_id,
               date_modified, file_size, is_private, is_trashed, is_motion_photo
        FROM media_files
        WHERE file_hash > :lastHash
        ORDER BY file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getScanSnapshotAfter(lastHash: String, limit: Int): List<ExistingMediaScanRow>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getTimelineMediaFirstPage(limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0
          AND (date_modified < :lastDate OR (date_modified = :lastDate AND file_hash > :lastHash))
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getTimelineMediaAfter(lastDate: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND folder_name = :folderName
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getFolderMediaFirstPage(folderName: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND folder_name = :folderName
          AND (date_modified < :lastDate OR (date_modified = :lastDate AND file_hash > :lastHash))
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getFolderMediaAfter(folderName: String, lastDate: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT file_hash FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND folder_name IN (:folderNames)
        """
    )
    suspend fun getMediaHashesInFolders(folderNames: List<String>): List<String>

    @Query(
        """
        SELECT file_path FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND folder_name = :folderName
        LIMIT 1
        """
    )
    suspend fun getSampleFilePathInFolder(folderName: String): String?

    @Query(
        """
        SELECT 
            folder_name,
            file_path AS cover_path,
            file_hash AS cover_hash,
            COUNT(*) AS media_count,
            MAX(date_modified) AS latest_modified
        FROM media_files
        WHERE is_private = 0 AND is_trashed = 0
        GROUP BY folder_name
        ORDER BY latest_modified DESC
        """
    )
    fun observeFolders(): Flow<List<FolderSummary>>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND is_favorite = 1
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getFavoriteMediaFirstPage(limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND is_favorite = 1
          AND (date_modified < :lastDate OR (date_modified = :lastDate AND file_hash > :lastHash))
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getFavoriteMediaAfter(lastDate: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT DISTINCT m.* FROM media_files m
        LEFT JOIN media_tags t ON m.file_hash = t.file_hash
        WHERE m.is_private = 0 AND m.is_trashed = 0
        AND (
            m.file_path LIKE '%' || :query || '%'
            OR m.folder_name LIKE '%' || :query || '%'
            OR t.tag_name LIKE '%' || :query || '%'
        )
        ORDER BY m.date_modified DESC, m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun searchPublicMediaFirstPage(query: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT DISTINCT m.* FROM media_files m
        LEFT JOIN media_tags t ON m.file_hash = t.file_hash
        WHERE m.is_private = 0 AND m.is_trashed = 0
        AND (
            m.file_path LIKE '%' || :query || '%'
            OR m.folder_name LIKE '%' || :query || '%'
            OR t.tag_name LIKE '%' || :query || '%'
        )
        AND (m.date_modified < :lastDate OR (m.date_modified = :lastDate AND m.file_hash > :lastHash))
        ORDER BY m.date_modified DESC, m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun searchPublicMediaAfter(query: String, lastDate: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin (keyset-paginated reads, embeddings preserved)
    // =========================================================================

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1 AND is_private = 0
        ORDER BY COALESCE(trashed_at, 0) DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getTrashedMediaFirstPage(limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1 AND is_private = 0
          AND (COALESCE(trashed_at, 0) < :lastTrashedAt OR (COALESCE(trashed_at, 0) = :lastTrashedAt AND file_hash > :lastHash))
        ORDER BY COALESCE(trashed_at, 0) DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getTrashedMediaAfter(lastTrashedAt: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1
        ORDER BY COALESCE(trashed_at, 0) DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getAllTrashedMediaFirstPage(limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1
          AND (COALESCE(trashed_at, 0) < :lastTrashedAt OR (COALESCE(trashed_at, 0) = :lastTrashedAt AND file_hash > :lastHash))
        ORDER BY COALESCE(trashed_at, 0) DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getAllTrashedMediaAfter(lastTrashedAt: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        UPDATE media_files
        SET is_trashed = 1,
            trashed_at = :timestamp,
            media_store_id = NULL,
            original_folder_path = COALESCE(original_folder_path, file_path),
            file_path = :trashFilePath
        WHERE file_hash = :fileHash
        """
    )
    suspend fun markMovedToTrash(
        fileHash: String,
        trashFilePath: String,
        timestamp: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE media_files
        SET is_trashed = 0,
            trashed_at = NULL,
            file_path = :restoredFilePath,
            folder_name = :restoredFolderName,
            original_folder_path = CASE WHEN is_private = 1 THEN original_folder_path ELSE NULL END
        WHERE file_hash = :fileHash
        """
    )
    suspend fun markRestoredFromTrash(
        fileHash: String,
        restoredFilePath: String,
        restoredFolderName: String
    )

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1 AND trashed_at IS NOT NULL AND trashed_at < :expirationCutoff
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getExpiredTrashedMediaPage(expirationCutoff: Long, limit: Int, offset: Int): List<MediaFileEntity>

    suspend fun getExpiredTrashedMedia(expirationCutoff: Long): List<MediaFileEntity> {
        val result = mutableListOf<MediaFileEntity>()
        var offset = 0
        val pageSize = 400
        while (true) {
            val page = getExpiredTrashedMediaPage(expirationCutoff, pageSize, offset)
            if (page.isEmpty()) break
            result.addAll(page)
            if (page.size < pageSize) break
            offset += pageSize
        }
        return result
    }

    @Query("DELETE FROM media_files WHERE file_hash IN (:fileHashes)")
    suspend fun deletePermanentlyByHashes(fileHashes: List<String>)

    // =========================================================================
    // FR-1.5: Biometric Private Vault (.nomedia, keyset-paginated reads)
    // =========================================================================

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 1 AND is_trashed = 0
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getVaultMediaFirstPage(limit: Int): List<MediaFileEntity>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 1 AND is_trashed = 0
          AND (date_modified < :lastDate OR (date_modified = :lastDate AND file_hash > :lastHash))
        ORDER BY date_modified DESC, file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getVaultMediaAfter(lastDate: Long, lastHash: String, limit: Int): List<MediaFileEntity>

    @Query(
        """
        UPDATE media_files
        SET is_private = 1,
            media_store_id = NULL,
            original_folder_path = file_path,
            file_path = :vaultFilePath,
            folder_name = 'Vault (.nomedia)'
        WHERE file_hash = :fileHash
        """
    )
    suspend fun markMovedToVault(fileHash: String, vaultFilePath: String)

    @Query(
        """
        UPDATE media_files
        SET is_private = 0,
            media_store_id = :newMediaStoreId,
            file_path = :restoredFilePath,
            folder_name = :restoredFolderName,
            original_folder_path = NULL
        WHERE file_hash = :fileHash
        """
    )
    suspend fun markRestoredFromVault(
        fileHash: String,
        restoredFilePath: String,
        restoredFolderName: String,
        newMediaStoreId: Long?
    )

    // =========================================================================
    // Hash-Persistent Lookup & Upsert (supports moves, renames, AND duplicate copies!)
    // =========================================================================

    @Query("SELECT * FROM media_files WHERE file_hash = :fileHash LIMIT 1")
    suspend fun getMediaByHash(fileHash: String): MediaFileEntity?

    @Query("SELECT * FROM media_files WHERE file_path = :filePath LIMIT 1")
    suspend fun getMediaByPath(filePath: String): MediaFileEntity?

    @Query("SELECT * FROM media_files WHERE content_hash = :contentHash OR file_hash = :contentHash")
    suspend fun getMediaByContentHash(contentHash: String): List<MediaFileEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMediaIgnore(media: MediaFileEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMediaBatchIgnore(media: List<MediaFileEntity>): List<Long>

    @Query("UPDATE media_files SET is_motion_photo = 1 WHERE file_hash IN (:fileHashes)")
    suspend fun markMotionPhotosBatch(fileHashes: List<String>)

    @Query(
        """
        UPDATE media_files
        SET file_path = :filePath,
            folder_name = :folderName,
            media_store_id = :mediaStoreId,
            date_modified = :dateModified,
            is_private = :isPrivate
        WHERE file_hash = :fileHash
        """
    )
    suspend fun updateMovedFileMetadataOnly(
        fileHash: String,
        filePath: String,
        folderName: String,
        mediaStoreId: Long?,
        dateModified: Long,
        isPrivate: Int
    )

    // =========================================================================
    // Favorites, Batch Actions & Tags/Faces Inspection
    // =========================================================================

    @Query("UPDATE media_files SET is_favorite = :isFavorite WHERE file_hash = :fileHash")
    suspend fun setFavorite(fileHash: String, isFavorite: Int)

    @Query("UPDATE media_files SET is_favorite = :isFavorite WHERE file_hash IN (:fileHashes)")
    suspend fun setFavoritesBatch(fileHashes: List<String>, isFavorite: Int)

    @Query("SELECT * FROM media_tags WHERE file_hash = :fileHash ORDER BY confidence DESC")
    suspend fun getTagsForFile(fileHash: String): List<MediaTagEntity>

    @Query("SELECT * FROM detected_faces WHERE file_hash = :fileHash")
    suspend fun getFacesForFile(fileHash: String): List<DetectedFaceEntity>

    @Query("SELECT COUNT(*) FROM media_files")
    suspend fun getTotalMediaCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTags(tags: List<MediaTagEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFaces(faces: List<DetectedFaceEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClusters(clusters: List<PersonClusterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConstraint(constraint: ClusterConstraintEntity)

    // =========================================================================
    // AI Plugin Embeddings & OOM/Error Quarantine (keyset-paginated)
    // =========================================================================

    @Query(
        """
        SELECT COUNT(*) FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND mime_type LIKE 'image/%'
        """
    )
    suspend fun getPublicImageCount(): Int

    @Query(
        """
        SELECT COUNT(*) FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND mime_type LIKE 'image/%' AND folder_name = :folderName
        """
    )
    suspend fun getPublicImageCountInFolder(folderName: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM media_embeddings e
        INNER JOIN media_files m ON m.file_hash = e.file_hash
        WHERE e.model_id = :modelId AND m.is_private = 0 AND m.is_trashed = 0
        """
    )
    suspend fun getEmbeddedCountForModel(modelId: String): Int

    @Query("SELECT COUNT(*) FROM media_embeddings WHERE model_id = :modelId")
    suspend fun getTotalEmbeddedRowsForModel(modelId: String): Int

    @Query("SELECT COUNT(*) FROM media_indexing_failures WHERE model_id = :modelId")
    suspend fun getFailureCountForModel(modelId: String): Int

    @Query("SELECT * FROM media_indexing_failures WHERE model_id = :modelId ORDER BY failed_at DESC LIMIT 50")
    suspend fun getFailuresForModel(modelId: String): List<com.smartgallery.data.local.entity.IndexingFailureEntity>

    @Query("DELETE FROM media_indexing_failures WHERE model_id = :modelId")
    suspend fun clearFailuresForModel(modelId: String)

    @Query("DELETE FROM media_indexing_failures WHERE file_hash = :fileHash AND model_id = :modelId")
    suspend fun deleteFailureForMedia(fileHash: String, modelId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertIndexingFailure(failure: com.smartgallery.data.local.entity.IndexingFailureEntity)

    @Query(
        """
        SELECT COUNT(*) FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND mime_type LIKE 'image/%'
          AND folder_name NOT IN (:ignoredFolders)
        """
    )
    suspend fun getPublicImageCountExcluding(ignoredFolders: List<String>): Int

    @Query(
        """
        SELECT COUNT(*) FROM media_embeddings e
        INNER JOIN media_files m ON m.file_hash = e.file_hash
        WHERE e.model_id = :modelId AND m.is_private = 0 AND m.is_trashed = 0
          AND m.folder_name NOT IN (:ignoredFolders)
        """
    )
    suspend fun getEmbeddedCountForModelExcluding(
        modelId: String,
        ignoredFolders: List<String>
    ): Int

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
          AND m.file_hash > :lastHash
          AND NOT EXISTS (
              SELECT 1 FROM media_embeddings e
              WHERE e.file_hash = m.file_hash AND e.model_id = :modelId
          )
          AND NOT EXISTS (
              SELECT 1 FROM media_indexing_failures f
              WHERE f.file_hash = m.file_hash AND f.model_id = :modelId
          )
        ORDER BY m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getUnindexedImagesAfter(
        modelId: String,
        lastHash: String,
        limit: Int
    ): List<MediaForIndexingRow>

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
          AND m.folder_name NOT IN (:ignoredFolders)
          AND m.file_hash > :lastHash
          AND NOT EXISTS (
              SELECT 1 FROM media_embeddings e
              WHERE e.file_hash = m.file_hash AND e.model_id = :modelId
          )
          AND NOT EXISTS (
              SELECT 1 FROM media_indexing_failures f
              WHERE f.file_hash = m.file_hash AND f.model_id = :modelId
          )
        ORDER BY m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getUnindexedImagesAfterExcluding(
        modelId: String,
        lastHash: String,
        limit: Int,
        ignoredFolders: List<String>
    ): List<MediaForIndexingRow>

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
          AND m.folder_name = :folderName
          AND m.file_hash > :lastHash
          AND NOT EXISTS (
              SELECT 1 FROM media_embeddings e
              WHERE e.file_hash = m.file_hash AND e.model_id = :modelId
          )
          AND NOT EXISTS (
              SELECT 1 FROM media_indexing_failures f
              WHERE f.file_hash = m.file_hash AND f.model_id = :modelId
          )
        ORDER BY m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getUnindexedImagesInFolderAfter(
        modelId: String,
        folderName: String,
        lastHash: String,
        limit: Int
    ): List<MediaForIndexingRow>

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
        ORDER BY m.date_modified DESC, m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getRecentPublicImages(limit: Int): List<MediaForIndexingRow>

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
          AND m.folder_name = :folderName
        ORDER BY m.date_modified DESC, m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getRecentPublicImagesInFolder(folderName: String, limit: Int): List<MediaForIndexingRow>

    @Query(
        """
        SELECT m.file_hash AS file_hash, m.file_path AS file_path, m.mime_type AS mime_type,
               m.exif_orientation AS exif_orientation, m.width AS width, m.height AS height
        FROM media_files m
        WHERE m.is_private = 0 AND m.is_trashed = 0 AND m.mime_type LIKE 'image/%'
          AND m.exif_orientation IN (5, 6, 7, 8)
        LIMIT 1
        """
    )
    suspend fun findRotatedSampleImage(): MediaForIndexingRow?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEmbeddingsBatch(embeddings: List<com.smartgallery.data.local.entity.MediaEmbeddingEntity>)

    @Query("UPDATE media_files SET index_status = index_status | :bitmask WHERE file_hash IN (:fileHashes)")
    suspend fun markIndexStatusBitBatch(fileHashes: List<String>, bitmask: Int)

    @androidx.room.Transaction
    suspend fun commitEmbeddingsBatch(
        embeddings: List<com.smartgallery.data.local.entity.MediaEmbeddingEntity>,
        bitmask: Int
    ) {
        if (embeddings.isEmpty()) return
        upsertEmbeddingsBatch(embeddings)
        markIndexStatusBitBatch(embeddings.map { it.fileHash }, bitmask)
    }

    @Query("SELECT * FROM media_embeddings WHERE file_hash = :fileHash AND model_id = :modelId LIMIT 1")
    suspend fun getEmbedding(
        fileHash: String,
        modelId: String
    ): com.smartgallery.data.local.entity.MediaEmbeddingEntity?

    @Query(
        """
        SELECT e.file_hash AS file_hash, e.embedding_blob AS embedding_blob
        FROM media_embeddings e
        INNER JOIN media_files m ON m.file_hash = e.file_hash
        WHERE e.model_id = :modelId AND m.is_private = 0 AND m.is_trashed = 0
          AND e.file_hash > :lastHash
        ORDER BY e.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getPublicEmbeddingsAfter(
        modelId: String,
        lastHash: String,
        limit: Int
    ): List<EmbeddingScanRow>

    @Query(
        """
        SELECT e.file_hash AS file_hash, e.embedding_blob AS embedding_blob
        FROM media_embeddings e
        INNER JOIN media_files m ON m.file_hash = e.file_hash
        WHERE e.model_id = :modelId AND m.is_private = 0 AND m.is_trashed = 0
          AND m.folder_name NOT IN (:ignoredFolders)
          AND e.file_hash > :lastHash
        ORDER BY e.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getPublicEmbeddingsAfterExcluding(
        modelId: String,
        lastHash: String,
        limit: Int,
        ignoredFolders: List<String>
    ): List<EmbeddingScanRow>

    @Query(
        """
        SELECT e.file_hash AS file_hash, e.embedding_blob AS embedding_blob
        FROM media_embeddings e
        INNER JOIN media_files m ON m.file_hash = e.file_hash
        WHERE e.model_id = :modelId AND m.is_private = 0 AND m.is_trashed = 0
          AND m.folder_name = :folderName
          AND e.file_hash > :lastHash
        ORDER BY e.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getPublicEmbeddingsInFolderAfter(
        modelId: String,
        folderName: String,
        lastHash: String,
        limit: Int
    ): List<EmbeddingScanRow>

    @Query("DELETE FROM media_embeddings WHERE model_id = :modelId")
    suspend fun deleteEmbeddingsForModel(modelId: String): Int

    @Query("SELECT * FROM media_files WHERE file_hash IN (:fileHashes) AND is_private = 0 AND is_trashed = 0")
    suspend fun getPublicMediaByHashes(fileHashes: List<String>): List<MediaFileEntity>

    @Query("SELECT COALESCE(SUM(LENGTH(embedding_blob)), 0) FROM media_embeddings")
    suspend fun getTotalEmbeddingsBytes(): Long
}

data class MediaForIndexingRow(
    @ColumnInfo(name = "file_hash") val fileHash: String,
    @ColumnInfo(name = "file_path") val filePath: String,
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "exif_orientation") val exifOrientation: Int,
    @ColumnInfo(name = "width") val width: Int,
    @ColumnInfo(name = "height") val height: Int
)

data class EmbeddingScanRow(
    @ColumnInfo(name = "file_hash") val fileHash: String,
    @ColumnInfo(name = "embedding_blob") val embeddingBlob: ByteArray
)
