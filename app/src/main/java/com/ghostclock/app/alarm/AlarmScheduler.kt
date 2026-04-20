package com.ghostclock.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

/**
 * Centralized helper to schedule / cancel alarms via AlarmManager.
 */
object AlarmScheduler {

    const val EXTRA_ALARM_ID     = "alarm_id"
    const val EXTRA_ALARM_LABEL  = "alarm_label"
    const val EXTRA_ALARM_HOUR   = "alarm_hour"
    const val EXTRA_ALARM_MINUTE = "alarm_minute"

    fun schedule(context: Context, alarm: AlarmItem) {
        if (!alarm.isEnabled) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildPendingIntent(context, alarm)
        val trigger = nextTriggerMs(alarm)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (am.canScheduleExactAlarms()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            } else {
                // Fallback: inexact (still reliable to within ~1 min)
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
            }
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
    }

    fun cancel(context: Context, alarm: AlarmItem) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(buildPendingIntent(context, alarm))
    }

    /** Called after BOOT_COMPLETED — reschedules every enabled alarm. */
    fun rescheduleAll(context: Context, alarms: List<AlarmItem>) {
        alarms.filter { it.isEnabled }.forEach { schedule(context, it) }
    }

    /** Schedule a one-shot snooze (same alarm ID, fires in [minutes] minutes). */
    fun scheduleSnooze(context: Context, alarm: AlarmItem, minutes: Int = 10) {
        val am  = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi  = buildPendingIntent(context, alarm)
        val trigger = System.currentTimeMillis() + minutes * 60_000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && am.canScheduleExactAlarms()) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi)
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun buildPendingIntent(context: Context, alarm: AlarmItem): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_ALARM_ID,     alarm.id)
            putExtra(EXTRA_ALARM_LABEL,  alarm.label)
            putExtra(EXTRA_ALARM_HOUR,   alarm.hour)
            putExtra(EXTRA_ALARM_MINUTE, alarm.minute)
        }
        return PendingIntent.getBroadcast(
            context,
            alarm.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /**
     * Calculates the next trigger time in milliseconds.
     * - One-shot alarm (days is empty): next occurrence of HH:MM today or tomorrow.
     * - Repeating alarm: next matching day-of-week at HH:MM.
     */
    fun nextTriggerMs(alarm: AlarmItem): Long {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE,      alarm.minute)
            set(Calendar.SECOND,      0)
            set(Calendar.MILLISECOND, 0)
        }

        return if (alarm.days.isEmpty()) {
            // One-shot
            if (cal.timeInMillis <= now.timeInMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
            cal.timeInMillis
        } else {
            // Repeating — find the closest matching day this week or next
            val todayDow = now.get(Calendar.DAY_OF_WEEK) // 1=Sun…7=Sat
            var daysAhead = Int.MAX_VALUE
            for (offset in 0..6) {
                val checkDow = ((todayDow - 1 + offset) % 7) + 1
                if (checkDow in alarm.days) {
                    // Skip today if we've already passed the time
                    if (offset == 0 && cal.timeInMillis <= now.timeInMillis) continue
                    daysAhead = offset
                    break
                }
            }
            if (daysAhead == Int.MAX_VALUE) daysAhead = 7 // full week fallback
            cal.add(Calendar.DAY_OF_YEAR, daysAhead)
            cal.timeInMillis
        }
    }
}
