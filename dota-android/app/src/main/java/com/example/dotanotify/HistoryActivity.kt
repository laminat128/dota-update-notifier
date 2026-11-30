package com.example.dotanotify

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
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
            background = rounded(palette.field, palette.border)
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
            background = rounded(palette.field, palette.border)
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
        val records = DotaChecker.history(this)
        if (records.isEmpty()) {
            list.addView(TextView(this).apply {
                text = L10n.t(this@HistoryActivity, "history_empty")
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

    private fun isClientUpdate(title: String): Boolean =
        Regex("(Обновл[её]н клиент|client updated|оновлено)", RegexOption.IGNORE_CASE).containsMatchIn(title)

    private fun rounded(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(2), stroke)
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
