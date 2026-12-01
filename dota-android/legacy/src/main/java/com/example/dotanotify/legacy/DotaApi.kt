package com.example.dotanotify.legacy

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object DotaApi {
    fun fetchEvents(sourceUrl: String): JSONArray {
        // raw.githubusercontent.com кэширует ответы, поэтому добавляем уникальный параметр.
        val separator = if (sourceUrl.contains('?')) '&' else '?'
        val url = "$sourceUrl${separator}t=${System.currentTimeMillis()}"
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("User-Agent", "DotaUpdateNotifier/1.0 (Android)")
        connection.setRequestProperty("Cache-Control", "no-cache")
        return try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("HTTP $code")
            val body = connection.inputStream.use { stream ->
                BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { reader ->
                    val result = StringBuilder()
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (result.length > 1_000_000) throw IllegalStateException("JSON слишком большой")
                        result.append(line).append('\n')
                    }
                    result.toString()
                }
            }
            JSONObject(body).optJSONArray("events") ?: JSONArray()
        } finally {
            connection.disconnect()
        }
    }
}
