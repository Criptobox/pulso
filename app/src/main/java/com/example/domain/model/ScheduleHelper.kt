package com.example.domain.model

import java.util.Calendar
import java.util.TimeZone

enum class SchedulePreset(val labelEs: String) {
    IN_5_MIN("En 5 min"),
    IN_1_HOUR("En 1 h"),
    NY_OPEN("Apertura NY"),
    CUSTOM("Elegir hora")
}

fun computeScheduledMillis(preset: SchedulePreset, hour: Int, minute: Int): Long {
    val now = System.currentTimeMillis()
    return when (preset) {
        SchedulePreset.IN_5_MIN -> now + 5 * 60_000L
        SchedulePreset.IN_1_HOUR -> now + 60 * 60_000L
        SchedulePreset.NY_OPEN -> {
            val nyCal = Calendar.getInstance(TimeZone.getTimeZone("America/New_York")).apply {
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 30)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
                while (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            nyCal.timeInMillis
        }
        SchedulePreset.CUSTOM -> {
            val cal = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now) {
                    add(Calendar.DAY_OF_MONTH, 1)
                }
            }
            cal.timeInMillis
        }
    }
}
