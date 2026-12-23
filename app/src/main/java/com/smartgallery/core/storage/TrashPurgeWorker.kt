package com.smartgallery.core.storage

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smartgallery.data.local.SmartGalleryDatabase
import java.util.concurrent.TimeUnit

/**
 * Daily WorkManager task enforcing the 30-day auto-purge retention policy for Two-Stage Trash (FR-1.4).
 */
class TrashPurgeWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return runCatching {
            val dao = SmartGalleryDatabase.getInstance(applicationContext).galleryDao()
            TrashManager(applicationContext, dao).purgeExpiredTrash(retentionDays = RETENTION_DAYS)
            Result.success()
        }.getOrElse { Result.retry() }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "smart_gallery_trash_auto_purge"
        const val RETENTION_DAYS = 30

        fun schedulePeriodicPurge(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrashPurgeWorker>(1, TimeUnit.DAYS)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
