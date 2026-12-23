package com.smsfirewall.sms

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import com.smsfirewall.MainActivity
import com.smsfirewall.R
import com.smsfirewall.data.RefreshBus
import com.smsfirewall.engine.TextNorm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * اعلان‌ها:
 * - هر گفتگو یک اعلان ثابت دارد (پیام‌های جدید همان فرستنده روی همان اعلان جمع می‌شوند، نه اعلان جدا برای هر پیام)
 * - اعلان‌ها زیر یک گروه جمع می‌شوند
 * - با خواندن گفتگو (در برنامه یا از دکمه‌ی «خواندم») اعلان پاک می‌شود
 */
object Notifier {
    private const val CH_NORMAL = "sms_normal"
    private const val CH_SILENT = "sms_silent"
    private const val GROUP = "com.pakat.messenger.SMS"
    private const val SUMMARY_ID = 1
    private const val ACTION_MARK_READ = "com.smsfirewall.action.MARK_READ"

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

    private fun idFor(key: String): Int = (key.hashCode() and 0x7FFFFFFF).let { if (it == SUMMARY_ID) 2 else it }

    private fun canPost(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openIntent(ctx: Context, threadKey: String?, requestCode: Int): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (threadKey != null) putExtra(EXTRA_THREAD_KEY, threadKey)
        }
        return PendingIntent.getActivity(ctx, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** اعلان گفتگو: همه‌ی پیام‌های خوانده‌نشده‌ی این فرستنده در یک اعلان. */
    @SuppressLint("MissingPermission")
    fun showSms(ctx: Context, sender: String, body: String, silent: Boolean) {
        if (!canPost(ctx)) return
        val key = TextNorm.normalizeSender(sender)
        val name = ContactBook.load(ctx)[key]?.takeIf { it.isNotBlank() } ?: sender
        val person = Person.Builder().setName(name).setKey(key).build()
        val me = Person.Builder().setName("من").build()

        val unread = try { SmsStore.unreadOf(ctx, key).reversed() } catch (e: Exception) { emptyList() }
        val style = NotificationCompat.MessagingStyle(me)
        if (unread.isEmpty()) style.addMessage(body, System.currentTimeMillis(), person)
        else unread.forEach { style.addMessage(it.body, it.date, person) }

        val id = idFor(key)
        val markRead = PendingIntent.getBroadcast(
            ctx, id,
            Intent(ctx, NotificationActionReceiver::class.java).setAction(ACTION_MARK_READ).putExtra(EXTRA_THREAD_KEY, key),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val count = maxOf(unread.size, 1)
        val n = NotificationCompat.Builder(ctx, if (silent) CH_SILENT else CH_NORMAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(name)
            .setContentText(body)
            .setStyle(style)
            .setNumber(count)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(openIntent(ctx, key, id))
            .addAction(0, "خواندم", markRead)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(GROUP)
            .build()
        val nm = NotificationManagerCompat.from(ctx)
        nm.notify(id, n)
        postSummary(ctx)
    }

    /** خلاصه‌ی گروه (وقتی چند گفتگو اعلان دارند). */
    @SuppressLint("MissingPermission")
    private fun postSummary(ctx: Context) {
        val active = activeSmsCount(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        if (active < 2) { nm.cancel(SUMMARY_ID); return }
        val summary = NotificationCompat.Builder(ctx, CH_SILENT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("$active گفتگوی خوانده‌نشده")
            .setStyle(NotificationCompat.InboxStyle().setSummaryText("$active گفتگو"))
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, null, SUMMARY_ID))
            .build()
        nm.notify(SUMMARY_ID, summary)
    }

    private fun activeSmsCount(ctx: Context): Int = try {
        ctx.getSystemService(NotificationManager::class.java).activeNotifications
            .count { it.notification.group == GROUP && it.id != SUMMARY_ID }
    } catch (e: Exception) {
        0
    }

    /** پاک کردن اعلان یک گفتگو. */
    fun cancel(ctx: Context, key: String) {
        val nm = NotificationManagerCompat.from(ctx)
        nm.cancel(idFor(key))
        if (activeSmsCount(ctx) < 2) nm.cancel(SUMMARY_ID)
    }

    /** پاک کردن همه‌ی اعلان‌های پیامک. */
    fun cancelAllSms(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.activeNotifications.filter { it.notification.group == GROUP }.forEach { nm.cancel(it.id) }
        } catch (e: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    fun showCustom(ctx: Context, title: String, text: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_NORMAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(openIntent(ctx, null, 0))
            .build()
        NotificationManagerCompat.from(ctx).notify(("custom:$title").hashCode() and 0x7FFFFFFF, n)
    }

    internal fun handleAction(ctx: Context, intent: Intent) {
        if (intent.action != ACTION_MARK_READ) return
        val key = intent.getStringExtra(EXTRA_THREAD_KEY) ?: return
        SmsStore.markRead(ctx, key)
        RefreshBus.ping()
    }
}

/** دکمه‌ی «خواندم» روی اعلان. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Notifier.handleAction(context.applicationContext, intent)
            } finally {
                pending.finish()
            }
        }
    }
}
