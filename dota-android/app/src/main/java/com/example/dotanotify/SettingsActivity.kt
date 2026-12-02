package com.example.dotanotify

import android.app.Activity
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

class SettingsActivity : Activity() {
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
            setBackgroundColor(palette.bg)
            setPadding(dp(24), dp(24), dp(24), dp(48))
        }

        content.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(Button(this@SettingsActivity).apply {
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
            })
            addView(TextView(this@SettingsActivity).apply {
                text = L10n.t(this@SettingsActivity, "settings")
                textSize = 22f
                setTextColor(palette.text)
            })
        })

        content.addView(space(24))
        content.addView(sectionTitle(L10n.t(this, "language")))
        content.addView(actionButton(languageLabel()) { showLanguageSheet() })

        content.addView(space(24))
        content.addView(sectionTitle(L10n.t(this, "theme")))
        val light = Theme.isLight(this)
        content.addView(option(L10n.t(this, "theme_dark"), !light) {
            Theme.setLight(this, false)
            changed()
        })
        content.addView(space(12))
        content.addView(option(L10n.t(this, "theme_light"), light) {
            Theme.setLight(this, true)
            changed()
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
        content.addView(sectionTitle(L10n.t(this, "privacy")))
        content.addView(actionButton(L10n.t(this, "privacy")) { showDialog(L10n.t(this, "privacy"), privacyText()) })
        content.addView(space(12))
        content.addView(actionButton(L10n.t(this, "license")) { showDialog(L10n.t(this, "license"), licenseText()) })

        val root = ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }
        setContentView(root)
        ButtonFx.setup(root)
    }

    private fun sectionTitle(text: String) = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(palette.muted)
        setPadding(0, 0, 0, dp(10))
    }

    private fun option(label: String, selected: Boolean, onClick: () -> Unit) =
        Button(this).apply {
            this.text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(if (selected) Color.WHITE else palette.text)
            background = buttonBg(
                if (selected) palette.accent else palette.button,
                if (selected) null else palette.border,
            )
            setOnClickListener { onClick() }
        }

    private fun actionButton(label: String, onClick: () -> Unit) =
        Button(this).apply {
            this.text = label
            textSize = 14f
            isAllCaps = false
            setTextColor(palette.text)
            background = buttonBg(palette.button, palette.border)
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
