package com.eyupfilan.velalauncher.data

import android.app.ActivityManager
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

data class SystemSnapshot(
    val batteryPct: Int,
    val batteryTempC: Float,
    val isCharging: Boolean,
    val nextAlarmLabel: String?,
    val greeting: String,
    val usedRamMb: Long,
    val totalRamMb: Long,
    val velaRamMb: Long,
    val usedStorageGb: Float,
    val totalStorageGb: Float
) {
    val ramFraction: Float get() = if (totalRamMb > 0) (usedRamMb.toFloat() / totalRamMb).coerceIn(0f, 1f) else 0f
    val storageFraction: Float get() = if (totalStorageGb > 0f) (usedStorageGb / totalStorageGb).coerceIn(0f, 1f) else 0f
    val batteryFraction: Float get() = (batteryPct / 100f).coerceIn(0f, 1f)
}

object TelemetryReader {

    private val alarmFmt = SimpleDateFormat("HH:mm", TurkishIndex.TR_LOCALE)

    fun read(context: Context): SystemSnapshot {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val nextAlarm = alarmManager?.nextAlarmClock?.triggerTime?.let { alarmFmt.format(Date(it)) }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val usedRamMb = ((memInfo.totalMem - memInfo.availMem).coerceAtLeast(0L)) / (1024L * 1024L)

        // Real private PSS memory usage of Vela itself (shows true optimization footprint!)
        val velaPssKb = try {
            val mi = Debug.MemoryInfo()
            Debug.getMemoryInfo(mi)
            mi.totalPss.toLong()
        } catch (_: Exception) {
            (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1024L
        }
        val velaRamMb = (velaPssKb / 1024L).coerceAtLeast(1L)

        val stat = StatFs(Environment.getDataDirectory().path)
        val totalStorageGb = stat.totalBytes / (1024f * 1024f * 1024f)
        val availStorageGb = stat.availableBytes / (1024f * 1024f * 1024f)
        val usedStorageGb = (totalStorageGb - availStorageGb).coerceAtLeast(0f)

        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 5..11 -> "Günaydın"
            in 12..17 -> "İyi günler"
            in 18..22 -> "İyi akşamlar"
            else -> "İyi geceler"
        }

        return SystemSnapshot(
            batteryPct = pct,
            batteryTempC = tempTenths / 10f,
            isCharging = charging,
            nextAlarmLabel = nextAlarm,
            greeting = greeting,
            usedRamMb = usedRamMb,
            totalRamMb = totalRamMb,
            velaRamMb = velaRamMb,
            usedStorageGb = usedStorageGb,
            totalStorageGb = totalStorageGb
        )
    }
}
