package com.example.dotanotify

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.Log

object DotaScheduler {
    fun schedule(context: Context) {
        scheduler(context)?.cancel(Config.JOB_ID)
        scheduleNext(context)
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

    private fun scheduler(context: Context): JobScheduler? =
        context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
}
