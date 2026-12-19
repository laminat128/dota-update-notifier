package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class ExtrasActivity : MotionActivity() {
    private lateinit var palette: Palette
    private var light = false
    private val copper get() = palette.accentText
    private val copperPanel get() = if (light) 0xFFF3E7CE.toInt() else 0xFF34322C.toInt()
    private val errorText get() = if (light) 0xFFA12A29.toInt() else 0xFFFFB4AB.toInt()
    private lateinit var page: LinearLayout
    private val worker = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var section = SECTION_SERVERS
    private var generation = 0
    private var pendingApk: File? = null
    private val countdowns = mutableListOf<Pair<TextView, ExtrasSources.Event>>()
    private val refreshCountdowns = object : Runnable {
        override fun run() {
            for ((view, event) in countdowns) view.text = countdown(event)
            handler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        light = Theme.isLight(this)
        palette = Theme.current(this)
        window.setBackgroundDrawable(ColorDrawable(palette.bg))
        @Suppress("DEPRECATION")
        window.statusBarColor = palette.bg
        @Suppress("DEPRECATION")
        window.navigationBarColor = palette.bg
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = when {
            !light -> 0
            android.os.Build.VERSION.SDK_INT >= 26 -> View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            else -> View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        pendingApk = savedInstanceState?.getString(STATE_PENDING_APK)
            ?.takeIf { it.matches(Regex("extras-release-[0-9]+[.]apk")) }
            ?.let { File(cacheDir, it) }?.takeIf(File::isFile)
        select(savedInstanceState?.getString(EXTRA_SECTION) ?: intent.getStringExtra(EXTRA_SECTION) ?: SECTION_SERVERS)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(EXTRA_SECTION, section)
        outState.putString(STATE_PENDING_APK, pendingApk?.name)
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
        if (!isChangingConfigurations) pendingApk?.delete()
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
        page.addView(action(t("‹  Назад", "‹  Back", "‹  Назад"), compact = true) { finish() }.apply {
            contentDescription = t("Назад", "Back", "Назад")
        }, LinearLayout.LayoutParams(-2, -2))
        page.addView(heading(t("Инструменты", "Tools", "Інструменти"), 26f),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = ButtonFx.plain(this@ExtrasActivity, palette.surface, palette.border, dp(14).toFloat())
        }
        for ((key, name) in listOf(
            SECTION_SERVERS to t("Серверы", "Servers", "Сервери"),
            SECTION_CALENDAR to t("Календарь", "Calendar", "Календар"),
            SECTION_UPDATES to t("Обновление", "App update", "Оновлення")
        )) {
            val active = key == section
            tabs.addView(action(name, compact = true) { if (!active) select(key) }.apply {
                minWidth = 0
                textSize = 13f
                isSelected = active
                if (active) {
                    setTextColor(copper)
                    background = ButtonFx.plain(this@ExtrasActivity, copperPanel, null, dp(10).toFloat())
                }
            }, LinearLayout.LayoutParams(0, -1, 1f).apply {
                if (key != SECTION_SERVERS) marginStart = dp(4)
            })
        }
        page.addView(tabs)
    }

    private fun card(title: String): LinearLayout {
        val area = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            background = ButtonFx.plain(this@ExtrasActivity, palette.surface, palette.border, dp(16).toFloat())
        }
        page.addView(area, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        area.addView(heading(title, 19f), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        return area
    }

    private fun heading(text: String, size: Float): TextView = label(text, size).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun label(text: String, size: Float = 15f, muted: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(if (muted) palette.muted else palette.text)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun action(text: String, primary: Boolean = false, compact: Boolean = false, listener: () -> Unit) = Button(this).apply {
        val owner = this@ExtrasActivity
        this.text = text
        textSize = 14f
        isAllCaps = false
        minHeight = dp(48)
        minimumHeight = dp(48)
        setPaddingRelative(dp(if (compact) 6 else 12), dp(7), dp(if (compact) 6 else 12), dp(7))
        gravity = Gravity.CENTER
        stateListAnimator = null
        val ink = if (primary) 0xFF21130F.toInt() else palette.text
        setTextColor(ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(palette.muted, ink),
        ))
        val base = if (primary) 0xFFEABC76.toInt() else if (compact) Color.TRANSPARENT else palette.field
        val border = if (primary || compact) null else palette.border
        val radius = dp(12).toFloat()
        background = RippleDrawable(
            ColorStateList.valueOf(if (light || primary) 0x22000000 else 0x22FFFFFF),
            ButtonFx.plain(owner, base, border, radius),
            ButtonFx.plain(owner, Color.WHITE, null, radius),
        )
        if (!compact) layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        setOnClickListener { listener() }
    }

    private fun serviceRow(container: LinearLayout, name: String): TextView {
        container.addView(label(name).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
        return label(t("Проверяю…", "Checking…", "Перевіряю…"), 14f, muted = true).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            container.addView(this)
        }
    }

    private fun serviceResult(line: TextView, value: ExtrasSources.Probe) {
        line.text = probe(value)
        line.setTextColor(when (value) {
            ExtrasSources.Probe.RESPONDING -> palette.ok
            ExtrasSources.Probe.REPORTED_ERROR -> errorText
            ExtrasSources.Probe.UNKNOWN -> palette.muted
        })
    }

    private fun loadStatus() {
        val status = card(t("Состояние сервисов", "Service status", "Стан сервісів"))
        val steam = serviceRow(status, "Steam Web API")
        val coordinator = serviceRow(status, t("API координатора Dota 2", "Dota 2 coordinator API", "API координатора Dota 2"))
        val stamp = label("", 13f, muted = true)
        status.addView(stamp)
        status.addView(label(t(
            "Статус матчмейкинга по этим данным не виден.",
            "These sources do not show matchmaking status.",
            "Ці джерела не показують стан матчмейкінгу."
        ), 13f, muted = true))
        status.addView(action(t("Обновить статус", "Refresh status", "Оновити стан"), primary = true) { select(SECTION_SERVERS) })
        status.addView(action(t("Открыть Steam Status", "Open Steam Status", "Відкрити Steam Status")) {
            open(ExtrasSources.STEAM_STATUS_WEB)
        })
        val alerts = card(t("Уведомления", "Notifications", "Сповіщення"))
        val recovery = Switch(this).apply {
            text = t("Когда API координатора снова ответит", "When the coordinator API responds again", "Коли API координатора знову відповість")
            setTextColor(palette.text)
            textSize = 15f
            minHeight = dp(48)
            setPaddingRelative(0, dp(4), 0, dp(4))
            switchPadding = dp(12)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(copper, palette.muted),
            )
            isChecked = ExtrasRecovery.isEnabled(this@ExtrasActivity)
            setOnCheckedChangeListener { _, checked -> ExtrasRecovery.setEnabled(this@ExtrasActivity, checked) }
        }
        alerts.addView(recovery)
        val current = generation
        worker.execute {
            val value = ExtrasSources.status()
            onCurrent(current) {
                serviceResult(steam, value.steam)
                serviceResult(coordinator, value.coordinator)
                stamp.text = "${t("Проверено", "Checked", "Перевірено")}: ${date(value.atMillis)}"
            }
        }
    }

    private fun probe(value: ExtrasSources.Probe): String = when (value) {
        ExtrasSources.Probe.RESPONDING -> t("Отвечает", "Responding", "Відповідає")
        ExtrasSources.Probe.REPORTED_ERROR -> t("Ошибка сервиса", "Service error", "Помилка сервісу")
        ExtrasSources.Probe.UNKNOWN -> t("Не удалось проверить", "Could not verify", "Не вдалося перевірити")
    }

    private fun loadCalendar() {
        val sectionCard = card(t("Календарь Dota 2", "Dota 2 calendar", "Календар Dota 2"))
        val state = label(t("Загружаю расписание Valve…", "Loading Valve’s schedule…", "Завантажую розклад Valve…"))
        state.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        sectionCard.addView(state)
        sectionCard.addView(action(t("Проверить даты", "Refresh dates", "Перевірити дати"), primary = true) { select(SECTION_CALENDAR) })
        sectionCard.addView(action(t("Открыть ленту Steam", "Open Steam news", "Відкрити стрічку Steam")) {
            open(ExtrasSources.STEAM_NEWS_WEB)
        })
        val current = generation
        worker.execute {
            val fetched = runCatching { ExtrasSources.events(L10n.language(this)) }
            onCurrent(current) {
                val list = fetched.getOrNull()
                state.setTextColor(if (list == null) errorText else palette.muted)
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
            addView(label(countdown(event)).apply {
                setTextColor(copper)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }.also { countdowns += it to event })
            addView(action(t("Напомнить об окончании", "Remind me before it ends", "Нагадати про завершення"), primary = true) {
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
        if (failed) lines += t("Не удалось проверить версию на GitHub.", "Could not check the version on GitHub.", "Не вдалося перевірити версію на GitHub.")
        if (release != null) {
            lines += t("Установлено", "Installed", "Встановлено") + ": " + release.currentVersion
            release.remoteVersion?.let { lines += t("На GitHub", "On GitHub", "На GitHub") + ": " + it }
            lines += when (release.newer) {
                null -> t("Нет достоверных данных о версии.", "Version information unavailable.", "Немає достовірних даних про версію.")
                false -> t("Более новой версии нет.", "No newer version found.", "Новішої версії немає.")
                true -> t("На GitHub указана более новая версия.", "GitHub lists a newer version.", "На GitHub вказано новішу версію.")
            }
            if (!release.samePackage) lines += t(
                "Релизный APK не заменяет тестовую сборку; их можно установить рядом.",
                "The release APK cannot replace this test build; they can be installed side by side.",
                "Релізний APK не замінює тестову збірку; їх можна встановити поруч."
            )
        }
        val state = label(lines.joinToString("\n")).apply {
            visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setTextColor(if (failed) errorText else palette.text)
        }
        update.addView(state)
        val operationButtons = mutableListOf<Button>()
        fun busy(message: String) {
            state.visibility = View.VISIBLE
            state.setTextColor(palette.muted)
            state.text = message
            operationButtons.forEach { it.isEnabled = false }
        }
        val canDownload = release?.newer == true && release.samePackage
        val check = action(t("Проверить версию на GitHub", "Check GitHub version", "Перевірити версію на GitHub"), primary = !canDownload) {
            val current = ++generation
            busy(t("Проверяю номер версии…", "Checking the version number…", "Перевіряю номер версії…"))
            worker.execute {
                val result = runCatching { ExtrasSources.release(this) }
                onCurrent(current) {
                    shell()
                    updatePage(result.getOrNull(), result.isFailure)
                }
            }
        }
        operationButtons += check
        update.addView(check)
        if (release?.newer == true && release.samePackage) {
            val download = action(t("Скачать APK", "Download APK", "Завантажити APK"), primary = true) {
                val current = ++generation
                busy(t("Скачиваю APK и проверяю подпись…", "Downloading APK and checking its signer…", "Завантажую APK і перевіряю підпис…"))
                worker.execute {
                    val file = runCatching { ExtrasSources.downloadAndVerify(this, release) }.getOrNull()
                    runOnUiThread {
                        if (isFinishing || isDestroyed || generation != current) {
                            file?.delete()
                            return@runOnUiThread
                        }
                        operationButtons.forEach { it.isEnabled = true }
                        if (file == null) {
                            state.setTextColor(errorText)
                            state.text = t("APK не удалось скачать или проверить. Файл не сохранён.", "APK download or verification failed. Nothing was saved.", "Не вдалося завантажити або перевірити APK. Файл не збережено.")
                        } else {
                            state.setTextColor(palette.ok)
                            state.text = t("Подпись проверена. Сохрани APK для установки.", "Signer verified. Save the APK to install it.", "Підпис перевірено. Збережи APK для встановлення.")
                            chooseApkDestination(file, release.remoteVersion.orEmpty())
                        }
                    }
                }
            }
            operationButtons += download
            update.addView(download)
        }
        update.addView(action(t("Открыть релиз на GitHub", "Open GitHub release", "Відкрити реліз на GitHub")) {
            open(ExtrasSources.RELEASE_WEB)
        })
        update.addView(label(t(
            "Проверка версии не скачивает APK. Ничего не устанавливается автоматически.",
            "Checking the version does not download the APK. Nothing is installed automatically.",
            "Перевірка версії не завантажує APK. Нічого не встановлюється автоматично."
        ), 13f, muted = true))
    }

    @Suppress("DEPRECATION")
    private fun chooseApkDestination(file: File, version: String) {
        pendingApk?.delete()
        pendingApk = file
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/vnd.android.package-archive"
            putExtra(Intent.EXTRA_TITLE, "DotaUpdater-$version.apk")
        }
        try {
            startActivityForResult(intent, REQUEST_SAVE_APK)
        } catch (_: android.content.ActivityNotFoundException) {
            pendingApk = null
            file.delete()
            Toast.makeText(this, t("Выбор места сохранения недоступен.", "No file picker available.", "Вибір місця збереження недоступний."), Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Retained for Activity's storage picker callback.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_SAVE_APK) return
        val file = pendingApk
        pendingApk = null
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null || uri.scheme != "content") {
            file?.delete()
            return
        }
        worker.execute {
            val success = try {
                if (file == null) throw IOException("Verified APK missing")
                val out = contentResolver.openOutputStream(uri, "w") ?: throw IOException("Could not save APK")
                out.use { destination -> file.inputStream().use { it.copyTo(destination) } }
                true
            } catch (_: Exception) {
                runCatching { DocumentsContract.deleteDocument(contentResolver, uri) }
                false
            } finally {
                file?.delete()
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(this, if (success) t(
                        "APK сохранён. Открой файл для установки.",
                        "APK saved. Open the file to install it.",
                        "APK збережено. Відкрий файл для встановлення."
                    ) else t("Не удалось сохранить APK.", "Could not save the APK.", "Не вдалося зберегти APK."), Toast.LENGTH_LONG).show()
                }
            }
        }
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
        private const val REQUEST_SAVE_APK = 181
        private const val STATE_PENDING_APK = "extras_pending_verified_apk"
        const val EXTRA_SECTION = "extras_section"
        const val SECTION_SERVERS = "servers"
        const val SECTION_CALENDAR = "calendar"
        const val SECTION_UPDATES = "updates"
    }
}

internal fun extrasText(context: Context, ru: String, en: String, uk: String): String =
    when (L10n.language(context)) { "en" -> en; "uk" -> uk; else -> ru }
