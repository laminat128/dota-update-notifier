package com.example.dotanotify

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.Html
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.util.Locale

class HeroCatalogActivity : MotionActivity() {
    private lateinit var palette: Palette
    private lateinit var content: LinearLayout
    private lateinit var title: TextView
    private lateinit var scroll: ScrollView
    private var heroes = emptyList<PatchNotesData.Hero>()
    private var generation = 0
    private var search = ""
    private var selected = 0
    private var spellTab = false
    private var selectedSpell = 0
    private var initialHero = 0
    private var limit = 30

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initialHero = savedInstanceState?.getInt("hero") ?: intent.getIntExtra("hero", 0)
        search = savedInstanceState?.getString("search").orEmpty()
        spellTab = savedInstanceState?.getBoolean("spellTab") ?: false
        selectedSpell = savedInstanceState?.getInt("selectedSpell") ?: 0
        palette = Theme.current(this)
        val frame = column().apply {
            background = RadarBackdrop.of(this@HeroCatalogActivity, palette.bg)
            isFocusableInTouchMode = true
            if (Build.VERSION.SDK_INT < 30) fitsSystemWindows = true
        }
        if (Build.VERSION.SDK_INT >= 30) frame.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        frame.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(8))
            addView(button("←") { goBack() }.apply {
                contentDescription = L10n.t(this@HeroCatalogActivity, "back")
            }, LinearLayout.LayoutParams(dp(54), dp(48)).apply { marginEnd = dp(12) })
            title = label(t("Герои", "Heroes", "Герої"), 26f, palette.text, true)
            addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        })
        content = column().apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }
        scroll = ScrollView(this).apply { isFillViewport = true; addView(content) }
        frame.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        CatalogNav.attach(frame, this, "heroes", palette)
        setContentView(frame)
        frame.requestFocus()
        loadRoster()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("hero", if (selected > 0) selected else initialHero)
        outState.putString("search", search)
        outState.putBoolean("spellTab", spellTab)
        outState.putInt("selectedSpell", selectedSpell)
        super.onSaveInstanceState(outState)
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() = goBack()

    private fun goBack() {
        if (selected <= 0) { finish(); return }
        generation++
        selected = 0
        spellTab = false
        selectedSpell = 0
        showRoster()
    }

    private fun loadRoster() {
        loading()
        val token = ++generation
        Thread {
            val result = runCatching { PatchNotesData.heroCatalog(applicationContext) }.getOrNull()
            runOnUiThread {
                if (!active(token)) return@runOnUiThread
                if (result.isNullOrEmpty()) {
                    error { loadRoster() }
                } else {
                    heroes = result
                    val hero = result.firstOrNull { it.id == initialHero }
                    initialHero = 0
                    if (hero == null) showRoster() else openHero(hero)
                }
            }
        }.start()
    }

    private fun showRoster() {
        title.text = t("Герои", "Heroes", "Герої")
        content.removeAllViews()
        scroll.scrollTo(0, 0)
        val searchBox = EditText(this).apply {
            setSingleLine()
            hint = t("Найти героя", "Find a hero", "Знайти героя")
            setText(search)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            minimumHeight = dp(48)
            background = ButtonFx.plain(this@HeroCatalogActivity, palette.field, palette.border, dp(12).toFloat())
        }
        content.addView(searchBox, gap())
        val rows = column()
        content.addView(rows)
        fun render() {
            rows.removeAllViews()
            val q = search.trim().lowercase(Locale.ROOT)
            val matching = heroes.filter { h -> q.isEmpty() || listOf(h.name, h.english, h.slug.orEmpty()).any { it.lowercase(Locale.ROOT).contains(q) } }
            if (matching.isEmpty()) rows.addView(label(t("Ничего не найдено", "No heroes found", "Нікого не знайдено"), 16f, palette.muted), gap())
            matching.take(limit).forEach { h ->
                val row = headline(h.name, h.slug, true).apply {
                    background = flatControl(this@HeroCatalogActivity, android.graphics.Color.TRANSPARENT)
                    minimumHeight = dp(56)
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    isFocusable = true
                    setOnClickListener {
                        (getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)
                            ?.hideSoftInputFromWindow(searchBox.windowToken, 0)
                        openHero(h)
                    }
                }
                rows.addView(row, LinearLayout.LayoutParams(-1, -2))
                rows.addView(View(this).apply { setBackgroundColor(palette.border) },
                    LinearLayout.LayoutParams(-1, dp(1)).apply { marginStart = dp(80) })
            }
            if (matching.size > limit) rows.addView(button(t("Показать ещё", "Show more", "Показати ще")) { limit += 30; render() }, gap())
        }
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                search = s?.toString().orEmpty(); limit = 30; render()
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })
        render()
    }

    private fun openHero(hero: PatchNotesData.Hero) {
        selected = hero.id
        val token = ++generation
        title.text = t("Герои", "Heroes", "Герої")
        loading()
        Thread {
            val result = runCatching { HeroCatalogSource.load(applicationContext, hero.id) }.getOrNull()
            runOnUiThread {
                if (!active(token)) return@runOnUiThread
                if (result == null) error { openHero(hero) } else {
                    renderHero(hero, result)
                    DotaMotion.reveal(content)
                }
            }
        }.start()
    }

    private fun renderHero(hero: PatchNotesData.Hero, info: JSONObject) {
        content.removeAllViews()
        val dark = !Theme.isLight(this)
        val ember = palette.accentText
        val surface = palette.surface
        val banner = FrameLayout(this).apply {
            background = ButtonFx.plain(this@HeroCatalogActivity, surface, palette.border, dp(14).toFloat())
            clipToOutline = true
            hero.slug?.let {
                addView(PatchNotesImages.thumbnail(this@HeroCatalogActivity, it, true, surface),
                    FrameLayout.LayoutParams(-1, -1))
            }
            addView(android.view.View(this@HeroCatalogActivity).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0x25000000, 0xE6000000.toInt()))
            }, FrameLayout.LayoutParams(-1, -1))
            addView(label(hero.name, 28f, 0xFFFFFFFF.toInt(), true).apply {
                setPadding(dp(16), 0, dp(60), dp(12))
            }, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
            val favorites = PatchNotesData.favoriteIds(this@HeroCatalogActivity).toMutableSet()
            lateinit var star: Button
            fun updateStar() {
                val on = hero.id in favorites
                star.text = if (on) "★" else "☆"
                star.setTextColor(if (on) ember else palette.text)
                star.isSelected = on
                star.contentDescription = if (on) t("Убрать из избранного", "Remove from favorites", "Видалити з обраного")
                    else t("Добавить в избранное", "Add to favorites", "Додати до обраного")
            }
            star = button("") {
                if (!favorites.add(hero.id)) favorites.remove(hero.id)
                PatchNotesData.saveFavorites(this@HeroCatalogActivity, favorites)
                updateStar()
            }.apply { textSize = 22f }
            updateStar()
            addView(star, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
                topMargin = dp(8); marginEnd = dp(8)
            })
        }
        val compactSpells = spellTab && resources.configuration.screenHeightDp < 730
        content.addView(banner, LinearLayout.LayoutParams(-1, dp(if (compactSpells) 104 else 156)))
        val nf = NumberFormat.getNumberInstance(L10n.locale(this)).apply { maximumFractionDigits = 2 }
        fun num(key: String) = number(info, key, nf)
        val tiles = LinearLayout(this).apply {
            background = ButtonFx.plain(this@HeroCatalogActivity, surface, null, dp(12).toFloat())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        fun tile(prefix: String, name: String) {
            val value = num("${prefix}_base") ?: "—"
            val growth = num("${prefix}_gain")?.let { "+$it / ${t("ур.", "lvl", "рів.")}" } ?: "—"
            tiles.addView(column().apply {
                setPadding(dp(8), dp(8), dp(8), dp(8))
                addView(label(name, 12f, palette.muted))
                addView(label(value, 20f, palette.text, true).apply { fontFeatureSettings = "tnum" })
                addView(label(growth, 12f, palette.muted))
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { if (tiles.childCount > 0) marginStart = dp(4) })
        }
        tile("str", t("Сила", "Strength", "Сила"))
        tile("agi", t("Ловкость", "Agility", "Спритність"))
        tile("int", t("Интеллект", "Intelligence", "Інтелект"))
        content.addView(tiles, gap())
        val switches = LinearLayout(this)
        val overview = button(t("Обзор", "Overview", "Огляд")) {
            if (spellTab == false) return@button
            spellTab = false
            renderHero(hero, info)
            DotaMotion.reveal(content)
            scroll.scrollTo(0, 0)
        }
        val abilities = button(t("Способности", "Abilities", "Здібності")) {
            if (spellTab == true) return@button
            spellTab = true
            renderHero(hero, info)
            DotaMotion.reveal(content)
            if (resources.configuration.screenHeightDp < 730) scroll.post { scroll.smoothScrollTo(0, dp(34)) }
        }
        val activeSwitch = if (spellTab) abilities else overview
        activeSwitch.setTextColor(ember)
        activeSwitch.isSelected = true
        switches.addView(overview, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
        switches.addView(abilities, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(switches, gap())
        if (!spellTab) {
            val intro = HeroCatalogSource.plain(info.optString("npe_desc_loc"))
            if (intro.isNotBlank()) content.addView(label(intro, 16f, palette.muted), gap())
        val stats = card()
        stats.addView(label(t("Характеристики", "Stats", "Характеристики"), 20f, palette.text, true))
        fun row(name: String, value: String?) {
            if (value != null) stats.addView(label("$name: $value", 16f, palette.text), gap())
        }
        row(t("Урон атаки", "Attack damage", "Шкода атаки"), num("damage_min")?.let { min -> num("damage_max")?.let { max -> "$min–$max" } })
        row(t("Броня", "Armor", "Броня"), num("armor"))
        row(t("Сопротивление магии", "Magic resistance", "Опір магії"), num("magic_resistance")?.plus("%"))
        row(t("Здоровье", "Health", "Здоров’я"), num("max_health"))
        row(t("Мана", "Mana", "Мана"), num("max_mana"))
        row(t("Скорость передвижения", "Movement speed", "Швидкість руху"), num("movement_speed"))
        row(t("Дальность атаки", "Attack range", "Дальність атаки"), num("attack_range"))
        if (stats.childCount > 1) content.addView(stats, gap())
        } else {
            val spells = HeroCatalogSource.objects(info.optJSONArray("abilities")).filter { it.optString("name_loc").isNotBlank() }
            if (spells.isEmpty()) content.addView(label(t("Нет данных", "No data", "Немає даних"), 16f, palette.muted), gap())
            val strip = LinearLayout(this)
            val panel = column()
            val cells = mutableListOf<LinearLayout>()
            val rail = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) }
            fun showSpell(index: Int) {
                val spell = spells.getOrNull(index) ?: return
                selectedSpell = index
                cells.forEachIndexed { i, cell ->
                    cell.isSelected = i == index
                    cell.background = flatControl(this, if (i == index) surface else android.graphics.Color.TRANSPARENT, if (i == index) ember else null)
                }
                panel.removeAllViews()
                panel.addView(spellDetail(hero, spell, nf), gap())
            }
            for ((i, spell) in spells.withIndex()) {
                val slug = spell.optString("name").takeIf(PatchNotesImages::validSlug)
                val cell = column().apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    contentDescription = HeroCatalogSource.plain(spell.optString("name_loc"))
                    if (slug != null) addView(PatchNotesImages.thumbnail(this@HeroCatalogActivity, slug, false, palette.field),
                       LinearLayout.LayoutParams(dp(40), dp(40)))
                    addView(label(contentDescription.toString(), 11f, palette.text).apply {
                        gravity = Gravity.CENTER; maxLines = 2
                    }, LinearLayout.LayoutParams(-1, -2))
                    minimumHeight = dp(if (compactSpells) 64 else 76)
                    isFocusable = true
                    setOnClickListener { showSpell(i) }
                }
                cells.add(cell)
                strip.addView(cell, LinearLayout.LayoutParams(dp(72), -2).apply { marginEnd = dp(8) })
            }
            if (cells.isNotEmpty()) {
                content.addView(rail, gap())
                content.addView(panel)
                val index = selectedSpell.coerceIn(0, spells.lastIndex)
                showSpell(index)
                rail.post { rail.scrollTo(cells[index].left, 0) }
            }
        }
        content.addView(label(t("Источник: Valve · Dota 2", "Source: Valve · Dota 2", "Джерело: Valve · Dota 2"), 14f, palette.muted), gap())
    }

    private fun spellDetail(hero: PatchNotesData.Hero, spell: JSONObject, nf: NumberFormat): LinearLayout {
            val slug = spell.optString("name").takeIf(PatchNotesImages::validSlug)
            val card = card()
            card.addView(headline(HeroCatalogSource.plain(spell.optString("name_loc")), slug, false))
            if (spell.optBoolean("ability_is_innate")) card.addView(label(t("Врождённая", "Innate", "Вроджена"), 13f, palette.muted), gap())
            val desc = HeroCatalogSource.description(spell, nf, spell.optString("desc_loc"))
            if (desc.isNotBlank()) card.addView(label(desc, 16f, palette.text), gap())
            val metrics = LinearLayout(this)
            fun series(key: String, caption: String) {
                val values = HeroCatalogSource.series(spell.optJSONArray(key), nf)
                if (values.isNotBlank()) metrics.addView(column().apply {
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    background = ButtonFx.plain(this@HeroCatalogActivity, palette.field, null, dp(8).toFloat())
                    addView(label(caption, 12f, palette.muted))
                    addView(label(values, 13f, palette.text, true))
                }, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    if (metrics.childCount > 0) marginStart = dp(4)
                })
            }
            series("mana_costs", t("Мана", "Mana", "Мана"))
            series("cooldowns", t("Перезарядка, с", "Cooldown, s", "Перезарядка, с"))
            series("cast_ranges", t("Дальность", "Range", "Дальність"))
            if (metrics.childCount > 0) card.addView(metrics, gap())
            if (slug != null && hero.slug != null && PatchAbilityMedia.hasBundledVideo(this, hero.slug, slug)) {
                val video = button(t("Видео способности · офлайн", "Ability video · offline", "Відео здібності · офлайн")) {
                    PatchAbilityMedia.showAbility(this, hero.slug, slug, HeroCatalogSource.plain(spell.optString("name_loc")), desc)
                }.apply {
                    background = flatControl(this@HeroCatalogActivity, palette.button, palette.border)
                }
                card.addView(video, gap())
            } else {
                card.addView(label(t("Нет встроенного видео", "No bundled video", "Немає вбудованого відео"),
                    14f, palette.muted), gap())
            }
            val shard = HeroCatalogSource.description(spell, nf, spell.optString("shard_loc"))
            val scepter = HeroCatalogSource.description(spell, nf, spell.optString("scepter_loc"))
            if (shard.isNotBlank()) card.addView(label("Aghanim’s Shard: $shard", 15f, palette.muted), gap())
            if (scepter.isNotBlank()) card.addView(label("Aghanim’s Scepter: $scepter", 15f, palette.muted), gap())
        return card
    }

    private fun number(data: JSONObject, field: String, format: NumberFormat): String? =
        data.optDouble(field, Double.NaN).takeIf { it.isFinite() }?.let { format.format(it) }

    private fun loading() {
        content.removeAllViews()
        scroll.scrollTo(0, 0)
        content.addView(label(t("Загружаю данные Valve…", "Loading Valve data…", "Завантажую дані Valve…"), 16f, palette.muted), gap())
    }

    private fun error(retry: () -> Unit) {
        content.removeAllViews()
        content.addView(label(t("Не удалось получить данные Valve", "Couldn’t load Valve data", "Не вдалося отримати дані Valve"), 16f, palette.muted), gap())
        content.addView(button(t("Повторить", "Retry", "Повторити"), retry), gap())
    }

    private fun active(token: Int) = generation == token && !isDestroyed && !isFinishing
    private fun t(ru: String, en: String, uk: String) = PatchNotesData.word(this, ru, en, uk)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun gap() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun card() = column().apply {
        background = ButtonFx.plain(this@HeroCatalogActivity, palette.surface, palette.border, dp(12).toFloat())
        setPadding(dp(12), dp(12), dp(12), dp(12))
    }

    private fun headline(text: String, slug: String?, hero: Boolean) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (slug != null) addView(PatchNotesImages.thumbnail(this@HeroCatalogActivity, slug, hero, palette.field),
            LinearLayout.LayoutParams(dp(if (hero) 64 else 40), dp(40)).apply { marginEnd = dp(12) })
        addView(label(text, if (hero) 16f else 18f, palette.text, true), LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color)
        if (bold) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; setTextColor(palette.text); minHeight = dp(48)
        background = flatControl(this@HeroCatalogActivity, palette.button, palette.border)
        setOnClickListener { action() }
    }

    private fun flatControl(context: Context, fill: Int, stroke: Int? = null) =
        android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(if (Theme.isLight(context)) 0x16000000 else 0x22FFFFFF),
            ButtonFx.plain(context, fill, stroke, dp(10).toFloat()),
            ButtonFx.plain(context, android.graphics.Color.WHITE, null, dp(10).toFloat()),
        )

    companion object {
        fun intent(context: Context, heroId: Int? = null): Intent =
            Intent(context, HeroCatalogActivity::class.java).apply { if (heroId != null) putExtra("hero", heroId) }
    }
}

