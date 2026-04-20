package com.ghostclock.app.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ghostclock.app.MainActivity
import com.ghostclock.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/**
 * Disguised notification engine.
 *
 * All notifications appear as generic Android system / software-update alerts.
 * No chat-related language, no emojis, no direct message content is ever exposed.
 *
 * Behaviour:
 *  - Random delay 2-10 s before posting (mimics system batch behaviour)
 *  - Multiple rapid messages → single grouped notification ("3 updates pending")
 *  - ~15 % random suppression to mimic real system update cadence
 *  - Avoids repeating the same title/description back-to-back
 *  - Silent by default (no sound, no vibration)
 *  - Tap → opens MainActivity (alarm list — the public disguise)
 *  - Suppressed while the chat screen is visible to the user
 */
object StealthNotificationManager {

    // ── Public channel constant (used by NotificationHelper) ─────────────────
    const val CHANNEL_ID = "sys_updates_v1"
    const val CHANNEL_ID_URGENT = "sys_updates_urgent"

    private const val NOTIFICATION_ID  = 3001
    private const val NOTIFICATION_ID_URGENT = 3002
    private const val SUPPRESS_CHANCE  = 0.10f   // 10 % random suppression
    private const val MIN_DELAY_MS     = 2_000L
    private const val MAX_DELAY_MS     = 10_000L

    // ── String pools ─────────────────────────────────────────────────────────

    private val TITLES = listOf(
        "Update available",
        "Background update complete",
        "New update ready",
        "System update pending",
        "Update required"
    )

    private val GENERIC_DESCS = listOf(
        "Pending updates available",
        "Updates ready to install",
        "Tap to review updates"
    )

    private val COUNT_SUFFIXES = listOf("available", "ready", "pending")

    // ── State ─────────────────────────────────────────────────────────────────

    /** Set to true by ChatFragment.onResume(), false by ChatFragment.onPause(). */
    @Volatile var chatVisible: Boolean = false

    private var pendingCount      = 0
    private var pendingJob: Job?  = null
    // IO for the delay; we marshal back to a Handler for the actual notify() call
    private val scope             = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler       = android.os.Handler(android.os.Looper.getMainLooper())
    private val rng               = Random

    // Avoid back-to-back repetition
    private var lastTitle         = ""
    private var lastDesc          = ""

    // ── Entry point ───────────────────────────────────────────────────────────

    /**
     * Call once per new incoming partner message.
     * Multiple calls within the delay window are batched into one notification.
     */
    fun onMessageReceived(context: Context, isForce: Boolean = false) {
        if (chatVisible && !isForce) return        // User is reading the chat — no notification needed
        
        if (isForce) {
            // Immediate compulsory notification
            pendingCount++
            val batch = pendingCount
            pendingCount = 0
            pendingJob?.cancel()
            mainHandler.post { post(context.applicationContext, batch, true) }
            return
        }

        pendingCount++

        // Cancel any in-progress delay (re-starts the grouping window)
        pendingJob?.cancel()
        pendingJob = scope.launch {
            delay(rng.nextLong(MIN_DELAY_MS, MAX_DELAY_MS + 1))

            val batch = pendingCount
            pendingCount = 0

            // Random suppression — occasionally skip
            if (rng.nextFloat() < SUPPRESS_CHANCE) return@launch

            // Post onto the main thread for NotificationManagerCompat
            mainHandler.post { post(context.applicationContext, batch, false) }
        }
    }

    // ── Notification builder ──────────────────────────────────────────────────

    private fun post(context: Context, messageCount: Int, isForce: Boolean) {
        val title = pickUnique(TITLES, lastTitle).also { lastTitle = it }
        val desc  = buildDescription(messageCount).also { lastDesc  = it }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val tapPi = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, if (isForce) CHANNEL_ID_URGENT else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_system_update)
            .setContentTitle(title)
            .setContentText(desc)
            .setStyle(NotificationCompat.BigTextStyle().bigText(desc))
            .setCategory(NotificationCompat.CATEGORY_SYSTEM)
            // VISIBILITY_SECRET  → content hidden on lock screen (no chat info leaks)
            .setVisibility(NotificationCompat.VISIBILITY_SECRET)
            .setAutoCancel(true)
            .setContentIntent(tapPi)

        if (isForce) {
            builder.setPriority(NotificationCompat.PRIORITY_HIGH)
            builder.setDefaults(NotificationCompat.DEFAULT_ALL) // Sound and vibration
        } else {
            builder.setPriority(NotificationCompat.PRIORITY_DEFAULT)
            builder.setSound(null)
            builder.setVibrate(null)
        }

        val notif = builder.build()
        val notifId = if (isForce) NOTIFICATION_ID_URGENT else NOTIFICATION_ID

        try {
            NotificationManagerCompat.from(context).notify(notifId, notif)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS permission not granted; silently ignore
        }
    }

    // ── Text generation ───────────────────────────────────────────────────────

    private fun buildDescription(count: Int): String {
        val n = count.coerceIn(1, 5)

        // 30 % chance: use a generic phrase regardless of count
        if (rng.nextFloat() < 0.30f) {
            return pickUnique(GENERIC_DESCS, lastDesc)
        }

        // Count-based: "1 update available", "3 updates pending", …
        val unit   = if (n == 1) "update" else "updates"
        val suffix = pickUnique(COUNT_SUFFIXES, "")
        return "$n $unit $suffix"
    }

    /** Pick a random entry, preferring one different from [last]. */
    private fun pickUnique(pool: List<String>, last: String): String {
        val filtered = pool.filter { it != last }
        return if (filtered.isEmpty()) pool.random(rng) else filtered.random(rng)
    }

    // ── Channel creation ──────────────────────────────────────────────────────

    fun createChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Silent stealth channel
        val channel = android.app.NotificationChannel(
            CHANNEL_ID,
            "System Updates",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description        = "Software update notifications"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(channel)

        // Urgent trigger channel (Loud/Vibrate heads-up)
        val urgentChannel = android.app.NotificationChannel(
            CHANNEL_ID_URGENT,
            "System Urgent Updates",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description        = "Critical system alerts"
            enableVibration(true)
            setShowBadge(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_SECRET
        }
        nm.createNotificationChannel(urgentChannel)
    }
}
