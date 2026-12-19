package com.example.dotanotify

import android.content.Context

data class Palette(
    val bg: Int,
    val surface: Int,
    val text: Int,
    val muted: Int,
    val accent: Int,
    val accentText: Int,
    val button: Int,
    val field: Int,
    val border: Int,
    val ok: Int,
    val gold: Int,
)

object Theme {
    fun isLight(context: Context): Boolean {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(Config.KEY_THEME, "dark") == "light"
    }

    fun setLight(context: Context, value: Boolean) {
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(Config.KEY_THEME, if (value) "light" else "dark").apply()
    }

    fun current(context: Context): Palette = if (isLight(context)) LIGHT else DARK

    private val DARK = Palette(
        bg = 0xFF141C24.toInt(),
        surface = 0xFF202B35.toInt(),
        text = 0xFFF2F1EE.toInt(),
        muted = 0xFFAAB6C2.toInt(),
        accent = 0xFFEABC76.toInt(),
        accentText = 0xFFEABC76.toInt(),
        button = 0xFF283440.toInt(),
        field = 0xFF1B2631.toInt(),
        border = 0xFF34404B.toInt(),
        ok = 0xFF9AD4AB.toInt(),
        gold = 0xFFF0CB93.toInt(),
    )

    private val LIGHT = Palette(
        bg = 0xFFF5F3F0.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        text = 0xFF1B1B1C.toInt(),
        muted = 0xFF525861.toInt(),
        accent = 0xFF754B14.toInt(),
        accentText = 0xFF754B14.toInt(),
        button = 0xFFEFECE7.toInt(),
        field = 0xFFFFFFFF.toInt(),
        border = 0xFFD8D1C9.toInt(),
        ok = 0xFF226947.toInt(),
        gold = 0xFF80591C.toInt(),
    )
}
