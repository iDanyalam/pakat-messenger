package com.pakat.messenger.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.FOLDER_QUARANTINE
import com.pakat.messenger.data.FOLDER_SPAM
import com.pakat.messenger.data.FOLDER_TRASH
import com.pakat.messenger.data.Graph
import com.pakat.messenger.data.LIST_PROMO
import com.pakat.messenger.data.LogEntry
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.data.customChatGroups
import com.pakat.messenger.engine.ChatGroups
import com.pakat.messenger.engine.Disposition
import com.pakat.messenger.engine.SmsMessage
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/**
 * اسکن کامل صندوق ورودی گوشی با فیلترهای فعلی (از قدیمی‌ترین تا جدیدترین پیام).
 * پیام‌هایی که فیلترها به قرنطینه/هرزنامه/حذف می‌فرستند از صندوق ورودی برداشته
 * و در پوشه‌ی مربوط ذخیره می‌شوند (حذف دائمی در اسکن انجام نمی‌شود؛ به سطل می‌رود).
 * بقیه در صندوق می‌مانند و فقط شمارش گروه‌ها (بانک، کد ورود، تبلیغات، ...) گزارش می‌شود.
 */
object InboxScanner {
    data class Progress(val done: Int, val total: Int)

    data class Result(
        val scanned: Int,
        val quarantined: Int,
        val spam: Int,
        val trashed: Int,
        val groups: Map<String, Int>,
    )

    private const val CHUNK = 200

    suspend fun scan(ctx: Context, onProgress: (Progress) -> Unit): Result {
        require(ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED)
        val repo = Graph.repo
        repo.seedIfNeeded(ctx)
        val ruleSet = repo.loadRuleSet()
        val entries = repo.db.lists().getAll()
        val customGroups = customChatGroups(entries)
        val promoWords = entries.filter { it.listName == LIST_PROMO }.map { it.value }.ifEmpty { ChatGroups.PROMO_WORDS }
        val contacts = ContactBook.load(ctx)
        val inbox = "${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}"

        val total = try {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID), inbox, null, null)?.use { it.count } ?: 0
        } catch (e: Exception) {
            0
        }
        var done = 0
        var lastId = -1L
        var quarantined = 0
        var spam = 0
        var trashed = 0
        val groups = HashMap<String, Int>()
        onProgress(Progress(0, total))

        while (true) {
            coroutineContext.ensureActive()
            val rows = ArrayList<Row>()
            try {
                ctx.contentResolver.query(
                    Telephony.Sms.CONTENT_URI,
                    arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                    "$inbox AND ${Telephony.Sms._ID} > ?", arrayOf(lastId.toString()),
                    "${Telephony.Sms._ID} ASC LIMIT $CHUNK",
                )?.use { c -> while (c.moveToNext() && rows.size < CHUNK) rows += Row(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3)) }
            } catch (e: Exception) {
            }
            if (rows.isEmpty()) break
            lastId = rows.last().id

            val toRemove = ArrayList<Long>()
            for (r in rows) {
                val key = SmsStore.keyOf(r.address)
                val isContact = contacts.containsKey(key)
                val d = try {
                    Graph.engine.evaluate(SmsMessage(r.address, r.body, r.date, isContact), ruleSet)
                } catch (e: Exception) {
                    null
                }
                val folder = when (d?.disposition) {
                    Disposition.QUARANTINE -> FOLDER_QUARANTINE.also { quarantined++ }
                    Disposition.SPAM -> FOLDER_SPAM.also { spam++ }
                    Disposition.DELETE -> FOLDER_TRASH.also { trashed++ }
                    else -> null
                }
                if (folder != null && d != null) {
                    repo.db.blocked().insert(
                        BlockedMessage(
                            sender = r.address, body = r.body, timestamp = r.date, folder = folder,
                            category = d.category, ruleName = d.deciderRuleName, explanation = d.explain(),
                        ),
                    )
                    repo.db.logs().insert(
                        LogEntry(
                            timestamp = r.date, sender = r.address, disposition = d.disposition.name, category = d.category,
                            rules = d.firedRuleNames.joinToString("، "), note = "اسکن صندوق",
                        ),
                    )
                    toRemove += r.id
                }
                ChatGroups.classify(r.address, r.body, isContact, customGroups, promoWords)?.let { g ->
                    groups[g] = (groups[g] ?: 0) + 1
                }
            }
            if (toRemove.isNotEmpty()) {
                try {
                    ctx.contentResolver.delete(
                        Telephony.Sms.CONTENT_URI,
                        "${Telephony.Sms._ID} IN (${toRemove.joinToString(",")})", null,
                    )
                } catch (e: Exception) {
                }
            }
            done += rows.size
            onProgress(Progress(done, maxOf(total, done)))
        }
        RefreshBus.ping()
        return Result(done, quarantined, spam, trashed, groups)
    }

    private class Row(val id: Long, val address: String, val body: String, val date: Long)
}
