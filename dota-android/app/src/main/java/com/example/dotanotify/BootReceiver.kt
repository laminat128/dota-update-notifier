package com.example.dotanotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Всегда восстанавливаем расписание: после включения телефона,
        // обновления приложения или смены времени.
        DotaScheduler.schedule(context)

        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" -> {
                // Пока телефон был выключен, проверок не было. Сразу ставим
                // внеочередную проверку, чтобы не пропустить вышедший патч.
                DotaScheduler.enqueueImmediateCheck(context)
                // Android 15+ does not allow dataSync foreground services from boot.
                // Keep scheduled work active; foreground service starts from the app UI.
                if (Build.VERSION.SDK_INT < 35) DotaScheduler.startBackgroundService(context)
            }
        }
    }
}
