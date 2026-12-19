package com.example.dotanotify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.Html
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

internal object PatchNotesData {
    data class Hero(val id: Int, val name: String, val english: String, val slug: String? = null)
    data class Line(val text: String, val indent: Int, val polarity: Int, val abilitySlug: String? = null)
    data class Group(val title: String, val alias: String, val kind: String, val heroId: Int?, val lines: List<Line>, val heroSlug: String? = null)
    private data class Ability(val label: String, val slug: String?)
    data class Notes(val version: String, val groups: List<Group>, val heroes: List<Hero>, val cached: Boolean)
    private const val FAVORITES = "patch_notes_favorite_heroes"
    private const val SHOWN = "patch_notes_favorite_shown"
    private const val CHANNEL = "dota_favorite_heroes"
    private const val HOST = "https://www.dota2.com/datafeed/"
    private val VERSION = Regex("""[1-9]\.\d{2}[a-z]?""", RegexOption.IGNORE_CASE)
    private val IN_TEXT = Regex("""\b[1-9]\.\d{2}[a-z]?\b""", RegexOption.IGNORE_CASE)

    fun versionFromTitle(title: String): String? =
        IN_TEXT.find(title)?.value?.lowercase(Locale.ROOT)

    fun word(c: Context, ru: String, en: String, uk: String): String = when (L10n.language(c)) {
        "en" -> en
        "uk" -> uk
        else -> ru
    }

    private fun language(c: Context) = word(c, "russian", "english", "ukrainian")
    private fun prefs(c: Context) = c.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
    private fun cache(c: Context) = c.getSharedPreferences("dota_patch_notes_cache", Context.MODE_PRIVATE)

