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
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.concurrent.TimeUnit

class ExtrasReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    @Suppress("DEPRECATION")
    override fun doWork(): Result {
        val deadline = inputData.getLong(KEY_DEADLINE, 0)
        val now = System.currentTimeMillis()
        if (deadline <= now) return Result.success()
        val name = inputData.getString(KEY_NAME)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val eventId = inputData.getString(KEY_EVENT_ID) ?: return Result.failure()
        val context = applicationContext
        if (!canNotify(context) || quietAt(context, now)) return Result.success()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return Result.failure()
        val channelTitle = extrasText(context, "Напоминания об ивентах", "Event reminders", "Нагадування про події")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, channelTitle, NotificationManager.IMPORTANCE_DEFAULT))
        }
        val intent = Intent(context, ExtrasActivity::class.java).putExtra(ExtrasActivity.EXTRA_SECTION, ExtrasActivity.SECTION_CALENDAR)
        val id = "dota-event-reminder:$eventId".hashCode()
        val open = PendingIntent.getActivity(context, id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val detail = extrasText(context, "Событие скоро завершится", "This event is ending soon", "Подія незабаром завершиться")
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, CHANNEL_ID)
        } else Notification.Builder(context)
        return runCatching {
            manager.notify(id, builder.setSmallIcon(R.drawable.ic_stat_pudge)
                .setContentTitle(name).setContentText(detail).setContentIntent(open)
                .setAutoCancel(true).build())
            Result.success()
        }.getOrElse { Result.failure() }
    }

    companion object {
        private const val CHANNEL_ID = "dota_calendar_reminders"
        private const val KEY_EVENT_ID = "event_id"
        private const val KEY_NAME = "event_name"
        private const val KEY_DEADLINE = "event_deadline"

        internal fun canNotify(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return false
            if (!manager.areNotificationsEnabled()) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE
            ) return false
            return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        }

        internal fun quietAt(context: Context, millis: Long): Boolean {
            val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            val calendar = Calendar.getInstance().apply { timeInMillis = millis }
            val minute = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
            return ExtrasRecovery.isQuiet(prefs.getInt("quiet_start_minutes", -1),
                prefs.getInt("quiet_end_minutes", -1), minute)
        }

        internal fun schedule(context: Context, event: ExtrasSources.Event, offsetMillis: Long): Boolean {
            val delay = event.endMillis - offsetMillis - System.currentTimeMillis()
            if (delay < 60_000 || quietAt(context, event.endMillis - offsetMillis) || !canNotify(context)) return false
            val id = event.url.substringAfterLast('/')
            val data = Data.Builder().putString(KEY_EVENT_ID, id).putString(KEY_NAME, event.name)
                .putLong(KEY_DEADLINE, event.endMillis).build()
            val request = OneTimeWorkRequest.Builder(ExtrasReminderWorker::class.java)
                .setInputData(data).setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(workName(event), ExistingWorkPolicy.REPLACE, request)
            return true
        }

        internal fun cancel(context: Context, event: ExtrasSources.Event) {
            WorkManager.getInstance(context).cancelUniqueWork(workName(event))
        }

        private fun workName(event: ExtrasSources.Event): String = "dota_event_reminder_" + event.url.substringAfterLast('/')
    }
}
