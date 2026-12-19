package com.example.dotanotify

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters

class DotaCheckWorker(appContext: Context, params: WorkerParameters) :
    Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            DotaChecker.check(applicationContext, DotaScheduler.backgroundMinGapMs(applicationContext), background = true)
            runCatching { DotaStatusWidget.refresh(applicationContext) }
            runCatching { ExtrasRecovery.check(applicationContext) }
            Result.success()
        } catch (e: Exception) {
            Log.w("DotaNotify", "Фоновая проверка не удалась", e)
            Result.retry()
        }
    }

}
