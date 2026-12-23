package com.pakat.messenger.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsMessage
import com.pakat.messenger.data.RefreshBus

/**
 * گزارش‌های ارسال/تحویل پیامک:
 * - ارسال موفق ← نوع پیام «ارسال‌شده» (یک تیک خاکستری)
 * - ارسال ناموفق ← «ناموفق» (علامت قرمز)
 * - گزارش تحویل اپراتور ← STATUS_COMPLETE (دو تیک آبی)
 */
class SmsStatusReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_SENT = "com.pakat.messenger.action.SMS_SENT"
        const val ACTION_DELIVERED = "com.pakat.messenger.action.SMS_DELIVERED"
        private const val EXTRA_URI = "uri"
        private const val EXTRA_PART = "part"
        private const val EXTRA_PARTS = "parts"

        fun intent(ctx: Context, action: String, uri: Uri, part: Int, parts: Int): PendingIntent {
            val id = (uri.lastPathSegment?.toLongOrNull() ?: 0L)
            val i = Intent(ctx, SmsStatusReceiver::class.java).setAction(action)
                .setData(uri.buildUpon().appendQueryParameter("p", part.toString()).appendQueryParameter("a", action).build())
                .putExtra(EXTRA_URI, uri.toString()).putExtra(EXTRA_PART, part).putExtra(EXTRA_PARTS, parts)
            val code = ((id * 31 + part) * 2 + if (action == ACTION_SENT) 0 else 1).toInt()
            // MUTABLE لازم است تا سیستم pdu گزارش تحویل را به Intent اضافه کند
            return PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val uri = intent.getStringExtra(EXTRA_URI)?.let(Uri::parse) ?: return
        val part = intent.getIntExtra(EXTRA_PART, 0)
        val parts = intent.getIntExtra(EXTRA_PARTS, 1)
        val v = ContentValues()
        when (intent.action) {
            ACTION_SENT -> {
                if (resultCode == Activity.RESULT_OK) {
                    // فقط بعد از آخرین بخش پیام چندبخشی، «ارسال‌شده» شود
                    if (part < parts - 1) return
                    v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_SENT)
                } else {
                    v.put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_FAILED)
                    v.put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_FAILED)
                }
            }
            ACTION_DELIVERED -> {
                val status = try {
                    val pdu = intent.getByteArrayExtra("pdu")
                    val format = intent.getStringExtra("format")
                    if (pdu != null) SmsMessage.createFromPdu(pdu, format).status else 0
                } catch (e: Exception) {
                    0
                }
                // ۰ = تحویل شد؛ ۳۲ تا ۶۳ = هنوز در انتظار؛ ۶۴ به بالا = ناموفق
                v.put(
                    Telephony.Sms.STATUS,
                    when {
                        status >= Telephony.Sms.STATUS_FAILED -> Telephony.Sms.STATUS_FAILED
                        status >= Telephony.Sms.STATUS_PENDING -> Telephony.Sms.STATUS_PENDING
                        else -> Telephony.Sms.STATUS_COMPLETE
                    },
                )
            }
            else -> return
        }
        try {
            context.contentResolver.update(uri, v, null, null)
        } catch (e: Exception) {
        }
        RefreshBus.ping()
    }
}
