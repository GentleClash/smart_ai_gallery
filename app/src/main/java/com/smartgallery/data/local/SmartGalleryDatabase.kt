package com.smartgallery.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.ClusterConstraintEntity
import com.smartgallery.data.local.entity.DetectedFaceEntity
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
    version = 2,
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
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
