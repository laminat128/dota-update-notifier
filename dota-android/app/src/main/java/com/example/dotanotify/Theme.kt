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
        bg = 0xFF161616.toInt(),
        surface = 0xFF1A222B.toInt(),
        text = 0xFFF3F4F7.toInt(),
        muted = 0xFF8B8B8B.toInt(),
        accent = 0xFF50427F.toInt(),
        accentText = 0xFF9C8AD1.toInt(),
        button = 0xFF22262D.toInt(),
        field = 0xFF11161D.toInt(),
        border = 0xFF39424D.toInt(),
        ok = 0xFF4CAF50.toInt(),
        gold = 0xFFFFD700.toInt(),
    )

    private val LIGHT = Palette(
        bg = 0xFFF5F6F8.toInt(),
        surface = 0xFFFFFFFF.toInt(),
        text = 0xFF161616.toInt(),
        muted = 0xFF6B7280.toInt(),
        accent = 0xFF50427F.toInt(),
        accentText = 0xFF50427F.toInt(),
        button = 0xFFECEEF2.toInt(),
        field = 0xFFFFFFFF.toInt(),
        border = 0xFFD5D9E0.toInt(),
        ok = 0xFF2E7D32.toInt(),
        gold = 0xFFB8860B.toInt(),
    )
}
