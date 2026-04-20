package com.ghostclock.app.alarm

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import java.util.UUID

@Parcelize
data class AlarmItem(
    val id: String = UUID.randomUUID().toString(),
    val hour: Int = 7,
    val minute: Int = 0,
    val label: String = "",
    val isEnabled: Boolean = true,
    val days: Set<Int> = emptySet() // Calendar.MONDAY (2) … SUNDAY (1)
) : Parcelable {

    fun timeString(): String {
        val h = if (hour == 0 || hour == 12) 12 else hour % 12
        val m = minute.toString().padStart(2, '0')
        val amPm = if (hour < 12) "AM" else "PM"
        return "$h:$m $amPm"
    }

    fun daysString(): String {
        if (days.isEmpty()) return "Only once"
        if (days.size == 7) return "Every day"
        val dayNames = mapOf(
            2 to "Mon", 3 to "Tue", 4 to "Wed",
            5 to "Thu", 6 to "Fri", 7 to "Sat", 1 to "Sun"
        )
        return days.sorted().mapNotNull { dayNames[it] }.joinToString(", ")
    }
}
