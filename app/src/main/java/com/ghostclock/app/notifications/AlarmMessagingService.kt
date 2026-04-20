package com.ghostclock.app.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.ghostclock.app.MainActivity
import com.ghostclock.app.R
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Firebase Cloud Messaging handler.
 *
 * All notifications are disguised as alarm-related messages.
 * Tapping a notification always opens the app in its normal alarm state.
 */
class AlarmMessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(msg: RemoteMessage) {
        super.onMessageReceived(msg)
        showDisguisedNotification()
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        // Store the token locally so ChatRepository can upload it on next pair
        getSharedPreferences("fcm_meta", Context.MODE_PRIVATE)
            .edit()
            .putString("fcm_token", token)
            .apply()
    }

    private fun showDisguisedNotification() {
        // Delegate to the unified stealth engine so FCM notifications follow
        // the exact same grouping, delay, suppression, and disguise rules
        // as the foreground real-time listener.
        StealthNotificationManager.onMessageReceived(this)
    }
}
