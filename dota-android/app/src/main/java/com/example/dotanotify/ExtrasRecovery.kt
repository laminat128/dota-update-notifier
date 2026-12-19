package com.example.dotanotify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Calendar

object ExtrasRecovery {
    private const val ENABLED = "extras_recovery_enabled"
    private const val LAST_CHECK = "extras_recovery_last_check"
    private const val REPORTED_OUTAGE = "extras_recovery_reported_outage"
    private const val PENDING = "extras_recovery_pending"
    private const val CHANNEL = "dota_coordinator_recovery"
    private const val NOTIFICATION_ID = 1720
    private const val MIN_INTERVAL = 15 * 60_000L

    private fun prefs(context: Context) = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(ENABLED, false)

    @Synchronized
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(ENABLED, enabled)
            .remove(LAST_CHECK).remove(REPORTED_OUTAGE).remove(PENDING).apply()
    }

    /** Call on the background checker thread; opens no network connection unless explicitly enabled. */
    @Synchronized
    fun check(context: Context) {
        val prefs = prefs(context)
        if (!prefs.getBoolean(ENABLED, false)) return
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(LAST_CHECK, 0) in 0 until MIN_INTERVAL) return
        prefs.edit().putLong(LAST_CHECK, now).apply()
        val probe = ExtrasSources.coordinator()
        if (probe == ExtrasSources.Probe.UNKNOWN) return
        if (probe == ExtrasSources.Probe.REPORTED_ERROR) {
            prefs.edit().putBoolean(REPORTED_OUTAGE, true).remove(PENDING).apply()
            return
        }
        val recovery = prefs.getBoolean(REPORTED_OUTAGE, false) || prefs.getBoolean(PENDING, false)
        if (!recovery) return
        prefs.edit().remove(REPORTED_OUTAGE).putBoolean(PENDING, true).apply()
        val calendar = Calendar.getInstance()
        val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        val quietStart = prefs.getInt("quiet_start_minutes", -1)
        val quietEnd = prefs.getInt("quiet_end_minutes", -1)
        if (isQuiet(quietStart, quietEnd, minute)) return
        if (notifyRecovery(context)) prefs.edit().remove(PENDING).apply()
    }

    internal fun isQuiet(start: Int, end: Int, minute: Int): Boolean =
        start in 0..1439 && end in 0..1439 && start != end &&
            if (start < end) minute in start until end else minute >= start || minute < end

    @Suppress("DEPRECATION")
    private fun notifyRecovery(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        if (!manager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val channelName = extrasText(context, "Координатор Dota 2", "Dota 2 coordinator", "Координатор Dota 2")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, channelName, NotificationManager.IMPORTANCE_DEFAULT))
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) return false
        }
        val intent = Intent(context, ExtrasActivity::class.java)
            .putExtra(ExtrasActivity.EXTRA_SECTION, ExtrasActivity.SECTION_SERVERS)
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL)
        } else Notification.Builder(context)
        val title = extrasText(context, "API координатора снова отвечает",
            "The coordinator API is responding again", "API координатора знову відповідає")
        val detail = extrasText(context, "Доступность матчмейкинга не проверялась.",
            "Matchmaking availability was not verified.", "Доступність матчмейкінгу не перевірялася.")
        return runCatching {
            manager.notify(NOTIFICATION_ID, builder.setSmallIcon(R.drawable.ic_stat_pudge)
                .setContentTitle(title).setContentText(detail).setContentIntent(open)
                .setAutoCancel(true).build())
        }.isSuccess
    }
}
