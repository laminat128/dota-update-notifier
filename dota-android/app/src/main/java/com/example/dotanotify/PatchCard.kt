package com.example.dotanotify

import android.content.SharedPreferences
import org.json.JSONObject
import java.net.URI
import java.util.Locale

internal data class PatchCard(val title: String, val text: String, val url: String?, val date: Long) {
    val version: String? get() = VERSION.find(title)?.value

    private fun toJson(): String = JSONObject()
        .put("title", title).put("text", text).put("url", url.orEmpty()).put("date", date)
        .toString()

    companion object {
        private val VERSION = Regex("""\b[7-9]\.\d{2}[a-z]?\b""", RegexOption.IGNORE_CASE)

        fun load(prefs: SharedPreferences): PatchCard? = runCatching {
            val item = JSONObject(prefs.getString(Config.KEY_LATEST_PATCH, null) ?: return null)
            PatchCard(item.getString("title"), item.optString("text"),
                officialArticleUrl(item.optString("url")), item.optLong("date"))
        }.getOrNull()

        fun saveLatest(
            prefs: SharedPreferences,
            editor: SharedPreferences.Editor,
            candidates: List<JSONObject>,
            directPatch: JSONObject?,
            fresh: List<JSONObject>,
        ) {
            val previous = load(prefs)
            val latest = (candidates.asSequence() + listOfNotNull(directPatch).asSequence())
                .filter { it.optString("type") == "patch" }
                .mapNotNull { item ->
                    val title = item.optString("title").trim().take(240)
                    if (title.isBlank()) return@mapNotNull null
                    val text = item.optString("text").replace(Regex("""<[^>]+>"""), " ")
                        .replace(Regex("""\s+"""), " ").trim()
                    val short = if (text.length > 240) text.take(239).trimEnd() + "…" else text
                    PatchCard(title, short, officialArticleUrl(item.optString("url")), DotaChecker.eventTimeMs(item))
                }
                .maxWithOrNull(compareBy<PatchCard> { it.date }.thenBy { it.url != null }.thenBy { it.text.length })
            if (latest != null && (previous == null || latest.date > previous.date ||
                    (latest.date == previous.date && (latest.url != null || previous.url == null)))) {
                editor.putString(Config.KEY_LATEST_PATCH, latest.toJson())
            }
            val freshBuild = fresh.asSequence().filter { it.optString("type") == "build" }
                .maxByOrNull(DotaChecker::eventTimeMs)
            val freshPatch = fresh.asSequence().filter { it.optString("type") == "patch" }
                .maxByOrNull(DotaChecker::eventTimeMs)
            val buildTime = freshBuild?.let(DotaChecker::eventTimeMs) ?: 0L
            val patchTime = maxOf(latest?.date ?: 0L, freshPatch?.let(DotaChecker::eventTimeMs) ?: 0L)
            val previousBuildTime = prefs.getLong(Config.KEY_BUILD_WITHOUT_NOTES_TIME, 0L)
            // We cannot infer a Steam build's notes from a build ID. Keep the separately
            // published patch card and flag a newer build without a known article.
            if (freshBuild != null && (if (buildTime > 0) buildTime > patchTime else freshPatch == null)) {
                editor.putString(Config.KEY_BUILD_WITHOUT_NOTES,
                    freshBuild.optString("build_id").takeIf { id -> id.all(Char::isDigit) }
                        ?.take(24).orEmpty().ifBlank { "unknown" })
                editor.putLong(Config.KEY_BUILD_WITHOUT_NOTES_TIME, buildTime)
            } else if (freshPatch != null && (previousBuildTime <= 0L || patchTime >= previousBuildTime)) {
                editor.remove(Config.KEY_BUILD_WITHOUT_NOTES)
                editor.remove(Config.KEY_BUILD_WITHOUT_NOTES_TIME)
            }
        }

        /** Only open an individual article at an official destination, never a feed or arbitrary URI. */
        fun officialArticleUrl(raw: String): String? {
            val candidate = raw.trim()
            val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.ROOT) ?: return null
            if (uri.scheme != "https" || uri.userInfo != null || (uri.port != -1 && uri.port != 443)) return null
            val path = uri.path.orEmpty().trimEnd('/')
            val article = when (host) {
                "www.dota2.com", "dota2.com" -> Regex("""/(?:[a-z]{2}/)?(?:patches|newsentry|news)/[^/]+(?:/[^/]+)*""")
                    .matches(path)
                "store.steampowered.com", "steamstore-a.akamaihd.net" ->
                    Regex("""/news/(?:app/570/view/\d+|externalpost/steam_(?:community_announcements|updates)/\d+)""")
                        .matches(path)
                "steamcommunity.com", "www.steamcommunity.com" -> Regex("""/(?:(?:games/(?:570|dota2)|ogg/570)/announcements/detail/\d+|app/570/eventcomments/\d+)""")
                    .matches(path)
                else -> false
            }
            return candidate.takeIf { article }
        }
    }
}
