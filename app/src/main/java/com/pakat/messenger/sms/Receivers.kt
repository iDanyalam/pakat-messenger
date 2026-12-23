package com.pakat.messenger.sms

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** دریافت پیامک (فقط وقتی برنامه، پیش‌فرض SMS است). پردازش کاملاً محلی و بدون شبکه است. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return
        val sender = parts[0].displayOriginatingAddress ?: parts[0].originatingAddress ?: "unknown"
        val body = parts.joinToString("") { it.displayMessageBody ?: "" }
        val sentAt = parts[0].timestampMillis
        // سیم‌کارتی که پیام روی آن رسیده (برای پاسخ با همان سیم)
        val subId = intent.getIntExtra(android.telephony.SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1))
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MessageProcessor.process(context.applicationContext, sender, body, sentAt, subId)
            } finally {
                pending.finish()
            }
        }
    }
}

/** اعلان رسیدن MMS (WAP push) ← شروع دانلود. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val data = intent.getByteArrayExtra("data") ?: return
        val subId = intent.getIntExtra(android.telephony.SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1))
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MmsStore.onPush(context.applicationContext, data, subId)
            } finally {
                pending.finish()
            }
        }
    }
}

/** پایان دانلود MMS ← خواندن، فیلتر، ذخیره و اعلان. */
class MmsDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != MmsStore.ACTION_DOWNLOADED) return
        val code = resultCode
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                MmsStore.onDownloaded(context.applicationContext, intent, code)
            } finally {
                pending.finish()
            }
        }
    }
}

/** پاسخ سریع هنگام رد تماس («ارسال پیام» در صفحه‌ی تماس ورودی). */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT)?.trim().orEmpty()
        val to = intent?.data?.schemeSpecificPart?.substringBefore('?')?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (text.isEmpty() || to.isEmpty()) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                to.forEach { SmsStore.send(app, it, text) }
            } finally {
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }
}
