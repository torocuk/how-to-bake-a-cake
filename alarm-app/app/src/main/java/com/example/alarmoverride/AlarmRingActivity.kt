package com.example.alarmoverride

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.text.DateFormat
import java.util.Date

/** Full-screen ringing screen, shown over the lock screen. */
class AlarmRingActivity : AppCompatActivity() {

    private val finishCallback: () -> Unit = { runOnUiThread { finish() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android 8.1+ uses showWhenLocked / turnScreenOn from the manifest; 8.0 needs window flags.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        } else {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        setContentView(R.layout.activity_ring)

        findViewById<TextView>(R.id.ringTime).text =
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())

        findViewById<Button>(R.id.btnSnooze).text =
            getString(R.string.snooze_format, AlarmPrefs(this).snoozeMinutes)

        findViewById<Button>(R.id.btnStop).setOnClickListener { send(AlarmService.ACTION_STOP) }
        findViewById<Button>(R.id.btnSnooze).setOnClickListener { send(AlarmService.ACTION_SNOOZE) }

        // Back button must not dismiss the alarm by accident.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })

        AlarmService.onFinished = finishCallback
        if (!AlarmService.isRinging) finish()
    }

    /** Swallow volume keys so they can't turn the alarm down. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean =
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) true
        else super.onKeyDown(keyCode, event)

    private fun send(action: String) {
        startService(Intent(this, AlarmService::class.java).setAction(action))
        finish()
    }

    override fun onDestroy() {
        if (AlarmService.onFinished === finishCallback) AlarmService.onFinished = null
        super.onDestroy()
    }
}
