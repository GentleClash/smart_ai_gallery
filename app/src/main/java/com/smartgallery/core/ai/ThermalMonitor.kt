package com.smartgallery.core.ai

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

data class ThermalBatterySnapshot(
    val tempC: Float,
    val batteryPercent: Int,
    val isCharging: Boolean
)

/**
 * Battery and thermal gate matching the indexing policy:
 * - Background start: charging, battery > 60%, temperature < 38°C.
 * - Pause hysteresis: pause at >= 41°C; resume only once < 38°C.
 */
object ThermalMonitor {
    const val START_OR_RESUME_TEMP_C = 38.0f
    const val PAUSE_TEMP_C = 41.0f
    const val MIN_BACKGROUND_BATTERY_PCT = 60
    const val MICRO_BATCH_MAX_IMAGES = 20
    const val MIN_MICRO_BATCH_BATTERY_PCT = 30

    fun readSnapshot(context: Context): ThermalBatterySnapshot {
        val intent = context.applicationContext.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        )
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = rawTemp / 10f
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 100
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return ThermalBatterySnapshot(
            tempC = tempC,
            batteryPercent = pct,
            isCharging = plugged != 0
        )
    }

    fun canStartBackground(snapshot: ThermalBatterySnapshot): Boolean {
        return snapshot.isCharging &&
            snapshot.batteryPercent > MIN_BACKGROUND_BATTERY_PCT &&
            snapshot.tempC < START_OR_RESUME_TEMP_C
    }

    fun canStartMicroBatch(snapshot: ThermalBatterySnapshot): Boolean {
        return snapshot.batteryPercent >= MIN_MICRO_BATCH_BATTERY_PCT &&
            snapshot.tempC < START_OR_RESUME_TEMP_C
    }

    fun isTooHotForManualStart(snapshot: ThermalBatterySnapshot): Boolean {
        return snapshot.tempC >= PAUSE_TEMP_C
    }

    fun shouldPauseForHeat(snapshot: ThermalBatterySnapshot, alreadyPausedForHeat: Boolean): Boolean {
        return if (alreadyPausedForHeat) {
            snapshot.tempC >= START_OR_RESUME_TEMP_C
        } else {
            snapshot.tempC >= PAUSE_TEMP_C
        }
    }
}
