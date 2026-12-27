package com.smartgallery.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Index Bitmask Flags (Blueprint Section 6: media_files.index_status).
 */
object IndexStatusBitmask {
    const val NONE = 0
    const val CLIP_EMBEDDED = 1       // 1 = MobileCLIP-S2 512-d vector indexed
    const val WD14_TAGGED = 2         // 2 = wd-vit-tagger-v3 character/general tags extracted
    const val FACE_DETECTED = 4       // 4 = YOLOv11n + SCRFD head/face detection completed
    const val FACE_EMBEDDED = 8       // 8 = Dual-Head AdaFace / 2D Crop embedding indexed
    const val OCR_EXTRACTED = 16      // 16 = PP-OCRv6 text extraction completed (including textless photos)
    const val FULL_INDEXED = CLIP_EMBEDDED or WD14_TAGGED or FACE_DETECTED or FACE_EMBEDDED
}

/**
 * 1. Core Media Table (Blueprint Section 6).
 * Keyed by xxHash64 so moves, renames, Trash staging, or Vault transfers never break links.
 */
@Serializable
@Entity(
    tableName = "media_files",
    indices = [
        Index(value = ["content_hash"]),
        Index(value = ["file_path"]),
        Index(value = ["folder_name"]),
        Index(value = ["date_modified"]),
        Index(value = ["is_private", "is_trashed"])
    ]
)
data class MediaFileEntity(
    @PrimaryKey
    @ColumnInfo(name = "file_hash")
    val fileHash: String,                        // Unique row key (xxHash64 for original, path-salted xxHash64 for duplicates)

    @ColumnInfo(name = "content_hash", defaultValue = "")
    val contentHash: String = fileHash,          // Canonical xxHash64 content hash shared across moves, renames & copies

    @ColumnInfo(name = "media_store_id")
    val mediaStoreId: Long? = null,              // Nullable (null when inside Private Vault)

    @ColumnInfo(name = "file_path")
    val filePath: String,

    @ColumnInfo(name = "folder_name")
    val folderName: String,

    @ColumnInfo(name = "mime_type")
    val mimeType: String,

    @ColumnInfo(name = "width")
    val width: Int,

    @ColumnInfo(name = "height")
    val height: Int,

    @ColumnInfo(name = "exif_orientation", defaultValue = "1")
    val exifOrientation: Int = 1,

    @ColumnInfo(name = "date_modified")
    val dateModified: Long,

    @ColumnInfo(name = "is_private", defaultValue = "0")
    val isPrivate: Int = 0,                      // 1 = In Biometric Private Vault (.nomedia)

    @ColumnInfo(name = "is_trashed", defaultValue = "0")
    val isTrashed: Int = 0,                      // 1 = In Two-Stage Trash Bin

    @ColumnInfo(name = "trashed_at")
    val trashedAt: Long? = null,

    @ColumnInfo(name = "is_2d_illustration", defaultValue = "0")
    val is2dIllustration: Int = 0,               // Set by WD14 domain check (0=3D Human/Cosplay, 1=2D Art)

    @ColumnInfo(name = "index_status", defaultValue = "0")
    val indexStatus: Int = 0,                    // Bitmask: 1=CLIP, 2=WD14, 4=FaceDet, 8=FaceEmb

    // Additional Module 1 gallery attributes (FR-1.1, FR-1.2, FR-1.5)
    @ColumnInfo(name = "is_favorite", defaultValue = "0")
    val isFavorite: Int = 0,

    @ColumnInfo(name = "file_size", defaultValue = "0")
    val fileSize: Long = 0L,

    @ColumnInfo(name = "is_motion_photo", defaultValue = "0")
    val isMotionPhoto: Int = 0,                  // 1 = Embedded Motion Photo video payload

    @ColumnInfo(name = "original_folder_path")
    val originalFolderPath: String? = null       // Preserved when moved to Vault or Trash for 1-tap restore
)

/**
 * 2. Detected Faces / Heads Table (Blueprint Section 6).
 */
