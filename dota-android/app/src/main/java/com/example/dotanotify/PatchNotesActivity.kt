package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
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
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class PatchNotesActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var patchHeading: TextView
    private lateinit var body: LinearLayout
    private lateinit var results: LinearLayout
    private lateinit var favoritesButton: Button
    private lateinit var filterButton: Button
    private var data: PatchNotesData.Notes? = null
    private var heroes: List<PatchNotesData.Hero> = emptyList()
    private var limit = 20
    private var filter = 0
    private var query = ""
    private var loadToken = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        val frame = column().apply {
            setBackgroundColor(palette.bg)
            isFocusableInTouchMode = true
            if (Build.VERSION.SDK_INT < 30) fitsSystemWindows = true
        }
        if (Build.VERSION.SDK_INT >= 30) frame.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, keyboard.bottom))
            insets
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
            addView(button("←") { finish() }.apply {
                contentDescription = L10n.t(this@PatchNotesActivity, "back")
            }, LinearLayout.LayoutParams(dp(54), dp(50)).apply { marginEnd = dp(12) })
            addView(label(t("Патчноуты", "Patch notes", "Патчноути"), 23f, palette.text, true))
        }
        frame.addView(header)
        body = column().apply { setPadding(dp(16), dp(4), dp(16), dp(20)) }
        frame.addView(ScrollView(this).apply {
            isFillViewport = true
            addView(body)
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        patchHeading = label("", 17f, palette.muted)
        body.addView(patchHeading)
        val searchBox = EditText(this).apply {
            hint = t("Найти героя, предмет или изменение", "Find a hero, item or change", "Знайти героя, предмет або зміну")
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setSingleLine()
            setPadding(dp(13), dp(12), dp(13), dp(12))
            background = ButtonFx.plain(this@PatchNotesActivity, palette.field, palette.border, dp(12).toFloat())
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
        filterButton = button("") { chooseFilter() }
        body.addView(filterButton, gap())
        favoritesButton = button("") { chooseFavorites() }
        body.addView(favoritesButton, gap())
        results = column()
        body.addView(results)
        setContentView(frame)
        frame.requestFocus()
        updateControls()
        load()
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
                    patchHeading.text = t("Патч ${it.version} · официальный источник Valve",
                        "Patch ${it.version} · official Valve source", "Патч ${it.version} · офіційне джерело Valve")
                    render()
                }.onFailure {
                    patchHeading.text = t("Не удалось получить патчноуты Valve", "Couldn’t load Valve patch notes", "Не вдалося отримати патчноути Valve")
                    results.addView(button(t("Повторить", "Retry", "Повторити")) { load() }, gap())
                }
            }
        }.start()
    }

    private fun chooseFilter() {
        val names = filters()
        AlertDialog.Builder(this).setTitle(t("Показывать", "Show", "Показувати"))
            .setSingleChoiceItems(names, filter) { dialog, selected ->
                filter = selected
                limit = 20
                dialog.dismiss()
                updateControls()
                render()
            }.setNegativeButton(android.R.string.cancel, null).show()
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
                updateControls()
                render()
            }.show()
    }

    private fun filters() = arrayOf(t("Все изменения", "All changes", "Усі зміни"),
        t("Герои", "Heroes", "Герої"), t("Предметы", "Items", "Предмети"), t("Избранные", "Favorites", "Обрані"))

    private fun updateControls() {
        filterButton.text = filters()[filter]
        val count = PatchNotesData.favoriteIds(this).size
        favoritesButton.text = t("Избранные герои ($count)", "Favorite heroes ($count)", "Обрані герої ($count)")
    }

    private fun render() {
        val value = data ?: return
        val favorites = PatchNotesData.favoriteIds(this)
        val q = query.lowercase(Locale.ROOT)
        val groups = value.groups.filter { group ->
            val applies = when (filter) {
                1 -> group.kind == "hero"
                2 -> group.kind == "item"
                3 -> group.heroId != null && group.heroId in favorites
                else -> true
            }
            applies && (q.isEmpty() || group.title.lowercase(Locale.ROOT).contains(q)
                || group.alias.lowercase(Locale.ROOT).contains(q)
                || group.lines.any { it.text.lowercase(Locale.ROOT).contains(q) })
        }
        results.removeAllViews()
        if (groups.isEmpty()) {
            results.addView(label(t("Нет подходящих изменений", "No matching changes", "Немає відповідних змін"), 16f, palette.muted), gap())
            return
        }
        if (q.isEmpty() && filter == 0) {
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
                results.addView(label(t("Кратко · выдержки из Valve", "At a glance · Valve excerpts",
                    "Коротко · витяги з Valve"), 16f, palette.text, true), gap())
                highlights.forEach { results.addView(label("• " + it, 14f, palette.muted), gap()) }
            }
        }
        val nerf = if (Theme.isLight(this)) 0xFFA62937.toInt() else 0xFFF9808B.toInt()
        for (group in groups.take(limit)) {
            val card = column().apply {
                background = ButtonFx.plain(this@PatchNotesActivity, palette.surface, palette.border, dp(12).toFloat())
                setPadding(dp(12), dp(10), dp(12), dp(12))
            }
            val name = if (group.heroId in favorites) "★ ${group.title}" else group.title
            card.addView(mediaHeading(name, group.heroSlug, true))
            if (group.heroId != null && group.heroSlug != null) {
                PatchAbilityMedia.addHeroButton(card, group.heroId, group.heroSlug)
            }
            for (line in group.lines) {
                if (line.abilitySlug != null) {
                    card.addView(mediaHeading(line.text, line.abilitySlug, false))
                    group.heroSlug?.let { PatchAbilityMedia.addButton(card, it, line.abilitySlug, line.text) }
                    continue
                }
                val undecorated = when (line.polarity) { 1 -> "↑ ${line.text}"; -1 -> "↓ ${line.text}"; else -> line.text }
                val shade = when (line.polarity) { 1 -> palette.ok; -1 -> nerf; else -> palette.text }
                card.addView(label(undecorated, 15f, shade, line.indent == 0).apply {
                    setPaddingRelative(dp((line.indent - 1).coerceAtLeast(0) * 10), dp(6), 0, 0)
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
        addView(label(title, if (hero) 19f else 15f, palette.text, true), LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun t(ru: String, en: String, uk: String) = PatchNotesData.word(this, ru, en, uk)
    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun gap() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        setTextColor(palette.text)
        minHeight = dp(48)
        background = ButtonFx.background(this@PatchNotesActivity, palette.button, palette.border, dp(12).toFloat())
        setOnClickListener { action() }
        ButtonFx.setup(this)
    }

    companion object {
        private const val EXTRA_VERSION = "patch_notes_version"
        fun intent(context: Context, version: String? = null): Intent =
            Intent(context, PatchNotesActivity::class.java).apply {
                if (version != null) putExtra(EXTRA_VERSION, version)
            }
    }
}
