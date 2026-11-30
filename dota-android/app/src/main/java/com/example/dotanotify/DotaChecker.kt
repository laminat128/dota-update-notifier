package com.example.dotanotify

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CheckResult(val count: Int, val error: String?, val checkedAt: String)

object DotaChecker {
    private const val MAX_HISTORY = 100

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

        val errorText = errors.joinToString("; ")
        val newStatus = when {
            fresh.isNotEmpty() -> fresh.joinToString("; ") { it.optString("title") }
            errorText.isNotBlank() -> "Ошибка проверки"
            else -> "Обновлений нет"
        }

        // Предыдущее состояние уходит в историю перед записью нового.
        val previousTitle = prefs.getString(Config.KEY_LAST_TITLE, "") ?: ""
        val previousCheck = prefs.getString(Config.KEY_LAST_CHECK, "") ?: ""
        if (!firstRun && previousTitle.isNotBlank()) {
            pushHistory(prefs, previousCheck, previousTitle)
        }

        prefs.edit()
            .putBoolean(Config.KEY_INITIALIZED, true)
            .putStringSet(Config.KEY_SEEN_IDS, seen)
            .putString(Config.KEY_LAST_ID, fresh.firstOrNull()?.optString("id")
                ?: prefs.getString(Config.KEY_LAST_ID, "") ?: "")
            .putString(Config.KEY_LAST_TITLE, newStatus)
            .putString(Config.KEY_LAST_CHECK, checkedAt)
            .putString(Config.KEY_LAST_ERROR, errorText)
            .apply()

        fresh.forEach { Notifications.show(context, it) }
        return CheckResult(fresh.size, errorText.ifBlank { null }, checkedAt)
    }

    fun history(context: Context): List<Pair<String, String>> {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val array = try {
            JSONArray(prefs.getString(Config.KEY_HISTORY, "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
        val result = mutableListOf<Pair<String, String>>()
        for (i in 0 until array.length()) {
            val node = array.optJSONObject(i) ?: continue
            result += (node.optString("time") to node.optString("title"))
        }
        return result
    }

    private fun pushHistory(prefs: SharedPreferences, time: String, title: String) {
        val array = try {
            JSONArray(prefs.getString(Config.KEY_HISTORY, "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
        array.put(0, JSONObject().put("time", time).put("title", title))
        while (array.length() > MAX_HISTORY) array.remove(array.length() - 1)
        prefs.edit().putString(Config.KEY_HISTORY, array.toString()).apply()
    }

    fun timestamp(): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(Date())
}
