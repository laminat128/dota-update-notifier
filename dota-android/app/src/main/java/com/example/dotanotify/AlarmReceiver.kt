package com.example.dotanotify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Notifications.ensureChannel(context)
        // Не проверяем сеть прямо в receiver: после выхода из сна Wi-Fi может
        // подниматься несколько секунд. WorkManager дождётся сети и получит
        // достаточно времени на запрос, даже если процесс приложения умрёт.
        DotaScheduler.enqueueImmediateCheck(context)
        DotaScheduler.scheduleAlarm(context)
    }
}
