package com.ghostclock.app.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

object NotificationHelper {

    const val CHANNEL_ID   = "alarm_reminders"
    const val CHANNEL_NAME = "Alarm Reminders"
    const val CHANNEL_DESC = "Notifications for scheduled alarms and reminders"

    /** Creates all notification channels the app needs. Call from Application.onCreate(). */
    fun createChannels(context: Context) {
        createAlarmChannel(context)
        StealthNotificationManager.createChannel(context)
    }

    // Keep the old name as an alias so existing callers don't break
    fun createChannel(context: Context) = createChannels(context)

    private fun createAlarmChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description    = CHANNEL_DESC
            enableVibration(false)
            enableLights(false)
        }
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.createNotificationChannel(channel)
    }
}
