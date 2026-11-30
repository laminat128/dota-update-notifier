package com.example.dotanotify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import org.json.JSONObject

object Notifications {
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                Config.CHANNEL_ID,
                "Обновления Dota 2",
                NotificationManager.IMPORTANCE_HIGH,
            )
            channel.description = "Новые патчи и обновления клиента Dota 2"
            channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
    }

    fun show(context: Context, event: JSONObject) {
        val title = event.optString("title", "Обновление Dota 2")
        val text = event.optString("text", "")
        val url = event.optString("url", Config.PATCHES_URL).ifBlank { Config.PATCHES_URL }
        publish(context, title.ifBlank { "Обновление Dota 2" }, text, url, event.optString("id"))
    }

    fun test(context: Context) {
        publish(
            context,
            "Тестовое уведомление",
            "Так будет выглядеть уведомление о новом патче Dota 2.",
            Config.PATCHES_URL,
            "test-${System.currentTimeMillis()}",
        )
    }

    private fun publish(context: Context, title: String, text: String, url: String, tag: String) {
        ensureChannel(context)
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(context, tag.hashCode(), open, flags)
        val photo = BitmapFactory.decodeResource(context.resources, R.drawable.notification_photo)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, Config.CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.drawable.ic_stat_pudge)
            .setLargeIcon(photo)
            .setContentTitle(title)
            .setContentText(text.ifBlank { "Нажмите, чтобы открыть подробности" })
            .setStyle(
                Notification.BigPictureStyle()
                    .bigPicture(photo)
                    .setBigContentTitle(title)
                    .setSummaryText(text.ifBlank { "Нажмите, чтобы открыть подробности" }),
            )
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            builder.setPriority(Notification.PRIORITY_HIGH)
        }

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(tag.hashCode(), builder.build())
    }
}