    fun favoriteIds(c: Context): Set<Int> =
        prefs(c).getStringSet(FAVORITES, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    fun saveFavorites(c: Context, heroIds: Set<Int>) {
        prefs(c).edit().putStringSet(FAVORITES, heroIds.map(Int::toString).toSet()).apply()
    }

    fun favoriteNames(c: Context): List<String> = favoriteHeroes(c).map { it.name }

    fun favoriteHeroes(c: Context): List<Hero> {
        val wanted = favoriteIds(c)
        if (wanted.isEmpty()) return emptyList()
        val lang = language(c)
        return heroCatalog(cached(c, "heroes_$lang") ?: OfflineHeroCatalog.roster(c, lang) ?: cached(c, "heroes_english"))
            .filter { it.id in wanted }
    }

    fun heroCatalog(c: Context): List<Hero> {
        val lang = language(c)
        val offline = OfflineHeroCatalog.roster(c, lang)
        if (offline != null && !OfflineHeroCatalog.hasNetwork(c)) {
            return heroCatalog(offline)
        }
        val catalog = runCatching { data(c, "heroes_$lang", "herolist?language=$lang", 7 * 86400_000L).first }
            .getOrElse { offline ?: throw it }
        return heroCatalog(catalog)
    }

    fun load(c: Context, requestedVersion: String?): Notes {
        val lang = language(c)
        val version = requestedVersion?.lowercase(Locale.ROOT)?.takeIf(VERSION::matches)
            ?: latestVersion(c)
        val (response, cached) = patch(c, version, lang)
        val heroes = runCatching { heroCatalog(c) }.getOrDefault(emptyList())
        val heroMap = heroes.associateBy { it.id }
        val items = runCatching {
            names(data(c, "items_$lang", "itemlist?language=$lang", 7 * 86400_000L).first)
        }.getOrDefault(emptyMap())
        val abilities = runCatching {
            entries(data(c, "abilities_$lang", "abilitylist?language=$lang", 7 * 86400_000L).first)
        }.getOrDefault(emptyMap())
        return Notes(version, parse(c, response, heroMap, items, abilities), heroes, cached)
    }

    fun latestVersion(c: Context): String {
        val (index, _) = data(c, "index", "patchnoteslist?language=english", 30 * 60_000L)
        return newestVersion(index) ?: error("No official version")
    }

    fun cachedLatestVersion(c: Context): String? = cached(c, "index")?.let(::newestVersion)

    private fun newestVersion(index: JSONObject): String? =
        objects(index.optJSONArray("patches")).filter { VERSION.matches(it.optString("patch_number")) }
            .maxByOrNull { it.optLong("patch_timestamp") }
            ?.optString("patch_number")?.lowercase(Locale.ROOT)

    private fun patch(c: Context, version: String, lang: String): Pair<JSONObject, Boolean> {
        require(VERSION.matches(version))
        return data(c, "patch_${version}_$lang", "patchnotes?version=$version&language=$lang", 3 * 86400_000L) {
            it.optBoolean("success") && it.optString("patch_number").equals(version, ignoreCase = true)
        }
    }

    private fun parse(c: Context, json: JSONObject, heroes: Map<Int, Hero>, items: Map<Int, String>, abilities: Map<Int, Ability>): List<Group> {
        val out = ArrayList<Group>()
        objects(json.optJSONArray("general_notes")).forEach { group ->
            out.add(Group(clean(group.optString("title")).ifBlank { word(c, "Общее", "General", "Загальне") },
                "", "general", null, lines(group.optJSONArray("generic"))))
        }
        for (key in listOf("items", "neutral_items")) objects(json.optJSONArray(key)).forEach { item ->
            val id = item.optInt("ability_id")
            out.add(Group(items[id] ?: word(c, "Предмет #$id", "Item #$id", "Предмет #$id"), "", "item", null,
                lines(item.optJSONArray("ability_notes"))))
        }
        objects(json.optJSONArray("neutral_creeps")).forEach { creep ->
            out.add(Group(clean(creep.optString("localized_name")).ifBlank { clean(creep.optString("name")) },
                "", "creep", null, lines(creep.optJSONArray("neutral_creep_notes"))))
        }
        objects(json.optJSONArray("heroes")).forEach { entry ->
            val id = entry.optInt("hero_id")
            val hero = heroes[id]
            val children = ArrayList<Line>()
            children.addAll(lines(entry.optJSONArray("hero_notes")))
            for (ability in objects(entry.optJSONArray("abilities"))) {
                val id = ability.optInt("ability_id")
                val subsection = abilities[id]
                if (subsection != null) children.add(Line(subsection.label, 0, 0, subsection.slug))
                children.addAll(lines(ability.optJSONArray("ability_notes")))
            }
            val talents = lines(entry.optJSONArray("talent_notes"))
            if (talents.isNotEmpty()) {
                children.add(Line(word(c, "Таланты", "Talents", "Таланти"), 0, 0))
                children.addAll(talents)
            }
            out.add(Group(hero?.name ?: word(c, "Герой #$id", "Hero #$id", "Герой #$id"),
                hero?.english.orEmpty(), "hero", id, children, hero?.slug))
        }
        return out.filter { it.lines.isNotEmpty() }
    }

    private fun heroCatalog(json: JSONObject?): List<Hero> =
        objects(json?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("heroes"))
            .mapNotNull { row ->
                val id = row.optInt("id")
                val english = clean(row.optString("name_english_loc"))
                val name = clean(row.optString("name_loc")).ifBlank { english }
                if (id > 0 && name.isNotBlank()) Hero(id, name, english, row.optString("name").takeIf { it.startsWith("npc_dota_hero_") }
                    ?.removePrefix("npc_dota_hero_")?.takeIf(PatchNotesImages::validSlug)) else null
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    private fun names(json: JSONObject): Map<Int, String> = entries(json).mapValues { it.value.label }

    private fun entries(json: JSONObject): Map<Int, Ability> =
        objects(json.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("itemabilities"))
            .mapNotNull { row ->
                val label = clean(row.optString("name_loc")).ifBlank { clean(row.optString("name_english_loc")) }
                label.takeIf(String::isNotBlank)?.let { row.optInt("id") to Ability(it, row.optString("name").takeIf(PatchNotesImages::validSlug)) }
            }.toMap()

    private fun objects(items: JSONArray?): List<JSONObject> =
        if (items == null) emptyList() else (0 until items.length()).mapNotNull { items.optJSONObject(it) }

    private fun lines(items: JSONArray?): List<Line> = objects(items).mapNotNull { row ->
        val text = clean(row.optString("note"))
        if (text.isBlank()) return@mapNotNull null
        val explanation = clean(row.optString("info"))
        Line(if (explanation.isBlank()) text else "$text\n$explanation", row.optInt("indent_level", 1).coerceIn(0, 4), polarity(text))
    }

    private fun clean(raw: String): String {
        if (raw.isBlank()) return ""
        return Html.fromHtml(raw.take(4000), Html.FROM_HTML_MODE_COMPACT).toString()
            .trim().replace(Regex("""[\t ]+"""), " ")
    }

    // Only classify an unambiguous single numerical direction for well-defined attributes.
    // Reworks, bug fixes, compound notes, and all unknown attributes keep their original, neutral color.
    internal fun polarity(text: String): Int = PatchNotesTone.direction(text)

    private fun cached(c: Context, key: String): JSONObject? =
        cache(c).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun data(c: Context, key: String, endpoint: String, ttl: Long,
        validate: (JSONObject) -> Boolean = { true }): Pair<JSONObject, Boolean> {
        val box = cache(c)
        val saved = cached(c, key)?.takeIf(validate)
        if (saved != null && System.currentTimeMillis() - box.getLong("time_$key", 0) in 0 until ttl) return saved to true
        val conn = URL(HOST + endpoint).openConnection() as HttpURLConnection
        conn.connectTimeout = 6500
        conn.readTimeout = 6500
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", "application/json")
        try {
            check(conn.responseCode == 200)
            val payload = conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    check(out.size() + read <= 5_000_000)
                    out.write(buf, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
            val result = JSONObject(payload)
            check(validate(result))
            val editor = box.edit()
            // Bound storage: retain eight patch/language payloads at most.
            if (key.startsWith("patch_")) {
                box.all.keys.filter { it.startsWith("time_patch_") && it != "time_$key" }
                    .sortedByDescending { box.getLong(it, 0) }.drop(7).forEach {
                        editor.remove(it).remove(it.removePrefix("time_"))
                    }
            }
            editor.putString(key, payload).putLong("time_$key", System.currentTimeMillis()).apply()
            return result to false
        } catch (e: Exception) {
            if (saved != null) return saved to true
            throw e
        } finally {
            conn.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    fun notifyFavoriteChanges(c: Context, version: String) {
        if (!VERSION.matches(version)) return
        val heroes = favoriteIds(c)
        if (heroes.isEmpty()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = c.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        val p = prefs(c)
        val seen = p.getStringSet(SHOWN, emptySet()).orEmpty()
        if (version in seen) return
        runCatching {
            val (notes, _) = patch(c, version, language(c))
            val changed = objects(notes.optJSONArray("heroes")).map { it.optInt("hero_id") }.filter { it in heroes }.toSet()
            if (changed.isEmpty()) return
            val names = heroCatalog(c).filter { it.id in changed }.map { it.name }
            if (names.isEmpty()) return
            val title = word(c, "Избранные герои · $version", "Favorite heroes · $version", "Обрані герої · $version")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(CHANNEL,
                    word(c, "Избранные герои", "Favorite heroes", "Обрані герої"), NotificationManager.IMPORTANCE_DEFAULT)
                manager.createNotificationChannel(channel)
                if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return
            }
            val open = PendingIntent.getActivity(c, version.hashCode(), PatchNotesActivity.intent(c, version),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val text = names.joinToString(", ")
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(c, CHANNEL)
                else Notification.Builder(c)
            manager.notify("favorite_patch_$version", 1, builder.setSmallIcon(R.drawable.ic_stat_pudge)
                .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(open).setAutoCancel(true).build())
            p.edit().putStringSet(SHOWN, (seen.sorted().takeLast(63) + version).toSet()).apply()
        }
    }
}
