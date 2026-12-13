package com.example.alarmoverride

import android.content.Context

/** Stores the single alarm and its settings. */
class AlarmPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("alarm", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) = prefs.edit().putBoolean("enabled", v).apply()

    var hour: Int
        get() = prefs.getInt("hour", 6)
        set(v) = prefs.edit().putInt("hour", v).apply()

    var minute: Int
        get() = prefs.getInt("minute", 0)
        set(v) = prefs.edit().putInt("minute", v).apply()

    /** Target alarm volume, 10–100 % of the device maximum. */
    var volumePercent: Int
        get() = prefs.getInt("volumePercent", 100)
        set(v) = prefs.edit().putInt("volumePercent", v.coerceIn(10, 100)).apply()

    /** Keep forcing the volume back up if someone presses volume-down while ringing. */
    var lockVolume: Boolean
        get() = prefs.getBoolean("lockVolume", true)
        set(v) = prefs.edit().putBoolean("lockVolume", v).apply()

    /** Temporarily turn Do Not Disturb off while ringing (needs DND access). */
    var overrideDnd: Boolean
        get() = prefs.getBoolean("overrideDnd", true)
        set(v) = prefs.edit().putBoolean("overrideDnd", v).apply()

    var vibrate: Boolean
        get() = prefs.getBoolean("vibrate", true)
        set(v) = prefs.edit().putBoolean("vibrate", v).apply()

    var snoozeMinutes: Int
        get() = prefs.getInt("snoozeMinutes", 5)
        set(v) = prefs.edit().putInt("snoozeMinutes", v).apply()

    // ---- Restore state: survives a process kill so volume / DND can be put back later ----

    /** Alarm volume before we forced it up, or -1 if not saved. */
    var originalAlarmVolume: Int
        get() = prefs.getInt("origAlarmVolume", NOT_SAVED)
        private set(v) { prefs.edit().putInt("origAlarmVolume", v).commit() }

    /** Interruption filter before we overrode it, or -1 if we did not touch it. */
    var originalInterruptionFilter: Int
        get() = prefs.getInt("origInterruptionFilter", NOT_SAVED)
        set(v) { prefs.edit().putInt("origInterruptionFilter", v).commit() }

    /** True while the system settings are overridden and still need to be restored. */
    var restorePending: Boolean
        get() = prefs.getBoolean("restorePending", false)
        private set(v) { prefs.edit().putBoolean("restorePending", v).commit() }

    /** Marks a restore as pending and remembers the original volume. */
    fun beginRestoreState(alarmVolume: Int) {
        prefs.edit()
            .putInt("origAlarmVolume", alarmVolume)
            .putInt("origInterruptionFilter", NOT_SAVED)
            .putBoolean("restorePending", true)
            .commit()
    }

    fun clearRestoreState() {
        prefs.edit()
            .putInt("origAlarmVolume", NOT_SAVED)
            .putInt("origInterruptionFilter", NOT_SAVED)
            .putBoolean("restorePending", false)
            .commit()
    }

    companion object {
        const val NOT_SAVED = -1
    }
}
