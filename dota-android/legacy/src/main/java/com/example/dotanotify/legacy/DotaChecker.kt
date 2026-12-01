package com.example.dotanotify.legacy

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

            // При первом запуске просто запоминаем текущую точку отсчёта,
            // иначе телефон засыпал бы старыми патчами.
            var newIndex = -1
            if (previousId.isNotEmpty()) {
                for (i in 0 until events.length()) {
                    if (events.optJSONObject(i)?.optString("id") == previousId) {
                        newIndex = i
                        break
                    }
                }
            }

            val fresh = mutableListOf<JSONObject>()
            if (newIndex > 0) {
                for (i in 0 until minOf(newIndex, 3)) {
                    events.optJSONObject(i)?.let { fresh.add(it) }
                }
            }

            val newest = if (events.length() > 0) events.optJSONObject(0) else null
            prefs.edit()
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
