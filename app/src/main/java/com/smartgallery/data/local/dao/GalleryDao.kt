package com.smartgallery.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
import com.smartgallery.data.local.entity.FolderSummary
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import com.smartgallery.data.local.entity.PersonClusterEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GalleryDao {

    // =========================================================================
    // FR-1.1: Timeline, Folders, Favorites, AI Virtual Albums
    // =========================================================================

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0
        ORDER BY date_modified DESC
        """
    )
    fun observeTimelineMedia(): Flow<List<MediaFileEntity>>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND folder_name = :folderName
        ORDER BY date_modified DESC
        """
    )
    fun observeFolderMedia(folderName: String): Flow<List<MediaFileEntity>>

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
        ORDER BY date_modified DESC
        """
    )
    fun observeFavoriteMedia(): Flow<List<MediaFileEntity>>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 0 AND is_trashed = 0 AND is_2d_illustration = :is2dIllustration
        ORDER BY date_modified DESC
        """
    )
    fun observeMediaByDomain(is2dIllustration: Int): Flow<List<MediaFileEntity>>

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
        ORDER BY m.date_modified DESC
        """
    )
    fun searchPublicMedia(query: String): Flow<List<MediaFileEntity>>

    // =========================================================================
    // FR-1.4: Two-Stage Trash Bin (30-Day Auto-Purge, Embeddings Intact)
    // =========================================================================

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1 AND is_private = 0
        ORDER BY trashed_at DESC
        """
    )
    fun observeTrashedMedia(): Flow<List<MediaFileEntity>>

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_trashed = 1
        ORDER BY trashed_at DESC
        """
    )
    fun observeAllTrashedMedia(): Flow<List<MediaFileEntity>>

    @Query(
        """
        UPDATE media_files
        SET is_trashed = 1, trashed_at = :timestamp
        WHERE file_hash IN (:fileHashes)
        """
    )
    suspend fun moveToTrash(fileHashes: List<String>, timestamp: Long = System.currentTimeMillis())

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
        SET is_trashed = 0, trashed_at = NULL
        WHERE file_hash IN (:fileHashes)
        """
    )
    suspend fun restoreFromTrash(fileHashes: List<String>)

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
        """
    )
    suspend fun getExpiredTrashedMedia(expirationCutoff: Long): List<MediaFileEntity>

    @Query("DELETE FROM media_files WHERE file_hash IN (:fileHashes)")
    suspend fun deletePermanentlyByHashes(fileHashes: List<String>)

    // =========================================================================
    // FR-1.5: Biometric Private Vault (.nomedia, Zero Re-Indexing)
    // =========================================================================

    @Query(
        """
        SELECT * FROM media_files
        WHERE is_private = 1 AND is_trashed = 0
        ORDER BY date_modified DESC
        """
    )
    fun observeVaultMedia(): Flow<List<MediaFileEntity>>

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
    // Section 3.1 & FR-2.1: Hash-Persistent Upsert (Skip AI on Move/Rename!)
    // =========================================================================

    @Query("SELECT * FROM media_files WHERE file_hash = :fileHash LIMIT 1")
    suspend fun getMediaByHash(fileHash: String): MediaFileEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMediaIgnore(media: MediaFileEntity): Long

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

    /**
     * Blueprint Section 3.1 Step 1:
     * "Hash exists in DB? -> YES: Update file_path / is_private flag only (Skip AI!)"
     */
    @Transaction
    suspend fun upsertMediaPreservingAiIndex(incoming: MediaFileEntity): Boolean {
        val existing = getMediaByHash(incoming.fileHash)
        return if (existing != null) {
            updateMovedFileMetadataOnly(
                fileHash = incoming.fileHash,
                filePath = incoming.filePath,
                folderName = incoming.folderName,
                mediaStoreId = incoming.mediaStoreId,
                dateModified = incoming.dateModified,
                isPrivate = existing.isPrivate
            )
            false // Existing hash matched -> AI pipeline skipped!
        } else {
            insertMediaIgnore(incoming)
            true // Newly ingested content hash
        }
    }

    // =========================================================================
    // FR-1.1 / FR-1.3: Favorites, File Ops & Tags/Faces Inspection
    // =========================================================================

    @Query("UPDATE media_files SET is_favorite = :isFavorite WHERE file_hash = :fileHash")
    suspend fun setFavorite(fileHash: String, isFavorite: Int)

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
}
