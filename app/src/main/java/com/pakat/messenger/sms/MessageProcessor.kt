package com.pakat.messenger.sms

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Telephony
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.FOLDER_QUARANTINE
import com.pakat.messenger.data.FOLDER_SPAM
import com.pakat.messenger.data.FOLDER_TRASH
import com.pakat.messenger.data.Graph
import com.pakat.messenger.data.LogEntry
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.engine.Decision
import com.pakat.messenger.engine.Disposition
import com.pakat.messenger.engine.SmsMessage

object MessageProcessor {
    suspend fun process(ctx: Context, sender: String, body: String, sentAt: Long, subId: Int = -1) {
        Graph.init(ctx)
        val repo = Graph.repo
        repo.seedIfNeeded(ctx)
        val now = System.currentTimeMillis()
        val ruleSet = repo.loadRuleSet()
        val msg = SmsMessage(sender, body, now, isSavedContact(ctx, sender))
        val d = try {
            Graph.engine.evaluate(msg, ruleSet)
        } catch (e: Exception) {
            null // خطای غیرمنتظره: پیامک هرگز نباید گم شود
        }
        if (d == null) {
            deliver(ctx, sender, body, now, sentAt, read = false, subId = subId)
            Notifier.showSms(ctx, sender, body, silent = false)
            repo.db.logs().insert(
                LogEntry(timestamp = now, sender = sender, disposition = Disposition.ALLOW.name, category = null, rules = "", note = "خطای موتور فیلتر؛ پیام بدون فیلتر تحویل شد"),
            )
            RefreshBus.ping()
            return
        }

        when (d.disposition) {
            Disposition.ALLOW -> {
                deliver(ctx, sender, body, now, sentAt, d.markRead, subId)
                if (!d.suppressNotification && !d.markRead) Notifier.showSms(ctx, sender, body, silent = d.mute)
            }
            Disposition.SPAM -> store(d, sender, body, now, FOLDER_SPAM)
            Disposition.QUARANTINE -> store(d, sender, body, now, FOLDER_QUARANTINE)
            Disposition.DELETE -> if (!d.permanentDelete) store(d, sender, body, now, FOLDER_TRASH)
        }
        d.customNotification?.let { Notifier.showCustom(ctx, it.first, it.second) }

        repo.db.logs().insert(
            LogEntry(
                timestamp = now, sender = sender, disposition = d.disposition.name, category = d.category,
                rules = d.firedRuleNames.joinToString("، "), note = d.logNotes.joinToString("؛ "),
            ),
        )
        // به‌روزرسانی فوری فهرست پیام‌ها/قرنطینه در رابط کاربری.
        RefreshBus.ping()
    }

    /**
     * ذخیره در صندوق ورودی؛ با یک تلاش دوباره. اگر باز هم نشد، پیام در قرنطینه نگه داشته می‌شود تا گم نشود.
     */
    private suspend fun deliver(ctx: Context, sender: String, body: String, now: Long, sentAt: Long, read: Boolean, subId: Int) {
        if (insertIntoInbox(ctx, sender, body, now, sentAt, read, subId)) return
        kotlinx.coroutines.delay(400)
        if (insertIntoInbox(ctx, sender, body, now, sentAt, read, subId)) return
        Graph.repo.db.blocked().insert(
            BlockedMessage(
                sender = sender, body = body, timestamp = now, folder = FOLDER_QUARANTINE,
                category = null, ruleName = null, explanation = "ذخیره در صندوق پیام گوشی ممکن نشد؛ از «بازیابی» استفاده کنید.",
            ),
        )
    }

    private suspend fun store(d: Decision, sender: String, body: String, now: Long, folder: String) {
        Graph.repo.db.blocked().insert(
            BlockedMessage(
                sender = sender, body = body, timestamp = now, folder = folder,
                category = d.category, ruleName = d.deciderRuleName, explanation = d.explain(),
            ),
        )
    }

    fun insertIntoInbox(ctx: Context, sender: String, body: String, receivedAt: Long, sentAt: Long, read: Boolean, subId: Int = -1): Boolean = try {
        val v = ContentValues().apply {
            put(Telephony.Sms.ADDRESS, sender)
            put(Telephony.Sms.BODY, body)
            put(Telephony.Sms.DATE, receivedAt)
            put(Telephony.Sms.DATE_SENT, sentAt)
            put(Telephony.Sms.READ, if (read) 1 else 0)
            put(Telephony.Sms.SEEN, if (read) 1 else 0)
            if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
        }
        ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, v) != null
    } catch (e: Exception) {
        false
    }

    fun isSavedContact(ctx: Context, sender: String): Boolean {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return false
        if (sender.none { it.isDigit() }) return false
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(sender))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup._ID), null, null, null)?.use { it.count > 0 } ?: false
        } catch (e: Exception) {
            false
        }
    }
}
