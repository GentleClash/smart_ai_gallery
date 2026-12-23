package com.smartgallery.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
import com.smartgallery.data.local.entity.IndexStatusBitmask
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import com.smartgallery.data.local.entity.PersonClusterEntity

@Database(
    entities = [
        MediaFileEntity::class,
        DetectedFaceEntity::class,
        PersonClusterEntity::class,
        ClusterConstraintEntity::class,
        MediaTagEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class SmartGalleryDatabase : RoomDatabase() {

    abstract fun galleryDao(): GalleryDao

    companion object {
        private const val DB_NAME = "smart_ai_gallery.db"

        @Volatile
        private var INSTANCE: SmartGalleryDatabase? = null

        fun getInstance(context: Context): SmartGalleryDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: buildDatabase(context.applicationContext).also { INSTANCE = it }
            }
        }

        private fun buildDatabase(context: Context): SmartGalleryDatabase {
            return Room.databaseBuilder(
                context,
                SmartGalleryDatabase::class.java,
                DB_NAME
            )
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }

        /**
         * Seeds initial multi-domain showcase records if the device MediaStore is empty
         * so all Module 1 features (Folders, Deep-Zoom EXIF, Locate in Folder, Vault, Trash)
         * can be inspected immediately on fresh emulators.
         */
        suspend fun ensureInitialSeedIfEmpty(dao: GalleryDao) {
            if (dao.getTotalMediaCount() > 0) return

            val now = System.currentTimeMillis()
            val seedItems = listOf(
                MediaFileEntity(
                    fileHash = "9f8e7d6c5b4a3210",
                    mediaStoreId = 1001L,
                    filePath = "/storage/emulated/0/DCIM/Camera/20261018_Cosplay_Raiden_01.jpg",
                    folderName = "Camera",
                    mimeType = "image/jpeg",
                    width = 4000,
                    height = 6000,
                    exifOrientation = 1,
                    dateModified = now - 3_600_000L,
                    isPrivate = 0,
                    isTrashed = 0,
                    is2dIllustration = 0,
                    indexStatus = IndexStatusBitmask.FULL_INDEXED,
                    isFavorite = 1,
                    fileSize = 14_820_400L,
                    isMotionPhoto = 1
                ),
                MediaFileEntity(
                    fileHash = "4a7b8c9d1e2f3051",
                    mediaStoreId = 1002L,
                    filePath = "/storage/emulated/0/Pictures/CosplayShoots/Makima_Studio_RAW.heic",
                    folderName = "CosplayShoots",
                    mimeType = "image/heic",
                    width = 4500,
                    height = 6000,
                    exifOrientation = 1,
                    dateModified = now - 7_200_000L,
                    isPrivate = 0,
                    isTrashed = 0,
                    is2dIllustration = 0,
                    indexStatus = IndexStatusBitmask.FULL_INDEXED,
                    isFavorite = 1,
                    fileSize = 18_340_120L,
                    isMotionPhoto = 0
                ),
                MediaFileEntity(
                    fileHash = "7c2d9e1a4f6b8033",
                    mediaStoreId = 1003L,
                    filePath = "/storage/emulated/0/Pictures/Illustrations_2D/Raiden_Shogun_KeyVisual.png",
                    folderName = "Illustrations_2D",
                    mimeType = "image/png",
                    width = 3840,
                    height = 5120,
                    exifOrientation = 1,
                    dateModified = now - 14_400_000L,
                    isPrivate = 0,
                    isTrashed = 0,
                    is2dIllustration = 1,
                    indexStatus = IndexStatusBitmask.FULL_INDEXED,
                    isFavorite = 0,
                    fileSize = 11_204_880L,
                    isMotionPhoto = 0
                ),
                MediaFileEntity(
                    fileHash = "2e5f8a3c9b1d4077",
                    mediaStoreId = 1004L,
                    filePath = "/storage/emulated/0/DCIM/Camera/20261017_Street_Portrait.jpg",
                    folderName = "Camera",
                    mimeType = "image/jpeg",
                    width = 4000,
                    height = 5000,
                    exifOrientation = 6,
                    dateModified = now - 28_800_000L,
                    isPrivate = 0,
                    isTrashed = 0,
                    is2dIllustration = 0,
                    indexStatus = IndexStatusBitmask.FULL_INDEXED,
                    isFavorite = 0,
                    fileSize = 9_650_000L,
                    isMotionPhoto = 1
                ),
                MediaFileEntity(
                    fileHash = "6d1a9f4e8c2b7099",
                    mediaStoreId = 1005L,
                    filePath = "/storage/emulated/0/Pictures/Illustrations_2D/OC_Cyberpunk_Concept.webp",
                    folderName = "Illustrations_2D",
                    mimeType = "image/webp",
                    width = 3200,
                    height = 4800,
                    exifOrientation = 1,
                    dateModified = now - 43_200_000L,
                    isPrivate = 0,
                    isTrashed = 0,
                    is2dIllustration = 1,
                    indexStatus = IndexStatusBitmask.CLIP_EMBEDDED or IndexStatusBitmask.WD14_TAGGED,
                    isFavorite = 1,
                    fileSize = 6_410_200L,
                    isMotionPhoto = 0
                )
            )

            seedItems.forEach { dao.upsertMediaPreservingAiIndex(it) }

            dao.insertTags(
                listOf(
                    MediaTagEntity("9f8e7d6c5b4a3210", "raiden_shogun", 4, 0.96f),
                    MediaTagEntity("9f8e7d6c5b4a3210", "cosplay", 0, 0.98f),
                    MediaTagEntity("9f8e7d6c5b4a3210", "purple_hair", 0, 0.94f),
                    MediaTagEntity("4a7b8c9d1e2f3051", "makima_(chainsaw_man)", 4, 0.97f),
                    MediaTagEntity("4a7b8c9d1e2f3051", "circle_lenses", 0, 0.91f),
                    MediaTagEntity("7c2d9e1a4f6b8033", "raiden_shogun", 4, 0.99f),
                    MediaTagEntity("7c2d9e1a4f6b8033", "2d_illustration", 9, 0.99f),
                    MediaTagEntity("6d1a9f4e8c2b7099", "original_character", 4, 0.92f),
                    MediaTagEntity("6d1a9f4e8c2b7099", "neon_lighting", 0, 0.89f)
                )
            )
        }
    }
}
