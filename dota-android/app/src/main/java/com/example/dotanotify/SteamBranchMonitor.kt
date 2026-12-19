package com.example.dotanotify

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date

internal data class SteamDepotSnapshot(
    val id: String,
    val manifestId: String,
    // These are full manifest sizes, not the size of the incremental patch.
    val sizeBytes: Long? = null,
    val downloadBytes: Long? = null,
)

internal data class SteamBranchSnapshot(
    val name: String,
    val buildId: String,
    val builtAtEpochSeconds: Long?,
    val depots: List<SteamDepotSnapshot>,
)

internal data class SteamBranchChange(
    val branch: String,
    val previousBuildId: String,
    val buildId: String,
    val observedAtMillis: Long,
    val builtAtEpochSeconds: Long?,
    val changedDepotIds: List<String>,
)

internal data class SteamBranchStatus(
    val lastSuccessfulFetchAtMillis: Long?,
    val lastFetchAtMillis: Long?,
    val latestFetchSucceeded: Boolean?,
)

internal object SteamBranchMonitor {
    const val onBranchStateChangedKey = "steam_public_branch_state"
    const val statusKey = "steam_public_branch_status"
    const val historyKey = "steam_test_branch_history"
    const val PUBLIC = "public"
    private const val HISTORY_LIMIT = 100
    private val idPattern = Regex("""[0-9]{1,24}""")
    private val branchPattern = Regex("""[A-Za-z0-9][A-Za-z0-9_.-]{0,63}""")

    /** Parses only branch metadata returned by the existing anonymous app-info source. */
    fun parseAppInfo(json: JSONObject): List<SteamBranchSnapshot> {
        val depots = json.getJSONObject("data").getJSONObject("570").getJSONObject("depots")
        val branches = depots.getJSONObject("branches")
        return branches.keys().asSequence().filter(branchPattern::matches).mapNotNull branchLoop@{ name ->
            val branch = branches.optJSONObject(name) ?: return@branchLoop null
            if (isAccessRestricted(branch)) return@branchLoop null
            val buildId = parseId(branch.optString("buildid")) ?: return@branchLoop null
            val buildTime = epochSeconds(branch.optLong("timebuildupdated"))
            val manifests = depots.keys().asSequence().filter { parseId(it) != null }.mapNotNull { id ->
                // Never inspect encrypted manifests. A depot is attached only if Steam has
                // returned its own public manifest record for exactly this observed branch.
                val manifest = depots.optJSONObject(id)?.optJSONObject("manifests")?.optJSONObject(name)
                    ?: return@mapNotNull null
                val gid = parseId(manifest.optString("gid")) ?: return@mapNotNull null
                SteamDepotSnapshot(id, gid, positiveBytes(manifest.optLong("size", -1L)),
                    positiveBytes(manifest.optLong("download", -1L)))
            }.sortedWith(compareBy<SteamDepotSnapshot> { it.id.length }.thenBy { it.id }).toList()
            SteamBranchSnapshot(name, buildId, buildTime, manifests)
        }.sortedWith(compareBy<SteamBranchSnapshot> { it.name != PUBLIC }.thenBy { it.name }).toList()
    }

    private fun isAccessRestricted(branch: JSONObject): Boolean =
        listOf("pwdrequired", "passwordrequired", "password_required", "requires_password")
            .any { flag ->
                branch.has(flag) && branch.optString(flag).trim().lowercase() !in setOf("0", "false", "no")
            }

    private fun parseId(value: String): String? =
        value.takeIf { idPattern.matches(it) && it.any { char -> char != '0' } }

    private fun epochSeconds(value: Long): Long? = value.takeIf { it in 1L..253_402_300_799L }
    private fun positiveBytes(value: Long): Long? = value.takeIf { it >= 0L }

