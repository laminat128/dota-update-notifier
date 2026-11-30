package com.example.dotanotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Всегда восстанавливаем расписание: после включения телефона,
        // обновления приложения или смены времени.
        DotaScheduler.schedule(context)

        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" -> runCheckNow(context)
        }
    }

    /**
     * Пока телефон был выключен, проверки не выполнялись. Сразу после
     * включения делаем внеочередную проверку, чтобы не пропустить патч.
     */
    private fun runCheckNow(context: Context) {
        val pending = goAsync()
        Notifications.ensureChannel(context)
        Thread {
            try {
                DotaChecker.check(context)
            } catch (e: Exception) {
                Log.w("DotaNotify", "Проверка после включения не удалась", e)
            } finally {
                DotaScheduler.scheduleNext(context)
                DotaScheduler.scheduleAlarm(context)
                pending.finish()
            }
        }.start()
    }
}
