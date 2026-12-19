package com.example.dotanotify

import android.app.Service
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executors

/**
 * Постоянная фоновая служба. В отличие от WorkManager и будильника, она
 * отображается в системном списке активных приложений и гораздо реже
 * выгружается производителями телефонов (Xiaomi, Samsung, Huawei).
 *
 * Служба сама проверяет обновления через выбранный интервал, пока процесс жив, а
 * будильник и WorkManager дополнительно страхуют её после глубокого сна.
 */
class BackgroundCheckService : Service() {
    private val executor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val intervalChanges = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "check_interval_minutes") handler.post {
            handler.removeCallbacks(tick)
            handler.postDelayed(tick, DotaScheduler.intervalMs(this))
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            executor.execute {
                try {
                    DotaChecker.check(this@BackgroundCheckService, DotaScheduler.backgroundMinGapMs(this@BackgroundCheckService), background = true)
                    runCatching { DotaStatusWidget.refresh(this@BackgroundCheckService) }
                    runCatching { ExtrasRecovery.check(this@BackgroundCheckService) }
                } catch (e: Exception) {
                    Log.w("DotaNotify", "Фоновая проверка службы не удалась", e)
                }
            }
            handler.postDelayed(this, DotaScheduler.intervalMs(this@BackgroundCheckService))
        }
    }

    override fun onCreate() {
        super.onCreate()
        Notifications.ensureBackgroundChannel(this)
        startForeground(Config.BACKGROUND_NOTIFICATION_ID, Notifications.background(this))
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(intervalChanges)
        // Первую проверку делает MainActivity, здесь начинаем со следующего цикла.
        handler.postDelayed(tick, DotaScheduler.intervalMs(this))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DotaScheduler.schedule(this)
        return START_STICKY
    }

    override fun onDestroy() {
        getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(intervalChanges)
        handler.removeCallbacks(tick)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
