package com.example.dotanotify

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL

internal object ExtrasSources {
    const val RELEASE_WEB = "https://github.com/laminat128/dota-update-notifier/releases/tag/dota-apk-latest"
    const val STEAM_STATUS_WEB = "https://steamstat.us/"
    const val STEAM_NEWS_WEB = "https://store.steampowered.com/news/app/570"
    private const val RELEASE_API = "https://api.github.com/repos/laminat128/dota-update-notifier/releases/tags/dota-apk-latest"
    private const val RELEASE_APK = "https://github.com/laminat128/dota-update-notifier/releases/download/dota-apk-latest/dota-update-notifier.apk"
    private const val GC_API = "https://api.steampowered.com/IGCVersion_570/GetServerVersion/v1/"
    private const val STEAM_API = "https://api.steampowered.com/ISteamWebAPIUtil/GetServerInfo/v1/"
    private const val EVENT_API = "https://store.steampowered.com/events/ajaxgetpartnereventspageable/?appid=570&clan_accountid=3703047&offset=0&count=30"
    private const val APK_LIMIT = 32 * 1024 * 1024L
    private val scheduledTypes = setOf(2, 17, 20, 21, 22, 23, 24, 25, 26, 31, 32, 33, 35)

    enum class Probe { RESPONDING, REPORTED_ERROR, UNKNOWN }
    data class ServiceStatus(val steam: Probe, val coordinator: Probe, val atMillis: Long)
    data class Event(val name: String, val url: String, val startMillis: Long, val endMillis: Long)
    data class Release(val currentVersion: String, val remoteVersion: String, val newer: Boolean, val replaceable: Boolean)

    fun status(): ServiceStatus {
        val gc = coordinator()
        val steam = runCatching {
            val value = json(STEAM_API).optLong("servertime", 0)
            if (value > 0) Probe.RESPONDING else Probe.UNKNOWN
        }.getOrDefault(Probe.UNKNOWN)
        return ServiceStatus(steam, gc, System.currentTimeMillis())
    }

    fun coordinator(): Probe = try {
        coordinatorFrom(json(GC_API))
    } catch (e: SourceHttpError) {
        if (e.status in setOf(500, 502, 503, 504)) Probe.REPORTED_ERROR else Probe.UNKNOWN
    } catch (_: Exception) {
        Probe.UNKNOWN
    }

    internal fun coordinatorFrom(data: JSONObject): Probe {
        val result = data.optJSONObject("result") ?: return Probe.UNKNOWN
        return when (result.opt("success")) {
            false -> Probe.REPORTED_ERROR
            true -> if (result.optLong("active_version") > 0) Probe.RESPONDING else Probe.UNKNOWN
            else -> Probe.UNKNOWN
        }
    }

    fun events(language: String, nowMillis: Long = System.currentTimeMillis()): List<Event> {
        val steamLanguage = when (language) { "ru" -> "russian"; "uk" -> "ukrainian"; else -> "english" }
        return eventsFrom(json("$EVENT_API&l=$steamLanguage", maxSize = 5 * 1024 * 1024L), nowMillis)
    }

    internal fun eventsFrom(data: JSONObject, nowMillis: Long): List<Event> {
        val success = data.opt("success")
        if (success != true && (success !is Number || success.toDouble() != 1.0)) {
            throw IOException("Valve event feed did not report success")
        }
        val list = data.optJSONArray("events") ?: throw IOException("Missing Steam event list")
        return (0 until list.length()).mapNotNull { i ->
            val event = list.optJSONObject(i) ?: return@mapNotNull null
            val start = event.optLong("rtime32_start_time")
            val end = event.optLong("rtime32_end_time")
            val name = event.optString("event_name").trim().take(180)
            val id = event.optString("gid")
            if (event.optInt("appid", 570) != 570 ||
                event.optInt("event_type") !in scheduledTypes ||
                start !in 1..4_102_444_800L || end !in 1..4_102_444_800L ||
                end <= start || end * 1000 <= nowMillis ||
                name.isBlank() || !id.matches(Regex("[0-9]{1,24}"))
            ) return@mapNotNull null
            Event(name, "$STEAM_NEWS_WEB/view/$id", start * 1000, end * 1000)
        }.distinctBy { it.url }.sortedWith(compareBy<Event> { it.endMillis }.thenBy { it.startMillis })
    }