private object HeroCatalogSource {
    private val token = Regex("""%([A-Za-z0-9_]+)%""")
    fun plain(text: String) = Html.fromHtml(text.take(5000), Html.FROM_HTML_MODE_COMPACT).toString().trim()

    fun objects(array: JSONArray?): List<JSONObject> =
        if (array == null) emptyList() else (0 until array.length()).mapNotNull { array.optJSONObject(it) }

    fun series(array: JSONArray?, formatter: NumberFormat): String {
        if (array == null) return ""
        return (0 until array.length()).mapNotNull { i ->
            array.optDouble(i, Double.NaN).takeIf { it.isFinite() }?.let { formatter.format(it) }
        }.joinToString(" / ")
    }

    fun description(spell: JSONObject, nf: NumberFormat, raw: String): String {
        val values = objects(spell.optJSONArray("special_values")).associate { row ->
            row.optString("name") to series(row.optJSONArray("values_float"), nf)
        }
        return plain(token.replace(raw.take(5000)) { m -> values[m.groupValues[1]].orEmpty().ifBlank { "—" } }.replace("%%", "%"))
    }

    fun load(c: Context, id: Int): JSONObject {
        require(id in 1..100_000)
        val lang = PatchNotesData.word(c, "russian", "english", "ukrainian")
        val key = "${lang}_$id"
        val box = c.getSharedPreferences("hero_catalog_cache", Context.MODE_PRIVATE)
        val saved = box.getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (saved != null && System.currentTimeMillis() - box.getLong("time_$key", 0L) in 0 until 3600_000L) return saved
        fun bundled() = OfflineHeroCatalog.hero(c, lang, id)
        if (!OfflineHeroCatalog.hasNetwork(c)) return bundled() ?: saved ?: error("No offline hero data")
        val conn = URL("https://www.dota2.com/datafeed/herodata?hero_id=$id&language=$lang").openConnection() as HttpURLConnection
        conn.connectTimeout = 6500; conn.readTimeout = 6500; conn.instanceFollowRedirects = false
        conn.setRequestProperty("Accept", "application/json")
        try {
            check(conn.responseCode == 200)
            val bytes = conn.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    check(out.size() + n <= 1_500_000)
                    out.write(buffer, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
            val hero = objects(JSONObject(bytes).optJSONObject("result")?.optJSONObject("data")?.optJSONArray("heroes"))
                .firstOrNull { it.optInt("id") == id } ?: error("No official hero")
            val editor = box.edit()
            box.all.keys.filter { it.startsWith("time_") && it != "time_$key" }
                .sortedByDescending { box.getLong(it, 0) }.drop(11).forEach {
                    editor.remove(it).remove(it.removePrefix("time_"))
                }
            editor.putString(key, hero.toString()).putLong("time_$key", System.currentTimeMillis()).apply()
            return hero
        } catch (e: Exception) {
            return saved ?: bundled() ?: throw e
        } finally {
            conn.disconnect()
        }
    }
}
