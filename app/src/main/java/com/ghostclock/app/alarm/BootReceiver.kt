package com.ghostclock.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Reschedules all enabled alarms after device reboot.
 * AlarmManager alarms are lost when the phone restarts.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return

        val prefs = context.getSharedPreferences("alarm_data", Context.MODE_PRIVATE)
        val json  = prefs.getString("alarms", null) ?: return
        val type  = object : TypeToken<List<AlarmItem>>() {}.type
        val alarms: List<AlarmItem> = Gson().fromJson(json, type) ?: return

        AlarmScheduler.rescheduleAll(context, alarms)
    }
}
