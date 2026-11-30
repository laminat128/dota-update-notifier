package com.example.dotanotify

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CheckResult(val count: Int, val error: String?, val checkedAt: String)

data class HistoryRecord(val time: String, val title: String, val details: String)

object DotaChecker {
    private const val MAX_HISTORY = 100

    /**
     * [minIntervalMs] > 0 используется для фоновых проверок: если проверка
     * уже была только что (например, сработали и будильник, и WorkManager),
     * повторная запись в историю не создаётся.
     */
    @Synchronized
    fun check(context: Context, minIntervalMs: Long = 0L): CheckResult {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val nowMs = System.currentTimeMillis()
        if (minIntervalMs > 0) {
            val lastMs = prefs.getLong(Config.KEY_LAST_CHECK_MS, 0L)
            if (nowMs - lastMs in 0 until minIntervalMs) {
                return CheckResult(0, null, timestamp())
            }
        }
        prefs.edit().putLong(Config.KEY_LAST_CHECK_MS, nowMs).apply()
        val checkedAt = timestamp()
        if (!hasInternet(context)) {
            val errorText = L10n.t(context, "no_internet")
            pushHistory(prefs, checkedAt, errorText)
            prefs.edit()
                .putString(Config.KEY_LAST_TITLE, errorText)
                .putString(Config.KEY_LAST_DETAILS, "")
                .putString(Config.KEY_LAST_CHECK, checkedAt)
                .putString(Config.KEY_LAST_ERROR, errorText)
                .apply()
            return CheckResult(0, errorText, checkedAt)
        }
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
        val isNetworkError = errors.isNotEmpty() && errors.all { isNetworkIssue(it) }
        val displayError = when {
            errorText.isBlank() -> ""
            isNetworkError -> L10n.t(context, "no_internet")
            else -> L10n.t(context, "check_error")
        }
        val newStatus = when {
            fresh.isNotEmpty() -> fresh.joinToString("; ") { it.optString("title") }
            displayError.isNotBlank() -> displayError
            else -> L10n.t(context, "no_updates")
        }
        // Подробности показываем для смены клиента: «сборка 123 → 124, ветка public».
        // У новостей заголовок уже описывает событие, поэтому текст в историю не дублируем.
        val freshDetails = fresh
            .filter { it.optString("type") == "build" }
            .mapNotNull { it.optString("text").trim().takeIf { text -> text.isNotBlank() } }
            .joinToString("\n")

        // Каждая проверка — отдельная запись в истории, даже если обновлений нет.
        pushHistory(prefs, checkedAt, newStatus.ifBlank { L10n.t(context, "no_updates") }, freshDetails)

        prefs.edit()
            .putBoolean(Config.KEY_INITIALIZED, true)
            .putStringSet(Config.KEY_SEEN_IDS, seen)
            .putString(Config.KEY_LAST_ID, fresh.firstOrNull()?.optString("id")
                ?: prefs.getString(Config.KEY_LAST_ID, "") ?: "")
            .putString(Config.KEY_LAST_TITLE, newStatus)
            .putString(Config.KEY_LAST_DETAILS, freshDetails)
            .putString(Config.KEY_LAST_CHECK, checkedAt)
            .putString(Config.KEY_LAST_ERROR, if (displayError.isNotBlank()) displayError else "")
            .apply()

        fresh.forEach { Notifications.show(context, it) }
        return CheckResult(fresh.size, displayError.ifBlank { null }, checkedAt)
    }

    fun history(context: Context): List<HistoryRecord> {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val array = try {
            JSONArray(prefs.getString(Config.KEY_HISTORY, "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
        val result = mutableListOf<HistoryRecord>()
        for (i in 0 until array.length()) {
            val node = array.optJSONObject(i) ?: continue
            result += HistoryRecord(
                time = node.optString("time"),
                title = node.optString("title"),
                details = node.optString("text"),
            )
        }
        return result
    }

    private fun pushHistory(
        prefs: SharedPreferences,
        time: String,
        title: String,
        details: String = "",
    ) {
        val array = try {
            JSONArray(prefs.getString(Config.KEY_HISTORY, "[]") ?: "[]")
        } catch (e: Exception) {
            JSONArray()
        }
        val next = JSONArray()
        next.put(JSONObject().put("time", time).put("title", title).put("text", details))
        for (i in 0 until array.length()) {
            if (next.length() >= MAX_HISTORY) break
            next.put(array.opt(i))
        }
        prefs.edit().putString(Config.KEY_HISTORY, next.toString()).apply()
    }

    fun timestamp(): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("ru")).format(Date())

    private fun hasInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } else {
            @Suppress("DEPRECATION")
            cm.activeNetworkInfo?.isConnected == true
        }
    }

    private fun isNetworkIssue(text: String): Boolean {
        val t = text.lowercase()
        return t.contains("unknownhost") ||
            t.contains("unable to resolve host") ||
            t.contains("no address associated") ||
            t.contains("sslhandshake") ||
            t.contains("connection closed") ||
            t.contains("connectexception") ||
            t.contains("sockettimeout") ||
            t.contains("socketexception") ||
            t.contains("econnreset") ||
            t.contains("network is unreachable") ||
            t.contains("failed to connect") ||
            t.contains("timed out")
    }
}
