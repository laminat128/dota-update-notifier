package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class PatchNotesActivity : MotionActivity() {
    private lateinit var palette: Palette
    private lateinit var patchHeading: TextView
    private lateinit var body: LinearLayout
    private lateinit var results: LinearLayout
    private lateinit var favoritesButton: Button
    private lateinit var bottomNav: View
    private val filterButtons = mutableListOf<Button>()
    private val copper: Int get() = palette.accentText
    private var data: PatchNotesData.Notes? = null
    private var heroes: List<PatchNotesData.Hero> = emptyList()
    private var limit = 20
    private var filter = PERSONAL
    private var query = ""
    private var loadToken = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        filter = savedInstanceState?.getInt(STATE_FILTER, PERSONAL)?.takeIf { it in PERSONAL..ITEMS } ?: PERSONAL
        query = savedInstanceState?.getString(STATE_QUERY).orEmpty()
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val frame = column().apply {
            background = RadarBackdrop.of(this@PatchNotesActivity, palette.bg)
            isFocusableInTouchMode = true
            if (Build.VERSION.SDK_INT < 30) fitsSystemWindows = true
        }
        if (Build.VERSION.SDK_INT >= 30) frame.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            if (::bottomNav.isInitialized) {
                val visible = if (insets.isVisible(WindowInsets.Type.ime())) View.GONE else View.VISIBLE
                if (bottomNav.visibility != visible) bottomNav.visibility = visible
            }
            insets
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(16), dp(4))
            addView(button("←") { finish() }.apply {
                textSize = 24f
                gravity = Gravity.CENTER
                setPaddingRelative(0, 0, 0, 0)
                contentDescription = L10n.t(this@PatchNotesActivity, "back")
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(4) })
            addView(heading(t("Патчноуты", "Patch notes", "Патчноути"), 23f))
        }
        frame.addView(header)
        body = column().apply { setPadding(dp(16), 0, dp(16), dp(20)) }
        frame.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(body)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        patchHeading = label("", 14f, palette.muted)
        body.addView(patchHeading)
        val searchBox = EditText(this).apply {
            hint = t("Поиск по патчу", "Search this patch", "Пошук у патчі")
            textSize = 16f
            minHeight = dp(48)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setSingleLine()
            setText(query)
            setPaddingRelative(dp(12), dp(8), dp(12), dp(8))
            background = rounded(palette.field, palette.border)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    query = s?.toString()?.trim().orEmpty()
                    limit = 20
                    render()
                }
                override fun afterTextChanged(s: Editable?) = Unit
            })
        }
        body.addView(searchBox, gap())
        body.addView(filterRow(), gap(4))
        favoritesButton = button("") { chooseFavorites() }
        body.addView(favoritesButton)
        body.addView(View(this).apply { setBackgroundColor(palette.border) }, LinearLayout.LayoutParams(-1, dp(1)))
        results = column()
        body.addView(results)
        bottomNav = CatalogNav.attach(frame, this, "patches", palette)
        setContentView(frame)
        frame.requestFocus()
        updateControls()
        load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_FILTER, filter)
        outState.putString(STATE_QUERY, query)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        updateControls()
        render()
    }

    private fun load() {
        val token = ++loadToken
        val version = intent.getStringExtra(EXTRA_VERSION)
        patchHeading.text = t("Загружаю официальные изменения Valve…", "Loading Valve’s official patch notes…", "Завантажую офіційні зміни Valve…")
        results.removeAllViews()
        Thread {
            val result = runCatching { PatchNotesData.load(this, version) }
            val catalog = result.getOrNull()?.heroes?.takeIf { it.isNotEmpty() }
                ?: runCatching { PatchNotesData.heroCatalog(this) }.getOrDefault(emptyList())
            runOnUiThread {
                if (isDestroyed || isFinishing || token != loadToken) return@runOnUiThread
                heroes = catalog
                updateControls()
                result.onSuccess {
                    data = it
                    patchHeading.text = t("Патч ${it.version} · Valve", "Patch ${it.version} · Valve", "Патч ${it.version} · Valve")
                    render()
                }.onFailure {
                    patchHeading.text = t("Не удалось получить патчноуты Valve", "Couldn’t load Valve patch notes", "Не вдалося отримати патчноути Valve")
                    results.addView(button(t("Повторить", "Retry", "Повторити")) { load() }, gap())
                }
            }
        }.start()
    }

    private fun filterRow() = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(LinearLayout(this@PatchNotesActivity).apply {
            filters().forEachIndexed { index, name ->
                val chip = Button(this@PatchNotesActivity).apply {
                    text = name
                    textSize = 14f
                    isAllCaps = false
                    setSingleLine()
                    minimumWidth = 0
                    minWidth = 0
                    minimumHeight = dp(48)
                    minHeight = dp(48)
                    setPaddingRelative(dp(12), 0, dp(12), 0)
                    stateListAnimator = null
                    setOnClickListener {
                        if (filter != index) {
                            filter = index
                            limit = 20
                            updateControls()
                            render()
                        }
                    }
                }
                filterButtons += chip
                addView(chip, LinearLayout.LayoutParams(-2, -2).apply {
                    if (index > PERSONAL) marginStart = dp(4)
                })
            }
        })
    }

    private fun chooseFavorites() {
        if (heroes.isEmpty()) {
            Toast.makeText(this, t("Список героев пока недоступен", "Hero list is not available yet",
                "Список героїв поки недоступний"), Toast.LENGTH_SHORT).show()
            return
        }
        val selected = PatchNotesData.favoriteIds(this).toMutableSet()
        AlertDialog.Builder(this).setTitle(t("Избранные герои", "Favorite heroes", "Обрані герої"))
            .setMultiChoiceItems(heroes.map { it.name }.toTypedArray(), BooleanArray(heroes.size) { heroes[it].id in selected }) { _, i, on ->
                if (on) selected.add(heroes[i].id) else selected.remove(heroes[i].id)
            }.setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(t("Сохранить", "Save", "Зберегти")) { _, _ ->
                PatchNotesData.saveFavorites(this, selected)
                limit = 20
                updateControls()
                render()
            }.show()
    }

    private fun filters() = arrayOf(
        t("Для меня", "For me", "Для мене"),
        t("Все", "All", "Усі"),
        t("Герои", "Heroes", "Герої"),
        t("Предметы", "Items", "Предмети"),
    )

    private fun updateControls() {
        filterButtons.forEachIndexed { index, button ->
            val selected = index == filter
            button.isSelected = selected
            button.setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
            button.setTextColor(if (selected) copper else palette.muted)
            button.background = touchBackground(if (selected) palette.surface else Color.TRANSPARENT, 4)
        }
        val count = PatchNotesData.favoriteIds(this).size
        favoritesButton.text = t("Избранные герои ($count)", "Favorite heroes ($count)", "Обрані герої ($count)")
    }

    private fun render() {
        val value = data ?: return
        val favorites = PatchNotesData.favoriteIds(this)
        val q = query.lowercase(Locale.ROOT)
        val matched = value.groups.filter { group ->
            val applies = when (filter) {
                HEROES -> group.kind == "hero"
                ITEMS -> group.kind == "item"
                else -> true
            }
            applies && (q.isEmpty() || group.title.lowercase(Locale.ROOT).contains(q)
                || group.alias.lowercase(Locale.ROOT).contains(q)
                || group.lines.any { it.text.lowercase(Locale.ROOT).contains(q) })
        }
        val favoriteCount = if (filter == PERSONAL) matched.count { it.heroId in favorites } else 0
        val groups = if (favoriteCount > 0) matched.sortedByDescending { it.heroId in favorites } else matched
        results.removeAllViews()
        if (groups.isEmpty()) {
            results.addView(label(t("Нет подходящих изменений", "No matching changes", "Немає відповідних змін"), 16f, palette.muted), gap())
            return
        }
        if (q.isEmpty() && (filter == ALL || (filter == PERSONAL && favoriteCount == 0))) {
            if (filter == PERSONAL && favorites.isNotEmpty()) {
                results.addView(label(t("У избранных героев нет изменений в этом патче",
                    "No changes for favorite heroes in this patch",
                    "В обраних героїв немає змін у цьому патчі"), 15f, palette.muted), gap())
            }
            val h = value.groups.count { it.kind == "hero" }
            val i = value.groups.count { it.kind == "item" }
            results.addView(label(t("Герои: $h  ·  Предметы: $i", "Heroes: $h  ·  Items: $i", "Герої: $h  ·  Предмети: $i"),
                15f, palette.muted), gap())
            val highlights = value.groups
                .sortedByDescending { (if (it.heroId in favorites) 2 else 0) +
                    (if (it.lines.any { line -> line.polarity != 0 }) 1 else 0) }
                .mapNotNull { group ->
                    (group.lines.firstOrNull { it.polarity != 0 } ?: group.lines.firstOrNull())
                        ?.let { group.title + ": " + it.text }
                }.take(3)
            if (highlights.isNotEmpty()) {
                results.addView(heading(t("Кратко · выдержки из Valve", "At a glance · Valve excerpts",
                    "Коротко · витяги з Valve"), 16f), gap(12))
                highlights.forEach { results.addView(label("• " + it, 14f, palette.muted), gap()) }
            }
        }
        val nerf = if (Theme.isLight(this)) 0xFFA62937.toInt() else 0xFFF9808B.toInt()
        for ((index, group) in groups.take(limit).withIndex()) {
            if (favoriteCount > 0 && (index == 0 || index == favoriteCount)) {
                val section = if (index == 0) t("Твои герои", "Your heroes", "Твої герої")
                    else t("Остальные изменения", "Other changes", "Решта змін")
                results.addView(heading(section, 18f), gap(12))
            }
            val card = column().apply {
                background = rounded(palette.surface, palette.border)
                setPadding(dp(12), dp(12), dp(12), dp(12))
            }
            val name = if (group.heroId in favorites) "★ ${group.title}" else group.title
            card.addView(mediaHeading(name, group.heroSlug, true))
            if (group.heroId != null && group.heroSlug != null) {
                appendMediaAction(card) { PatchAbilityMedia.addHeroButton(card, group.heroId, group.heroSlug) }
            }
            for (line in group.lines) {
                if (line.abilitySlug != null) {
                    card.addView(mediaHeading(line.text, line.abilitySlug, false))
                    group.heroSlug?.let { slug ->
                        appendMediaAction(card) { PatchAbilityMedia.addButton(card, slug, line.abilitySlug, line.text) }
                    }
                    continue
                }
                val undecorated = when (line.polarity) { 1 -> "↑ ${line.text}"; -1 -> "↓ ${line.text}"; else -> line.text }
                val shade = when (line.polarity) { 1 -> palette.ok; -1 -> nerf; else -> palette.text }
                card.addView(label(undecorated, 15f, shade, line.indent == 0).apply {
                    setPaddingRelative(dp((line.indent - 1).coerceAtLeast(0) * 8), dp(8), 0, 0)
                    setTextIsSelectable(true)
                })
            }
            results.addView(card, gap())
        }
        if (groups.size > limit) results.addView(button(t("Показать ещё", "Show more", "Показати ще")) {
            limit += 20
            render()
        }, gap())
    }

    private fun mediaHeading(title: String, slug: String?, hero: Boolean) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (!hero) setPadding(0, dp(8), 0, 0)
        if (slug != null) addView(
            PatchNotesImages.thumbnail(this@PatchNotesActivity, slug, hero, palette.field),
            LinearLayout.LayoutParams(dp(if (hero) 64 else 34), dp(34)).apply { marginEnd = dp(8) },
        )
        addView(heading(title, if (hero) 19f else 15f), LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun t(ru: String, en: String, uk: String) = PatchNotesData.word(this, ru, en, uk)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun gap(top: Int = 8) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }

    private fun heading(value: String, size: Float) = label(value, size, palette.text, true).apply {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
    }

    private fun rounded(fill: Int, stroke: Int? = null, radius: Int = 8) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun touchBackground(fill: Int = Color.TRANSPARENT, inset: Int = 0): RippleDrawable {
        val content = InsetDrawable(rounded(fill), 0, dp(inset), 0, dp(inset))
        val mask = InsetDrawable(rounded(Color.WHITE), 0, dp(inset), 0, dp(inset))
        return RippleDrawable(ColorStateList.valueOf(if (Theme.isLight(this)) 0x16000000 else 0x20FFFFFF), content, mask)
    }

    private fun appendMediaAction(container: LinearLayout, append: () -> Unit) {
        val index = container.childCount
        append()
        (container.getChildAt(index) as? Button)?.apply {
            styleQuietAction()
            setTextColor(palette.text)
            setPaddingRelative(0, 0, dp(8), 0)
        }
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun Button.styleQuietAction() {
        isAllCaps = false
        textSize = 14f
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        minHeight = dp(48)
        minimumHeight = dp(48)
        stateListAnimator = null
        backgroundTintList = null
        background = touchBackground()
        setPaddingRelative(dp(8), 0, dp(8), 0)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        styleQuietAction()
        setTextColor(palette.text)
        setOnClickListener { action() }
    }

    companion object {
        private const val PERSONAL = 0
        private const val ALL = 1
        private const val HEROES = 2
        private const val ITEMS = 3
        private const val STATE_FILTER = "patch_filter"
        private const val STATE_QUERY = "patch_search"
        private const val EXTRA_VERSION = "patch_notes_version"
        fun intent(context: Context, version: String? = null): Intent =
            Intent(context, PatchNotesActivity::class.java).apply {
                if (version != null) putExtra(EXTRA_VERSION, version)
            }
    }
}
