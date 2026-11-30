package com.example.dotanotify

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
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
                background = rounded(palette.field, palette.border)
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
        val languages = listOf(
            "ru" to "lang_ru",
            "en" to "lang_en",
            "uk" to "lang_uk",
        )
        languages.forEach { (code, key) ->
            content.addView(option(L10n.t(this, key), L10n.language(this) == code) {
                L10n.setLanguage(this, code)
                changed()
            })
            content.addView(space(12))
        }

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

        setContentView(ScrollView(this).apply {
            setBackgroundColor(palette.bg)
            addView(content, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        })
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
            background = rounded(
                if (selected) palette.accent else palette.button,
                if (selected) null else palette.border,
            )
            setOnClickListener { onClick() }
        }

    private fun rounded(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(2), stroke)
        }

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
