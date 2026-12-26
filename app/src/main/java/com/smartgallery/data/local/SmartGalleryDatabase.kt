package com.smartgallery.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
import com.smartgallery.data.local.entity.IndexingFailureEntity
import com.smartgallery.data.local.entity.MediaEmbeddingEntity
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaTagEntity
import com.smartgallery.data.local.entity.PersonClusterEntity

@Database(
    entities = [
        MediaFileEntity::class,
        DetectedFaceEntity::class,
        PersonClusterEntity::class,
        ClusterConstraintEntity::class,
        MediaTagEntity::class,
        MediaEmbeddingEntity::class,
        IndexingFailureEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class SmartGalleryDatabase : RoomDatabase() {

    abstract fun galleryDao(): GalleryDao

    companion object {
        private const val DB_NAME = "smart_ai_gallery.db"

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_embeddings` (
                        `file_hash` TEXT NOT NULL,
                        `model_id` TEXT NOT NULL,
                        `dim` INTEGER NOT NULL,
                        `embedding_blob` BLOB NOT NULL,
                        `indexed_at` INTEGER NOT NULL,
                        PRIMARY KEY(`file_hash`, `model_id`),
                        FOREIGN KEY(`file_hash`) REFERENCES `media_files`(`file_hash`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_embeddings_model_id` ON `media_embeddings` (`model_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_embeddings_file_hash` ON `media_embeddings` (`file_hash`)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_indexing_failures` (
                        `file_hash` TEXT NOT NULL,
                        `model_id` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `failed_at` INTEGER NOT NULL,
                        `attempts` INTEGER NOT NULL DEFAULT 1,
                        PRIMARY KEY(`file_hash`, `model_id`),
                        FOREIGN KEY(`file_hash`) REFERENCES `media_files`(`file_hash`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_indexing_failures_model_id` ON `media_indexing_failures` (`model_id`)")
            }
        }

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
                .addMigrations(MIGRATION_2_3)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
