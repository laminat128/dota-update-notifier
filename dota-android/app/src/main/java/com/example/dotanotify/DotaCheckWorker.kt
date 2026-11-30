package com.example.dotanotify

import android.content.Context
import android.util.Log
import androidx.work.Worker
import androidx.work.WorkerParameters

class DotaCheckWorker(appContext: Context, params: WorkerParameters) :
    Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            DotaChecker.check(applicationContext, MIN_INTERVAL_MS)
            Result.success()
        } catch (e: Exception) {
            Log.w("DotaNotify", "Фоновая проверка не удалась", e)
            Result.retry()
        }
    }

    private companion object {
        // Защита от почти одновременных проверок (будильник + WorkManager).
        const val MIN_INTERVAL_MS = 60_000L
    }
}
