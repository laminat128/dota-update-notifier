package com.example.dotanotify.legacy

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.util.Log

object DotaScheduler {
    fun schedule(context: Context) {
        val job = JobInfo.Builder(Config.JOB_ID, ComponentName(context, DotaJobService::class.java))
            .setPeriodic(15 * 60 * 1000L)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build()
        try {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
            scheduler.cancel(Config.JOB_ID)
            scheduler.schedule(job)
        } catch (e: Exception) {
            Log.w("DotaNotify", "Не удалось запланировать проверку", e)
        }
    }
}
