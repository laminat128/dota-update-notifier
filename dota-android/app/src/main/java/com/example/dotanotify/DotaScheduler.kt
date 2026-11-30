package com.example.dotanotify

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log

object DotaScheduler {
    fun schedule(context: Context) {
        scheduler(context)?.cancel(Config.JOB_ID)
        scheduleNext(context)
        scheduleAlarm(context)
    }

    /** JobScheduler не гарантирует периоды короче 15 минут, поэтому используем
     *  одноразовый job с задержкой 5 минут и перепланируем его после каждой проверки. */
    fun scheduleNext(context: Context) {
        val job = JobInfo.Builder(Config.JOB_ID, ComponentName(context, DotaJobService::class.java))
            .setMinimumLatency(Config.CHECK_INTERVAL_MS)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        try {
            val result = scheduler(context)?.schedule(job)
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w("DotaNotify", "Не удалось запланировать проверку: $result")
            }
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запланировать проверку", e)
        }
    }

    /** Резервный будильник: JobScheduler в Doze может откладывать задачи на часы. */
    private fun scheduleAlarm(context: Context) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = pendingIntent(context)
        try {
            manager.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + 10_000L,
                Config.CHECK_INTERVAL_MS,
                intent,
            )
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запланировать будильник", e)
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
        }
    }

    private fun scheduler(context: Context): JobScheduler? =
        context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            Config.ALARM_ID,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0),
        )
}
