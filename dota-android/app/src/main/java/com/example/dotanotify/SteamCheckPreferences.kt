package com.example.dotanotify

import android.content.SharedPreferences
import java.util.Calendar

internal object SteamCheckPreferences {
    const val CHECK_INTERVAL = "check_interval_minutes"
    const val QUIET_START = "quiet_start_minutes"
    const val QUIET_END = "quiet_end_minutes"
    const val NOTIFY_TEST_BUILDS = "notify_test_builds"
    const val DEFAULT_INTERVAL = 8

    fun intervalMinutes(prefs: SharedPreferences): Int =
        readInt(prefs, CHECK_INTERVAL, DEFAULT_INTERVAL).takeIf { it in 8..1440 } ?: DEFAULT_INTERVAL

    fun quietStartMinutes(prefs: SharedPreferences): Int =
        readInt(prefs, QUIET_START, -1).takeIf { it in 0..1439 } ?: -1

    fun quietEndMinutes(prefs: SharedPreferences): Int =
        readInt(prefs, QUIET_END, -1).takeIf { it in 0..1439 } ?: -1

    fun notifyTestBuilds(prefs: SharedPreferences): Boolean =
        runCatching { prefs.getBoolean(NOTIFY_TEST_BUILDS, false) }.getOrDefault(false)

    fun isQuietNow(prefs: SharedPreferences, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val clock = Calendar.getInstance().apply { timeInMillis = nowMillis }
        return isQuietAt(quietStartMinutes(prefs), quietEndMinutes(prefs),
            clock.get(Calendar.HOUR_OF_DAY) * 60 + clock.get(Calendar.MINUTE))
    }

    internal fun isQuietAt(start: Int, end: Int, minute: Int): Boolean = when {
        start !in 0..1439 || end !in 0..1439 || start == end || minute !in 0..1439 -> false
        start < end -> minute in start until end
        else -> minute >= start || minute < end
    }

    private fun readInt(prefs: SharedPreferences, key: String, fallback: Int): Int =
        runCatching { prefs.getInt(key, fallback) }.getOrDefault(fallback)
}
