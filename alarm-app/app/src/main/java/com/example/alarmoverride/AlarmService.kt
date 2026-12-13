package com.example.alarmoverride

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

/**
 * Rings the alarm. While ringing it:
 *  1. remembers the user's current alarm volume (and Do Not Disturb mode),
 *  2. forces the alarm stream up to the target volume,
 *  3. keeps re-applying it if someone turns it down (when "lock volume" is on),
 *  4. puts everything back the way it was when the alarm is stopped or snoozed.
 */
class AlarmService : Service() {

    companion object {
        const val ACTION_START = "com.example.alarmoverride.START"
        const val ACTION_STOP = "com.example.alarmoverride.STOP"
        const val ACTION_SNOOZE = "com.example.alarmoverride.SNOOZE"

        private const val TAG = "AlarmService"
        private const val CHANNEL_ID = "alarm_ringing"
        private const val NOTIFICATION_ID = 42
        private const val ENFORCE_INTERVAL_MS = 300L
        private const val AUTO_STOP_MS = 10 * 60 * 1000L // give up after 10 minutes

        @Volatile
        var isRinging = false
            private set

        /** Lets the full-screen activity close itself when the alarm is stopped from the notification. */
        var onFinished: (() -> Unit)? = null
    }

    private lateinit var audio: AudioManager
    private lateinit var notifications: NotificationManager
    private val handler = Handler(Looper.getMainLooper())

    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var focusRequest: AudioFocusRequest? = null

    private var tone: ToneGenerator? = null
    private var soundCandidates: List<Uri> = emptyList()
    private var candidateIndex = 0

    // What to restore afterwards is persisted in AlarmPrefs (survives a process kill).
    private var targetVolume = 0

    private val enforcer = object : Runnable {
        override fun run() {
            if (!isRinging) return
            if (audio.getStreamVolume(AudioManager.STREAM_ALARM) < targetVolume) {
                setAlarmVolume(targetVolume)
            }
            handler.postDelayed(this, ENFORCE_INTERVAL_MS)
        }
    }

    private val autoStop = Runnable { stopAlarm() }

    /** Last-resort sound: a beep repeated every 1.5 s on the alarm stream. */
    private val toneRepeater = object : Runnable {
        override fun run() {
            if (!isRinging) return
            try {
                tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1000)
            } catch (e: RuntimeException) {
                Log.w(TAG, "Fallback tone failed", e)
            }
            handler.postDelayed(this, 1500L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        notifications = getSystemService(NotificationManager::class.java)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopAlarm()
            ACTION_SNOOZE -> {
                if (isRinging) {
                    AlarmScheduler.scheduleSnooze(this, AlarmPrefs(this).snoozeMinutes)
                }
                stopAlarm()
            }
            else -> startAlarm()
        }
        return START_NOT_STICKY
    }

    // ---------------------------------------------------------------- start

    private fun startAlarm() {
        // Must call startForeground right away (within a few seconds of startForegroundService).
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)

        if (isRinging) return
        isRinging = true

        val prefs = AlarmPrefs(this)
        // If a previous alarm died without restoring, the current volume / DND is our own forced
        // value, not the user's. Keep the persisted originals instead of saving the forced ones.
        if (!prefs.restorePending) {
            prefs.beginRestoreState(audio.getStreamVolume(AudioManager.STREAM_ALARM))
        }
        overrideDoNotDisturb(prefs)
        overrideVolume(prefs.volumePercent)
        requestFocus()
        startSound()
        if (prefs.vibrate) startVibration()

        if (prefs.lockVolume) handler.postDelayed(enforcer, ENFORCE_INTERVAL_MS)
        handler.postDelayed(autoStop, AUTO_STOP_MS)

        // Some devices ignore the full-screen intent when the screen is on; open it directly as a fallback.
        try {
            startActivity(
                Intent(this, AlarmRingActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            )
        } catch (e: Exception) {
            Log.w(TAG, "Background activity start blocked; relying on notification", e)
        }
    }

    private fun overrideVolume(percent: Int) {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        targetVolume = (max * percent / 100.0).toInt().coerceIn(1, max)
        setAlarmVolume(targetVolume)
    }

