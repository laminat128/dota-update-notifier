package com.example.dotanotify

import android.app.job.JobParameters
import android.app.job.JobService
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

class DotaJobService : JobService() {
    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters?): Boolean {
        executor.execute {
            try {
                DotaChecker.check(this, DotaScheduler.backgroundMinGapMs(this), background = true)
                runCatching { DotaStatusWidget.refresh(this) }
                runCatching { ExtrasRecovery.check(this) }
            } catch (e: Exception) {
                // Фоновая проверка не должна ронять приложение.
            } finally {
                // Старые версии планировали этот job через JobScheduler.
                // Поддерживаем его как резервный путь и больше не перепланируем.
                DotaScheduler.schedulePeriodicWork(this@DotaJobService)
                DotaScheduler.scheduleAlarm(this@DotaJobService)
                Handler(Looper.getMainLooper()).post { jobFinished(params, false) }
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = true

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
