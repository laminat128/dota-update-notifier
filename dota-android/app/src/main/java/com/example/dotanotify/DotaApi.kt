package com.example.dotanotify

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class SteamNews(
    val id: String,
    val title: String,
    val date: Long,
    val text: String,
    val url: String,
    val official: Boolean,
)

object DotaApi {
    fun fetchEvents(sourceUrl: String): JSONArray {
        val body = get(sourceUrl, 15_000)
        return JSONObject(body).getJSONArray("events")
    }

    internal fun fetchBranches(): List<SteamBranchSnapshot> =
        SteamBranchMonitor.parseAppInfo(JSONObject(get(Config.BUILD_URL, 15_000))).also {
            check(it.any { branch -> branch.name == SteamBranchMonitor.PUBLIC }) {
                "Public Steam build not present in the response"
            }
        }

    fun fetchNews(): List<SteamNews> {
        val json = JSONObject(get(Config.NEWS_URL, 20_000))
        val items = json.getJSONObject("appnews").getJSONArray("newsitems")
        val result = mutableListOf<SteamNews>()
        for (i in 0 until items.length()) {
            val node = items.optJSONObject(i) ?: continue
            val title = node.optString("title").trim()
            if (title.isEmpty()) continue
            val raw = clean(node.optString("contents"))
            result += SteamNews(
                id = node.optString("gid"),
                title = title,
                date = node.optLong("date"),
                text = raw,
                url = node.optString("url"),
                official = node.optString("feedname") in setOf("steam_community_announcements", "steam_updates"),
            )
        }
        return result
    }

    private fun get(url: String, timeout: Int): String {
        // raw.githubusercontent.com кэширует ответы, поэтому добавляем уникальный параметр.
        val separator = if (url.contains('?')) '&' else '?'
        val target = if (url.startsWith("https://raw.githubusercontent.com")) {
            "$url${separator}t=${System.currentTimeMillis()}"
        } else {
            url
        }
        val connection = URL(target).openConnection() as HttpURLConnection
        connection.connectTimeout = timeout
        connection.readTimeout = timeout
        connection.setRequestProperty("User-Agent", "DotaUpdater/1.6e (Android)")
        connection.setRequestProperty("Accept", "application/json, text/xml, */*")
        connection.setRequestProperty("Cache-Control", "no-cache")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            BufferedReader(InputStreamReader(connection.inputStream, StandardCharsets.UTF_8)).use { reader ->
                val result = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (result.length > 2_000_000) throw IllegalStateException("Ответ слишком большой")
                    result.append(line).append('\n')
                }
                result.toString()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(value: String): String = value
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
        .replace(Regex("\\s+"), " ").trim()
}
