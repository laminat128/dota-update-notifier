package com.example.dotanotify

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONObject

class DotaStatusWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        update(context, manager, ids)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DotaStatusWidget::class.java))
            update(context, manager, ids)
        }

        private fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            if (ids.isEmpty()) return
            val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            val patch = runCatching {
                JSONObject(prefs.getString(Config.KEY_LATEST_PATCH, "") ?: "").optString("title")
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: extrasText(context, "Нет подтверждённого патча", "No confirmed patch", "Немає підтвердженого патча")
            val checked = prefs.getString(Config.KEY_LAST_CHECK, "")?.takeIf { it.isNotBlank() } ?: "—"
            val state = extrasText(context, "Проверка", "Checked", "Перевірка")
            val failure = !prefs.getString(Config.KEY_LAST_ERROR, "").isNullOrBlank()
            val suffix = if (failure) " · " + extrasText(context, "сбой", "failed", "збій") else ""
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            val open = PendingIntent.getActivity(context, 1701, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            for (id in ids) {
                val views = RemoteViews(context.packageName, R.layout.extras_dota_widget)
                views.setTextViewText(R.id.extras_widget_patch, patch)
                views.setTextViewText(R.id.extras_widget_status, "$state: $checked$suffix")
                views.setOnClickPendingIntent(R.id.extras_widget_root, open)
                manager.updateAppWidget(id, views)
            }
        }
    }
}
