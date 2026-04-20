package com.ghostclock.app.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.ghostclock.app.R

/**
 * Foreground service that plays the alarm ringtone and vibrates.
 * Sends a full-screen notification → opens AlarmRingActivity (lock-screen compatible).
 *
 * Action extras handled:
 *   ACTION_DISMISS — stop the service / cancel the alarm
 *   ACTION_SNOOZE  — stop + reschedule 10 min from now
 */
class AlarmRingService : Service() {

    companion object {
        const val CHANNEL_ID      = "alarm_ring_channel"
        const val NOTIFICATION_ID = 1001
        const val ACTION_DISMISS  = "com.ghostclock.app.ACTION_ALARM_DISMISS"
        const val ACTION_SNOOZE   = "com.ghostclock.app.ACTION_ALARM_SNOOZE"
        private  const val AUTO_STOP_MS = 5 * 60 * 1000L   // 5 min
    }

    private var ringtone: android.media.Ringtone? = null
    private var vibrator: Vibrator?                = null
    private val autoStopHandler  = android.os.Handler(android.os.Looper.getMainLooper())
    private val autoStopRunnable = Runnable { dismissAlarm(null) }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> { dismissAlarm(intent); return START_NOT_STICKY }
            ACTION_SNOOZE  -> { snoozeAlarm(intent);  return START_NOT_STICKY }
        }

        // New alarm fired
        val id     = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID)     ?: ""
        val label  = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL)  ?: "Alarm"
        val hour   = intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0)   ?: 0
        val minute = intent?.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0) ?: 0

        startForeground(NOTIFICATION_ID, buildNotification(id, label, hour, minute, intent))
        startRingtone()
        startVibration()
        autoStopHandler.postDelayed(autoStopRunnable, AUTO_STOP_MS)

        return START_STICKY
    }

    override fun onDestroy() {
        autoStopHandler.removeCallbacks(autoStopRunnable)
        stopRingtone()
        stopVibration()
        super.onDestroy()
    }

    // ── Actions ───────────────────────────────────────────────────────────────

    private fun dismissAlarm(intent: Intent?) {
        autoStopHandler.removeCallbacks(autoStopRunnable)
        stopRingtone()
        stopVibration()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun snoozeAlarm(intent: Intent?) {
        val alarm = AlarmItem(
            id      = intent?.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID)     ?: return,
            label   = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL)  ?: "Alarm",
            hour    = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0),
            minute  = intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0),
            isEnabled = true,
            days    = emptySet()
        )
        AlarmScheduler.scheduleSnooze(this, alarm, 10)
        autoStopHandler.removeCallbacks(autoStopRunnable)
        stopRingtone()
        stopVibration()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ── Sound ─────────────────────────────────────────────────────────────────

    private fun startRingtone() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            // Max volume on alarm stream first
            val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
            am.setStreamVolume(
                android.media.AudioManager.STREAM_ALARM,
                am.getStreamMaxVolume(android.media.AudioManager.STREAM_ALARM), 0
            )

            ringtone = RingtoneManager.getRingtone(this, uri).also { rt ->
                rt.audioAttributes = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                // Loop on all API levels
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    rt.isLooping = true
                    rt.play()
                } else {
                    // Pre-P: play once then restart in a loop via handler
                    rt.play()
                    scheduleRingtoneLoop(rt)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** For Android < P: re-play ringtone each time it finishes. */
    private fun scheduleRingtoneLoop(rt: android.media.Ringtone) {
        autoStopHandler.postDelayed({
            if (ringtone != null) {
                rt.play()
                scheduleRingtoneLoop(rt)
            }
        }, 3_000L) // check every 3 s and replay if stopped
    }

    private fun stopRingtone() {
        ringtone?.stop()
        ringtone = null
    }

    // ── Vibration ─────────────────────────────────────────────────────────────

    private fun startVibration() {
        val pattern = longArrayOf(0, 1000, 800, 1000, 800)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibrator = mgr.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            vibrator = getSystemService(VIBRATOR_SERVICE) as Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    private fun stopVibration() {
        vibrator?.cancel()
        vibrator = null
    }

    // ── Notification ──────────────────────────────────────────────────────────

    private fun buildNotification(
        id: String, label: String, hour: Int, minute: Int, srcIntent: Intent?
    ): Notification {
        val timeStr = "%02d:%02d".format(hour, minute)

        // Full-screen intent → AlarmRingActivity
        val fullScreenIntent = Intent(this, AlarmRingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(AlarmScheduler.EXTRA_ALARM_ID,     id)
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL,  label)
            putExtra(AlarmScheduler.EXTRA_ALARM_HOUR,   hour)
            putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, minute)
        }
        val fullScreenPi = PendingIntent.getActivity(
            this, 0, fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Dismiss action
        val dismissIntent = Intent(this, AlarmRingService::class.java).apply {
            action = ACTION_DISMISS
            putExtra(AlarmScheduler.EXTRA_ALARM_ID, id)
        }
        val dismissPi = PendingIntent.getService(
            this, 1, dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Snooze action
        val snoozeIntent = Intent(this, AlarmRingService::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(AlarmScheduler.EXTRA_ALARM_ID,     id)
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL,  label)
            putExtra(AlarmScheduler.EXTRA_ALARM_HOUR,   hour)
            putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, minute)
        }
        val snoozePi = PendingIntent.getService(
            this, 2, snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(if (label.isNotBlank()) label else "Alarm")
            .setContentText(timeStr)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPi, true)
            .addAction(R.drawable.ic_alarm, "Snooze 10 min", snoozePi)
            .addAction(R.drawable.ic_dismiss, "Dismiss", dismissPi)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Alarm",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description    = "Alarm ringing notifications"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            enableVibration(false) // Vibration handled manually
            setSound(null, null)   // Sound handled manually via Ringtone
        }
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }
}
