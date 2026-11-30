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
                DotaChecker.check(this)
            } catch (e: Exception) {
                // Фоновая проверка не должна ронять приложение.
            } finally {
                DotaScheduler.scheduleNext(this@DotaJobService)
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
