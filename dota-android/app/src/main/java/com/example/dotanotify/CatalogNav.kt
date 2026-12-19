package com.example.dotanotify

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout

internal object CatalogNav {
    fun attach(root: LinearLayout, activity: Activity, current: String, palette: Palette): View {
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + 0.5f).toInt()
        fun t(ru: String, en: String, uk: String) = rText(activity, ru, en, uk)
        val light = Theme.isLight(activity)
        val copper = if (light) 0xFFA13F29.toInt() else 0xFFF48766.toInt()
        val selectedBg = if (light) 0xFFF6DDD2.toInt() else 0xFF412D2A.toInt()
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.bg)
            addView(View(activity).apply { setBackgroundColor(palette.border) },
                LinearLayout.LayoutParams(-1, dp(1)))
        }
        val slots = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        fun tab(id: String, label: String, intent: () -> Intent) {
            val active = current == id
            slots.addView(Button(activity).apply {
                text = label
                isAllCaps = false
                isSelected = active
                textSize = 11.5f
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setTextColor(if (active) copper else palette.muted)
                if (active) setTypeface(typeface, Typeface.BOLD)
                background = RippleDrawable(
                    ColorStateList.valueOf(0x24F48766),
                    ButtonFx.plain(activity, if (active) selectedBg else Color.TRANSPARENT, null, dp(9).toFloat()),
                    ButtonFx.plain(activity, Color.WHITE, null, dp(9).toFloat()),
                )
                setOnClickListener {
                    if (!active) {
                        val target = intent()
                        if (id == "home") target.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        activity.startActivity(target)
                        activity.finish()
                    }
                }
            }, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                marginStart = dp(2)
                marginEnd = dp(2)
            })
        }
        tab("home", t("Главная", "Home", "Головна")) { Intent(activity, MainActivity::class.java) }
        tab("history", t("История", "History", "Історія")) { Intent(activity, HistoryActivity::class.java) }
        tab("patches", t("Патчи", "Patches", "Патчі")) { PatchNotesActivity.intent(activity) }
        tab("heroes", t("Герои", "Heroes", "Герої")) { HeroCatalogActivity.intent(activity) }
        tab("items", t("Предметы", "Items", "Предмети")) { Intent(activity, ItemCatalogActivity::class.java) }
        bar.addView(slots)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        return bar
    }
}
