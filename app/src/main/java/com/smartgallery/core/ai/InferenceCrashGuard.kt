package com.smartgallery.core.ai

import android.content.Context
import com.smartgallery.data.local.dao.GalleryDao
import com.smartgallery.data.local.entity.IndexingFailureEntity

data class CrashGuardStatus(
    val consecutiveCrashes: Int = 0,
    val disabledModelId: String? = null,
    val lastReason: String? = null
)

/**
 * Synchronous crash/OOM circuit breaker for on-device ONNX inference.
 *
 * Uses `SharedPreferences.commit()` immediately before and after each native inference call so even
 * a hard SIGKILL/LMK OOM process death lets the next launch identify and skip the culprit image.
 * Two consecutive crashes/OOMs halt indexing for that variant and advise trying a lighter model (e.g., S0).
 */
class InferenceCrashGuard(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun markInFlight(modelId: String, fileHash: String) {
        prefs.edit()
            .putString(KEY_IN_FLIGHT_MODEL, modelId)
            .putString(KEY_IN_FLIGHT_HASH, fileHash)
            .commit()
    }

    fun clearInFlightSuccess() {
        prefs.edit()
            .remove(KEY_IN_FLIGHT_MODEL)
            .remove(KEY_IN_FLIGHT_HASH)
            .putInt(KEY_CONSECUTIVE_CRASHES, 0)
            .commit()
    }

    fun clearInFlightOnly() {
        prefs.edit()
            .remove(KEY_IN_FLIGHT_MODEL)
            .remove(KEY_IN_FLIGHT_HASH)
            .commit()
    }

    suspend fun recoverFromPreviousCrash(dao: GalleryDao, activeModelId: String): String? {
        val modelId = prefs.getString(KEY_IN_FLIGHT_MODEL, null) ?: return null
        val fileHash = prefs.getString(KEY_IN_FLIGHT_HASH, null) ?: return null
        clearInFlightOnly()
        return recordFailure(
            dao = dao,
            modelId = modelId,
            fileHash = fileHash,
            reason = "Process terminated mid-inference (possible native OOM or crash)"
        ).also {
            if (modelId == activeModelId) {
                // status already updated in prefs
            }
        }
    }

    suspend fun recordFailure(
        dao: GalleryDao,
        modelId: String,
        fileHash: String,
        reason: String
    ): String {
        val nextCount = prefs.getInt(KEY_CONSECUTIVE_CRASHES, 0) + 1
        val disableModel = nextCount >= MAX_CONSECUTIVE_CRASHES
        prefs.edit()
            .putInt(KEY_CONSECUTIVE_CRASHES, nextCount)
            .putString(KEY_LAST_REASON, reason)
            .apply {
                if (disableModel) putString(KEY_DISABLED_MODEL_ID, modelId)
            }
            .commit()

        runCatching {
            dao.upsertIndexingFailure(
                IndexingFailureEntity(
                    fileHash = fileHash,
                    modelId = modelId,
                    reason = reason.take(240),
                    failedAt = System.currentTimeMillis(),
                    attempts = 1
                )
            )
        }
        return if (disableModel) {
            "Stopped after $nextCount consecutive failures/OOMs. This device may not have enough RAM for this model variant (try S0 if on S2), or it may be a plugin bug."
        } else {
            reason
        }
    }

    fun getStatus(): CrashGuardStatus = CrashGuardStatus(
        consecutiveCrashes = prefs.getInt(KEY_CONSECUTIVE_CRASHES, 0),
        disabledModelId = prefs.getString(KEY_DISABLED_MODEL_ID, null),
        lastReason = prefs.getString(KEY_LAST_REASON, null)
    )

    fun isModelDisabled(modelId: String): Boolean =
        prefs.getString(KEY_DISABLED_MODEL_ID, null) == modelId

    fun reset() {
        prefs.edit()
            .remove(KEY_IN_FLIGHT_MODEL)
            .remove(KEY_IN_FLIGHT_HASH)
            .remove(KEY_CONSECUTIVE_CRASHES)
            .remove(KEY_DISABLED_MODEL_ID)
            .remove(KEY_LAST_REASON)
            .commit()
    }

    companion object {
        private const val PREFS_NAME = "ai_inference_crash_guard"
        private const val KEY_IN_FLIGHT_MODEL = "in_flight_model"
        private const val KEY_IN_FLIGHT_HASH = "in_flight_hash"
        private const val KEY_CONSECUTIVE_CRASHES = "consecutive_crashes"
        private const val KEY_DISABLED_MODEL_ID = "disabled_model_id"
        private const val KEY_LAST_REASON = "last_reason"
        const val MAX_CONSECUTIVE_CRASHES = 2
    }
}
