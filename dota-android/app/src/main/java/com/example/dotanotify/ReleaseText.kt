package com.example.dotanotify

import android.content.Context
import java.util.Locale

internal fun rText(context: Context, ru: String, en: String, uk: String): String =
    when (L10n.language(context)) {
        "en" -> en
        "uk" -> uk
        else -> ru
    }

internal fun clockLabel(minutes: Int): String =
    String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
