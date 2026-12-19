package com.example.dotanotify

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.BaseAdapter
import android.widget.HorizontalScrollView
import android.util.LruCache
import java.io.File
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.Editable
import android.text.Html
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class ItemCatalogActivity : MotionActivity() {
    private data class Entry(val id: Int, val slug: String, val title: String, val tier: Int, val recipe: Boolean, val english: String, val components: List<Int>, val starting: Boolean)
    private lateinit var palette: Palette
    private lateinit var status: TextView
    private lateinit var search: EditText
    private lateinit var list: ListView
    private val worker = Executors.newFixedThreadPool(2)
    private val priceSampler = Executors.newSingleThreadExecutor()
    private var entries = emptyList<Entry>()
    private var filtered = emptyList<Entry>()
    private var active = true
    private var generation = 0
    private var filter = 0
    private var sortByCost = false
    private lateinit var chips: LinearLayout
    private lateinit var sortButton: TextView
    private val favorites by lazy {
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE).getStringSet("catalog_item_favorites", emptySet()).orEmpty().toMutableSet()
    }
    private data class Details(val description: String, val cost: Int)
    private val details = mutableMapOf<Int, Details>()
    private val iconCache = LruCache<String, android.graphics.Bitmap>(40)
    private val iconRequests = mutableSetOf<String>()
    private val missingIcons = mutableSetOf<String>()
    private val icons = java.util.concurrent.ThreadPoolExecutor(2, 2, 0,
        java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.ArrayBlockingQueue<Runnable>(24))
    private val accent get() = palette.accentText
    private val catalogBg get() = palette.bg
    private val catalogSurface get() = palette.surface
    private var sourceWarning: String? = null
    private var loading = false


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = RadarBackdrop.of(this@ItemCatalogActivity, catalogBg)
            setOnApplyWindowInsetsListener { view, insets ->
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.displayCutout())
                    val keyboard = insets.getInsets(android.view.WindowInsets.Type.ime())
                    view.setPadding(dp(16) + bars.left, dp(8) + bars.top,
                        dp(16) + bars.right, dp(8) + maxOf(bars.bottom, keyboard.bottom))
                } else {
                    @Suppress("DEPRECATION")
                    view.setPadding(dp(16) + insets.systemWindowInsetLeft,
                        dp(8) + insets.systemWindowInsetTop,
                        dp(16) + insets.systemWindowInsetRight,
                        dp(8) + insets.systemWindowInsetBottom)
                }
                insets
            }
        }
        val title = label(t("Предметы", "Items", "Предмети"), 30f).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dp(8), 0, dp(12))
        }
        root.addView(title)
        search = EditText(this).apply {
            hint = t("Найти предмет", "Find an item", "Знайти предмет")
            setTextColor(palette.text); setHintTextColor(palette.muted); isSingleLine = true
            setPadding(dp(12), 0, dp(12), 0)
            background = ButtonFx.plain(this@ItemCatalogActivity, catalogSurface, palette.border, dp(12).toFloat())
            inputType = android.text.InputType.TYPE_CLASS_TEXT
        }
        root.addView(search, LinearLayout.LayoutParams(-1, dp(48)))
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, dp(4)) }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val controls = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        status = label("", 12f).apply { setTextColor(palette.muted) }
        controls.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        sortButton = action("") { sortByCost = !sortByCost; updateChips(); render() }
        controls.addView(sortButton)
        controls.addView(action(t("Обновить", "Refresh", "Оновити")) { load() })
        root.addView(controls)
        list = ListView(this).apply {
            divider = ColorDrawable(palette.border)
            dividerHeight = dp(1).coerceAtLeast(1)
            isVerticalScrollBarEnabled = false
            adapter = rowAdapter
        }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        CatalogNav.attach(root, this, "items", palette)
        updateChips()
        root.isFocusableInTouchMode = true
        setContentView(root)
        root.requestFocus()
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = render()
            override fun afterTextChanged(s: Editable?) = Unit
        })
        list.setOnItemClickListener { _, _, position, _ -> filtered.getOrNull(position)?.let(::detail) }
        load()
    }

    override fun onDestroy() { active = false; generation++; worker.shutdownNow(); priceSampler.shutdownNow(); icons.shutdownNow(); super.onDestroy() }

    private fun load() {
        val token = ++generation
        loading = true
        sourceWarning = null
        render()
        val catalogKey = "list-" + L10n.language(this)
        worker.execute {
            val result = runCatching {
                val rows = data("itemlist", cacheKey = catalogKey)
                (0 until rows.length()).mapNotNull { i ->
                    val row = rows.optJSONObject(i) ?: return@mapNotNull null
                    val id = row.optInt("id")
                    val name = row.optString("name")
                    val title = row.optString("name_loc")
                    val slug = name.removePrefix("item_")
                    val sourceTier = row.optInt("neutral_item_tier", -1)
                    if (id <= 0 || !name.startsWith("item_") || title.isBlank() ||
                        !ItemActiveRoster.active(slug, sourceTier)) null
                    else {
                        val parts = row.optJSONArray("recipes")?.optJSONObject(0)?.optJSONArray("items") ?: JSONArray()
                        Entry(id, slug, title, ItemActiveRoster.displayTier(sourceTier),
                            name.startsWith("item_recipe_"), row.optString("name_english_loc"),
                            (0 until parts.length()).mapNotNull { parts.optInt(it).takeIf { id -> id > 0 } }, row.optBoolean("is_pregame_suggested"))
                    }
                }.distinctBy { it.id }.sortedBy { it.title.lowercase(L10n.locale(this)) }
                    .also { if (it.isEmpty()) error("Missing Valve items") }
            }
            runOnUiThread {
                if (!active || token != generation) return@runOnUiThread
                result.getOrNull()?.let { entries = it }
                loading = false
                if (result.isFailure) sourceWarning = t("Каталог недоступен", "Catalog unavailable", "Каталог недоступний")
                else if (offlineKeys.contains(catalogKey)) sourceWarning = t("Сохранённый каталог", "Saved catalog", "Збережений каталог")
                render()
                prefetchVisible()
            }
        }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }

    private fun flatControl(fill: Int, stroke: Int? = null) =
        android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(if (Theme.isLight(this)) 0x16000000 else 0x22FFFFFF),
            ButtonFx.plain(this, fill, stroke, dp(10).toFloat()),
            ButtonFx.plain(this, Color.WHITE, null, dp(10).toFloat()),
        )

    private fun action(text: String, click: () -> Unit) = label(text, 13f).apply {
        gravity = Gravity.CENTER
        minimumHeight = dp(48)
        minimumWidth = dp(48)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        setTextColor(palette.text)
        background = flatControl(Color.TRANSPARENT)
        isFocusable = true
        setOnClickListener { click() }
    }

    private fun updateChips() {
        chips.removeAllViews()
        listOf(t("Все", "All", "Усі"), t("Стартовые", "Starting", "Стартові"),
            t("Нейтральные", "Neutral", "Нейтральні"), t("Избранное", "Favorites", "Обране")).forEachIndexed { index, text ->
            val chip = action(text) { filter = index; updateChips(); render() }.apply {
                isSelected = filter == index
                background = flatControl(if (isSelected) catalogSurface else Color.TRANSPARENT,
                    if (isSelected) palette.border else null)
                setTextColor(if (isSelected) accent else palette.text)
                if (isSelected) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
            chips.addView(chip, LinearLayout.LayoutParams(-2,-2).apply { marginEnd = dp(4) })
        }
        sortButton.text = if (sortByCost) t("Цена ↑", "Price ↑", "Ціна ↑") else t("А–Я", "A–Z", "А–Я")
        sortButton.contentDescription = if (sortByCost)
            t("Сортировка по известной цене, неизвестные в конце", "Sort by known price, unknown last", "Сортування за відомою ціною, невідомі в кінці")
        else t("Сортировка по названию", "Sort by name", "Сортування за назвою")
    }

    private fun render(preserve: Boolean = false) {
        val first = if (preserve) list.firstVisiblePosition else 0
        val top = if (preserve) list.getChildAt(0)?.top ?: 0 else 0
        val query = search.text.toString().trim().lowercase(L10n.locale(this))
        val matches = entries.filter {
            val filterMatches = when (filter) { 1 -> it.starting; 2 -> it.tier in 1..5; 3 -> it.id.toString() in favorites; else -> true }
            filterMatches && (it.title.lowercase(L10n.locale(this)).contains(query) ||
                it.slug.replace('_', ' ').contains(query) || it.english.lowercase(java.util.Locale.ROOT).contains(query) ||
                details[it.id]?.description?.lowercase(L10n.locale(this))?.contains(query) == true)
        }
        filtered = if (sortByCost) matches.sortedBy { details[it.id]?.cost?.takeIf { cost -> cost > 0 } ?: Int.MAX_VALUE } else matches
        rowAdapter.notifyDataSetChanged()
        if (filtered.isNotEmpty()) list.setSelectionFromTop(first.coerceAtMost(filtered.lastIndex), top)
        status.text = when {
            loading -> t("Загружаю каталог Valve…", "Loading Valve’s catalog…", "Завантажую каталог Valve…")
            sourceWarning != null -> sourceWarning
            else -> t("Предметы: ", "Items: ", "Предмети: ") + filtered.size
        }
    }

    private fun category(entry: Entry): String = when {
        entry.tier in 1..5 -> t("Нейтральный · ур. ", "Neutral · tier ", "Нейтральний · рів. ") + entry.tier
        entry.recipe -> t("Рецепт", "Recipe", "Рецепт")
        entry.starting -> t("Стартовый", "Starting", "Стартовий")
        else -> t("Предмет", "Item", "Предмет")
    }

    private fun favorite(entry: Entry) {
        val id = entry.id.toString()
        if (!favorites.add(id)) favorites.remove(id)
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE).edit().putStringSet("catalog_item_favorites", favorites.toSet()).apply()
        render(preserve = true)
    }

    private fun star(entry: Entry, listener: () -> Unit): TextView {
        val saved = entry.id.toString() in favorites
        return action(if (saved) "★" else "☆", listener).apply {
            textSize = 22f
            setTextColor(if (saved) accent else palette.muted)
            isSelected = saved
            contentDescription = if (saved) t("Убрать из избранного", "Remove from favorites", "Прибрати з обраного")
            else t("Добавить в избранное", "Add to favorites", "Додати до обраного")
        }
    }

    private val rowAdapter = object : BaseAdapter() {
        override fun getCount() = filtered.size
        override fun getItem(position: Int) = filtered[position]
        override fun getItemId(position: Int) = filtered[position].id.toLong()
        override fun getView(position: Int, convert: View?, parent: ViewGroup): View {
            val entry = getItem(position)
            val row = LinearLayout(this@ItemCatalogActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(4), dp(4), 0, dp(4))
                background = flatControl(Color.TRANSPARENT)
            }
            val icon = ImageView(this@ItemCatalogActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            row.addView(icon, LinearLayout.LayoutParams(dp(52), dp(40)).apply { marginEnd = dp(12) })
            bindIcon(entry, icon)
            val text = LinearLayout(this@ItemCatalogActivity).apply { orientation = LinearLayout.VERTICAL }
            text.addView(label(entry.title, 16f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
            text.addView(label(category(entry), 12f).apply { setTextColor(palette.muted) })
            row.addView(text, LinearLayout.LayoutParams(0,-2,1f))
            details[entry.id]?.cost?.takeIf { it > 0 }?.let {
                row.addView(label(it.toString(), 13f).apply {
                    fontFeatureSettings = "tnum"
                    contentDescription = t("Цена: ", "Cost: ", "Ціна: ") + it
                    setTextColor(palette.muted)
                    setPadding(dp(8), 0, 0, 0)
                })
            }
            row.addView(star(entry) { favorite(entry) })
            row.setOnClickListener { detail(entry) }
            return row
        }
    }

    private val iconWaiters = mutableMapOf<String, MutableList<java.lang.ref.WeakReference<ImageView>>>()
    private fun bindIcon(entry: Entry, view: ImageView) {
        if (!entry.slug.matches(Regex("[a-z0-9_]{1,90}"))) return
        val key = entry.slug
        if (key in missingIcons) return
        iconCache.get(key)?.let { view.setImageBitmap(it); return }
        iconWaiters.getOrPut(key) { mutableListOf() }.add(java.lang.ref.WeakReference(view))
        if (!iconRequests.add(key)) return
        try {
            icons.execute {
                val bitmap = runCatching {
                    val bytes = download("https://cdn.fastly.steamstatic.com/apps/dota2/images/dota_react/items/" + key + ".png", 256_000)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
                runOnUiThread {
                    iconRequests.remove(key)
                    val waiting = iconWaiters.remove(key).orEmpty()
                    if (bitmap == null) missingIcons.add(key)
                    if (bitmap != null && active) {
                        iconCache.put(key, bitmap)
                        waiting.forEach { it.get()?.setImageBitmap(bitmap) }
                    }
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            iconRequests.remove(key); iconWaiters.remove(key)
        }
    }

    private fun prefetchVisible() {
        // The listing publishes no prices or effects. Fetch a bounded first-viewport sample;
        // the rest are fetched only on demand and preserved in the detail cache.
        filtered.take(6).filter { it.id !in details }.forEach { entry ->
            priceSampler.execute {
                val result = fetchDetail(entry)
                runOnUiThread { if (active && result != null) { details[entry.id] = result; render(preserve = true) } }
            }
        }
    }

    private fun fetchDetail(entry: Entry): Details? = runCatching {
        val rows = data("itemdata", "&item_id=" + entry.id, "item-" + L10n.language(this) + "-" + entry.id)
        val value = rows.optJSONObject(0) ?: error("No item")
        require(value.optInt("id") == entry.id)
        val names = entry.components.mapNotNull { id -> entries.firstOrNull { it.id == id }?.title }
        Details(describe(value) + if (names.isEmpty()) "" else "\n\n" + t("Компоненты: ", "Recipe components: ", "Компоненти: ") + names.joinToString(", "),
            value.optInt("item_cost", -1))
    }.getOrNull()

    private fun detail(entry: Entry) {
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(search.windowToken, 0)
        search.clearFocus()
        val dialog = Dialog(this)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
            background = rounded(catalogSurface, 16)
        }
        val header = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val icon = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        bindIcon(entry, icon)
        header.addView(icon, LinearLayout.LayoutParams(dp(68),dp(54)).apply { marginEnd = dp(12) })
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        names.addView(label(entry.title, 23f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
        names.addView(label(category(entry), 13f).apply { setTextColor(palette.muted) })
        header.addView(names, LinearLayout.LayoutParams(0,-2,1f))
        lateinit var toggle: TextView
        toggle = star(entry) {
            favorite(entry)
            val isSaved = entry.id.toString() in favorites
            toggle.text = if (isSaved) "★" else "☆"
            toggle.setTextColor(if (isSaved) accent else palette.muted)
            toggle.isSelected = isSaved
            toggle.contentDescription = if (isSaved) t("Убрать из избранного", "Remove from favorites", "Прибрати з обраного") else t("Добавить в избранное", "Add to favorites", "Додати до обраного")
        }
        header.addView(toggle)
        panel.addView(header)
        val info = label(t("Загружаю описание…", "Loading item details…", "Завантажую опис…"), 16f)
        info.setPadding(0, dp(16), 0, dp(12))
        panel.addView(info)
        panel.addView(action(t("Закрыть", "Close", "Закрити")) { dialog.dismiss() })
        dialog.setContentView(ScrollView(this).apply { addView(panel) })
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        }
        DotaMotion.sheet(this, dialog.window)
        dialog.show()
        dialog.window?.setLayout(-1, (resources.displayMetrics.heightPixels * 0.73).toInt())
        val cached = details[entry.id]
        if (cached != null) { info.text = cached.description; return }
        worker.execute {
            val result = fetchDetail(entry)
            runOnUiThread {
                if (!active || !dialog.isShowing) return@runOnUiThread
                if (result != null) { details[entry.id] = result; render(preserve = true) }
                info.text = result?.description ?: t("Описание предмета недоступно.", "Item details unavailable.", "Опис предмета недоступний.")
            }
        }
    }

    private fun describe(value: JSONObject): String {
        val lines = mutableListOf<String>()
        val tier = ItemActiveRoster.displayTier(value.optInt("item_neutral_tier", -1))
        if (tier in 1..5) lines += t("Нейтральный предмет · уровень ", "Neutral item · tier ", "Нейтральний предмет · рівень ") + tier
        else value.optInt("item_cost", -1).takeIf { it > 0 }?.let { lines += t("Цена: ", "Cost: ", "Ціна: ") + it + t(" золота", " gold", " золота") }
        val specials = value.optJSONArray("special_values") ?: JSONArray()
        val replacements = mutableMapOf<String, String>()
        for (i in 0 until specials.length()) {
            val item = specials.optJSONObject(i) ?: continue
            val amounts = nums(item.optJSONArray("values_float"), item.optBoolean("is_percentage"), includeZero = true)
            if (amounts.isBlank()) continue
            replacements[item.optString("name")] = amounts
            val heading = clean(item.optString("heading_loc"))
            if (heading.isNotBlank()) lines += if (heading.endsWith(":")) "$heading $amounts" else "$heading: $amounts"
        }
        fun stat(key: String, title: String) {
            val amounts = nums(value.optJSONArray(key))
            if (amounts.isNotBlank()) lines += "$title: $amounts"
        }
        stat("mana_costs", t("Мана", "Mana cost", "Мана"))
        stat("cooldowns", t("Перезарядка, сек.", "Cooldown, s", "Перезарядка, с"))
        stat("cast_ranges", t("Дальность применения", "Cast range", "Дальність застосування"))
        val description = clean(Regex("%([a-zA-Z0-9_]+)%").replace(value.optString("desc_loc")) { match ->
            replacements[match.groupValues[1]] ?: "—"
        })
        if (description.isNotBlank()) lines += description
        val notes = value.optJSONArray("notes_loc") ?: JSONArray()
        for (i in 0 until notes.length()) clean(notes.optString(i)).takeIf { it.isNotBlank() }?.let { lines += it }
        return lines.joinToString("\n\n").ifBlank { t("Valve не опубликовала описание.", "Valve hasn’t published details.", "Valve не опублікувала опис.") }
    }

    private fun nums(values: JSONArray?, percentage: Boolean = false, includeZero: Boolean = false): String {
        if (values == null) return ""
        val nums = (0 until values.length()).map { values.optDouble(it) }.filter { it.isFinite() }
        if (!includeZero && nums.all { it == 0.0 }) return ""
        return nums.joinToString(" / ") {
            (if (it.toLong().toDouble() == it) it.toLong().toString() else it.toString()) + if (percentage) "%" else ""
        }
    }

    private fun clean(html: String): String = Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().trim()

    private val offlineKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private fun data(path: String, query: String = "", cacheKey: String): JSONArray {
        val lang = when (L10n.language(this)) { "ru" -> "russian"; "uk" -> "ukrainian"; else -> "english" }
        val url = "https://www.dota2.com/datafeed/$path?language=$lang$query"
        val dir = File(cacheDir, "valve-item-catalog").apply { mkdirs() }
        val file = File(dir, cacheKey + ".json")
        fun parse(bytes: ByteArray) = JSONObject(String(bytes, Charsets.UTF_8)).getJSONObject("result")
            .getJSONObject("data").getJSONArray(if (path == "itemlist") "itemabilities" else "items")
        if (path == "itemdata" && file.isFile && System.currentTimeMillis() - file.lastModified() in 0..3_600_000L) {
            runCatching { parse(file.readBytes()) }.getOrNull()?.let { return it }
        }
        return try {
            val bytes = download(url, 2_000_000)
            val parsed = parse(bytes)
            if (parsed.length() > 0) runCatching {
                val temp = File.createTempFile("catalog-", ".tmp", dir)
                try { temp.writeBytes(bytes); temp.renameTo(file) } finally { temp.delete() }
                dir.listFiles()?.filter { it.extension == "json" }?.sortedByDescending { it.lastModified() }?.drop(96)?.forEach { it.delete() }
            }
            offlineKeys.remove(cacheKey)
            parsed
        } catch (problem: Exception) {
            if (!file.isFile || file.length() > 2_000_000) throw problem
            offlineKeys.add(cacheKey)
            parse(file.readBytes())
        }
    }

    private fun download(url: String, cap: Int): ByteArray {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 8_000
            require(connection.responseCode == 200)
            return connection.inputStream.use { input ->
                val buffer = ByteArray(4096)
                val out = ByteArrayOutputStream()
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(out.size() + count <= cap)
                    out.write(buffer, 0, count)
                }
                out.toByteArray()
            }
        } finally { connection.disconnect() }
    }

    private fun label(text: String, size: Float) = TextView(this).apply { this.text = text; textSize = size; setTextColor(palette.text) }
    private fun dp(value: Int): Int = (resources.displayMetrics.density * value).toInt()
    private fun t(ru: String, en: String, uk: String) = when (L10n.language(this)) { "en" -> en; "uk" -> uk; else -> ru }
}
