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
    fun attach(root: LinearLayout, activity: Activity, current: String, palette: Palette, onCurrent: (() -> Unit)? = null): View {
        fun dp(n: Int) = (n * activity.resources.displayMetrics.density + 0.5f).toInt()
        fun t(ru: String, en: String, uk: String) = rText(activity, ru, en, uk)
        val light = Theme.isLight(activity)
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        val slots = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = ButtonFx.plain(activity, palette.surface, palette.border, dp(16).toFloat())
        }
        fun tab(id: String, icon: Int, label: String, intent: () -> Intent) {
            val active = current == id
            val ink = if (active) palette.accentText else palette.muted
            slots.addView(Button(activity).apply {
                text = label
                isAllCaps = false
                isSelected = active
                textSize = 11f
                maxLines = 2
                gravity = Gravity.CENTER
                setPadding(dp(1), dp(6), dp(1), dp(4))
                minWidth = 0
                minimumWidth = 0
                minHeight = dp(52)
                minimumHeight = dp(52)
                setTextColor(ink)
                typeface = Typeface.create(if (active) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
                if (resources.configuration.fontScale <= 1.4f) {
                    val drawable = activity.getDrawable(icon)?.mutate()?.apply { setTint(ink) }
                    setCompoundDrawablesRelativeWithIntrinsicBounds(null, drawable, null, null)
                    compoundDrawablePadding = dp(2)
                }
                background = RippleDrawable(
                    ColorStateList.valueOf(if (light) 0x16000000 else 0x22FFFFFF),
                    ButtonFx.plain(activity, if (active) palette.button else Color.TRANSPARENT, null, dp(10).toFloat()),
                    ButtonFx.plain(activity, Color.WHITE, null, dp(10).toFloat()),
                )
                setOnClickListener {
                    if (active) {
                        onCurrent?.invoke()
                    } else {
                        val target = intent()
                        if (id == "home") target.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        activity.startActivity(target)
                        if (current != "home") activity.finish()
                    }
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        tab("home", R.drawable.ic_tab_home, t("Главная", "Home", "Головна")) { Intent(activity, MainActivity::class.java) }
        tab("history", R.drawable.ic_tab_history, t("История", "History", "Історія")) { Intent(activity, HistoryActivity::class.java) }
        tab("patches", R.drawable.ic_tab_patches, t("Патчи", "Patches", "Патчі")) { PatchNotesActivity.intent(activity) }
        tab("heroes", R.drawable.ic_tab_heroes, t("Герои", "Heroes", "Герої")) { HeroCatalogActivity.intent(activity) }
        tab("items", R.drawable.ic_tab_items, t("Предметы", "Items", "Предмети")) { Intent(activity, ItemCatalogActivity::class.java) }
        bar.addView(slots)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        return bar
    }
}
