package com.example.dotanotify

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object DotaScheduler {
    private const val PERIODIC_WORK = "dota_periodic_check"
    private const val IMMEDIATE_WORK = "dota_immediate_check"

    fun intervalMinutes(context: Context): Int = SteamCheckPreferences.intervalMinutes(
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE),
    )

    fun intervalMs(context: Context): Long = TimeUnit.MINUTES.toMillis(intervalMinutes(context).toLong())

    // The alarm is inexact and WorkManager may defer for power/network restrictions.
    fun nextCheckEta(context: Context, now: Long = System.currentTimeMillis()): Long? {
        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong(Config.KEY_LAST_CHECK_MS, 0)
        if (last <= 0 || last > now) return null
        return (last + intervalMs(context) - now).coerceAtLeast(0)
    }

    fun backgroundMinGapMs(context: Context): Long = (intervalMs(context) - 5_000L).coerceAtLeast(60_000L)

    fun schedule(context: Context) {
        // Убираем job, который могли запланировать старые версии приложения.
        (context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler)
            ?.cancel(Config.JOB_ID)
        schedulePeriodicWork(context)
        scheduleAlarm(context)
    }

    /**
     * WorkManager — основной механизм фоновых проверок. Он хранит задачу в
     * собственной базе, переживает перезагрузку телефона, обновление приложения
     * и закрытие процесса, а ограничение сети не даёт проверить обновления,
     * пока интернет ещё не поднялся после выхода из сна.
     */
    fun schedulePeriodicWork(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<DotaCheckWorker>(intervalMinutes(context).coerceAtLeast(15).toLong(), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 5, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запланировать периодическую проверку", e)
        }
    }

    /** Внеочередная проверка (после будильника, включения телефона, обновления). */
    fun enqueueImmediateCheck(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = OneTimeWorkRequestBuilder<DotaCheckWorker>()
                .setConstraints(constraints)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK,
                ExistingWorkPolicy.KEEP,
                request,
            )
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запустить фоновую проверку", e)
        }
    }

    /**
     * Одноразовый будильник с allow-while-idle. Он не требует опасного
     * разрешения SCHEDULE_EXACT_ALARM, но продолжает срабатывать даже в Doze,
     * когда телефон лежит с выключенным экраном. После каждой проверки
     * будильник перепланируется заново. Сам будильник только ставит задачу
     * WorkManager — сеть может подняться не мгновенно после пробуждения.
     */
    fun scheduleAlarm(context: Context, delayMs: Long = intervalMs(context)) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pendingIntent(context)
        val triggerAt = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(10_000L)
        try {
            manager.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                triggerAt,
                intent,
            )
        } catch (e: SecurityException) {
            // Некоторые прошивки запрещают allow-while-idle — откатываемся на обычный будильник.
            try {
                manager.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, intent)
            } catch (fallback: Exception) {
                Log.w("DotaNotify", "Не удалось запланировать будильник", fallback)
            }
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запланировать будильник", e)
        }
    }

    fun backgroundServiceEnabled(context: Context): Boolean =
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(Config.KEY_BACKGROUND_SERVICE, true)

    fun setBackgroundServiceEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(Config.KEY_BACKGROUND_SERVICE, enabled).apply()
    }

    fun startBackgroundService(context: Context) {
        if (!backgroundServiceEnabled(context)) return
        try {
            val intent = Intent(context, BackgroundCheckService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            // Android 12+ может запретить запуск службы из фона, а Android 15 —
            // из BOOT_COMPLETED. WorkManager и будильник остаются как страховка.
            Log.w("DotaNotify", "Не удалось запустить фоновую службу", e)
        }
    }

    fun stopBackgroundService(context: Context) {
        try {
            context.stopService(Intent(context, BackgroundCheckService::class.java))
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось остановить фоновую службу", e)
        }
    }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val manager = context.getSystemService(Context.POWER_SERVICE)
            as? android.os.PowerManager ?: return true
        return manager.isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("BatteryLife")
    fun requestIgnoreBatteryOptimizations(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        try {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:${context.packageName}")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось открыть настройки батареи", e)
            try {
                context.startActivity(
                    Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (fallback: Exception) {
                Log.w("DotaNotify", "Не удалось открыть список оптимизации батареи", fallback)
            }
        }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            Config.ALARM_ID,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0),
        )
}
