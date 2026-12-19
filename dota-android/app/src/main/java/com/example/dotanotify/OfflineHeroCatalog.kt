package com.example.dotanotify

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import org.json.JSONObject

/** Bundled roster and descriptions let the entire video catalog open offline. */
internal object OfflineHeroCatalog {
    private val languages = setOf("english", "russian", "ukrainian")

    fun roster(context: Context, language: String): JSONObject? = read(context, language, "roster.json")

    fun hero(context: Context, language: String, id: Int): JSONObject? =
        read(context, language, "$id.json")?.takeIf { it.optInt("id") == id }
            ?: read(context, "english", "$id.json")?.takeIf { it.optInt("id") == id }

    fun hasNetwork(context: Context): Boolean = runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        manager?.getNetworkCapabilities(manager.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }.getOrDefault(true)

    private fun read(context: Context, language: String, filename: String): JSONObject? {
        if (language !in languages) return null
        return runCatching {
            context.assets.open("offline_heroes/$language/$filename").bufferedReader(Charsets.UTF_8).use {
                JSONObject(it.readText())
            }
        }.getOrNull()
    }
}
