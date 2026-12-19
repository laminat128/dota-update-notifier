package com.example.dotanotify

import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class SettingsActivity : MotionActivity() {
    companion object {
        const val RESULT_CHECK_DETAILS = Activity.RESULT_FIRST_USER
    }
    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Theme.current(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = palette.bg
            window.navigationBarColor = palette.surface
        }
        window.setBackgroundDrawable(ColorDrawable(palette.bg))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(32))
        }

        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Button(this@SettingsActivity).apply {
                text = "←"
                textSize = 21f
                contentDescription = L10n.t(this@SettingsActivity, "back")
                isAllCaps = false
                setTextColor(palette.text)
                background = rowBackground(Color.TRANSPARENT)
                setPadding(0, 0, 0, 0)
                minWidth = dp(48)
                minHeight = dp(48)
                setOnClickListener { finish() }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(48)).apply { marginEnd = dp(8) }
            })
            addView(TextView(this@SettingsActivity).apply {
                text = L10n.t(this@SettingsActivity, "settings")
                textSize = 24f
                typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
                setTextColor(palette.text)
            })
        })

        content.addView(space(16))
        content.addView(sectionTitle(L10n.t(this, "language")))
        content.addView(actionButton(languageLabel()) { showLanguageSheet() })

        content.addView(space(20))
        content.addView(sectionTitle(L10n.t(this, "theme")))
        val light = Theme.isLight(this)
        content.addView(options(
            option(L10n.t(this, "theme_dark"), !light) { Theme.setLight(this, false); changed() },
            option(L10n.t(this, "theme_light"), light) { Theme.setLight(this, true); changed() },
        ))

        content.addView(space(20))
        content.addView(sectionTitle(tr("Фон приложения", "App background", "Тло застосунку")))
        val radar = RadarBackdrop.enabled(this)
        content.addView(options(
            option(tr("Карта поля боя", "Battlefield map", "Карта поля бою"), radar) { RadarBackdrop.select(this, true); changed() },
            option(tr("Однотонный", "Solid color", "Однотонне"), !radar) { RadarBackdrop.select(this, false); changed() },
        ))
        content.addView(space(20))
        content.addView(sectionTitle(L10n.t(this, "notification_filter")))
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val patchesOnly = prefs.getBoolean(Config.KEY_PATCHES_ONLY, false)
        content.addView(options(
            option(L10n.t(this, "notify_all"), !patchesOnly) {
                prefs.edit().putBoolean(Config.KEY_PATCHES_ONLY, false).apply()
                changed()
            },
            option(L10n.t(this, "notify_patches_only"), patchesOnly) {
                prefs.edit().putBoolean(Config.KEY_PATCHES_ONLY, true).apply()
                changed()
            },
        ))
        content.addView(space(8))
        content.addView(TextView(this).apply {
            text = L10n.t(this@SettingsActivity, "notify_history_note")
            textSize = 12f
            setTextColor(palette.muted)
        })

        content.addView(space(24))
        content.addView(sectionTitle(L10n.t(this, "background_section")))
        val backgroundOn = DotaScheduler.backgroundServiceEnabled(this)
        content.addView(TextView(this).apply {
            text = L10n.t(this@SettingsActivity, if (backgroundOn) "background_on" else "background_off")
            textSize = 14f
            setTextColor(if (backgroundOn) palette.ok else palette.muted)
            setPadding(0, 0, 0, dp(10))
        })
        content.addView(actionButton(
            L10n.t(this, if (backgroundOn) "background_disable" else "background_enable"),
        ) {
            val next = !DotaScheduler.backgroundServiceEnabled(this)
            DotaScheduler.setBackgroundServiceEnabled(this, next)
            if (next) DotaScheduler.startBackgroundService(this) else DotaScheduler.stopBackgroundService(this)
            changed()
        })
        content.addView(space(12))
        content.addView(actionButton(L10n.t(this, "battery")) {
            DotaScheduler.requestIgnoreBatteryOptimizations(this)
        })
        content.addView(space(8))
        content.addView(TextView(this).apply {
            text = L10n.t(this@SettingsActivity, "background_note")
            textSize = 12f
            setTextColor(palette.muted)
        })

        content.addView(space(24))
        content.addView(sectionTitle(tr("Режим проверок", "Check schedule", "Розклад перевірок")))
        if (callingActivity?.className == MainActivity::class.java.name) {
            content.addView(actionButton(tr("Подробности проверки", "Check details", "Подробиці перевірки")) {
                setResult(RESULT_CHECK_DETAILS)
                finish()
            })
            content.addView(space(8))
        }
        content.addView(actionButton(tr("Интервал: %d мин", "Interval: %d min", "Інтервал: %d хв")
            .format(DotaScheduler.intervalMinutes(this))) { chooseInterval() })
        content.addView(space(8))
        val quietStart = SteamCheckPreferences.quietStartMinutes(prefs)
        val quietEnd = SteamCheckPreferences.quietEndMinutes(prefs)
        val quietLabel = if (quietStart >= 0 && quietEnd >= 0 && quietStart != quietEnd)
            "${clockLabel(quietStart)}–${clockLabel(quietEnd)}" else tr("выкл.", "off", "вимк.")
        content.addView(actionButton(tr("Тихие часы", "Quiet hours", "Тихі години") + ": " + quietLabel) { chooseQuietHours() })
        content.addView(space(8))
        val testEnabled = prefs.getBoolean("notify_test_builds", false)
        val testLabel = tr("Уведомления о тестовых сборках", "Test build notifications", "Сповіщення про тестові збірки")
        content.addView(option(testLabel, testEnabled) {
            prefs.edit().putBoolean("notify_test_builds", !testEnabled).apply()
            changed()
        })
        content.addView(space(8))
        content.addView(actionButton(tr("Звук патча", "Patch notification sound", "Звук сповіщення про патч")) {
            choosePatchSound()
        })
        content.addView(space(8))
        content.addView(actionButton(tr("Проверить версию приложения", "Check for app updates", "Перевірити версію застосунку")) {
            startActivity(Intent(this, ExtrasActivity::class.java)
                .putExtra(ExtrasActivity.EXTRA_SECTION, ExtrasActivity.SECTION_UPDATES))
        })
        content.addView(space(24))
        content.addView(sectionTitle(tr("Dota 2", "Dota 2", "Dota 2")))
        for ((section, label) in listOf(
            ExtrasActivity.SECTION_SERVERS to tr("Статус серверов", "Server status", "Стан серверів"),
            ExtrasActivity.SECTION_CALENDAR to tr("Календарь событий", "Event calendar", "Календар подій"),
        )) {
            content.addView(actionButton(label) {
                startActivity(Intent(this, ExtrasActivity::class.java).putExtra(ExtrasActivity.EXTRA_SECTION, section))
            })
            content.addView(space(8))
        }
        content.addView(space(16))
        content.addView(sectionTitle(L10n.t(this, "privacy")))
        content.addView(actionButton(L10n.t(this, "privacy")) { showDialog(L10n.t(this, "privacy"), privacyText()) })
        content.addView(space(12))
        content.addView(actionButton(L10n.t(this, "license")) { showDialog(L10n.t(this, "license"), licenseText()) })

        val root = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            isFillViewport = true
            addView(content, ViewGroup.LayoutParams(-1, -2))
            if (Build.VERSION.SDK_INT < 30) fitsSystemWindows = true
        }
        if (Build.VERSION.SDK_INT >= 30) root.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(android.view.WindowInsets.Type.systemBars() or android.view.WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        ButtonFx.setup(root)
    }

    private fun tr(ru: String, en: String, uk: String) = rText(this, ru, en, uk)

    private fun chooseInterval() {
        val choices = intArrayOf(8, 15, 30, 60, 120)
        val labels = choices.map { "$it " + tr("мин", "min", "хв") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Интервал проверок", "Check interval", "Інтервал перевірок"))
            .setSingleChoiceItems(labels, choices.indexOf(DotaScheduler.intervalMinutes(this))) { dialog, index ->
                getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE).edit()
                    .putInt("check_interval_minutes", choices[index]).apply()
                DotaScheduler.schedule(this)
                dialog.dismiss()
                changed()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun chooseQuietHours() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val start = SteamCheckPreferences.quietStartMinutes(prefs).takeIf { it >= 0 } ?: 22 * 60
        val end = SteamCheckPreferences.quietEndMinutes(prefs).takeIf { it >= 0 } ?: 8 * 60
        AlertDialog.Builder(this)
            .setTitle(tr("Тихие часы", "Quiet hours", "Тихі години"))
            .setMessage(tr("Проверки и история продолжаются, но уведомления не приходят.",
                "Checks and history continue without notifications.", "Перевірки й історія працюють без сповіщень."))
            .setPositiveButton(tr("Выбрать часы", "Set hours", "Вибрати години")) { _, _ ->
                TimePickerDialog(this, { _, h, m ->
                    val from = h * 60 + m
                    TimePickerDialog(this, { _, endH, endM ->
                        prefs.edit().putInt("quiet_start_minutes", from)
                            .putInt("quiet_end_minutes", endH * 60 + endM).apply()
                        changed()
                    }, end / 60, end % 60, true).apply {
                        setTitle(tr("Конец тихих часов", "Quiet hours end", "Кінець тихих годин"))
                    }.show()
                }, start / 60, start % 60, true).apply {
                    setTitle(tr("Начало тихих часов", "Quiet hours start", "Початок тихих годин"))
                }.show()
            }
            .setNeutralButton(tr("Выключить", "Turn off", "Вимкнути")) { _, _ ->
                prefs.edit().remove("quiet_start_minutes").remove("quiet_end_minutes").apply()
                changed()
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun choosePatchSound() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val selected = prefs.getString("patch_sound_uri", null)?.let(Uri::parse)
        val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
            .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, tr("Звук патча", "Patch notification sound", "Звук патча"))
            .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                selected ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
        try {
            startActivityForResult(intent, 422)
        } catch (_: android.content.ActivityNotFoundException) {
            AlertDialog.Builder(this).setMessage(tr("На устройстве нет выбора звука.", "No sound picker is available.", "На пристрої немає вибору звуку."))
                .setPositiveButton(android.R.string.ok, null).show()
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 422 || resultCode != RESULT_OK) return
        val uri = data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        val normal = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val edit = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE).edit()
        if (uri == null || uri == normal) edit.remove("patch_sound_uri")
        else if (uri.scheme == "content" || uri.scheme == "android.resource") edit.putString("patch_sound_uri", uri.toString())
        edit.apply()
        changed()
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(palette.muted)
        setPadding(dp(4), 0, dp(4), dp(8))
        if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }

    private fun rowBackground(fill: Int) = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(if (Theme.isLight(this)) 0x16000000 else 0x22FFFFFF),
        ButtonFx.plain(this, fill, null, dp(12).toFloat()),
        ButtonFx.plain(this, Color.WHITE, null, dp(12).toFloat()),
    )

    private fun options(first: Button, second: Button) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(first, LinearLayout.LayoutParams(0, -1, 1f).apply { marginEnd = dp(4) })
        addView(second, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(4) })
    }

    private fun option(label: String, selected: Boolean, onClick: () -> Unit) =
        flatRow(label, onClick).apply {
            isSelected = selected
            setTextColor(if (selected) palette.accentText else palette.text)
            background = rowBackground(if (selected) palette.button else palette.surface)
            val marker = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (selected) palette.accentText else Color.TRANSPARENT)
                setStroke(dp(1), if (selected) palette.accentText else palette.muted)
                setBounds(0, 0, dp(8), dp(8))
            }
            setCompoundDrawablesRelative(marker, null, null, null)
            compoundDrawablePadding = dp(8)
        }

    private fun actionButton(label: String, onClick: () -> Unit) = flatRow(label, onClick)

    private fun flatRow(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        minHeight = dp(48)
        minimumHeight = dp(48)
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(dp(12), dp(8), dp(12), dp(8))
        setTextColor(palette.text)
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        background = rowBackground(palette.surface)
        setOnClickListener { onClick() }
    }

    private fun languageLabel(): String = when (L10n.language(this)) {
        "en" -> "${L10n.t(this, "language")}: English"
        "uk" -> "${L10n.t(this, "language")}: Українська"
        else -> "${L10n.t(this, "language")}: Русский"
    }

    /** Шторка выбора языка: открывается снизу по нажатию на кнопку языка. */
    private fun showLanguageSheet() {
        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                setColor(palette.surface)
                cornerRadii = floatArrayOf(
                    dp(20).toFloat(), dp(20).toFloat(),
                    dp(20).toFloat(), dp(20).toFloat(),
                    0f, 0f, 0f, 0f,
                )
            }
            setPadding(dp(20), dp(10), dp(20), dp(20))
        }

        // «Ручка» как у системных шторок.
        root.addView(View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(2).toFloat()
                setColor(palette.border)
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(16)
            }
        })

        root.addView(TextView(this).apply {
            text = L10n.t(this@SettingsActivity, "language")
            textSize = 18f
            setTextColor(palette.text)
            setPadding(0, 0, 0, dp(12))
        })

        val current = L10n.language(this)
        val languages = listOf(
            "ru" to L10n.t(this, "lang_ru"),
            "en" to L10n.t(this, "lang_en"),
            "uk" to L10n.t(this, "lang_uk"),
        )
        for ((code, label) in languages) {
            val selected = code == current
            root.addView(Button(this).apply {
                text = if (selected) "✓ $label" else label
                textSize = 15f
                isAllCaps = false
                setTextColor(if (selected) Color.WHITE else palette.text)
                background = buttonBg(
                    if (selected) palette.accent else palette.button,
                    if (selected) null else palette.border,
                )
                setOnClickListener {
                    dialog.setOnDismissListener {
                        L10n.setLanguage(this@SettingsActivity, code)
                        changed()
                    }
                    dialog.dismiss()
                }
            })
            root.addView(space(8))
        }

        root.addView(space(4))
        root.addView(actionButton(L10n.t(this, "close")) { dialog.dismiss() })

        ButtonFx.setup(root)
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.window?.apply {
            setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setWindowAnimations(R.style.BottomSheetAnimation)
        }
        dialog.show()
    }

    private fun showDialog(title: String, body: String) {
        val view = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            addView(TextView(this@SettingsActivity).apply {
                text = body
                textSize = 14f
                setTextColor(palette.text)
                setPadding(dp(20), dp(16), dp(20), dp(16))
            })
        }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(title)
            .setView(view)
            .setPositiveButton(L10n.t(this, "close"), null)
            .show()
    }

    private fun privacyText(): String = when (L10n.language(this)) {
        "en" -> """
DotaUpdater does not collect, store, or share personal user data.

Data the app processes:
• Network requests to Steam Web API and an optional user-configured JSON feed URL to provide update notifications.
• Local storage on device (SharedPreferences): settings, last check status, event history.
• Android notifications for detected updates.

Data the app does not collect:
• No account registration, analytics, ads, location, contacts, camera, microphone, or files.
• No personal data sent to the developer.

Third-party services may process technical data (e.g. IP address) under their own policies: Steam endpoints and the user-configured JSON URL.
""".trimIndent()
        "uk" -> """
DotaUpdater не збирає, не зберігає та не передає персональні дані користувача.

Дані, які обробляє застосунок:
• Мережеві запити до Steam Web API та необов'язкової JSON-адреси, налаштованої користувачем, для сповіщень про оновлення.
• Локальне зберігання на пристрої (SharedPreferences): налаштування, статус останньої перевірки, історія подій.
• Сповіщення Android про знайдені оновлення.

Застосунок не збирає:
• Облікові записи, аналітику, рекламу, геолокацію, контакти, камеру, мікрофон або файли.
• Персональні дані не передаються розробнику.

Сторонні сервіси можуть обробляти технічні дані (наприклад, IP-адресу) за власними політиками: сервіси Steam та налаштована JSON-адреса.
""".trimIndent()
        else -> """
DotaUpdater не собирает, не хранит и не передаёт персональные данные пользователя.

Данные, которые обрабатывает приложение:
• Сетевые запросы к Steam Web API и необязательному JSON-адресу, настроенному пользователем, для уведомлений об обновлениях.
• Локальное хранение на устройстве (SharedPreferences): настройки, статус последней проверки, история событий.
• Уведомления Android о найденных обновлениях.

Приложение не собирает:
• Аккаунты, аналитику, рекламу, геолокацию, контакты, камеру, микрофон или файлы.
• Персональные данные не передаются разработчику.

Сторонние сервисы могут обрабатывать технические данные (например, IP-адрес) по своим политикам: сервисы Steam и настроенный JSON-адрес.
""".trimIndent()
    }

    private fun licenseText(): String = """
MIT License

Copyright (c) 2026 laminat128

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
""".trimIndent()

    private fun rounded(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.plain(this, fill, stroke, dp(12).toFloat())

    private fun buttonBg(fill: Int, stroke: Int? = null): Drawable =
        ButtonFx.background(this, fill, stroke, dp(12).toFloat())

    private fun space(height: Int) = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(height),
        )
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun changed() {
        setResult(Activity.RESULT_OK)
        recreate()
    }
}
