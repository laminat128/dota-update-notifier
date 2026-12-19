package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class HistoryActivity : MotionActivity() {
    private lateinit var palette: Palette
    private lateinit var filterScroll: HorizontalScrollView
    private lateinit var scroller: ScrollView
    private lateinit var list: LinearLayout
    private val filterButtons = linkedMapOf<String, Button>()
    private var allRecords: List<Pair<HistoryRecord, Date?>> = emptyList()
    private var selected = ""
    private var appliedLang = ""
    private var appliedThemeLight = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        appliedLang = L10n.language(this)
        appliedThemeLight = Theme.isLight(this)
        window.statusBarColor = palette.bg
        window.navigationBarColor = palette.bg
        window.setBackgroundDrawable(ColorDrawable(palette.bg))

        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val filters = linkedMapOf(
            "" to t("Все", "All", "Усі"),
            "patch" to t("Патчи", "Patches", "Патчі"),
            "build" to t("Сборки", "Builds", "Збірки"),
            "test_build" to t("Тестовые ветки", "Test branches", "Тестові гілки"),
            "news" to t("Новости", "News", "Новини"),
            "event" to t("События", "Events", "Події"),
            "checks" to t("Проверки", "Checks", "Перевірки"),
        )
        selected = prefs.getString(FILTER_KEY, "").orEmpty().takeIf { it in filters }.orEmpty()
        val recordFormat = SimpleDateFormat(RECORD_STAMP, Locale.ROOT)
        val testRecords = SteamBranchMonitor.history(this).map { change ->
            val event = SteamBranchMonitor.testEvent(this, change)
            HistoryRecord(recordFormat.format(Date(change.observedAtMillis)), event.optString("title"),
                event.optString("text"), setOf("test_build"), 1, mapOf("test_build" to 1))
        }
        allRecords = (DotaChecker.history(this) + testRecords)
            .map { it to dateOf(it.time) }.sortedByDescending { it.second?.time ?: Long.MIN_VALUE }

        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
            addView(action("←") { finish() }.apply {
                contentDescription = L10n.t(this@HistoryActivity, "back")
                textSize = 23f
                gravity = Gravity.CENTER
                setPaddingRelative(0, 0, 0, 0)
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(4) })
            addView(text(t("История сигналов", "Signal history", "Історія сигналів"), 23f, palette.text, true).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(ImageButton(this@HistoryActivity).apply {
                setImageResource(R.drawable.ic_radar_settings)
                imageTintList = ColorStateList.valueOf(palette.muted)
                scaleType = ImageView.ScaleType.CENTER
                contentDescription = L10n.t(this@HistoryActivity, "settings")
                background = controlBackground(false)
                stateListAnimator = null
                setPadding(0, 0, 0, 0)
                setOnClickListener {
                    startActivityForResult(Intent(this@HistoryActivity, SettingsActivity::class.java), 200)
                }
            }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(4) })
        }

        filterScroll = HorizontalScrollView(this).apply {
            setPaddingRelative(dp(16), 0, dp(16), dp(4))
            clipToPadding = true
            isHorizontalScrollBarEnabled = false
            addView(LinearLayout(this@HistoryActivity).apply {
                filters.forEach { (key, label) ->
                    val button = action(label) {
                        if (selected != key) {
                            selected = key
                            prefs.edit().putString(FILTER_KEY, key).apply()
                            tintFilters()
                            revealFilter(animated = true)
                            scroller.scrollTo(0, 0)
                            renderList()
                            DotaMotion.reveal(list, distanceDp = 3f)
                        }
                    }.apply {
                        gravity = Gravity.CENTER
                        minimumWidth = 0
                        minWidth = 0
                        setPaddingRelative(dp(10), 0, dp(10), 0)
                    }
                    filterButtons[key] = button
                    addView(button, LinearLayout.LayoutParams(-2, -2).apply {
                        if (key.isNotEmpty()) marginStart = dp(4)
                    })
                }
            })
        }

        list = vertical().apply { setPaddingRelative(dp(16), dp(4), dp(16), dp(16)) }
        scroller = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(list, android.widget.FrameLayout.LayoutParams(-1, -2))
        }
        val root = vertical().apply {
            setBackgroundColor(palette.bg)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) fitsSystemWindows = true
            addView(header)
            addView(filterScroll)
            addView(scroller, LinearLayout.LayoutParams(-1, 0, 1f))
            CatalogNav.attach(this, this@HistoryActivity, "history", palette) { scroller.smoothScrollTo(0, 0) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(root)
        tintFilters()
        renderList()
        filterScroll.post {
            filterScroll.scrollTo(savedInstanceState?.getInt(STATE_FILTER_X) ?: 0, 0)
            revealFilter()
        }
        scroller.post { scroller.scrollTo(0, savedInstanceState?.getInt(STATE_LIST_Y) ?: 0) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_FILTER_X, filterScroll.scrollX)
        outState.putInt(STATE_LIST_Y, scroller.scrollY)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        if (L10n.language(this) != appliedLang || Theme.isLight(this) != appliedThemeLight) recreate()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200) recreate()
    }

    private fun tintFilters() {
        filterButtons.forEach { (key, button) ->
            val active = key == selected
            button.isSelected = active
            button.setTextColor(if (active) palette.accentText else palette.muted)
            button.typeface = Typeface.create(if (active) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
            button.background = controlBackground(active, palette.surface)
        }
    }

    /** Keep the selected button visible without moving the filter rail to its leading edge. */
    private fun revealFilter(animated: Boolean = false) {
        val button = filterButtons[selected] ?: return
        val left = filterScroll.scrollX + filterScroll.paddingLeft
        val right = filterScroll.scrollX + filterScroll.width - filterScroll.paddingRight
        val railOffset = filterScroll.getChildAt(0).left
        val dx = when {
            button.left + railOffset < left -> button.left + railOffset - left
            button.right + railOffset > right -> button.right + railOffset - right
            else -> 0
        }
        if (dx != 0) {
            if (animated) filterScroll.smoothScrollBy(dx, 0) else filterScroll.scrollBy(dx, 0)
        }
    }

    private fun renderList() {
        list.removeAllViews()
        if (selected == "test_build") {
            list.addView(text(t("Только публичные ветки Steam. Активность не означает анонс патча.",
                "Public Steam branches only. Activity does not announce a patch.",
                "Лише публічні гілки Steam. Активність не означає анонс патча."), 14f, palette.muted).apply {
                setPaddingRelative(dp(8), dp(8), dp(8), 0)
            })
            list.addView(action(t("Подробности о ветках Steam", "Steam branch details", "Деталі гілок Steam")) {
                startActivity(Intent(this, ReleaseBranchesActivity::class.java))
            })
        }
        list.addView(action(t("Когда обнаруживались патчи", "When patches were detected", "Коли виявлялися патчі")) {
            showPatchStats(allRecords.map { it.first })
        })
        list.addView(View(this).apply { setBackgroundColor(palette.border) }, LinearLayout.LayoutParams(-1, dp(1)))

        val visible = if (selected == "checks") {
            allRecords.filter { (record, _) -> "test_build" !in typesOf(record) }
        } else allRecords.flatMap { (record, date) ->
            val types = typesOf(record)
            if (types.isEmpty()) emptyList()
            else if (record.signals.isEmpty()) {
                if (selected.isEmpty() || selected in types) listOf(record to date) else emptyList()
            } else {
                val rows = record.signals.filter { selected.isEmpty() || selected == it.type }.map {
                    HistoryRecord(record.time, it.title, it.details, setOf(it.type), 1, mapOf(it.type to 1)) to date
                }
                val unlisted = record.typeCounts.mapValues { (type, count) ->
                    (count - record.signals.count { it.type == type }).coerceAtLeast(0)
                }.filterValues { it > 0 }
                val unlistedCount = unlisted.values.sum()
                if (unlistedCount > 0 && (selected.isEmpty() || selected in unlisted)) {
                    rows + (record.copy(types = unlisted.keys, typeCounts = unlisted,
                        eventCount = unlistedCount, signals = emptyList(),
                        title = t("Другие события проверки: $unlistedCount", "Other events in this check: $unlistedCount",
                            "Інші події перевірки: $unlistedCount"), details = "") to date)
                } else rows
            }
        }
        if (visible.isEmpty()) {
            val empty = when (selected) {
                "" -> t("Новых сигналов пока нет", "No signals recorded yet", "Нових сигналів поки немає")
                "test_build" -> t("Изменения в публичных тестовых ветках пока не обнаружены.",
                    "No changes in public test branches have been detected yet.",
                    "Змін у публічних тестових гілках поки не виявлено.")
                else -> t("Нет записей этого типа", "No entries of this type", "Немає записів цього типу")
            }
            list.addView(text(empty, 15f, palette.muted).apply { setPaddingRelative(dp(8), dp(16), dp(8), 0) })
            return
        }

        val dateFormatter = SimpleDateFormat(when (appliedLang) {
            "en" -> "d MMM yyyy"
            "uk" -> "d MMM yyyy 'р.'"
            else -> "d MMM yyyy 'г.'"
        }, L10n.locale(this))
        val timeFormatter = SimpleDateFormat("HH:mm:ss", L10n.locale(this))
        val byDay = visible.groupBy { (_, date) -> date?.let(dateFormatter::format) ?: L10n.t(this, "unknown_date") }
        byDay.forEach { (day, rows) ->
            list.addView(text(day, 13f, palette.muted, true).apply {
                setPaddingRelative(dp(2), dp(16), 0, dp(8))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) isAccessibilityHeading = true
            })
            rows.forEachIndexed { index, (record, date) ->
                list.addView(signalRow(record, date?.let(timeFormatter::format) ?: record.time,
                    index != 0, index != rows.lastIndex))
            }
        }
    }

    private fun signalRow(record: HistoryRecord, time: String, hasPrevious: Boolean, hasNext: Boolean): View {
        val types = typesOf(record)
        val isCheck = selected == "checks"
        val grouped = !isCheck && (types.size > 1 || record.eventCount > 1)
        val official = !isCheck && !grouped && "patch" in types
        val ink = if (official) palette.accentText else palette.muted
        val labels = if (isCheck) t("Проверка", "Check", "Перевірка") else
            listOf("patch", "build", "test_build", "news", "event").filter(types::contains)
            .joinToString(" · ") { type ->
                when (type) {
                    "patch" -> t("Патч", "Patch", "Патч")
                    "build" -> t("Сборка", "Build", "Збірка")
                    "test_build" -> t("Тестовая ветка", "Test branch", "Тестова гілка")
                    "news" -> t("Новости", "News", "Новини")
                    else -> t("Событие", "Event", "Подія")
                }
            }
        val count = maxOf(record.eventCount, record.typeCounts.values.sum(), types.size)
        val title = if (grouped || isCheck && count > 0)
            t("Событий за проверку: $count", "Events in this check: $count", "Подій за перевірку: $count")
        else L10n.localizeStored(this, record.title)
        val description = if (grouped || isCheck) "" else L10n.localizeStored(this, record.details)
        val qualifier = when {
            isCheck -> ""
            grouped -> t("Общая запись проверки, без разделения событий", "Combined record without individual events",
                "Спільний запис перевірки, без поділу подій")
            "test_build" in types && !official && selected != "test_build" ->
                t("Публичные данные Steam · не анонс патча", "Public Steam data · not a patch announcement",
                    "Публічні дані Steam · не анонс патча")
            "build" in types && !official && "test_build" !in types ->
                t("Обновление сборки не означает выход патча", "A build update does not mean a patch was released",
                    "Оновлення збірки не означає вихід патча")
            else -> ""
        }
        return LinearLayout(this).apply {
            addView(TimelineMarker(ink, hasPrevious, hasNext), LinearLayout.LayoutParams(dp(20), -1))
            addView(vertical().apply {
                setPaddingRelative(dp(8), 0, 0, dp(16))
                addView(LinearLayout(this@HistoryActivity).apply {
                    gravity = Gravity.TOP
                    if (labels.isNotBlank()) {
                        addView(text(labels, 12f, ink, true).apply {
                            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(8) })
                    }
                    if (time.isNotBlank()) {
                        addView(text(time, 12f, palette.muted).apply {
                            fontFeatureSettings = "tnum"
                            gravity = Gravity.END
                            contentDescription = t("Обнаружено в $time", "Detected at $time", "Виявлено о $time")
                        })
                    }
                })
                addView(text(title.ifBlank { labels }, 16f, palette.text, true).apply {
                    setPaddingRelative(0, dp(4), 0, 0)
                })
                if (description.isNotBlank()) {
                    addView(text(description, 14f, palette.muted).apply {
                        setPaddingRelative(0, dp(4), 0, 0)
                        setLineSpacing(dp(2).toFloat(), 1f)
                    })
                }
                if (qualifier.isNotBlank()) {
                    addView(text(qualifier, 13f, palette.muted).apply { setPaddingRelative(0, dp(4), 0, 0) })
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    private inner class TimelineMarker(
        private val ink: Int,
        private val hasPrevious: Boolean,
        private val hasNext: Boolean,
    ) : View(this@HistoryActivity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val x = width / 2f
            val y = dp(9).toFloat()
            paint.color = palette.border
            paint.strokeWidth = dp(1).toFloat()
            if (hasPrevious) canvas.drawLine(x, 0f, x, y, paint)
            if (hasNext) canvas.drawLine(x, y, x, height.toFloat(), paint)
            paint.color = ink
            canvas.drawCircle(x, y, dp(4).toFloat(), paint)
        }
    }

    private fun typesOf(record: HistoryRecord): Set<String> =
        (record.types + record.typeCounts.keys).ifEmpty {
            if (isClientUpdate(record.title)) setOf("build") else emptySet()
        }

    private fun dateOf(value: String): Date? = listOf(RECORD_STAMP, "dd.MM.yyyy HH:mm").firstNotNullOfOrNull { pattern ->
        val position = ParsePosition(0)
        val date = SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }.parse(value, position)
        date?.takeIf { position.index == value.length }
    }

    private fun t(ru: String, en: String, uk: String) = rText(this, ru, en, uk)
    private fun vertical() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun text(label: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = label
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    private fun controlBackground(selected: Boolean, neutral: Int = Color.TRANSPARENT) = RippleDrawable(
        ColorStateList.valueOf(if (appliedThemeLight) 0x16000000 else 0x22FFFFFF),
        ButtonFx.plain(this, if (selected) palette.button else neutral, null, dp(8).toFloat()),
        ButtonFx.plain(this, Color.WHITE, null, dp(8).toFloat()),
    )

    private fun action(label: String, click: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        minHeight = dp(48)
        minimumHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPaddingRelative(dp(8), 0, dp(8), 0)
        setTextColor(palette.text)
        stateListAnimator = null
        background = controlBackground(false)
        setOnClickListener { click() }
    }

    private fun showPatchStats(records: List<HistoryRecord>) {
        val hourCounts = mutableMapOf<Int, Int>()
        val dayCounts = mutableMapOf<Int, Int>()
        val dayLabels = java.text.DateFormatSymbols.getInstance(L10n.locale(this)).weekdays
        var total = 0
        for (r in records) {
            val count = r.typeCounts["patch"] ?: continue
            if (count < 1) continue
            val date = dateOf(r.time) ?: continue
            val calendar = Calendar.getInstance().apply { time = date }
            val hour = calendar.get(Calendar.HOUR_OF_DAY)
            val day = calendar.get(Calendar.DAY_OF_WEEK)
            hourCounts[hour] = hourCounts.getOrDefault(hour, 0) + count
            dayCounts[day] = dayCounts.getOrDefault(day, 0) + count
            total += count
        }
        val body = if (total == 0) t("Новых записей о патчах пока нет.", "No new patch records yet.", "Нових записів про патчі поки немає.")
        else buildString {
            append(t("Патчей в сохранённой истории", "Patches in retained history", "Патчів у збереженій історії")).append(": ").append(total)
            append("\n\n").append(t("По дням недели", "By day of week", "За днями тижня")).append("\n")
            dayCounts.toSortedMap().forEach { (k, v) -> append(dayLabels[k]).append(": ").append(v).append("\n") }
            append("\n").append(t("По часам", "By hour", "За годинами")).append("\n")
            hourCounts.toSortedMap().forEach { (k, v) -> append(clockLabel(k * 60)).append(": ").append(v).append("\n") }
            append("\n").append(t("Это время обнаружения на устройстве, не время публикации Valve.",
                "These are local detection times, not Valve publication times.",
                "Це місцевий час виявлення, а не час публікації Valve."))
        }
        AlertDialog.Builder(this).setTitle(t("Статистика патчей", "Patch statistics", "Статистика патчів"))
            .setMessage(body).setPositiveButton(android.R.string.ok, null).show()
    }

    private fun isClientUpdate(title: String): Boolean =
        Regex("(Обновл[её]н клиент|client updated|оновлено клієнт)", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val FILTER_KEY = "history_filter_17"
        private const val STATE_FILTER_X = "filter_scroll_x"
        private const val STATE_LIST_Y = "timeline_scroll_y"
        private const val RECORD_STAMP = "dd.MM.yyyy HH:mm:ss"
    }
}