    fun branches(context: Context): List<SteamBranchSnapshot> {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val rows = jsonArray(prefs.getString(onBranchStateChangedKey, null))
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val name = row.optString("name").takeIf(branchPattern::matches) ?: return@mapNotNull null
            val build = parseId(row.optString("build")) ?: return@mapNotNull null
            val manifests = row.optJSONArray("depots") ?: JSONArray()
            val depots = (0 until manifests.length()).mapNotNull manifestLoop@{ depotIndex ->
                val manifest = manifests.optJSONObject(depotIndex) ?: return@manifestLoop null
                val id = parseId(manifest.optString("id")) ?: return@manifestLoop null
                val gid = parseId(manifest.optString("gid")) ?: return@manifestLoop null
                SteamDepotSnapshot(id, gid, positiveBytes(manifest.optLong("size", -1L)),
                    positiveBytes(manifest.optLong("download", -1L)))
            }
            SteamBranchSnapshot(name, build, epochSeconds(row.optLong("time")), depots)
        }
    }

    fun history(context: Context): List<SteamBranchChange> {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val rows = jsonArray(prefs.getString(historyKey, null))
        return (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val name = row.optString("branch").takeIf(branchPattern::matches) ?: return@mapNotNull null
            val old = parseId(row.optString("old")) ?: return@mapNotNull null
            val new = parseId(row.optString("new")) ?: return@mapNotNull null
            val ids = row.optJSONArray("depots") ?: JSONArray()
            SteamBranchChange(name, old, new, row.optLong("observed"),
                epochSeconds(row.optLong("time")), (0 until ids.length()).mapNotNull { parseId(ids.optString(it)) })
        }
    }

    fun status(context: Context): SteamBranchStatus {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val node = runCatching { JSONObject(prefs.getString(statusKey, "{}") ?: "{}") }
            .getOrElse { JSONObject() }
        return SteamBranchStatus(
            node.optLong("successAt").takeIf { it > 0L },
            node.optLong("attemptAt").takeIf { it > 0L },
            node.optBoolean("success").takeIf { node.has("success") },
        )
    }

    private fun statusJson(previousSuccess: Long?, attemptedAtMillis: Long, success: Boolean): String =
        JSONObject().put("successAt", if (success) attemptedAtMillis else previousSuccess)
            .put("attemptAt", attemptedAtMillis).put("success", success).toString()

    fun recordFailure(context: Context, attemptedAtMillis: Long = System.currentTimeMillis()) {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(statusKey, statusJson(status(context).lastSuccessfulFetchAtMillis,
            attemptedAtMillis, false)).apply()
    }

    fun observedChanges(
        previous: List<SteamBranchSnapshot>,
        current: List<SteamBranchSnapshot>,
        observedAtMillis: Long,
    ): List<SteamBranchChange> {
        val old = previous.associateBy { it.name }
        return current.mapNotNull { now ->
            val before = old[now.name] ?: return@mapNotNull null
            if (before.buildId == now.buildId) return@mapNotNull null
            val beforeDepots = before.depots.associateBy { it.id }
            val changed = now.depots.filter { depot ->
                beforeDepots[depot.id]?.let { it.manifestId != depot.manifestId } == true
            }.map { it.id }
            SteamBranchChange(now.name, before.buildId, now.buildId, observedAtMillis,
                now.builtAtEpochSeconds, changed)
        }
    }

    /** Updates observed state independently of the ordinary release/check history. */
    fun saveObserved(
        context: Context,
        current: List<SteamBranchSnapshot>,
        observedAtMillis: Long = System.currentTimeMillis(),
    ): List<SteamBranchChange> {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val previous = branches(context)
        val changes = observedChanges(previous, current, observedAtMillis)
        val tests = changes.filter { it.branch != PUBLIC }
        val editor = prefs.edit().putString(statusKey, statusJson(null, observedAtMillis, true))
        if (previous != current || !prefs.contains(onBranchStateChangedKey)) {
            editor.putString(onBranchStateChangedKey, JSONArray().apply {
                current.forEach { snapshot ->
                    put(JSONObject().put("name", snapshot.name).put("build", snapshot.buildId)
                        .put("time", snapshot.builtAtEpochSeconds).put("depots", JSONArray().apply {
                            snapshot.depots.forEach { depot ->
                                put(JSONObject().put("id", depot.id).put("gid", depot.manifestId)
                                    .put("size", depot.sizeBytes).put("download", depot.downloadBytes))
                            }
                        }))
                }
            }.toString())
        }
        if (tests.isNotEmpty()) {
            val combined = (tests + history(context)).take(HISTORY_LIMIT)
            editor.putString(historyKey, JSONArray().apply {
                combined.forEach { change ->
                    put(JSONObject().put("branch", change.branch).put("old", change.previousBuildId)
                        .put("new", change.buildId).put("observed", change.observedAtMillis)
                        .put("time", change.builtAtEpochSeconds).put("depots", JSONArray(change.changedDepotIds)))
                }
            }.toString())
        }
        editor.apply()
        return changes
    }

    fun testEvent(context: Context, change: SteamBranchChange): JSONObject {
        val details = buildDetails(context, change)
        val title = when (L10n.language(context)) {
            "en" -> "Steam test build updated"
            "uk" -> "Оновлено тестову збірку Steam"
            else -> "Обновлена тестовая сборка Steam"
        }
        return JSONObject().put("id", "test-build-${change.branch}-${change.buildId}-${change.observedAtMillis}")
            .put("type", "test_build").put("title", title).put("text", details)
            .put("time", change.builtAtEpochSeconds ?: change.observedAtMillis / 1000L)
            .put("url", "https://store.steampowered.com/news/app/570")
    }

    fun buildDetails(context: Context, change: SteamBranchChange): String {
        val time = change.builtAtEpochSeconds?.let {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, L10n.locale(context))
                .format(Date(it * 1000L))
        } ?: L10n.t(context, "unknown_date")
        val base = L10n.t(context, "client_updated_details", change.previousBuildId, change.buildId,
            change.branch, time)
        if (change.changedDepotIds.isEmpty()) return base
        val ids = change.changedDepotIds.joinToString(", ")
        val extra = when (L10n.language(context)) {
            "en" -> "Observed depot manifest changes: $ids."
            "uk" -> "Зафіксовано зміни маніфестів депо: $ids."
            else -> "Изменились известные манифесты депо: $ids."
        }
        return "$base\n$extra"
    }

    private fun jsonArray(raw: String?): JSONArray =
        runCatching { JSONArray(raw ?: "[]") }.getOrElse { JSONArray() }
}
