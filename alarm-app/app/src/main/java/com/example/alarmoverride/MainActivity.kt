package com.example.alarmoverride

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: AlarmPrefs
    private lateinit var timePicker: TimePicker
    private lateinit var status: TextView
    private lateinit var volumeLabel: TextView
    private lateinit var volumeBar: SeekBar
    private lateinit var swLock: SwitchCompat
    private lateinit var swDnd: SwitchCompat
    private lateinit var swVibrate: SwitchCompat
    private lateinit var btnDnd: Button

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) toast(R.string.need_notifications)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = AlarmPrefs(this)

        timePicker = findViewById(R.id.timePicker)
        status = findViewById(R.id.status)
        volumeLabel = findViewById(R.id.volumeLabel)
        volumeBar = findViewById(R.id.volumeBar)
        swLock = findViewById(R.id.swLockVolume)
        swDnd = findViewById(R.id.swOverrideDnd)
        swVibrate = findViewById(R.id.swVibrate)
        btnDnd = findViewById(R.id.btnDndAccess)

        timePicker.setIs24HourView(android.text.format.DateFormat.is24HourFormat(this))
        timePicker.hour = prefs.hour
        timePicker.minute = prefs.minute

        // SeekBar 0..9 maps to 10 %..100 %
        volumeBar.max = 9
        volumeBar.progress = prefs.volumePercent / 10 - 1
        updateVolumeLabel()
        volumeBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                prefs.volumePercent = (p + 1) * 10
                updateVolumeLabel()
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        swLock.isChecked = prefs.lockVolume
        swDnd.isChecked = prefs.overrideDnd
        swVibrate.isChecked = prefs.vibrate
        swLock.setOnCheckedChangeListener { _, c -> prefs.lockVolume = c }
        swDnd.setOnCheckedChangeListener { _, c -> prefs.overrideDnd = c }
        swVibrate.setOnCheckedChangeListener { _, c -> prefs.vibrate = c }

        findViewById<Button>(R.id.btnSet).setOnClickListener { setAlarm() }
        findViewById<Button>(R.id.btnCancel).setOnClickListener { cancelAlarm() }
        findViewById<Button>(R.id.btnTest).setOnClickListener { testAlarm() }
        btnDnd.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        askNotificationPermission()
    }

    override fun onResume() {
        super.onResume()
        val hasDnd = getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
        btnDnd.text = getString(if (hasDnd) R.string.dnd_granted else R.string.dnd_grant)
        btnDnd.isEnabled = !hasDnd
        refreshStatus()
    }

    private fun setAlarm() {
        if (!AlarmScheduler.canScheduleExact(this)) {
            // Android 12/12L: user has to allow exact alarms for this app.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                )
            }
            toast(R.string.need_exact)
            return
        }
        prefs.hour = timePicker.hour
        prefs.minute = timePicker.minute
        prefs.enabled = true
        AlarmScheduler.scheduleFromPrefs(this)
        refreshStatus()
        toast(R.string.alarm_set)
    }

    private fun cancelAlarm() {
        prefs.enabled = false
        AlarmScheduler.cancel(this)
        refreshStatus()
    }

    private fun testAlarm() {
        ContextCompat.startForegroundService(
            this, Intent(this, AlarmService::class.java).setAction(AlarmService.ACTION_START)
        )
    }

    private fun refreshStatus() {
        status.text = if (prefs.enabled) {
            val next = AlarmScheduler.nextTrigger(prefs.hour, prefs.minute)
            val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
            getString(R.string.status_on, fmt.format(Date(next)))
        } else {
            getString(R.string.status_off)
        }
    }

    private fun updateVolumeLabel() {
        volumeLabel.text = getString(R.string.volume_label, prefs.volumePercent)
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun toast(res: Int) = Toast.makeText(this, res, Toast.LENGTH_LONG).show()
}
