package com.smartgallery.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.dao.TagDao
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
import com.smartgallery.data.local.entity.IndexingFailureEntity
import com.smartgallery.data.local.entity.MediaEmbeddingEntity
import com.smartgallery.data.local.entity.MediaFileEntity
import com.smartgallery.data.local.entity.MediaOcrEntity
import com.smartgallery.data.local.entity.MediaOcrFtsEntity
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
        IndexingFailureEntity::class,
        MediaOcrEntity::class,
        MediaOcrFtsEntity::class
    ],
    version = 4,
    exportSchema = false
)
abstract class SmartGalleryDatabase : RoomDatabase() {

    abstract fun galleryDao(): GalleryDao
    abstract fun tagDao(): TagDao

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

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `media_ocr` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `file_hash` TEXT NOT NULL, `model_id` TEXT NOT NULL, `full_text` TEXT NOT NULL, `word_count` INTEGER NOT NULL, `avg_confidence` REAL NOT NULL, `extracted_at` INTEGER NOT NULL, FOREIGN KEY(`file_hash`) REFERENCES `media_files`(`file_hash`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_media_ocr_file_hash` ON `media_ocr` (`file_hash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_media_ocr_model_id` ON `media_ocr` (`model_id`)")
                db.execSQL(
                    "CREATE VIRTUAL TABLE IF NOT EXISTS `media_ocr_fts` USING FTS4(`full_text` TEXT NOT NULL, tokenize=unicode61, content=`media_ocr`)"
                )
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_ocr_fts_BEFORE_UPDATE BEFORE UPDATE ON `media_ocr` BEGIN DELETE FROM `media_ocr_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_ocr_fts_BEFORE_DELETE BEFORE DELETE ON `media_ocr` BEGIN DELETE FROM `media_ocr_fts` WHERE `docid`=OLD.`rowid`; END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_ocr_fts_AFTER_UPDATE AFTER UPDATE ON `media_ocr` BEGIN INSERT INTO `media_ocr_fts`(`docid`, `full_text`) VALUES (NEW.`rowid`, NEW.`full_text`); END")
                db.execSQL("CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_media_ocr_fts_AFTER_INSERT AFTER INSERT ON `media_ocr` BEGIN INSERT INTO `media_ocr_fts`(`docid`, `full_text`) VALUES (NEW.`rowid`, NEW.`full_text`); END")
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
                .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .fallbackToDestructiveMigrationFrom(dropAllTables = true, 1)
                .build()
        }
    }
}
