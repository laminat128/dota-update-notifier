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
import java.util.TimeZone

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

        // Один и тот же build может прийти и из JSON, и напрямую из Steam.
        // Оставляем одно событие — с точными деталями, если они есть.
        val uniqueCandidates = dedupeCandidates(candidates)
        val buildSequence = extractBuildSequence(uniqueCandidates)

        val storedSeen = prefs.getStringSet(Config.KEY_SEEN_IDS, emptySet()) ?: emptySet()
        val seen = HashSet(storedSeen)
        val firstRun = !prefs.getBoolean(Config.KEY_INITIALIZED, false) &&
            prefs.getString(Config.KEY_LAST_CHECK, "").isNullOrBlank() && seen.isEmpty()

        val fresh = mutableListOf<JSONObject>()
        val currentIds = uniqueCandidates.mapNotNull { it.optString("id").takeIf { id -> id.isNotBlank() } }
        if (firstRun) {
            // Первый запуск: запоминаем всё текущее, без уведомлений.
            seen.addAll(currentIds)
        } else {
            for (event in uniqueCandidates) {
                val id = event.optString("id")
                if (id.isNotBlank() && !seen.contains(id)) fresh += event
            }
            seen.addAll(currentIds)
            if (seen.size > 200) {
                seen.clear()
                seen.addAll(currentIds)
            }
        }

        // Если событие о сборке пришло из JSON без деталей, добавляем их по
        // последовательности сборок: старая → новая, ветка и время сборки.
        for (event in fresh) {
            if (event.optString("type") == "build" && !event.optBoolean("detailed")) {
                enrichBuildEvent(context, event, buildSequence)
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
        backfillClientDetails(context, prefs, buildSequence)
        return CheckResult(fresh.size, displayError.ifBlank { null }, checkedAt)
    }

    private fun dedupeCandidates(events: List<JSONObject>): List<JSONObject> {
        val byId = LinkedHashMap<String, JSONObject>()
        for (event in events) {
            val id = event.optString("id")
            if (id.isBlank()) continue
            byId[id] = betterEvent(byId[id], event)
        }
        val byBuild = LinkedHashMap<String, JSONObject>()
        val others = mutableListOf<JSONObject>()
        for (event in byId.values) {
            if (event.optString("type") == "build") {
                val buildId = event.optString("build_id").ifBlank { event.optString("id") }
                byBuild[buildId] = betterEvent(byBuild[buildId], event)
            } else {
                others += event
            }
        }
        return others + byBuild.values
    }

    private fun betterEvent(current: JSONObject?, candidate: JSONObject): JSONObject {
        if (current == null) return candidate
        val currentDetailed = current.optBoolean("detailed")
        val candidateDetailed = candidate.optBoolean("detailed")
        if (currentDetailed != candidateDetailed) {
            return if (candidateDetailed) candidate else current
        }
        return if (candidate.optString("text").length > current.optString("text").length) {
            candidate
        } else {
            current
        }
    }

    private fun extractBuildSequence(events: List<JSONObject>): List<JSONObject> =
        events
            .filter { it.optString("type") == "build" && it.optString("build_id").isNotBlank() }
            .sortedBy { eventTimeMs(it) }

    private fun enrichBuildEvent(
        context: Context,
        event: JSONObject,
        sequence: List<JSONObject>,
    ) {
        val buildId = event.optString("build_id")
        val index = sequence.indexOfFirst { it.optString("build_id") == buildId }
        if (index < 0) return
        detailsForBuild(context, sequence, index)?.let { event.put("text", it) }
    }

    private fun detailsForBuild(
        context: Context,
        sequence: List<JSONObject>,
        index: Int,
    ): String? {
        val event = sequence.getOrNull(index) ?: return null
        val buildId = event.optString("build_id").ifBlank { event.optString("id") }
        if (buildId.isBlank()) return null
        val previous = sequence.getOrNull(index - 1)
            ?.optString("build_id")
            ?.takeIf { it.isNotBlank() && it != buildId }
        val branch = event.optString("branch").ifBlank { "public" }
        val time = formatEventTime(context, eventTimeMs(event))
        return if (previous != null) {
            L10n.t(context, "client_updated_details", previous, buildId, branch, time)
        } else {
            L10n.t(context, "client_updated_new_details", buildId, branch, time)
        }
    }

    /**
     * Исправляет старые записи истории, созданные до 1.5.0: подбирает к ним
     * событие сборки по времени проверки и дописывает «что именно обновилось».
     */
    private fun backfillClientDetails(
        context: Context,
        prefs: SharedPreferences,
        sequence: List<JSONObject>,
    ) {
        if (sequence.size < 2) return
        val array = try {
            JSONArray(prefs.getString(Config.KEY_HISTORY, "[]") ?: "[]")
        } catch (e: Exception) {
            return
        }
        val maxDelayMs = 48L * 60L * 60L * 1000L
        val slackMs = 5L * 60L * 1000L
        for (i in 0 until array.length()) {
            val node = array.optJSONObject(i) ?: continue
            if (!L10n.isClientUpdateTitle(node.optString("title"))) continue
            val existingText = node.optString("text")
            if (existingText.isNotBlank() && L10n.isDetailedUpdateText(existingText)) continue
            val recordMs = parseLocalStamp(node.optString("time"))
            if (recordMs <= 0L) continue
            val index = sequence.indexOfLast {
                val time = eventTimeMs(it)
                time > 0L && time <= recordMs + slackMs
            }
            if (index < 0) continue
            val eventMs = eventTimeMs(sequence[index])
            if (eventMs <= 0L || recordMs - eventMs > maxDelayMs) continue
            val details = detailsForBuild(context, sequence, index) ?: continue
            node.put("text", details)
            if ((prefs.getString(Config.KEY_LAST_CHECK, "") ?: "") == node.optString("time")) {
                prefs.edit().putString(Config.KEY_LAST_DETAILS, details).apply()
            }
            prefs.edit().putString(Config.KEY_HISTORY, array.toString()).apply()
            return
        }
    }

    private fun eventTimeMs(event: JSONObject): Long {
        val raw = event.opt("time")
        if (raw is Number) {
            val value = raw.toLong()
            return if (value > 10_000_000_000L) value else value * 1000L
        }
        val text = raw?.toString().orEmpty()
        if (text.isBlank()) return 0L
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
        )
        for (pattern in patterns) {
            try {
                val format = SimpleDateFormat(pattern, Locale.US)
                format.timeZone = TimeZone.getTimeZone("UTC")
                format.parse(text)?.let { return it.time }
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    private fun parseLocalStamp(value: String): Long {
        if (value.isBlank()) return 0L
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("ru")).parse(value)?.time ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun formatEventTime(context: Context, timeMs: Long): String =
        if (timeMs <= 0L) {
            L10n.t(context, "unknown_date")
        } else {
            SimpleDateFormat("d MMM yyyy HH:mm", L10n.locale(context)).format(Date(timeMs))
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
