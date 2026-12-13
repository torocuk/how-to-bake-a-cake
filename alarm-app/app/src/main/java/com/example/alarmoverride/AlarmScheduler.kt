package com.example.alarmoverride

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

object AlarmScheduler {
    private const val REQUEST_ALARM = 1001
    private const val REQUEST_SNOOZE = 1002

    /** Next time (millis) the given hour:minute occurs, today or tomorrow. */
    fun nextTrigger(hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun canScheduleExact(context: Context): Boolean {
        val am = context.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
    }

    /** Schedules the daily alarm from saved preferences. */
    fun scheduleFromPrefs(context: Context): Long? {
        val prefs = AlarmPrefs(context)
        if (!prefs.enabled) return null
        val at = nextTrigger(prefs.hour, prefs.minute)
        scheduleAt(context, at)
        return at
    }

    /** setAlarmClock is exact, fires in Doze, and shows the alarm icon in the status bar. */
    fun scheduleAt(context: Context, triggerAtMillis: Long) {
        if (!canScheduleExact(context)) return
        val am = context.getSystemService(AlarmManager::class.java)
        val showIntent = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(triggerAtMillis, showIntent), firePendingIntent(context))
    }

    /** Snooze uses its own request code so it does not replace tomorrow's daily alarm. */
    fun scheduleSnooze(context: Context, minutes: Int) {
        if (!canScheduleExact(context)) return
        val at = System.currentTimeMillis() + minutes * 60_000L
        val am = context.getSystemService(AlarmManager::class.java)
        val showIntent = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        am.setAlarmClock(AlarmManager.AlarmClockInfo(at, showIntent), firePendingIntent(context, REQUEST_SNOOZE))
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        am.cancel(firePendingIntent(context))
        am.cancel(firePendingIntent(context, REQUEST_SNOOZE))
    }

    private fun firePendingIntent(context: Context, requestCode: Int = REQUEST_ALARM): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}
