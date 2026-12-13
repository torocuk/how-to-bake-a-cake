package com.example.alarmoverride

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.util.Log

/** Puts the alarm volume and Do Not Disturb mode back after an override. */
object VolumeRestorer {
    private const val TAG = "VolumeRestorer"

    /**
     * Restores leftovers from an alarm that was killed before it could clean up
     * (crash, force-stop, reboot). Does nothing while an alarm is ringing.
     */
    fun restoreLeftovers(context: Context) {
        if (AlarmService.isRinging) return
        val prefs = AlarmPrefs(context)
        if (!prefs.restorePending) return
        restoreNow(context)
    }

    /** Restores the saved volume / interruption filter (if any) and clears the saved state. */
    fun restoreNow(context: Context) {
        val prefs = AlarmPrefs(context)
        val audio = context.getSystemService(AudioManager::class.java)
        val nm = context.getSystemService(NotificationManager::class.java)

        val volume = prefs.originalAlarmVolume
        if (volume >= 0) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
            } catch (e: SecurityException) {
                Log.w(TAG, "Not allowed to restore alarm volume", e)
            }
        }

        val filter = prefs.originalInterruptionFilter
        if (filter != AlarmPrefs.NOT_SAVED &&
            nm.isNotificationPolicyAccessGranted &&
            nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
        ) {
            // Only if the user did not change the mode themselves in the meantime.
            try {
                nm.setInterruptionFilter(filter)
            } catch (e: SecurityException) {
                Log.w(TAG, "Not allowed to restore interruption filter", e)
            }
        }

        prefs.clearRestoreState()
    }
}
