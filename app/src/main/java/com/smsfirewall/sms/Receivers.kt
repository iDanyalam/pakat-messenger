package com.smsfirewall.sms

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

/** MMS در نسخه‌ی ۱ پشتیبانی نمی‌شود؛ این گیرنده فقط برای واجد شرایط بودن نقش پیش‌فرض SMS لازم است. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // عمداً خالی (v1)
    }
}

/** پاسخ سریع هنگام تماس ردشده؛ برای واجد شرایط بودن نقش پیش‌فرض SMS لازم است. */
class RespondViaMessageService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}