@Serializable
@Entity(
    tableName = "detected_faces",
    foreignKeys = [
        ForeignKey(
            entity = MediaFileEntity::class,
            parentColumns = ["file_hash"],
            childColumns = ["file_hash"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = PersonClusterEntity::class,
            parentColumns = ["cluster_id"],
            childColumns = ["cluster_id"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["file_hash"]),
        Index(value = ["cluster_id"])
    ]
)
data class DetectedFaceEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "face_id")
    val faceId: Long = 0L,

    @ColumnInfo(name = "file_hash")
    val fileHash: String,

    @ColumnInfo(name = "bbox_x1")
    val bboxX1: Float,                           // Normalized [0.0 - 1.0] coordinates

    @ColumnInfo(name = "bbox_y1")
    val bboxY1: Float,

    @ColumnInfo(name = "bbox_x2")
    val bboxX2: Float,

    @ColumnInfo(name = "bbox_y2")
    val bboxY2: Float,

    @ColumnInfo(name = "landmarks_json")
    val landmarksJson: String? = null,           // 5-point [x,y] array (nullable for manual/head fallback)

    @ColumnInfo(name = "det_score")
    val detScore: Float,

    @ColumnInfo(name = "is_manual_box", defaultValue = "0")
    val isManualBox: Int = 0,                    // 1 = Drawn by user

    @ColumnInfo(name = "domain_type")
    val domainType: Int,                         // 0 = 3D Biometric, 1 = 2D Illustration

    @ColumnInfo(name = "cluster_id")
    val clusterId: Long? = null,

    @ColumnInfo(name = "is_cluster_locked", defaultValue = "0")
    val isClusterLocked: Int = 0                 // 1 = User manually assigned/verified this face
)

/**
 * 3. Person & Character Clusters Table (Blueprint Section 6).
 */
@Entity(
    tableName = "person_clusters",
    indices = [Index(value = ["domain_type"])]
)
data class PersonClusterEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "cluster_id")
    val clusterId: Long = 0L,

    @ColumnInfo(name = "cluster_name")
    val clusterName: String? = null,             // User label (e.g., "Cosplayer A" or "Makima")

    @ColumnInfo(name = "domain_type")
    val domainType: Int,                         // 0 = 3D Person/Cosplayer, 1 = 2D Character/OC

    @ColumnInfo(name = "cover_face_id")
    val coverFaceId: Long? = null,

    @ColumnInfo(name = "centroid_blob", typeAffinity = ColumnInfo.BLOB)
    val centroidBlob: ByteArray,                 // 512-d float32 L2-normalized centroid vector

    @ColumnInfo(name = "face_count", defaultValue = "0")
    val faceCount: Int = 0,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long
)

/**
 * 4. Human-in-the-Loop Constraint Graph (Survives Re-Indexing) (Blueprint Section 6).
 */
@Entity(
    tableName = "cluster_constraints",
    foreignKeys = [
        ForeignKey(
            entity = DetectedFaceEntity::class,
            parentColumns = ["face_id"],
            childColumns = ["face_id_a"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = DetectedFaceEntity::class,
            parentColumns = ["face_id"],
            childColumns = ["face_id_b"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["face_id_a"]),
        Index(value = ["face_id_b"])
    ]
)
data class ClusterConstraintEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "constraint_id")
    val constraintId: Long = 0L,

    @ColumnInfo(name = "face_id_a")
    val faceIdA: Long,

    @ColumnInfo(name = "face_id_b")
    val faceIdB: Long,

    @ColumnInfo(name = "constraint_type")
    val constraintType: Int                      // 1 = MUST_LINK, -1 = CANNOT_LINK
)

/**
 * 5. Character & Aesthetic Tags (From wd-vit-tagger-v3) (Blueprint Section 6).
 */
