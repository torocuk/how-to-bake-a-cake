package com.example.alarmoverride

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Fired by AlarmManager at alarm time: start ringing and schedule tomorrow's alarm. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ContextCompat.startForegroundService(
            context,
            Intent(context, AlarmService::class.java).setAction(AlarmService.ACTION_START)
        )
        // Daily repeat: the alarm fires once, so book the next day now.
        AlarmScheduler.scheduleFromPrefs(context)
    }
}

/** AlarmManager forgets alarms on reboot, so book it again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AlarmScheduler.scheduleFromPrefs(context)
    }
}
