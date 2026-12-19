package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class ExtrasActivity : Activity() {
    private lateinit var palette: Palette
    private lateinit var page: LinearLayout
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var section = SECTION_SERVERS
    private var generation = 0
    private val countdowns = mutableListOf<Pair<TextView, ExtrasSources.Event>>()
    private val refreshCountdowns = object : Runnable {
        override fun run() {
            for ((view, event) in countdowns) view.text = countdown(event)
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        select(savedInstanceState?.getString(EXTRA_SECTION) ?: intent.getStringExtra(EXTRA_SECTION) ?: SECTION_SERVERS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(EXTRA_SECTION, section)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        handler.removeCallbacks(refreshCountdowns)
        refreshCountdowns.run()
    }

    override fun onStop() {
        handler.removeCallbacks(refreshCountdowns)
        super.onStop()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    private fun select(name: String) {
        section = name.takeIf { it in setOf(SECTION_SERVERS, SECTION_CALENDAR, SECTION_UPDATES) } ?: SECTION_SERVERS
        generation++
        countdowns.clear()
        shell()
        when (section) {
            SECTION_SERVERS -> loadStatus()
            SECTION_CALENDAR -> loadCalendar()
            SECTION_UPDATES -> updatePage(null, false)
        }
    }

    private fun shell() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(palette.bg)
            setOnApplyWindowInsetsListener { view, incoming ->
                @Suppress("DEPRECATION")
                view.setPadding(incoming.systemWindowInsetLeft, incoming.systemWindowInsetTop,
                    incoming.systemWindowInsetRight, incoming.systemWindowInsetBottom)
                incoming
            }
        }
        page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(20))
        }
        scroll.addView(page)
        setContentView(scroll)
        page.addView(action(t("Назад", "Back", "Назад")) { finish() })
        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((key, name) in listOf(
            SECTION_SERVERS to t("Серверы", "Servers", "Сервери"),
            SECTION_CALENDAR to t("Календарь", "Calendar", "Календар"),
            SECTION_UPDATES to t("Обновление", "App update", "Оновлення")
        )) {
            tabs.addView(action(name) { select(key) }.apply {
                textSize = 12f
                isEnabled = key != section
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        page.addView(tabs)
    }

    private fun card(title: String): LinearLayout {
        val area = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(palette.surface)
                setStroke(dp(1), palette.border)
            }
        }
        page.addView(area, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        area.addView(label(title, 19f).apply { setTypeface(typeface, Typeface.BOLD) })
        return area
    }

    private fun label(text: String, size: Float = 15f) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(palette.text)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun action(text: String, listener: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 14f
        isAllCaps = false
        setTextColor(palette.text)
        backgroundTintList = android.content.res.ColorStateList.valueOf(palette.button)
        setOnClickListener { listener() }
    }

    private fun loadStatus() {
        val status = card(t("Состояние сервисов", "Service status", "Стан сервісів"))
        val results = label(t("Проверяю источники…", "Checking sources…", "Перевіряю джерела…"))
        status.addView(results)
        status.addView(label(t(
            "Проверка API не показывает доступность матчмейкинга. Источник: Steam Web API.",
            "API reachability does not measure matchmaking availability. Source: Steam Web API.",
            "Перевірка API не показує доступність матчмейкінгу. Джерело: Steam Web API."
        )))
        status.addView(action(t("Обновить статус", "Refresh status", "Оновити стан")) { select(SECTION_SERVERS) })
        status.addView(action(t("Открыть Steam Status", "Open Steam Status", "Відкрити Steam Status")) {
            open(ExtrasSources.STEAM_STATUS_WEB)
        })
        val recovery = Switch(this).apply {
            text = t("Уведомлять, когда API координатора снова ответит", "Notify when the coordinator API responds again", "Сповіщати, коли API координатора знову відповість")
            setTextColor(palette.text)
            isChecked = ExtrasRecovery.isEnabled(this@ExtrasActivity)
            setOnCheckedChangeListener { _, checked -> ExtrasRecovery.setEnabled(this@ExtrasActivity, checked) }
        }
        status.addView(recovery)
        val current = generation
        worker.execute {
            val value = ExtrasSources.status()
            onCurrent(current) {
                results.text = listOf(
                    "${t("Steam Web API", "Steam Web API", "Steam Web API")}: ${probe(value.steam)}",
                    "${t("API координатора Dota 2", "Dota 2 coordinator API", "API координатора Dota 2")}: ${probe(value.coordinator)}",
                    t("Матчмейкинг: нет проверенного источника", "Matchmaking: no verified source", "Матчмейкінг: немає перевіреного джерела"),
                    "${t("Проверено", "Checked", "Перевірено")}: ${date(value.atMillis)}"
                ).joinToString("\n")
            }
        }
    }

    private fun probe(value: ExtrasSources.Probe): String = when (value) {
        ExtrasSources.Probe.RESPONDING -> t("отвечает", "responding", "відповідає")
        ExtrasSources.Probe.REPORTED_ERROR -> t("сообщает об ошибке", "reports an error", "повідомляє про помилку")
        ExtrasSources.Probe.UNKNOWN -> t("не удалось проверить", "could not verify", "не вдалося перевірити")
    }

    private fun loadCalendar() {
        val sectionCard = card(t("Календарь Dota 2", "Dota 2 calendar", "Календар Dota 2"))
        val state = label(t("Загружаю расписание Valve…", "Loading Valve’s schedule…", "Завантажую розклад Valve…"))
        sectionCard.addView(state)
        sectionCard.addView(action(t("Проверить даты", "Refresh dates", "Перевірити дати")) { select(SECTION_CALENDAR) })
        sectionCard.addView(action(t("Открыть ленту Steam", "Open Steam news", "Відкрити стрічку Steam")) {
            open(ExtrasSources.STEAM_NEWS_WEB)
        })
        val current = generation
        worker.execute {
            val fetched = runCatching { ExtrasSources.events(L10n.language(this)) }
            onCurrent(current) {
                val list = fetched.getOrNull()
                state.text = when {
                    list == null -> t("Расписание недоступно. Даты не проверены.", "Schedule unavailable. Dates weren't verified.", "Розклад недоступний. Дати не перевірено.")
                    list.isEmpty() -> t("В ленте Valve нет предстоящих событий с датой окончания.", "Valve’s feed has no upcoming events with published end times.", "У стрічці Valve немає майбутніх подій із датою завершення.")
                    else -> t("Показаны только даты, опубликованные Valve в Steam. Это не полный календарь игры.", "Only dates published by Valve on Steam are shown. This is not a complete in-game calendar.", "Показано лише дати, опубліковані Valve у Steam. Це не повний календар гри.")
                }
                list?.forEach(::showEvent)
            }
        }
    }

    private fun showEvent(event: ExtrasSources.Event) {
        card(event.name).apply {
            addView(label("${t("Начало", "Starts", "Початок")}: ${date(event.startMillis)}"))
            addView(label("${t("Окончание", "Ends", "Завершення")}: ${date(event.endMillis)}"))
            addView(label(countdown(event)).also { countdowns += it to event })
            addView(action(t("Напомнить об окончании", "Remind me before it ends", "Нагадати про завершення")) {
                appReminder(event)
            })
            addView(action(t("В системный календарь", "Add to system calendar", "У системний календар")) {
                calendarReminder(event)
            })
            addView(action(t("Открыть публикацию", "Open announcement", "Відкрити публікацію")) { open(event.url) })
        }
    }

    private fun countdown(event: ExtrasSources.Event): String {
        val now = System.currentTimeMillis()
        if (now >= event.endMillis) return t("Событие завершилось", "Event ended", "Подія завершилася")
        val upcoming = now < event.startMillis
        val minutes = ((if (upcoming) event.startMillis else event.endMillis) - now + 59_999) / 60_000
        val days = minutes / 1_440
        val hours = (minutes % 1_440) / 60
        val short = if (days > 0) "$days ${t("д", "d", "д")} " else ""
        val duration = "$short$hours ${t("ч", "h", "год")} ${minutes % 60} ${t("мин", "min", "хв")}"
        return "${if (upcoming) t("До начала", "Until start", "До початку") else t("До окончания", "Until end", "До завершення")}: $duration"
    }

    private fun appReminder(event: ExtrasSources.Event) {
        val choices = listOf(
            t("За 15 минут", "15 minutes before", "За 15 хвилин") to 15 * 60_000L,
            t("За час", "1 hour before", "За годину") to 60 * 60_000L,
            t("За сутки", "24 hours before", "За добу") to 24 * 60 * 60_000L,
        ).filter { (_, offset) ->
            val whenMs = event.endMillis - offset
            whenMs > System.currentTimeMillis() + 60_000 && !ExtrasReminderWorker.quietAt(this, whenMs)
        }
        if (!ExtrasReminderWorker.canNotify(this)) {
            Toast.makeText(this, t("Уведомления отключены. Можно добавить событие в системный календарь.",
                "Notifications are off. You can add the event to the system calendar.",
                "Сповіщення вимкнені. Можна додати подію до системного календаря."), Toast.LENGTH_LONG).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(t("Когда напомнить?", "When should we remind you?", "Коли нагадати?"))
            .setItems((choices.map { it.first } + t("Отменить напоминание", "Cancel reminder", "Скасувати нагадування")).toTypedArray()) { _, which ->
                if (which == choices.size) {
                    ExtrasReminderWorker.cancel(this, event)
                    Toast.makeText(this, t("Напоминание отменено", "Reminder canceled", "Нагадування скасовано"), Toast.LENGTH_SHORT).show()
                } else {
                    val scheduled = ExtrasReminderWorker.schedule(this, event, choices[which].second)
                    Toast.makeText(this, if (scheduled) {
                        t("Напоминание запланировано. Android может доставить его позже.",
                            "Reminder scheduled. Android may deliver it later.",
                            "Нагадування заплановано. Android може доставити його пізніше.")
                    } else t("Не удалось запланировать время", "Could not schedule that time", "Не вдалося запланувати час"), Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun calendarReminder(event: ExtrasSources.Event) {
        val endTitle = t("Окончание", "Ends", "Завершення")
        val description = "$endTitle: ${date(event.endMillis)}\n${event.url}"
        val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).apply {
            putExtra(CalendarContract.Events.TITLE, "${event.name}: $endTitle")
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.endMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.endMillis + 15 * 60_000L)
        }
        if (event.endMillis <= System.currentTimeMillis()) {
            Toast.makeText(this, t("Событие закончилось", "The event ended", "Подія завершилася"), Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(intent)
            Toast.makeText(this, t("Выбери напоминание и сохрани событие.", "Choose a reminder and save the event.", "Вибери нагадування і збережи подію."), Toast.LENGTH_LONG).show()
        } catch (_: android.content.ActivityNotFoundException) {
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(event.name, "${event.name}\n$description"))
            Toast.makeText(this, t("Приложение календаря отсутствует. Дата скопирована.", "No calendar app found. Date copied.", "Календаря немає. Дату скопійовано."), Toast.LENGTH_LONG).show()
        }
    }

    private fun updatePage(release: ExtrasSources.Release?, failed: Boolean) {
        val update = card(t("Обновление DotaUpdater", "Update DotaUpdater", "Оновлення DotaUpdater"))
        val lines = mutableListOf<String>()
        if (failed) lines += t("Не удалось проверить APK на GitHub.", "Could not verify the APK on GitHub.", "Не вдалося перевірити APK на GitHub.")
        if (release != null) {
            lines += t("Установлено", "Installed", "Встановлено") + ": " + release.currentVersion
            lines += t("На GitHub", "On GitHub", "На GitHub") + ": " + release.remoteVersion
            lines += when {
                !release.replaceable -> t(
                    "APK на GitHub не обновляет эту установку поверх (другой пакет или подпись).",
                    "The GitHub APK cannot update this installation in place (different package or signer).",
                    "APK на GitHub не оновлює цю установку поверх (інший пакет або підпис)."
                )
                release.newer -> t("Есть новая версия.", "A newer version is available.", "Доступна нова версія.")
                else -> t("Более новой версии нет.", "No newer version found.", "Новішої версії немає.")
            }
        }
        val state = label(lines.joinToString("\n"))
        update.addView(state)
        update.addView(action(t("Проверить версию на GitHub", "Check GitHub version", "Перевірити версію на GitHub")) {
            val current = ++generation
            state.text = t("Проверяю версию и подпись APK…", "Checking APK version and signer…", "Перевіряю версію та підпис APK…")
            worker.execute {
                val result = runCatching { ExtrasSources.release(this) }
                onCurrent(current) {
                    shell()
                    updatePage(result.getOrNull(), result.isFailure)
                }
            }
        })
        update.addView(action(t("Открыть релиз на GitHub", "Open GitHub release", "Відкрити реліз на GitHub")) {
            open(ExtrasSources.RELEASE_WEB)
        })
        update.addView(label(t("Ничего не устанавливается автоматически.", "Nothing is installed automatically.", "Нічого не встановлюється автоматично.")))
    }

    private fun open(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(this, t("Браузер не найден", "No browser app found", "Браузер не знайдено"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun onCurrent(current: Int, block: () -> Unit) {
        runOnUiThread { if (!isFinishing && !isDestroyed && generation == current) block() }
    }

    private fun date(time: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, L10n.locale(this)).format(Date(time))
    private fun t(ru: String, en: String, uk: String): String = extrasText(this, ru, en, uk)
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    companion object {
        const val EXTRA_SECTION = "extras_section"
        const val SECTION_SERVERS = "servers"
        const val SECTION_CALENDAR = "calendar"
        const val SECTION_UPDATES = "updates"
    }
}

internal fun extrasText(context: Context, ru: String, en: String, uk: String): String =
    when (L10n.language(context)) { "en" -> en; "uk" -> uk; else -> ru }