@Serializable
@Entity(
    tableName = "media_tags",
    primaryKeys = ["file_hash", "tag_name"],
    foreignKeys = [
        ForeignKey(
            entity = MediaFileEntity::class,
            parentColumns = ["file_hash"],
            childColumns = ["file_hash"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["tag_name"]),
        Index(value = ["tag_category"])
    ]
)
data class MediaTagEntity(
    @ColumnInfo(name = "file_hash")
    val fileHash: String,

    @ColumnInfo(name = "tag_name")
    val tagName: String,                         // e.g., "raiden_shogun", "red_eyes", "cosplay"

    @ColumnInfo(name = "tag_category")
    val tagCategory: Int,                        // 0 = General, 4 = Character, 9 = Rating/Domain

    @ColumnInfo(name = "confidence")
    val confidence: Float
)

/**
 * 6. Variant-tagged Embedding Vectors (normalized across any future AI model plugin without ALTER TABLE).
 * Keyed by (file_hash, model_id) so S0 and S2 spaces never mix, and deleting or adding plugins
 * never requires a Room schema migration.
 */
@Entity(
    tableName = "media_embeddings",
    primaryKeys = ["file_hash", "model_id"],
    foreignKeys = [
        ForeignKey(
            entity = MediaFileEntity::class,
            parentColumns = ["file_hash"],
            childColumns = ["file_hash"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["model_id"]),
        Index(value = ["file_hash"])
    ]
)
data class MediaEmbeddingEntity(
    @ColumnInfo(name = "file_hash")
    val fileHash: String,

    @ColumnInfo(name = "model_id")
    val modelId: String,

    @ColumnInfo(name = "dim")
    val dim: Int,

    @ColumnInfo(name = "embedding_blob", typeAffinity = ColumnInfo.BLOB)
    val embeddingBlob: ByteArray,

    @ColumnInfo(name = "indexed_at")
    val indexedAt: Long
)

/**
 * 7. Persistent per-model indexing failure / OOM quarantine table so crashing or corrupt images
 * are skipped across restarts instead of looping infinitely.
 */
@Entity(
    tableName = "media_indexing_failures",
    primaryKeys = ["file_hash", "model_id"],
    foreignKeys = [
        ForeignKey(
            entity = MediaFileEntity::class,
            parentColumns = ["file_hash"],
            childColumns = ["file_hash"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["model_id"])
    ]
)
data class IndexingFailureEntity(
    @ColumnInfo(name = "file_hash")
    val fileHash: String,

    @ColumnInfo(name = "model_id")
    val modelId: String,

    @ColumnInfo(name = "reason")
    val reason: String,

    @ColumnInfo(name = "failed_at")
    val failedAt: Long,

    @ColumnInfo(name = "attempts", defaultValue = "1")
    val attempts: Int = 1
)

/**
 * 8. Text-only OCR output per media item (no bounding boxes stored).
 * Uses an integer autoincrement PK required for `@Fts4` `rowid` content syncing, plus a unique
 * `file_hash` index. Never use `OnConflictStrategy.REPLACE` — upsert while reusing `id` so FTS
 * triggers never leave stale index entries.
 */
@Entity(
    tableName = "media_ocr",
    foreignKeys = [
        ForeignKey(
            entity = MediaFileEntity::class,
            parentColumns = ["file_hash"],
            childColumns = ["file_hash"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["file_hash"], unique = true),
        Index(value = ["model_id"])
    ]
)
data class MediaOcrEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0,

    @ColumnInfo(name = "file_hash")
    val fileHash: String,

    @ColumnInfo(name = "model_id")
    val modelId: String,

    @ColumnInfo(name = "full_text")
    val fullText: String,

    @ColumnInfo(name = "word_count")
    val wordCount: Int,

    @ColumnInfo(name = "avg_confidence")
    val avgConfidence: Float,

    @ColumnInfo(name = "extracted_at")
    val extractedAt: Long
)

/**
 * 9. External-content FTS4 index mirroring `media_ocr.full_text` with the `unicode61` tokenizer.
 */
@Fts4(
    contentEntity = MediaOcrEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61
)
@Entity(tableName = "media_ocr_fts")
data class MediaOcrFtsEntity(
    @ColumnInfo(name = "full_text")
    val fullText: String
)

/**
 * Projection for Folder Grid View (FR-1.1).
 */
data class FolderSummary(
    @ColumnInfo(name = "folder_name") val folderName: String,
    @ColumnInfo(name = "cover_path") val coverPath: String,
    @ColumnInfo(name = "cover_hash") val coverHash: String,
    @ColumnInfo(name = "media_count") val mediaCount: Int,
    @ColumnInfo(name = "latest_modified") val latestModified: Long
)

/**
 * Non-destructive EXIF & Technical Metadata summary (FR-1.2, FR-1.3 & Section 7.3).
 */
data class ExifMetadata(
    val fileHash: String,
    val fileName: String,
    val filePath: String,
    val folderName: String,
    val mimeType: String,
    val resolution: String,
    val fileSizeFormatted: String,
    val exifOrientationLabel: String,
    val cameraMakeModel: String,
    val lensAndFocalLength: String,
    val exposureDetails: String,
    val colorSpace: String,
    val isMotionPhoto: Boolean,
    val is10BitHeicOrAvif: Boolean,
    val indexBitmaskSummary: String,
    val tags: List<MediaTagEntity> = emptyList(),
    val faceCount: Int = 0
)
