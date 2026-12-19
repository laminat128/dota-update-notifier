package com.example.dotanotify

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.graphics.drawable.RippleDrawable
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

class MainActivity : MotionActivity() {
    private lateinit var palette: Palette
    private lateinit var status: TextView
    private lateinit var lastEvent: TextView
    private lateinit var patchCard: LinearLayout
    private lateinit var patchTitle: TextView
    private lateinit var patchSummary: TextView
    private lateinit var patchLink: Button
    private lateinit var checkOutcome: TextView
    private lateinit var checkStamp: TextView
    private lateinit var checkNow: Button
    private var checkingNow = false
    private var indexedPatch: String? = null
    private lateinit var diagnostics: LinearLayout
    private val statusUpdates = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Config.KEY_LAST_CHECK || key == Config.KEY_BACKGROUND_LAST_CHECK ||
            key == Config.KEY_LAST_CHECK_REASON || key == Config.KEY_BACKGROUND_REASON ||
            key == Config.KEY_CHECK_COUNT || key == Config.KEY_CHECK_WARNING ||
            key == Config.KEY_LATEST_PATCH || key == Config.KEY_BUILD_WITHOUT_NOTES) {
            refreshStatus()
        }
    }
    private lateinit var urlButton: Button
    private lateinit var urlCheck: TextView
    private val executor = Executors.newSingleThreadExecutor()
    private var appliedLang: String = ""
    private var appliedThemeLight: Boolean = false
    private var appliedRadar: Boolean = true
    private var battlefieldBackdrop: RadarBackdrop? = null
    private var versionTapCount = 0
    private var versionTapLast = 0L
    private var easterEggPlayer: MediaPlayer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        indexedPatch = PatchNotesData.cachedLatestVersion(this)
        appliedLang = L10n.language(this)
        appliedThemeLight = Theme.isLight(this)
        appliedRadar = RadarBackdrop.enabled(this)
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val currentUrl = prefs.getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.surface
        }
        window.setBackgroundDrawable(ColorDrawable(palette.bg))

        val margin = dp(20)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margin, dp(12), margin, dp(24))
        }

        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@MainActivity).apply {
                    text = L10n.t(this@MainActivity, "updates")
                    textSize = 34f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    setTextColor(palette.text)
                    if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
                })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(android.widget.ImageButton(this@MainActivity).apply {
                setImageResource(R.drawable.ic_radar_settings)
                imageTintList = android.content.res.ColorStateList.valueOf(palette.muted)
                scaleType = android.widget.ImageView.ScaleType.CENTER
                background = ButtonFx.plain(this@MainActivity, palette.surface, palette.border, dp(12).toFloat())
                contentDescription = tr("Настройки", "Settings", "Налаштування")
                setPadding(0, 0, 0, 0)
                minimumWidth = dp(48)
                minimumHeight = dp(48)
                setOnClickListener {
                    startActivityForResult(Intent(this@MainActivity, SettingsActivity::class.java), 200)
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginStart = dp(12) }
            })
        })
        content.addView(dashboardLine().apply {
            text = tr("Патчи и сборки Steam", "Patches and Steam builds", "Патчі та збірки Steam")
            setTextColor(palette.muted)
        })
        content.addView(space(16))
        checkOutcome = dashboardLine().apply {
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            compoundDrawablePadding = dp(8)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        checkStamp = dashboardLine().apply { setTextColor(palette.muted); textSize = 13f }
        val checkCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(palette.surface)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            addView(checkOutcome)
            addView(checkStamp)
        }
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, 0, 0, dp(12))
        }

        lastEvent = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, 0, 0, dp(20))
        }

        patchTitle = TextView(this).apply {
            textSize = 38f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            fontFeatureSettings = "tnum"
            setTextColor(palette.text)
        }
        patchSummary = TextView(this).apply {
            textSize = 14f
            setTextColor(palette.muted)
            setPadding(0, dp(8), 0, dp(4))
        }
        patchLink = flatAction(L10n.t(this, "patch_card_open")) { }
        patchCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ButtonFx.plain(this@MainActivity, palette.surface, palette.border, dp(16).toFloat())
            setPadding(dp(16), dp(16), dp(16), dp(8))
            addView(eyebrow(tr("Последний патч Valve", "Latest Valve patch", "Останній патч Valve"), palette.muted))
            addView(patchTitle)
            addView(flatAction(tr("Читать патчноуты", "Read patch notes", "Читати патчноути")) {
                val current = PatchCard.load(getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE))
                startActivity(PatchNotesActivity.intent(this@MainActivity, current?.version ?: indexedPatch))
            })
        }
        checkNow = Button(this).apply {
            isAllCaps = false
            textSize = 16f
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(0, 0, dp(8), 0)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
                intArrayOf(palette.muted, palette.accentText),
            ))
            background = flatBackground(Color.TRANSPARENT, null)
            minHeight = dp(48)
            setOnClickListener {
                if (checkingNow) return@setOnClickListener
                checkingNow = true
                isEnabled = false
                refreshStatus()
                executor.execute {
                    val result = runCatching { DotaChecker.check(this@MainActivity) }
                    runCatching { DotaStatusWidget.refresh(this@MainActivity) }
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        checkingNow = false
                        isEnabled = true
                        refreshStatus()
                        val check = result.getOrNull()
                        val message = when {
                            check == null -> L10n.t(this@MainActivity, "check_error")
                            check.count > 0 -> "${L10n.t(this@MainActivity, "new_events")}: ${check.count}"
                            check.error != null -> check.error
                            else -> L10n.t(this@MainActivity, "no_updates")
                        }
                        if (check == null) checkOutcome.text = message
                        toast(message)
                    }
                    refreshOfficialPatch()
                }
            }
        }
        checkCard.addView(checkNow, LinearLayout.LayoutParams(-1, -2))
        content.addView(checkCard)
        content.addView(space(12))
        content.addView(patchCard)
        content.addView(space(12))
        content.addView(flatAction(tr("История сигналов", "Signal history", "Історія сигналів")) {
            startActivity(Intent(this, HistoryActivity::class.java))
        })
        diagnostics = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
            background = rounded(palette.surface)
            addView(status)
            addView(lastEvent)
            addView(patchSummary)
            addView(patchLink)
        }
        urlButton = flatAction(L10n.t(this, "url_button")) { showUrlDialog(currentUrl()) }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        urlCheck = TextView(this).apply {
            text = "✓"
            textSize = 20f
            setTextColor(palette.ok)
            visibility = View.GONE
        }
        diagnostics.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(urlButton)
            addView(urlCheck)
        })
        diagnostics.addView(flatAction(L10n.t(this, "test_notification")) {
            Notifications.test(this)
            toast(L10n.t(this, "notification_sent"))
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            diagnostics.addView(flatAction(L10n.t(this, "allow_notifications")) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            })
        }

        if (!DotaScheduler.isIgnoringBatteryOptimizations(this)) {
            diagnostics.addView(flatAction(L10n.t(this, "battery")) {
                DotaScheduler.requestIgnoreBatteryOptimizations(this)
            })
        }

        val scroller = ScrollView(this).apply {
            background = RadarBackdrop.of(this@MainActivity, palette.bg, featured = true)
            battlefieldBackdrop = background as? RadarBackdrop
            addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.ColorDrawable(palette.bg)
            addView(scroller, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            CatalogNav.attach(this, this@MainActivity, "home", palette) { scroller.smoothScrollTo(0, 0) }
            addView(TextView(this@MainActivity).apply {
                text = "v${BuildConfig.VERSION_NAME}"
                textSize = 12f
                setTextColor(palette.muted)
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(dp(16), 0, dp(14), 0)
                isFocusable = true
                setOnClickListener { onVersionTap() }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)
            ).apply { gravity = Gravity.END })
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
        setContentView(root)

        Notifications.ensureChannel(this)
        DotaScheduler.schedule(this)
        DotaScheduler.startBackgroundService(this)
        maybeAskBackgroundWork()
        refreshStatus()
        validateUrl(currentUrl)
        executor.execute {
            DotaChecker.check(this)
            runCatching { DotaStatusWidget.refresh(this) }
            runOnUiThread { refreshStatus() }
            refreshOfficialPatch()
        }
    }

    override fun onStart() {
        super.onStart()
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(statusUpdates)
    }

    override fun onStop() {
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(statusUpdates)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val lang = L10n.language(this)
        val light = Theme.isLight(this)
        if (lang != appliedLang || light != appliedThemeLight || appliedRadar != RadarBackdrop.enabled(this)) {
            recreate()
            return
        }
        if (DotaMotion.enabled(this)) battlefieldBackdrop?.playMatch() else battlefieldBackdrop?.hideMatch()
        indexedPatch = PatchNotesData.cachedLatestVersion(this) ?: indexedPatch
        refreshStatus()
    }

    override fun onPause() {
        battlefieldBackdrop?.pauseMatch()
        super.onPause()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 200) return
        if (resultCode == SettingsActivity.RESULT_CHECK_DETAILS) {
            showCheckDetails()
        } else {
            recreate()
        }
    }

    private fun showCheckDetails() {
        (diagnostics.parent as? ViewGroup)?.removeView(diagnostics)
        val scroller = ScrollView(this).apply { addView(diagnostics) }
        AlertDialog.Builder(this)
            .setTitle(tr("Подробности проверки", "Check details", "Подробиці перевірки"))
            .setView(scroller)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showUrlDialog(current: String) {
        val input = EditText(this).apply {
            setText(current)
            setSelection(text.length)
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            setHint("https://...")
            setPadding(24, 20, 24, 20)
            textSize = 14f
            background = rounded(palette.field, palette.border)
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(L10n.t(this, "url_dialog_title"))
            .setMessage(L10n.t(this, "url_dialog_message"))
            .setView(input)
            .setPositiveButton(L10n.t(this, "save")) { _, _ ->
                val value = input.text.toString().trim()
                if (value.isBlank()) {
                    toast(L10n.t(this, "url_empty"))
                } else {
                    getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
                        .edit().putString(Config.KEY_URL, value).apply()
                    validateUrl(value) { ok ->
                        toast(if (ok) L10n.t(this, "url_ok") else L10n.t(this, "url_bad"))
                    }
                }
            }
            .setNegativeButton(L10n.t(this, "cancel"), null)
            .show()
    }

    private fun validateUrl(url: String, onResult: ((Boolean) -> Unit)? = null) {
        executor.execute {
            val ok = isUrlWorking(url)
            runOnUiThread {
                urlCheck.visibility = if (ok) View.VISIBLE else View.GONE
                onResult?.invoke(ok)
            }
        }
    }

    private fun isUrlWorking(url: String): Boolean {
        if (!url.startsWith("http://") && !url.startsWith("https://")) return false
        var connection: HttpURLConnection? = null
        return try {
            connection = URL(url).openConnection() as HttpURLConnection
            connection.connectTimeout = 8000
            connection.readTimeout = 8000
            connection.requestMethod = "GET"
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                false
            } else {
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                JSONObject(body).has("events")
            }
        } catch (e: Exception) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    private fun currentUrl(): String =
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .getString(Config.KEY_URL, BuildConfig.EVENTS_URL) ?: BuildConfig.EVENTS_URL

    /**
     * Один раз при первом запуске просим исключить приложение из оптимизации
     * батареи. Без этого Android и особенно прошивки Xiaomi/Samsung/Huawei
     * могут вообще не запускать фоновые проверки, пока приложение открыто.
     */
    private fun maybeAskBackgroundWork() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        if (prefs.getBoolean(Config.KEY_BATTERY_ASKED, false)) return
        if (DotaScheduler.isIgnoringBatteryOptimizations(this)) return
        prefs.edit().putBoolean(Config.KEY_BATTERY_ASKED, true).apply()
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(L10n.t(this, "battery_title"))
            .setMessage(L10n.t(this, "battery_message"))
            .setPositiveButton(L10n.t(this, "allow")) { _, _ ->
                DotaScheduler.requestIgnoreBatteryOptimizations(this)
            }
            .setNegativeButton(L10n.t(this, "later"), null)
            .show()
    }

    private fun refreshStatus() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val check = prefs.getString(Config.KEY_LAST_CHECK, "") ?: ""
        val last = L10n.localizeStored(this, prefs.getString(Config.KEY_LAST_TITLE, "") ?: "")
        val details = L10n.localizeStored(this, prefs.getString(Config.KEY_LAST_DETAILS, "") ?: "")
        val error = prefs.getString(Config.KEY_LAST_ERROR, "") ?: ""
        val reason = prefs.getString(Config.KEY_LAST_CHECK_REASON, "").orEmpty()
        val localizedError = if (reason.isNotBlank()) L10n.t(this, reason)
            else L10n.localizeStored(this, error)
        val success = prefs.getString(Config.KEY_LAST_SUCCESS, null)
            ?: check.takeIf { error.isBlank() && reason.isBlank() }.orEmpty()
        val backgroundCheck = prefs.getString(Config.KEY_BACKGROUND_LAST_CHECK, "").orEmpty()
        val backgroundSuccess = prefs.getString(Config.KEY_BACKGROUND_LAST_SUCCESS, "").orEmpty()
        val backgroundReason = prefs.getString(Config.KEY_BACKGROUND_REASON, "").orEmpty()
        val count = prefs.getInt(Config.KEY_CHECK_COUNT, 0)
        val warning = prefs.getString(Config.KEY_CHECK_WARNING, "").orEmpty()
        checkOutcome.text = when {
            checkingNow -> tr("Проверяю обновления…", "Checking for updates…", "Перевіряю оновлення…")
            check.isBlank() -> tr("Проверок пока не было", "No checks yet", "Перевірок ще не було")
            reason == "no_internet" -> L10n.t(this, "no_internet")
            count > 0 -> "${L10n.t(this, "new_events")}: $count"
            localizedError.isNotBlank() -> localizedError
            else -> L10n.t(this, "no_updates")
        }
        val issue = !checkingNow && check.isNotBlank() && (reason.isNotBlank() || error.isNotBlank())
        val successTone = !checkingNow && check.isNotBlank() && !issue
        val checkColor = when {
            issue -> if (appliedThemeLight) 0xFF713A14.toInt() else 0xFFFFD39B.toInt()
            successTone -> palette.ok
            else -> palette.text
        }
        checkOutcome.setTextColor(palette.text)
        val marker = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(checkColor)
            setBounds(0, 0, dp(8), dp(8))
        }
        checkOutcome.setCompoundDrawablesRelative(marker, null, null, null)
        checkStamp.setTextColor(palette.muted)
        checkStamp.text = when {
            checkingNow || check.isBlank() -> ""
            issue && success.isNotBlank() -> tr("Последняя успешная проверка", "Last successful check", "Остання успішна перевірка") + ": " + success
            issue -> tr("Успешной проверки пока не было", "No successful checks yet", "Успішної перевірки поки не було")
            else -> tr("Проверено", "Checked", "Перевірено") + ": " + check
        }
        checkStamp.visibility = if (checkStamp.text.isBlank()) View.GONE else View.VISIBLE
        checkNow.text = if (issue) tr("Повторить проверку", "Try again", "Повторити перевірку")
            else L10n.t(this, "check_now")
        status.text = buildString {
            append(tr("Интервал проверок: %d мин. Android может их отложить.",
                "Check interval: %d min. Android may defer checks.",
                "Інтервал перевірок: %d хв. Android може їх відкласти.").format(DotaScheduler.intervalMinutes(this@MainActivity)))
                .append("\n\n")
            append("${L10n.t(this@MainActivity, "last_check")}: ").append(check.ifBlank { L10n.t(this@MainActivity, "never") }).append("\n")
            if (!DotaScheduler.isIgnoringBatteryOptimizations(this@MainActivity)) {
                append("⚠ ").append(L10n.t(this@MainActivity, "background_warning")).append("\n")
            }
            val never = L10n.t(this@MainActivity, "never")
            append(L10n.t(this@MainActivity, "last_success_check")).append(": ")
                .append(success.ifBlank { never }).append("\n")
            append(L10n.t(this@MainActivity, "background_last_attempt")).append(": ")
                .append(backgroundCheck.ifBlank { never }).append("\n")
            append(L10n.t(this@MainActivity, "background_last_success")).append(": ")
                .append(backgroundSuccess.ifBlank { never }).append("\n")
            if (localizedError.isNotBlank()) {
                append(L10n.t(this@MainActivity, "latest_check_issue")).append(": ")
                    .append(localizedError).append("\n")
            }
            if (warning.isNotBlank()) {
                append(tr("Steam проверен. Резервный источник недоступен.",
                    "Steam was checked. The backup source is unavailable.",
                    "Steam перевірено. Резервне джерело недоступне.")).append("\n")
            }
            if (backgroundReason.isNotBlank()) {
                append(L10n.t(this@MainActivity, "background_check_issue")).append(": ")
                    .append(L10n.t(this@MainActivity, backgroundReason)).append("\n")
            }
        }
        val value = last.ifBlank { "—" }
        val clientUpdate = isClientUpdate(value)
        val spannable = SpannableStringBuilder()
        val titleText = "${L10n.t(this, "last_event")}: $value"
        spannable.append(titleText)
        if (clientUpdate) {
            spannable.setSpan(
                ForegroundColorSpan(palette.gold),
                titleText.length - value.length,
                titleText.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (details.isNotBlank()) {
            spannable.append("\n")
            val start = spannable.length
            spannable.append(details)
            spannable.setSpan(
                ForegroundColorSpan(if (clientUpdate) palette.gold else palette.muted),
                start,
                spannable.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        lastEvent.text = spannable
        refreshPatchCard(prefs)
    }

    private fun tr(ru: String, en: String, uk: String) = rText(this, ru, en, uk)

    private fun dashboardLine() = TextView(this).apply {
        textSize = 14f
        setTextColor(palette.text)
        setPadding(0, dp(5), 0, dp(5))
    }

    private fun refreshPatchCard(prefs: SharedPreferences) {
        val patch = PatchCard.load(prefs)
        val number = patch?.version ?: indexedPatch
        patchTitle.text = number ?: tr("Патчноуты Dota 2", "Dota 2 patch notes", "Патчноути Dota 2")
        patchTitle.textSize = if (number != null) 38f else 21f
        patchSummary.text = patch?.text.orEmpty()
        patchSummary.maxLines = 2
        patchSummary.ellipsize = android.text.TextUtils.TruncateAt.END
        patchSummary.visibility = if (patchSummary.text.isBlank()) View.GONE else View.VISIBLE
        val link = patch?.url
        patchLink.visibility = if (link == null) View.GONE else View.VISIBLE
        patchLink.setOnClickListener {
            if (link != null) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
                } catch (_: ActivityNotFoundException) {
                    toast(L10n.t(this, "patch_browser_missing"))
                }
            }
        }
    }

    private fun refreshOfficialPatch() {
        val version = runCatching { PatchNotesData.latestVersion(this) }.getOrNull() ?: return
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            indexedPatch = version
            refreshPatchCard(getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE))
        }
    }

    private fun isClientUpdate(title: String): Boolean =
        Regex("(Обновл[её]н клиент|client updated|оновлено)", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun eyebrow(label: String, color: Int) = TextView(this).apply {
        text = label
        textSize = 12f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(color)
    }

    private fun flatBackground(fill: Int, stroke: Int?) =
        RippleDrawable(ColorStateList.valueOf(if (appliedThemeLight) 0x18000000 else 0x24FFFFFF), rounded(fill, stroke), rounded(Color.WHITE))

    private fun flatAction(
        label: String,
        accent: Boolean = false,
        centered: Boolean = false,
        onClick: () -> Unit,
    ) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 15f
        gravity = Gravity.CENTER_VERTICAL or if (centered) Gravity.CENTER_HORIZONTAL else Gravity.START
        setTextColor(if (accent) palette.accentText else palette.text)
        background = flatBackground(Color.TRANSPARENT, null)
        minWidth = 0
        minimumWidth = 0
        minHeight = dp(48)
        setPadding(dp(if (centered) 1 else 4), 0, dp(if (centered) 1 else 4), 0)
        setOnClickListener { onClick() }
    }

    private fun rounded(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.plain(this, fill, stroke, dp(12).toFloat())

    private fun buttonBg(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.background(this, fill, stroke, dp(12).toFloat())

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(height),
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun onVersionTap() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - versionTapLast > 1200) versionTapCount = 0
        versionTapLast = now
        versionTapCount++
        if (versionTapCount >= 3) {
            versionTapCount = 0
            playEasterEgg()
        }
    }

    private fun playEasterEgg() {
        try {
            easterEggPlayer?.release()
            easterEggPlayer = null
            val player = MediaPlayer.create(this, R.raw.bababooey) ?: return
            easterEggPlayer = player
            player.setOnCompletionListener {
                it.release()
                if (easterEggPlayer === it) easterEggPlayer = null
            }
            player.start()
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        easterEggPlayer?.release()
        easterEggPlayer = null
        executor.shutdownNow()
        super.onDestroy()
    }
}
