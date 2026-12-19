package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale

class HistoryActivity : Activity() {
    private lateinit var palette: Palette
    private var appliedLang: String = ""
    private var appliedThemeLight: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        appliedLang = L10n.language(this)
        appliedThemeLight = Theme.isLight(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.surface
        }
        window.setBackgroundDrawable(ColorDrawable(palette.bg))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
        }

        val back = Button(this).apply {
            text = "←"
            textSize = 22f
            isAllCaps = false
            setTextColor(palette.text)
            background = buttonBg(palette.field, palette.border)
            setPadding(0, 0, 0, 0)
            minWidth = dp(48)
            minHeight = dp(48)
            setOnClickListener { finish() }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(12) }
        }
        val title = TextView(this).apply {
            text = L10n.t(this@HistoryActivity, "history_title")
            textSize = 22f
            setTextColor(palette.text)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val gear = Button(this).apply {
            text = "⚙"
            textSize = 22f
            isAllCaps = false
            setTextColor(palette.text)
            background = buttonBg(palette.field, palette.border)
            setPadding(0, 0, 0, 0)
            minWidth = dp(48)
            minHeight = dp(48)
            setOnClickListener {
                startActivityForResult(Intent(this@HistoryActivity, SettingsActivity::class.java), 200)
            }
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(12) }
        }
        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(16))
            addView(back)
            addView(title)
            addView(gear)
        })

        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), dp(80))
        }
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val recordFormat = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT)
        val testRecords = SteamBranchMonitor.history(this).map { change ->
            val event = SteamBranchMonitor.testEvent(this, change)
            HistoryRecord(recordFormat.format(Date(change.observedAtMillis)), event.optString("title"),
                event.optString("text"), setOf("test_build"), 1, mapOf("test_build" to 1))
        }
        val allRecords = (DotaChecker.history(this) + testRecords).sortedByDescending {
            runCatching { recordFormat.parse(it.time)?.time }.getOrNull() ?: 0L
        }
        val selected = prefs.getString("history_filter_17", "").orEmpty()
        val filters = linkedMapOf(
            "" to t("Все записи", "All entries", "Усі записи"),
            "patch" to t("Патчи", "Patches", "Патчі"),
            "build" to t("Обновления клиента", "Client builds", "Оновлення клієнта"),
            "test_build" to t("Тестовые ветки", "Test branches", "Тестові гілки"),
            "news" to t("Новости", "News", "Новини"),
            "event" to t("События", "Events", "Події"),
        )
        list.addView(pill(t("Фильтр", "Filter", "Фільтр") + ": " + (filters[selected] ?: filters.getValue(""))) {
            val keys = filters.keys.toList()
            AlertDialog.Builder(this).setTitle(t("Фильтр истории", "History filter", "Фільтр історії"))
                .setSingleChoiceItems(filters.values.toTypedArray(), keys.indexOf(selected)) { d, i ->
                    prefs.edit().putString("history_filter_17", keys[i]).apply()
                    d.dismiss()
                    recreate()
                }.setNegativeButton(android.R.string.cancel, null).show()
        })
        list.addView(pill(t("Когда обнаруживались патчи", "When patches were detected", "Коли виявлялися патчі")) {
            showPatchStats(allRecords)
        })
        val records = allRecords.filter { record ->
            selected.isBlank() || selected in record.types ||
                (selected == "build" && record.types.isEmpty() && isClientUpdate(record.title))
        }
        if (records.isEmpty()) {
            list.addView(TextView(this).apply {
                text = if (selected.isBlank()) L10n.t(this@HistoryActivity, "history_empty")
                    else t("Нет записей этого типа", "No entries of this type", "Немає записів цього типу")
                textSize = 15f
                setTextColor(palette.muted)
                setPadding(0, 24, 0, 0)
            })
        } else {
            val locale: Locale = L10n.locale(this)
            val parse = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale("ru"))
            val headerPattern = when (L10n.language(this)) {
                "en" -> "d MMM yyyy"
                "uk" -> "d MMM yyyy 'р.'"
                else -> "d MMM yyyy 'г.'"
            }
            val headerFormat = SimpleDateFormat(headerPattern, locale)
            val timeFormat = SimpleDateFormat("HH:mm:ss", locale)
            var previousDay = ""

            for (record in records) {
                val stamp = record.time
                val date: Date? = if (stamp.isBlank()) null else try {
                    parse.parse(stamp)
                } catch (e: Exception) {
                    try {
                        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).parse(stamp)
                    } catch (_: Exception) {
                        null
                    }
                }
                val day = if (date != null) headerFormat.format(date) else "—"
                if (day != previousDay) {
                    list.addView(TextView(this).apply {
                        this.text = day
                        textSize = 13f
                        setTextColor(palette.accentText)
                        setPadding(0, dp(18), 0, dp(10))
                    })
                    previousDay = day
                }
                val time = if (date != null) timeFormat.format(date) else stamp
                val titleText = L10n.localizeStored(this, record.title)
                val detailsText = L10n.localizeStored(this, record.details)
                val clientUpdate = isClientUpdate(record.title)
                list.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.TOP
                    setPadding(0, 0, 0, dp(12))
                    addView(TextView(this@HistoryActivity).apply {
                        this.text = time
                        textSize = 13f
                        setTextColor(palette.muted)
                        layoutParams = LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT)
                    })
                    addView(LinearLayout(this@HistoryActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            1f,
                        )
                        addView(TextView(this@HistoryActivity).apply {
                            this.text = titleText
                            textSize = 14f
                            setTextColor(if (clientUpdate) palette.gold else palette.text)
                        })
                        if (detailsText.isNotBlank()) {
                            addView(TextView(this@HistoryActivity).apply {
                                this.text = detailsText
                                textSize = 13f
                                setTextColor(if (clientUpdate) palette.gold else palette.muted)
                                setPadding(0, dp(2), 0, 0)
                            })
                        }
                    })
                })
            }
        }

        val scroller = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            addView(list, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(palette.bg)
            addView(content, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            addView(scroller, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply { setMargins(0, dp(96), 0, 0) })
            addView(TextView(this@HistoryActivity).apply {
                text = "v${BuildConfig.VERSION_NAME}"
                textSize = 12f
                setTextColor(palette.muted)
            }, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END,
            ).apply { setMargins(0, 0, dp(16), dp(12)) })
        }
        setContentView(root)
        ButtonFx.setup(root)
    }

    override fun onResume() {
        super.onResume()
        val lang = L10n.language(this)
        val light = Theme.isLight(this)
        if (lang != appliedLang || light != appliedThemeLight) recreate()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 200) recreate()
    }

    private fun t(ru: String, en: String, uk: String) = rText(this, ru, en, uk)

    private fun pill(label: String, click: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(palette.text)
        background = buttonBg(palette.button, palette.border)
        setOnClickListener { click() }
    }

    private fun showPatchStats(records: List<HistoryRecord>) {
        val parse = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT).apply { isLenient = false }
        val hourCounts = mutableMapOf<Int, Int>()
        val dayCounts = mutableMapOf<Int, Int>()
        val dayLabels = java.text.DateFormatSymbols.getInstance(L10n.locale(this)).weekdays
        var total = 0
        for (r in records) {
            val count = r.typeCounts["patch"] ?: continue
            if (count < 1) continue
            val date = runCatching { parse.parse(r.time) }.getOrNull() ?: continue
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
        Regex("(Обновл[её]н клиент|client updated|оновлено)", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun rounded(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.plain(this, fill, stroke, dp(12).toFloat())

    private fun buttonBg(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.background(this, fill, stroke, dp(12).toFloat())

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