    private fun setAlarmVolume(volume: Int) {
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, volume, 0)
        } catch (e: SecurityException) {
            // Thrown on some devices when DND is on and the app has no DND access.
            Log.w(TAG, "Not allowed to change alarm volume", e)
        }
    }

    /** Only total silence (INTERRUPTION_FILTER_NONE) blocks alarms; other modes already let them through. */
    private fun overrideDoNotDisturb(prefs: AlarmPrefs) {
        if (!prefs.overrideDnd || !notifications.isNotificationPolicyAccessGranted) return
        if (notifications.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_NONE) return
        if (prefs.originalInterruptionFilter == AlarmPrefs.NOT_SAVED) {
            prefs.originalInterruptionFilter = NotificationManager.INTERRUPTION_FILTER_NONE
        }
        try {
            notifications.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to change interruption filter", e)
        }
    }

    private fun requestFocus() {
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(alarmAttributes())
            .build()
        focusRequest = req
        audio.requestAudioFocus(req) // pauses music / videos that are playing
    }

    private fun startSound() {
        soundCandidates = listOf(
            RingtoneManager.TYPE_ALARM,
            RingtoneManager.TYPE_RINGTONE,
            RingtoneManager.TYPE_NOTIFICATION
        ).mapNotNull { RingtoneManager.getDefaultUri(it) }.distinct()
        candidateIndex = 0
        playNextCandidate()
    }

    /** Tries the next sound URI; when none is left, falls back to a generated beep. */
    private fun playNextCandidate() {
        releasePlayer()
        if (!isRinging) return
        while (candidateIndex < soundCandidates.size) {
            val uri = soundCandidates[candidateIndex++]
            val mp = MediaPlayer()
            try {
                // USAGE_ALARM routes the sound through the alarm stream (the one we just maxed out)
                // and plays through the speaker even when headphones are plugged in on most phones.
                mp.setAudioAttributes(alarmAttributes())
                mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
                mp.isLooping = true
                mp.setOnPreparedListener { prepared ->
                    if (player === prepared && isRinging) prepared.start()
                }
                mp.setOnErrorListener { failed, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    if (player === failed) handler.post { playNextCandidate() }
                    true
                }
                mp.setDataSource(this, uri)
                player = mp
                mp.prepareAsync()
                return
            } catch (e: Exception) {
                Log.e(TAG, "Could not play $uri", e)
                player = null
                mp.release()
            }
        }
        startFallbackTone()
    }

    private fun startFallbackTone() {
        Log.w(TAG, "No usable alarm sound; using generated tone")
        try {
            tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            handler.post(toneRepeater)
        } catch (e: RuntimeException) {
            Log.e(TAG, "Could not create fallback tone", e)
            tone = null
        }
    }

    private fun releasePlayer() {
        val p = player ?: return
        player = null
        try { p.stop() } catch (e: IllegalStateException) { /* not started */ }
        p.release()
    }

    private fun releaseTone() {
        handler.removeCallbacks(toneRepeater)
        tone?.release()
        tone = null
    }

    private fun startVibration() {
        val v = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = v
        val pattern = longArrayOf(0, 800, 600)
        @Suppress("DEPRECATION")
        v.vibrate(VibrationEffect.createWaveform(pattern, 0), alarmAttributes())
    }

    private fun alarmAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    // ----------------------------------------------------------------- stop

    private fun stopAlarm() {
        if (isRinging) {
            isRinging = false
            releaseResources()
            restoreSettings()
        } else {
            VolumeRestorer.restoreLeftovers(this)
        }
        onFinished?.invoke()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseResources() {
        handler.removeCallbacks(enforcer)
        handler.removeCallbacks(autoStop)
        releasePlayer()
        releaseTone()
        vibrator?.cancel()
        vibrator = null
        focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        focusRequest = null
    }

    private fun restoreSettings() {
        VolumeRestorer.restoreNow(this)
    }

    override fun onDestroy() {
        // If the system kills us mid-ring, still give the user their volume back.
        if (isRinging) {
            isRinging = false
            releaseResources()
            restoreSettings()
        }
        handler.removeCallbacksAndMessages(null)
        // Close the ring screen even when we were killed rather than stopped.
        onFinished?.invoke()
        super.onDestroy()
    }

    // --------------------------------------------------------- notification

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            setSound(null, null) // the service plays the sound itself
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notifications.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val fullScreen = PendingIntent.getActivity(
            this, 0, Intent(this, AlarmRingActivity::class.java), flags
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, AlarmService::class.java).setAction(ACTION_STOP), flags
        )
        val snooze = PendingIntent.getService(
            this, 2, Intent(this, AlarmService::class.java).setAction(ACTION_SNOOZE), flags
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(getString(R.string.ringing_title))
            .setContentText(getString(R.string.ringing_text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setFullScreenIntent(fullScreen, true)
            .setContentIntent(fullScreen)
            .addAction(0, getString(R.string.snooze), snooze)
            .addAction(0, getString(R.string.stop), stop)
            .build()
    }
}
