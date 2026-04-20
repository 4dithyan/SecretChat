package com.ghostclock.app.alarm

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

class AlarmViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx   = application.applicationContext
    private val prefs = application.getSharedPreferences("alarm_data", Context.MODE_PRIVATE)
    private val gson  = Gson()

    private val _alarms = MutableLiveData<MutableList<AlarmItem>>()
    val alarms: LiveData<MutableList<AlarmItem>> get() = _alarms

    init { loadAlarms() }

    // ── Persistence ──────────────────────────────────────────────────────────

    private fun loadAlarms() {
        val json = prefs.getString("alarms", null)
        val list: MutableList<AlarmItem> = if (json != null) {
            val type = object : TypeToken<MutableList<AlarmItem>>() {}.type
            gson.fromJson(json, type) ?: defaultAlarms()
        } else {
            defaultAlarms()
        }
        _alarms.value = list
    }

    private fun saveAlarms() {
        prefs.edit().putString("alarms", gson.toJson(_alarms.value)).apply()
    }

    /** Seed the app with realistic-looking dummy alarms the first time it runs. */
    private fun defaultAlarms(): MutableList<AlarmItem> = mutableListOf()

    // ── CRUD + AlarmManager scheduling ────────────────────────────────────────

    fun addAlarm(alarm: AlarmItem) {
        val list = _alarms.value ?: mutableListOf()
        list.add(0, alarm)
        _alarms.value = list
        saveAlarms()
        if (alarm.isEnabled) AlarmScheduler.schedule(ctx, alarm)
    }

    fun updateAlarm(alarm: AlarmItem) {
        val list  = _alarms.value ?: return
        val index = list.indexOfFirst { it.id == alarm.id }
        if (index >= 0) {
            val old = list[index]
            list[index] = alarm
            _alarms.value = list
            saveAlarms()
            // Cancel old, reschedule new (in case time/days changed)
            AlarmScheduler.cancel(ctx, old)
            if (alarm.isEnabled) AlarmScheduler.schedule(ctx, alarm)
        }
    }

    fun deleteAlarm(id: String) {
        val list = _alarms.value ?: return
        val alarm = list.find { it.id == id }
        list.removeAll { it.id == id }
        _alarms.value = list
        saveAlarms()
        alarm?.let { AlarmScheduler.cancel(ctx, it) }
    }

    fun toggleAlarm(id: String, enabled: Boolean) {
        val list  = _alarms.value ?: return
        val index = list.indexOfFirst { it.id == id }
        if (index >= 0) {
            val updated = list[index].copy(isEnabled = enabled)
            list[index] = updated
            _alarms.value = list
            saveAlarms()
            if (enabled) AlarmScheduler.schedule(ctx, updated)
            else         AlarmScheduler.cancel(ctx, updated)
        }
    }
}
