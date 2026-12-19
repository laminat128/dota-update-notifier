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
    private const val APK_NAME = "dota-update-notifier.apk"
    private const val APK_PACKAGE = "com.example.dotanotify"
    private const val APK_LIMIT = 256 * 1024 * 1024L
    private const val VERSION_MANIFEST = "dota-release-version.json"
    private const val VERSION_MANIFEST_URL = "https://github.com/laminat128/dota-update-notifier/releases/download/dota-apk-latest/dota-release-version.json"
    private const val VERSION_MANIFEST_LIMIT = 16 * 1024L
    private val versionPattern = Regex("""([0-9]{1,6})\.([0-9]{1,6})([a-z]?)""")
    private val titlePattern = Regex("""DotaUpdater v?([0-9]{1,6}\.[0-9]{1,6}[a-z]?)""")
    private val shaPattern = Regex("sha256:[0-9a-f]{64}", RegexOption.IGNORE_CASE)
    private val scheduledTypes = setOf(2, 17, 20, 21, 22, 23, 24, 25, 26, 31, 32, 33, 35)

    enum class Probe { RESPONDING, REPORTED_ERROR, UNKNOWN }
    data class ServiceStatus(val steam: Probe, val coordinator: Probe, val atMillis: Long)
    data class Event(val name: String, val url: String, val startMillis: Long, val endMillis: Long)
    data class Release(
        val currentVersion: String,
        val remoteVersion: String?,
        val newer: Boolean?,
        val samePackage: Boolean,
        val size: Long,
        val versionCode: Long?,
        val digest: String?,
    )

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

    fun release(context: Context): Release {
        val installed = context.packageManager.getPackageInfo(context.packageName, 0)
        val current = installed.versionName ?: version(installed).toString()
        val payload = json(RELEASE_API, maxSize = 256 * 1024L)
        if (payload.optBoolean("draft") || payload.optBoolean("prerelease") ||
            payload.optString("tag_name") != "dota-apk-latest"
        ) throw IOException("Not a public APK release")
        val rawAssets = payload.optJSONArray("assets") ?: throw IOException("Release has no assets")
        val assets = (0 until rawAssets.length()).mapNotNull { rawAssets.optJSONObject(it) }
        val apk = assets.singleOrNull { it.optString("name") == APK_NAME &&
            it.optString("browser_download_url") == RELEASE_APK &&
            it.optLong("id") > 0 && it.optLong("size") in 1..APK_LIMIT
        } ?: throw IOException("Known APK asset missing")
        val digest = apk.optString("digest").takeIf { shaPattern.matches(it) }
        val manifest = assets.firstOrNull { it.optString("name") == VERSION_MANIFEST }
        val metadata = if (manifest == null) null else runCatching {
            if (manifest.optString("browser_download_url") != VERSION_MANIFEST_URL ||
                manifest.optLong("size") !in 1..VERSION_MANIFEST_LIMIT
            ) throw IOException("Unexpected version metadata asset")
            val small = json(VERSION_MANIFEST_URL, VERSION_MANIFEST_LIMIT, releaseAsset = true)
            val name = small.optString("versionName")
            val code = small.optLong("versionCode")
            if (digest == null || !small.optString("apkDigest").equals(digest, ignoreCase = true) ||
                small.optString("packageName") != APK_PACKAGE || code <= 0 ||
                !versionPattern.matches(name)
            ) throw IOException("Version metadata does not match the release APK")
            name to code
        }.getOrNull()
        // The pre-manifest 1.7 release has an explicit version in its title.
        // This is availability information only, never APK or signer verification.
        // Do not fall back to the title for a present but stale/invalid manifest.
        val remote = metadata?.first ?: if (manifest == null) {
            titlePattern.matchEntire(payload.optString("name").trim())?.groupValues?.get(1)
        } else null
        val newer = if (metadata != null) metadata.second > version(installed) else {
            remote?.let { compareVersionNames(it, current.removeSuffix("-debug")) }?.let { it > 0 }
        }
        return Release(current, remote, newer, context.packageName == APK_PACKAGE, apk.optLong("size"), metadata?.second, digest)
    }

    private fun compareVersionNames(remote: String, local: String): Int? {
        val a = versionPattern.matchEntire(remote)?.groupValues ?: return null
        val b = versionPattern.matchEntire(local)?.groupValues ?: return null
        for (index in 1..2) {
            val result = a[index].toInt().compareTo(b[index].toInt())
            if (result != 0) return result
        }
        return a[3].compareTo(b[3])
    }

    @Suppress("DEPRECATION")
    fun downloadAndVerify(context: Context, release: Release): File {
        if (context.packageName != APK_PACKAGE || release.newer != true || !release.samePackage) {
            throw IOException("Release is not an update for this installation")
        }
        val file = File.createTempFile("extras-release-", ".apk", context.cacheDir)
        var verified = false
        try {
            file.outputStream().use { out -> transfer(RELEASE_APK, release.size, out, releaseAsset = true) }
            if (file.length() != release.size) throw IOException("APK size mismatch")
            if (release.digest != null) {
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
                if (!actual.equals(release.digest.substringAfter(':'), ignoreCase = true)) {
                    throw IOException("APK digest mismatch")
                }
            }
            val manager = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else PackageManager.GET_SIGNATURES
            val remote = manager.getPackageArchiveInfo(file.absolutePath, flags)
                ?: throw IOException("Invalid APK metadata")
            val installed = manager.getPackageInfo(context.packageName, flags)
            val installedSigners = signers(installed)
            if (remote.packageName != installed.packageName || installedSigners.isEmpty() ||
                installedSigners != signers(remote) || version(remote) <= version(installed) ||
                (release.versionCode != null && version(remote) != release.versionCode) ||
                remote.versionName != release.remoteVersion
            ) throw IOException("APK cannot update this installation")
            verified = true
            return file
        } finally {
            if (!verified) file.delete()
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.signingInfo?.apkContentsSigners else info.signatures)
            ?.map { it.toCharsString() }?.toSet().orEmpty()

    @Suppress("DEPRECATION")
    private fun version(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else info.versionCode.toLong()

    private fun json(url: String, maxSize: Long = 2 * 1024 * 1024L, releaseAsset: Boolean = false): JSONObject {
        val out = java.io.ByteArrayOutputStream()
        transfer(url, maxSize, out, releaseAsset)
        return JSONObject(out.toString(Charsets.UTF_8.name()))
    }

    private class SourceHttpError(val status: Int) : IOException("Source HTTP $status")

    private fun transfer(url: String, limit: Long, out: OutputStream, releaseAsset: Boolean = false) {
        var next = URL(url)
        val allowedHosts = if (releaseAsset) {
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
                connection.setRequestProperty("User-Agent", "DotaUpdater/${BuildConfig.VERSION_NAME}")
                connection.setRequestProperty("Accept", if (releaseAsset) "application/octet-stream" else "application/json")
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