    @Suppress("DEPRECATION")
    fun release(context: Context): Release {
        val payload = json(RELEASE_API)
        if (payload.optBoolean("draft") || payload.optString("tag_name") != "dota-apk-latest") {
            throw IOException("Not a public APK release")
        }
        val assets = payload.optJSONArray("assets") ?: throw IOException("Release has no assets")
        val apk = (0 until assets.length()).mapNotNull { assets.optJSONObject(it) }
            .firstOrNull {
                it.optString("name") == "dota-update-notifier.apk" &&
                    it.optString("browser_download_url") == RELEASE_APK &&
                    it.optLong("size") in 1..APK_LIMIT
            } ?: throw IOException("Known APK asset missing")
        val file = File.createTempFile("extras-release-", ".apk", context.cacheDir)
        try {
            file.outputStream().use { out -> transfer(RELEASE_APK, APK_LIMIT, out, true) }
            if (file.length() != apk.optLong("size")) throw IOException("APK size mismatch")
            val digest = apk.optString("digest")
            if (digest.startsWith("sha256:")) {
                val actual = file.inputStream().use { input ->
                    val md = java.security.MessageDigest.getInstance("SHA-256")
                    val buf = ByteArray(8192)
                    while (true) {
                        val count = input.read(buf)
                        if (count < 0) break
                        md.update(buf, 0, count)
                    }
                    md.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
                }
                if (!actual.equals(digest.removePrefix("sha256:"), ignoreCase = true)) {
                    throw IOException("APK digest mismatch")
                }
            }
            val manager = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else PackageManager.GET_SIGNATURES
            val remote = manager.getPackageArchiveInfo(file.absolutePath, flags)
                ?: throw IOException("Invalid APK metadata")
            if (remote.packageName != "com.example.dotanotify") throw IOException("Unexpected APK package")
            val installed = manager.getPackageInfo(context.packageName, flags)
            val installedSigners = signers(installed)
            val remoteSigners = signers(remote)
            return Release(
                installed.versionName ?: version(installed).toString(),
                remote.versionName ?: version(remote).toString(),
                version(remote) > version(installed),
                remote.packageName == installed.packageName &&
                    installedSigners.isNotEmpty() && installedSigners == remoteSigners,
            )
        } finally {
            file.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures)
            ?.map { it.toCharsString() }?.toSet().orEmpty()

    @Suppress("DEPRECATION")
    private fun version(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private fun json(url: String, maxSize: Long = 2 * 1024 * 1024L): JSONObject {
        val out = java.io.ByteArrayOutputStream()
        transfer(url, maxSize, out)
        return JSONObject(out.toString(Charsets.UTF_8.name()))
    }

    private class SourceHttpError(val status: Int) : IOException("Source HTTP $status")

    private fun transfer(url: String, limit: Long, out: OutputStream, apk: Boolean = false) {
        var next = URL(url)
        val allowedHosts = if (apk) {
            setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
        } else setOf("api.github.com", "api.steampowered.com", "store.steampowered.com")
        repeat(5) {
            if (next.protocol != "https" || next.host !in allowedHosts ||
                (next.port != -1 && next.port != 443) || next.userInfo != null
            ) throw IOException("Source redirect refused")
            val connection = next.openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5_000
                connection.readTimeout = 8_000
                connection.setRequestProperty("User-Agent", "DotaUpdater/1.7")
                connection.setRequestProperty("Accept", if (apk) "application/octet-stream" else "application/json")
                val status = connection.responseCode
                if (status in setOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location") ?: throw IOException("Missing redirect")
                    next = URL(next, location)
                } else {
                    if (status !in 200..299) throw SourceHttpError(status)
                    if (connection.contentLengthLong > limit) throw IOException("Source payload too large")
                    connection.inputStream.use { input -> copyLimited(input, out, limit) }
                    return
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long) {
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val count = input.read(buffer)
            if (count == -1) return
            total += count
            if (total > limit) throw IOException("Source payload too large")
            out.write(buffer, 0, count)
        }
    }
}
