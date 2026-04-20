package com.ghostclock.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/**
 * Wakes up when the AlarmManager fires and starts the ring foreground service.
 */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, AlarmRingService::class.java).apply {
            // Forward all alarm extras to the service
            putExtra(AlarmScheduler.EXTRA_ALARM_ID,     intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID))
            putExtra(AlarmScheduler.EXTRA_ALARM_LABEL,  intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_LABEL))
            putExtra(AlarmScheduler.EXTRA_ALARM_HOUR,   intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_HOUR, 0))
            putExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, intent.getIntExtra(AlarmScheduler.EXTRA_ALARM_MINUTE, 0))
        }
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}
