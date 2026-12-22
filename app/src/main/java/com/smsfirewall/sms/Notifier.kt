package com.smsfirewall.sms

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.smsfirewall.MainActivity
import com.smsfirewall.R
import com.smsfirewall.engine.TextNorm

object Notifier {
    private const val CH_NORMAL = "sms_normal"
    private const val CH_SILENT = "sms_silent"

    /** کلید گفتگویی که با لمس اعلان باید مستقیم باز شود (در Intent قرار می‌گیرد). */
    const val EXTRA_THREAD_KEY = "com.smsfirewall.extra.THREAD_KEY"

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_NORMAL, "پیام‌های جدید", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SILENT, "پیام‌های بی‌صدا", NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
        })
    }

    fun showSms(ctx: Context, sender: String, body: String, silent: Boolean) =
        post(ctx, sender, body, silent, TextNorm.normalizeSender(sender))

    fun showCustom(ctx: Context, title: String, text: String) = post(ctx, title, text, false, null)

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, title: String, text: String, silent: Boolean, threadKey: String?) {
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (threadKey != null) putExtra(EXTRA_THREAD_KEY, threadKey)
        }
        // requestCode جدا برای هر گفتگو تا PendingIntentها extra یکدیگر را بازنویسی نکنند.
        val requestCode = threadKey?.hashCode() ?: 0
        val open = PendingIntent.getActivity(
            ctx, requestCode, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, if (silent) CH_SILENT else CH_NORMAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        NotificationManagerCompat.from(ctx).notify((System.nanoTime() and 0x7FFFFFFF).toInt(), n)
    }
}
