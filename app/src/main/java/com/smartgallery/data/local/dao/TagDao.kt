package com.smartgallery.data.local.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.smartgallery.core.tags.TagNormalizer
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import kotlinx.coroutines.flow.Flow

data class TagSummary(
    @ColumnInfo(name = "tag_name") val tagName: String,
    @ColumnInfo(name = "count") val count: Int,
    @ColumnInfo(name = "cover_file_path") val coverFilePath: String,
    @ColumnInfo(name = "cover_date_modified") val coverDateModified: Long
)

data class FileTagMatchRow(
    @ColumnInfo(name = "file_hash") val fileHash: String,
    @ColumnInfo(name = "tag_name") val tagName: String
)

/**
 * Dedicated DAO for the existing `media_tags` table (SmartGalleryDatabase v4 — no migration needed).
 */
@Dao
interface TagDao {

    @Query(
        """
        SELECT * FROM media_tags
        WHERE file_hash = :fileHash
        ORDER BY tag_category ASC, tag_name ASC
        """
    )
    fun observeTagsForFile(fileHash: String): Flow<List<MediaTagEntity>>

    @Query(
        """
        SELECT * FROM media_tags
        WHERE file_hash = :fileHash AND tag_category = :category
        ORDER BY tag_name ASC
        """
    )
    suspend fun getTagsForFileByCategory(fileHash: String, category: Int): List<MediaTagEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTagIgnore(tag: MediaTagEntity): Long

    @Query(
        """
        DELETE FROM media_tags
        WHERE file_hash = :fileHash AND tag_name = :tagName AND tag_category = :category
        """
    )
    suspend fun deleteTagForFile(fileHash: String, tagName: String, category: Int): Int

    @Query(
        """
        SELECT
            t.tag_name AS tag_name,
            COUNT(DISTINCT m.file_hash) AS count,
            (
                SELECT m2.file_path
                FROM media_tags t2
                INNER JOIN media_files m2 ON m2.file_hash = t2.file_hash
                WHERE t2.tag_name = t.tag_name
                  AND t2.tag_category = :category
                  AND m2.is_private = 0
                  AND m2.is_trashed = 0
                ORDER BY m2.date_modified DESC, m2.file_hash ASC
                LIMIT 1
            ) AS cover_file_path,
            MAX(m.date_modified) AS cover_date_modified
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_category = :category
          AND m.is_private = 0
          AND m.is_trashed = 0
        GROUP BY t.tag_name
        ORDER BY count DESC, t.tag_name ASC
        """
    )
    fun observeTagSummaries(category: Int = TagNormalizer.MANUAL_TAG_CATEGORY): Flow<List<TagSummary>>

    @Query(
        """
        SELECT DISTINCT m.file_hash
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_name LIKE :escapedPrefix || '%' ESCAPE '\'
          AND m.is_private = 0
          AND m.is_trashed = 0
        ORDER BY m.date_modified DESC, m.file_hash ASC
        LIMIT :limit
        """
    )
    suspend fun getPublicHashesByTagPrefix(escapedPrefix: String, limit: Int): List<String>

    @Query(
        """
        SELECT DISTINCT m.file_hash
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_name = :tagName
          AND m.is_private = 0
          AND m.is_trashed = 0
        ORDER BY m.date_modified DESC, m.file_hash ASC
        """
    )
    suspend fun getPublicHashesForExactTag(tagName: String): List<String>

    @Query(
        """
        SELECT file_hash, tag_name
        FROM media_tags
        WHERE file_hash IN (:hashes)
        ORDER BY tag_category ASC, tag_name ASC
        """
    )
    suspend fun getTagNamesMatching(hashes: List<String>): List<FileTagMatchRow>

    @Query(
        """
        SELECT DISTINCT t.file_hash
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_name IN (:tags)
          AND m.is_private = 0
          AND m.is_trashed = 0
        GROUP BY t.file_hash
        HAVING COUNT(DISTINCT t.tag_name) = :count
        """
    )
    suspend fun getHashesMatchingMustTags(tags: List<String>, count: Int): List<String>

    @Query(
        """
        SELECT DISTINCT t.file_hash
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_name IN (:tags)
          AND m.is_private = 0
          AND m.is_trashed = 0
        """
    )
    suspend fun getHashesMatchingMayTags(tags: List<String>): List<String>

    @Query(
        """
        SELECT DISTINCT m.*
        FROM media_tags t
        INNER JOIN media_files m ON m.file_hash = t.file_hash
        WHERE t.tag_name = :tagName
          AND m.is_private = 0
          AND m.is_trashed = 0
        ORDER BY m.date_modified DESC, m.file_hash ASC
        """
    )
    suspend fun getPublicMediaForTag(tagName: String): List<MediaFileEntity>

    @Query(
        """
        DELETE FROM media_tags
        WHERE tag_name = :oldName
          AND tag_category = :category
          AND file_hash IN (
              SELECT file_hash FROM media_tags WHERE tag_name = :newName
          )
        """
    )
    suspend fun deleteCollidingTagsForRename(oldName: String, newName: String, category: Int): Int

    @Query(
        """
        UPDATE media_tags
        SET tag_name = :newName
        WHERE tag_name = :oldName AND tag_category = :category
        """
    )
    suspend fun updateTagName(oldName: String, newName: String, category: Int): Int

    /**
     * Merge-safe global tag rename: deletes rows in [category] that would collide with an existing
     * [newName] row on the same `file_hash` (PK is `(file_hash, tag_name)`), then renames the rest.
     */
    @Transaction
    suspend fun renameTag(oldName: String, newName: String, category: Int) {
        if (oldName == newName) return
        deleteCollidingTagsForRename(oldName, newName, category)
        updateTagName(oldName, newName, category)
    }

    @Query("DELETE FROM media_tags WHERE tag_name = :tagName AND tag_category = :category")
    suspend fun deleteTagGlobally(tagName: String, category: Int): Int
}
