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
        val url = prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL
        val checkedAt = timestamp()
        return try {
            val events = DotaApi.fetchEvents(url)
            val previousId = prefs.getString(Config.KEY_LAST_ID, "") ?: ""
            val storedSeen = prefs.getStringSet(Config.KEY_SEEN_IDS, emptySet()) ?: emptySet()
            val seen = HashSet(storedSeen)

            val currentIds = (0 until events.length()).mapNotNull { i ->
                events.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }
            }
            val fresh = mutableListOf<JSONObject>()

            when {
                seen.isEmpty() && previousId.isEmpty() -> {
                    // Первый запуск: просто запоминаем текущую ленту, без уведомлений.
                    seen.addAll(currentIds)
                }
                seen.isEmpty() -> {
                    // Обновление с версии, где был только last_event_id, — не шлём старое.
                    seen.addAll(currentIds)
                }
                else -> {
                    for (i in 0 until events.length()) {
                        val event = events.optJSONObject(i) ?: continue
                        val id = event.optString("id")
                        if (id.isNotBlank() && !seen.contains(id)) fresh.add(event)
                    }
                    seen.addAll(currentIds)
                    if (seen.size > 100) {
                        seen.clear()
                        seen.addAll(currentIds)
                    }
                }
            }

            val newest = if (events.length() > 0) events.optJSONObject(0) else null
            prefs.edit()
                .putStringSet(Config.KEY_SEEN_IDS, seen)
                .putString(Config.KEY_LAST_ID, newest?.optString("id") ?: "")
                .putString(Config.KEY_LAST_TITLE, newest?.optString("title") ?: "")
                .putString(Config.KEY_LAST_CHECK, checkedAt)
                .putString(Config.KEY_LAST_ERROR, "")
                .apply()

            fresh.forEach { Notifications.show(context, it) }
            CheckResult(fresh.size, null, checkedAt)
        } catch (e: Exception) {
            val error = "${e.javaClass.simpleName}: ${e.message}"
            prefs.edit()
                .putString(Config.KEY_LAST_CHECK, checkedAt)
                .putString(Config.KEY_LAST_ERROR, error)
                .apply()
            CheckResult(0, error, checkedAt)
        }
    }

    fun timestamp(): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(Date())
}
