package com.majidev.androidcachecleaner

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/**
 * Sets an inexact alarm for the next scheduled run. When it fires the run is only marked
 * due: Android can't operate Settings while the phone is locked, so [AutoCleaner] starts it
 * the next time the phone is unlocked (and charging, if required).
 */
object AutoCleanScheduler {

    private const val ACTION_ALARM = "com.majidev.androidcachecleaner.AUTO_CLEAN"
    private const val REQUEST_CODE = 41

    fun reschedule(context: Context) {
        val prefs = AppPrefs(context)
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = alarmIntent(context)
        alarms.cancel(pending)

        if (prefs.scheduleDays <= 0) {
            prefs.nextAutoRunAt = 0L
            prefs.autoRunDue = false
            return
        }
        val next = nextRunAt(prefs, System.currentTimeMillis())
        prefs.nextAutoRunAt = next
        // Inexact and battery friendly; no exact-alarm permission needed.
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pending)
    }

    /** First scheduled time of day that is after now and at least [AppPrefs.scheduleDays] after the last run. */
    fun nextRunAt(prefs: AppPrefs, now: Long): Long {
        val minute = prefs.scheduleMinuteOfDay
        val earliest = if (prefs.lastAutoRunAt > 0) {
            // Allow a little slack so a run that started late doesn't push the next one a whole period.
            maxOf(now, prefs.lastAutoRunAt + prefs.scheduleDays * DAY_MS - 6 * HOUR_MS)
        } else {
            now
        }
        val calendar = Calendar.getInstance().apply {
            timeInMillis = earliest
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= earliest) calendar.add(Calendar.DAY_OF_YEAR, 1)
        return calendar.timeInMillis
    }

    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, AlarmReceiver::class.java).setAction(ACTION_ALARM),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private const val HOUR_MS = 60L * 60L * 1000L
    private const val DAY_MS = 24L * HOUR_MS

    /** Scheduled time reached (not exported: only our own alarm can send it). */
    class AlarmReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val prefs = AppPrefs(context)
            if (prefs.scheduleDays <= 0) return
            prefs.autoRunDue = true
            reschedule(context)
            AutoCleaner.maybeRun(context)
        }
    }

    /** Alarms don't survive a reboot or an app update; set them again. */
    class RestoreReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_MY_PACKAGE_REPLACED -> reschedule(context)
            }
        }
    }
}
