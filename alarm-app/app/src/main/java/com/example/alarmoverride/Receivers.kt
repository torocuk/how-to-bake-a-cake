package com.example.alarmoverride

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/** Fired by AlarmManager at alarm time: book tomorrow's alarm, then start ringing. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Daily repeat first: the alarm fires once, and nothing below may stop us from booking the next day.
        AlarmScheduler.scheduleFromPrefs(context)
        try {
            ContextCompat.startForegroundService(
                context,
                Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_START)
            )
        } catch (e: Exception) {
            Log.e("AlarmReceiver", "Could not start alarm service", e)
        }
    }
}

/**
 * Books the alarm again after anything that makes AlarmManager forget or shift it:
 * reboot, app update, clock / time zone change, exact-alarm permission change.
 */
class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val WARNING_CHANNEL_ID = "alarm_warning"
        private const val WARNING_NOTIFICATION_ID = 43
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED" -> Unit
            else -> return
        }

        VolumeRestorer.restoreLeftovers(context)

        val ok = AlarmScheduler.scheduleFromPrefs(context)
        if (ok) {
            NotificationManagerCompat.from(context).cancel(WARNING_NOTIFICATION_ID)
        } else if (!AlarmScheduler.canScheduleExact(context)) {
            showExactAlarmWarning(context)
        }
    }

    @SuppressLint("MissingPermission") // checked below on API 33+
    private fun showExactAlarmWarning(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                WARNING_CHANNEL_ID,
                context.getString(R.string.warning_channel_name),
                NotificationManager.IMPORTANCE_DEFAULT
            )
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, WARNING_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(context.getString(R.string.warning_title))
            .setContentText(context.getString(R.string.warning_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.warning_text)))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(context).notify(WARNING_NOTIFICATION_ID, notification)
    }
}
