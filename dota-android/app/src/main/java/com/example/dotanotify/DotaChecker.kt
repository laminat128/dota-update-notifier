package com.example.dotanotify

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CheckResult(val count: Int, val error: String?, val checkedAt: String)

object DotaChecker {
    fun check(context: Context): CheckResult {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val checkedAt = timestamp()
        val errors = mutableListOf<String>()
        val candidates = mutableListOf<JSONObject>()

        // 1. Лента событий из GitHub (может опаздывать из-за cron).
        val url = prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL
        try {
            val events = DotaApi.fetchEvents(url)
            for (i in 0 until events.length()) {
                events.optJSONObject(i)?.let { candidates += it }
            }
        } catch (e: Exception) {
            errors += "JSON: ${e.javaClass.simpleName}: ${e.message}"
        }

        // 2. Прямой опрос Steam — не зависит от облачного планировщика.
        val direct = try {
            DirectChecker.check(context)
        } catch (e: Exception) {
            errors += "Steam: ${e.javaClass.simpleName}: ${e.message}"
            DirectResult(emptyList(), emptyList(), false)
        }
        candidates += direct.events
        errors += direct.errors

        val storedSeen = prefs.getStringSet(Config.KEY_SEEN_IDS, emptySet()) ?: emptySet()
        val seen = HashSet(storedSeen)
        val firstRun = !prefs.getBoolean(Config.KEY_INITIALIZED, false) &&
            prefs.getString(Config.KEY_LAST_CHECK, "").isNullOrBlank() && seen.isEmpty()

        val fresh = mutableListOf<JSONObject>()
        val currentIds = candidates.mapNotNull { it.optString("id").takeIf { id -> id.isNotBlank() } }
        if (firstRun) {
            // Первый запуск: запоминаем всё текущее, без уведомлений.
            seen.addAll(currentIds)
        } else {
            for (event in candidates) {
                val id = event.optString("id")
                if (id.isNotBlank() && !seen.contains(id)) fresh += event
            }
            seen.addAll(currentIds)
            if (seen.size > 200) {
                seen.clear()
                seen.addAll(currentIds)
            }
        }

        val newest = candidates.firstOrNull()
        prefs.edit()
            .putBoolean(Config.KEY_INITIALIZED, true)
            .putStringSet(Config.KEY_SEEN_IDS, seen)
            .putString(Config.KEY_LAST_ID, newest?.optString("id") ?: "")
            .putString(Config.KEY_LAST_TITLE, newest?.optString("title") ?: "")
            .putString(Config.KEY_LAST_CHECK, checkedAt)
            .putString(Config.KEY_LAST_ERROR, errors.joinToString("; "))
            .apply()

        fresh.forEach { Notifications.show(context, it) }
        return CheckResult(fresh.size, errors.joinToString("; ").ifBlank { null }, checkedAt)
    }

    fun timestamp(): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(Date())
}
