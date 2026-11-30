package com.example.dotanotify

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date

data class DirectResult(
    val events: List<JSONObject>,
    val errors: List<String>,
    val firstRun: Boolean,
)

/** Опрашивает Steam напрямую, чтобы уведомления не зависели от задержек GitHub Actions. */
object DirectChecker {
    private val patchRe = Regex(
        """\b(patch|hotfix|update|fix|balance|gameplay|tweak|adjust)\b|\b7\.\d+[a-z]?\b""",
        RegexOption.IGNORE_CASE,
    )
    private val eventRe = Regex(
        """\b(event|events|event pass|battle pass|compendium|festival|season|diretide|crownfall|new bloom|immortal|treasure|underlord)\b""",
        RegexOption.IGNORE_CASE,
    )

    fun check(context: Context): DirectResult {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val stored = prefs.getString(Config.KEY_DIRECT_STATE, "") ?: ""
        val state = parse(stored)
        val errors = mutableListOf<String>()

        var build: BuildInfo? = null
        try {
            build = DotaApi.fetchBuild()
        } catch (e: Exception) {
            errors += "build ID: ${e.javaClass.simpleName}: ${e.message}"
        }
        val buildId = build?.buildId
        val buildTime = build?.time ?: 0L

        val news = try {
            DotaApi.fetchNews()
        } catch (e: Exception) {
            errors += "Steam-новости: ${e.javaClass.simpleName}: ${e.message}"
            emptyList()
        }

        if (buildId == null && news.isEmpty()) {
            return DirectResult(emptyList(), errors, false)
        }

        val current = if (news.isNotEmpty()) {
            news.associate { key(it) to hash(it) }
        } else {
            state.known
        }
        val firstRun = !state.initialized
        val fresh = mutableListOf<JSONObject>()

        if (state.initialized) {
            val changed = news.filter { state.known[key(it)] != hash(it) }
            // Защита от внезапного расширения ленты: не шлём пачку старых новостей.
            if (changed.size <= 12) {
                for (item in changed) {
                    val key = key(item)
                    val digest = hash(item)
                    val kind = classify(item)
                    val updated = state.known.containsKey(key)
                    val title = when {
                        updated && kind == "event" -> "${L10n.t(context, "event_updated")}: ${item.title}"
                        updated && kind == "patch" -> "${L10n.t(context, "patch_updated")}: ${item.title}"
                        updated -> "${L10n.t(context, "news_updated")}: ${item.title}"
                        else -> item.title
                    }
                    val text = item.text.takeIf { it.isNotBlank() }
                        ?: L10n.t(context, "new_news")
                    fresh += event(
                        "news-$key-$digest",
                        kind,
                        title,
                        text.take(240),
                        "https://www.dota2.com/news",
                        item.date,
                        null,
                    )
                }
            }

            val previousBuildId = state.buildId
            if (previousBuildId != null && buildId != null && buildId != previousBuildId) {
                // Пишем не только «клиент обновлён», но и конкретные детали:
                // какая сборка сменилась, на какой ветке и когда она собрана.
                val details = L10n.t(
                    context,
                    "client_updated_details",
                    previousBuildId,
                    buildId,
                    build?.branch ?: "public",
                    formatBuildTime(context, buildTime),
                )
                val buildEvent = event(
                    "build-$buildId-$buildTime",
                    "build",
                    L10n.t(context, "client_updated"),
                    details,
                    Config.PATCHES_URL,
                    buildTime,
                    buildId,
                )
                // Пометка для DotaChecker: у этого события уже есть точные детали.
                buildEvent.put("detailed", true)
                fresh += buildEvent
            }
        }

        val next = State(
            initialized = true,
            buildId = buildId ?: state.buildId,
            known = current,
        )
        prefs.edit().putString(Config.KEY_DIRECT_STATE, next.serialize()).apply()
        return DirectResult(fresh, errors, firstRun)
    }

    private data class State(
        val initialized: Boolean,
        val buildId: String?,
        val known: Map<String, String>,
    ) {
        fun serialize(): String {
            val json = JSONObject()
            json.put("initialized", initialized)
            json.put("build_id", buildId ?: "")
            val knownJson = JSONObject()
            known.forEach { (k, v) -> knownJson.put(k, v) }
            json.put("known_news", knownJson)
            return json.toString()
        }
    }

    private fun parse(raw: String): State {
        if (raw.isBlank()) return State(false, null, emptyMap())
        return try {
            val json = JSONObject(raw)
            val knownJson = json.optJSONObject("known_news") ?: JSONObject()
            val known = HashMap<String, String>()
            val keys = knownJson.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                known[k] = knownJson.optString(k)
            }
            State(
                initialized = json.optBoolean("initialized"),
                buildId = json.optString("build_id").ifBlank { null },
                known = known,
            )
        } catch (e: Exception) {
            State(false, null, emptyMap())
        }
    }

    private fun formatBuildTime(context: Context, time: Long): String {
        if (time <= 0L) return L10n.t(context, "unknown_date")
        return SimpleDateFormat("d MMM yyyy HH:mm", L10n.locale(context)).format(Date(time))
    }

    private fun key(item: SteamNews): String {
        val match = Regex("/view/(\\d+)").find(item.id) ?: Regex("\\b(\\d{10,})\\b").find(item.id)
        return match?.groupValues?.get(1) ?: item.id.ifBlank { hashString(item.title).take(16) }
    }

    private fun hash(item: SteamNews): String =
        hashString("${item.title}|${item.date}|${item.text}").take(16)

    private fun hashString(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun classify(item: SteamNews): String {
        val blob = "${item.title} ${item.text}"
        return when {
            patchRe.containsMatchIn(item.title) -> "patch"
            eventRe.containsMatchIn(blob) -> "event"
            patchRe.containsMatchIn(blob) -> "patch"
            else -> "news"
        }
    }

    private fun event(
        id: String,
        type: String,
        title: String,
        text: String,
        url: String,
        date: Long,
        buildId: String?,
    ): JSONObject = JSONObject()
        .put("id", id)
        .put("type", type)
        .put("title", title)
        .put("text", text)
        .put("url", url)
        .put("time", date)
        .put("build_id", buildId)
}
