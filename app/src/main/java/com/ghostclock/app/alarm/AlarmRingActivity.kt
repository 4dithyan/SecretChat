package com.ghostclock.app.alarm

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.animation.AnimationUtils
import androidx.appcompat.app.AppCompatActivity
import com.ghostclock.app.R
import com.ghostclock.app.databinding.ActivityAlarmRingBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lock-screen compatible full-screen alarm ring activity.
 * Shown via full-screen notification intent when the alarm fires.
 */
class AlarmRingActivity : AppCompatActivity() {

    private lateinit var b: ActivityAlarmRingBinding
    private val clockFmt = SimpleDateFormat("HH:mm",     Locale.getDefault())
    private val dateFmt  = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    private val clockTick = Handler(Looper.getMainLooper())
    private val tickRunnable = object : Runnable {
        override fun run() {
            val now = Date()
            b.tvRingTime.text = clockFmt.format(now)
            b.tvRingDate.text = dateFmt.format(now)
            clockTick.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        showOverLockscreen()

        b = ActivityAlarmRingBinding.inflate(layoutInflater)
        setContentView(b.root)

        // Show alarm label
        val label = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL) ?: ""
        b.tvRingLabel.text = if (label.isNotBlank()) label else "Alarm"

        // Start live clock
        clockTick.post(tickRunnable)

        // Pulse animation on the clock
        b.tvRingTime.startAnimation(AnimationUtils.loadAnimation(this, R.anim.pulse))

        // ── Dismiss ───────────────────────────────────────────────────────────
        b.btnDismiss.setOnClickListener {
            // Tell the service to stop → it handles stopForeground + stopSelf
            startService(serviceIntent(AlarmRingService.ACTION_DISMISS))
            finish()
        }

        // ── Snooze ────────────────────────────────────────────────────────────
        b.btnSnooze.setOnClickListener {
            startService(serviceIntent(AlarmRingService.ACTION_SNOOZE))
            finish()
        }
    }

    private fun serviceIntent(action: String): Intent =
        Intent(this, AlarmRingService::class.java).apply {
            this.action = action
            putExtra(AlarmScheduler.EXTRA_ALARM_ID,     intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID))
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL,  intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL))
            putExtra(AlarmScheduler.EXTRA_ALARM_HOUR,   intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0))
            putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0))
        }

    private fun showOverLockscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED  or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD  or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onDestroy() {
        clockTick.removeCallbacks(tickRunnable)
        super.onDestroy()
    }

    /** Block back-press — user must explicitly Dismiss or Snooze. */
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { /* intentionally blocked */ }
}
