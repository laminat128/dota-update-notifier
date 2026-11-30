package com.example.dotanotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Notifications.ensureChannel(context)
        Thread {
            try {
                DotaChecker.check(context)
            } catch (e: Exception) {
                Log.w("DotaNotify", "Проверка по будильнику не удалась", e)
            } finally {
                // Планируем следующую проверку в любом случае, даже если сеть
                // была недоступна или проверка завершилась ошибкой.
                DotaScheduler.scheduleNext(context)
                DotaScheduler.scheduleAlarm(context)
                pending.finish()
            }
        }.start()
    }
}
