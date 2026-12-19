package com.example.dotanotify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import org.json.JSONObject

object Notifications {
    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                Config.CHANNEL_ID,
                L10n.t(context, "channel_name"),
                NotificationManager.IMPORTANCE_HIGH,
            )
            channel.description = L10n.t(context, "channel_description")
            channel.enableVibration(true)
            manager.createNotificationChannel(channel)
        }
    }

    fun ensureBackgroundChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                Config.BACKGROUND_CHANNEL_ID,
                L10n.t(context, "background_channel_name"),
                NotificationManager.IMPORTANCE_LOW,
            )
            channel.description = L10n.t(context, "background_channel_description")
            channel.setShowBadge(false)
            channel.enableVibration(false)
            channel.setSound(null, null)
            manager.createNotificationChannel(channel)
        }
    }

    fun background(context: Context): Notification {
        ensureBackgroundChannel(context)
        val open = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(context, 0, open, flags)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, Config.BACKGROUND_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.drawable.ic_stat_pudge)
            .setContentTitle(L10n.t(context, "background_notification_title"))
            .setContentText(L10n.t(context, "background_notification_text"))
            .setContentIntent(pending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_SERVICE)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            builder.setPriority(Notification.PRIORITY_LOW)
        }
        return builder.build()
    }

    fun show(context: Context, event: JSONObject) {
        val title = event.optString("title", L10n.t(context, "updates"))
        val text = event.optString("text", "")
        val url = event.optString("url", Config.PATCHES_URL).ifBlank { Config.PATCHES_URL }
        publish(context, title.ifBlank { L10n.t(context, "updates") }, text, url, event.optString("id"), event.optString("type") == "patch")
    }

    fun test(context: Context) {
        publish(
            context,
            L10n.t(context, "test_title"),
            L10n.t(context, "test_text"),
            Config.PATCHES_URL,
            "test-${System.currentTimeMillis()}",
            true,
        )
    }

    private fun publish(context: Context, title: String, text: String, url: String, tag: String, patch: Boolean) {
        ensureChannel(context)
        val customSound = if (patch) context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            .getString("patch_sound_uri", null)?.let(Uri::parse) else null
        val channelId = if (customSound != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val id = "${Config.CHANNEL_ID}_patch_${customSound.toString().hashCode()}"
            val channel = NotificationChannel(id, rText(context, "Патчи Dota 2", "Dota 2 patches", "Патчі Dota 2"),
                NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(customSound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
                enableVibration(true)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            runCatching { manager.createNotificationChannel(channel) }.fold({ id }, { Config.CHANNEL_ID })
        } else Config.CHANNEL_ID
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        val pending = PendingIntent.getActivity(context, tag.hashCode(), open, flags)
        val photo = BitmapFactory.decodeResource(context.resources, R.drawable.notification_photo)

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }
        builder
            .setSmallIcon(R.drawable.ic_stat_pudge)
            .setLargeIcon(photo)
            .setContentTitle(title)
            .setContentText(text.ifBlank { L10n.t(context, "open_details") })
            .setStyle(
                Notification.BigPictureStyle()
                    .bigPicture(photo)
                    .setBigContentTitle(title)
                    .setSummaryText(text.ifBlank { L10n.t(context, "open_details") }),
            )
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            @Suppress("DEPRECATION")
            builder.setPriority(Notification.PRIORITY_HIGH)
            if (customSound != null) builder.setSound(customSound)
        }

        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(tag.hashCode(), builder.build())
    }
}
