package com.pakat.messenger.sms

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.FileProvider
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.FOLDER_QUARANTINE
import com.pakat.messenger.data.FOLDER_SPAM
import com.pakat.messenger.data.FOLDER_TRASH
import com.pakat.messenger.data.Graph
import com.pakat.messenger.data.LogEntry
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.engine.Disposition
import com.pakat.messenger.engine.MmsPdu
import com.pakat.messenger.engine.SmsMessage
import java.io.File

/**
 * دریافت MMS: اعلان (WAP push) ← دانلود با سرویس MMS خود گوشی ← ذخیره در صندوق MMS سیستم.
 * نمایش MMS در گفتگوها هم از همین‌جا خوانده می‌شود.
 */
object MmsStore {
    const val ACTION_DOWNLOADED = "com.pakat.messenger.MMS_DOWNLOADED"
    private const val EXTRA_FILE = "file"
    private const val EXTRA_SUB = "sub"
    private const val EXTRA_LOCATION = "loc"
    private const val EXTRA_FROM = "from"
    private const val ADDR_FROM = 137
    private const val ADDR_TO = 151
    private const val ADDR_CC = 130

    private fun authority(ctx: Context) = "${ctx.packageName}.mmsfiles"

    /** گام ۱: اعلان رسیدن MMS. آدرس دانلود را از PDU می‌خوانیم و دانلود را به سرویس MMS گوشی می‌سپاریم. */
    fun onPush(ctx: Context, data: ByteArray, subId: Int) {
        val pdu = try { MmsPdu.parse(data) } catch (e: Exception) { return }
        if (pdu.messageType != MmsPdu.TYPE_NOTIFICATION_IND) return
        val location = pdu.contentLocation ?: return
        val dir = File(ctx.cacheDir, "mms").apply { mkdirs() }
        val file = File(dir, "dl-${System.currentTimeMillis()}.pdu")
        try {
            file.createNewFile()
            val uri = FileProvider.getUriForFile(ctx, authority(ctx), file)
            // اجازه‌ی نوشتن فایل به سرویس MMS گوشی
            listOf("com.android.phone", "com.android.mms.service").forEach { pkg ->
                try { ctx.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (e: Exception) {}
            }
            val done = PendingIntent.getBroadcast(
                ctx, file.name.hashCode(),
                Intent(ctx, MmsDownloadReceiver::class.java).setAction(ACTION_DOWNLOADED)
                    .putExtra(EXTRA_FILE, file.absolutePath).putExtra(EXTRA_SUB, subId)
                    .putExtra(EXTRA_LOCATION, location).putExtra(EXTRA_FROM, pdu.from ?: ""),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val base = ctx.getSystemService(SmsManager::class.java)
            val sm = if (subId >= 0) base.createForSubscriptionId(subId) else base
            sm.downloadMultimediaMessage(ctx, location, uri, null, done)
        } catch (e: Exception) {
            file.delete()
            failedDownload(ctx, pdu.from ?: "")
        }
    }

    /** گام ۲: دانلود تمام شد. */
    suspend fun onDownloaded(ctx: Context, intent: Intent, resultCode: Int) {
        val path = intent.getStringExtra(EXTRA_FILE) ?: return
        val file = File(path)
        val subId = intent.getIntExtra(EXTRA_SUB, -1)
        val from = intent.getStringExtra(EXTRA_FROM) ?: ""
        try {
            val bytes = if (resultCode == Activity.RESULT_OK && file.exists()) file.readBytes() else null
            val pdu = bytes?.takeIf { it.isNotEmpty() }?.let { try { MmsPdu.parse(it) } catch (e: Exception) { null } }
            if (pdu == null || pdu.messageType != MmsPdu.TYPE_RETRIEVE_CONF) {
                failedDownload(ctx, from)
                return
            }
            handle(ctx, pdu, subId)
        } finally {
            file.delete()
        }
    }

    private fun failedDownload(ctx: Context, from: String) {
        Notifier.showSms(ctx, from.ifBlank { "MMS" }, "پیام چندرسانه‌ای دریافت نشد (اینترنت همراه را روشن کنید)", silent = false)
    }

    private suspend fun handle(ctx: Context, pdu: MmsPdu.Pdu, subId: Int) {
        Graph.init(ctx)
        val repo = Graph.repo
        repo.seedIfNeeded(ctx)
        val sender = pdu.from ?: "unknown"
        val text = buildString {
            pdu.subject?.takeIf { it.isNotBlank() }?.let { append(it).append('\n') }
            append(pdu.text)
        }.trim()
        val preview = text.ifBlank { if (pdu.images.isNotEmpty()) "📷 تصویر" else "پیام چندرسانه‌ای" }
        val now = System.currentTimeMillis()
        val d = try {
            Graph.engine.evaluate(SmsMessage(sender, text, now, MessageProcessor.isSavedContact(ctx, sender)), repo.loadRuleSet())
        } catch (e: Exception) {
            null
        }
        val folder = when (d?.disposition) {
            Disposition.SPAM -> FOLDER_SPAM
            Disposition.QUARANTINE -> FOLDER_QUARANTINE
            Disposition.DELETE -> if (d.permanentDelete) "" else FOLDER_TRASH
            else -> null
        }
        if (folder != null && d != null) {
            if (folder.isNotEmpty()) {
                repo.db.blocked().insert(
                    BlockedMessage(
                        sender = sender, body = "[MMS] $preview", timestamp = now, folder = folder,
                        category = d.category, ruleName = d.deciderRuleName, explanation = d.explain(), blockedAt = now,
                    ),
                )
            }
        } else {
            val ok = persist(ctx, pdu, subId, read = d?.markRead == true)
            if (!ok) {
                // ذخیره ممکن نشد: پیام نباید گم شود
                repo.db.blocked().insert(
                    BlockedMessage(
                        sender = sender, body = "[MMS] $preview", timestamp = now, folder = FOLDER_QUARANTINE,
                        category = null, ruleName = null, explanation = "ذخیره در صندوق پیام گوشی ممکن نشد", blockedAt = now,
                    ),
                )
            }
            if (d == null || (!d.suppressNotification && !d.markRead)) Notifier.showSms(ctx, sender, preview, silent = d?.mute == true)
        }
        repo.db.logs().insert(
            LogEntry(
                timestamp = now, sender = sender, disposition = d?.disposition?.name ?: Disposition.ALLOW.name,
                category = d?.category, rules = d?.firedRuleNames?.joinToString("، ") ?: "",
                note = "MMS" + (if (d == null) " — خطای فیلتر" else ""),
            ),
        )
        RefreshBus.ping()
    }

    /** ذخیره‌ی MMS دریافتی در صندوق MMS سیستم (pdu + addr + part). */
    private fun persist(ctx: Context, pdu: MmsPdu.Pdu, subId: Int, read: Boolean): Boolean = try {
        val from = pdu.from ?: "unknown"
        val recipients = (listOf(from) + pdu.to + pdu.cc).filter { it.isNotBlank() }.distinct()
        val threadId = Telephony.Threads.getOrCreateThreadId(ctx, recipients.toSet())
        val date = if (pdu.dateSeconds > 0) pdu.dateSeconds else System.currentTimeMillis() / 1000
        val v = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, System.currentTimeMillis() / 1000)
            put(Telephony.Mms.DATE_SENT, date)
            put(Telephony.Mms.READ, if (read) 1 else 0)
            put(Telephony.Mms.SEEN, if (read) 1 else 0)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
            put(Telephony.Mms.MESSAGE_TYPE, MmsPdu.TYPE_RETRIEVE_CONF)
            put(Telephony.Mms.MMS_VERSION, 0x12)
            put(Telephony.Mms.CONTENT_TYPE, pdu.contentType ?: "application/vnd.wap.multipart.related")
            pdu.subject?.let { put(Telephony.Mms.SUBJECT, it); put(Telephony.Mms.SUBJECT_CHARSET, 106) }
            pdu.messageId?.let { put(Telephony.Mms.MESSAGE_ID, it) }
            pdu.transactionId?.let { put(Telephony.Mms.TRANSACTION_ID, it) }
            put(Telephony.Mms.TEXT_ONLY, if (pdu.images.isEmpty()) 1 else 0)
            if (subId >= 0) put(Telephony.Mms.SUBSCRIPTION_ID, subId)
        }
        val msgUri = ctx.contentResolver.insert(Telephony.Mms.Inbox.CONTENT_URI, v) ?: throw IllegalStateException()
        val id = msgUri.lastPathSegment ?: throw IllegalStateException()
        val addrUri = Uri.parse("content://mms/$id/addr")
        fun addr(a: String, type: Int) = ctx.contentResolver.insert(
            addrUri,
            ContentValues().apply {
                put(Telephony.Mms.Addr.ADDRESS, a); put(Telephony.Mms.Addr.TYPE, type); put(Telephony.Mms.Addr.CHARSET, 106)
                put(Telephony.Mms.Addr.MSG_ID, id)
            },
        )
        addr(from, ADDR_FROM)
        pdu.to.forEach { addr(it, ADDR_TO) }
        pdu.cc.forEach { addr(it, ADDR_CC) }
        val partUri = Uri.parse("content://mms/$id/part")
        pdu.parts.forEachIndexed { i, p ->
            val pv = ContentValues().apply {
                put(Telephony.Mms.Part.MSG_ID, id)
                put(Telephony.Mms.Part.SEQ, i)
                put(Telephony.Mms.Part.CONTENT_TYPE, p.contentType)
                put(Telephony.Mms.Part.CONTENT_LOCATION, p.name ?: "part$i")
                put(Telephony.Mms.Part.CONTENT_ID, "<part$i>")
                if (p.isText || p.contentType == "application/smil") {
                    put(Telephony.Mms.Part.CHARSET, 106)
                    put(Telephony.Mms.Part.TEXT, p.text())
                }
            }
            val u = ctx.contentResolver.insert(partUri, pv)
            if (u != null && !p.isText && p.contentType != "application/smil") {
                ctx.contentResolver.openOutputStream(u)?.use { it.write(p.data) }
            }
        }
        true
    } catch (e: Exception) {
        false
    }

    // ---------------- خواندن MMS برای نمایش ----------------

    private val addrCache = HashMap<Long, String>()

    /** آدرس طرف مقابل یک MMS (فرستنده برای دریافتی، گیرنده برای ارسالی). */
    fun addressOf(ctx: Context, id: Long, box: Int): String {
        addrCache[id]?.let { return it }
        val want = if (box == Telephony.Mms.MESSAGE_BOX_INBOX) ADDR_FROM else ADDR_TO
        var out = ""
        try {
            ctx.contentResolver.query(
                Uri.parse("content://mms/$id/addr"), arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val a = c.getString(0) ?: continue
                    if (a == "insert-address-token") continue
                    if (c.getInt(1) == want) { out = a; break }
                    if (out.isEmpty()) out = a
                }
            }
        } catch (e: Exception) {
        }
        addrCache[id] = out
        return out
    }

    private fun canRead(ctx: Context) = ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** ردیف‌های MMS با شرط دلخواه (تاریخ به میلی‌ثانیه برگردانده می‌شود). */
    fun query(ctx: Context, selection: String?, limit: Int): List<SmsItem> {
        if (!canRead(ctx)) return emptyList()
        val out = ArrayList<SmsItem>()
        try {
            ctx.contentResolver.query(
                Telephony.Mms.CONTENT_URI,
                arrayOf(
                    Telephony.Mms._ID, Telephony.Mms.THREAD_ID, Telephony.Mms.DATE, Telephony.Mms.MESSAGE_BOX,
                    Telephony.Mms.READ, Telephony.Mms.SUBSCRIPTION_ID, Telephony.Mms.SUBJECT,
                ),
                selection, null, "${Telephony.Mms.DATE} DESC LIMIT $limit",
            )?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val box = c.getInt(3)
                    val (text, images) = parts(ctx, id)
                    val subject = c.getString(6)?.takeIf { it.isNotBlank() }
                    val body = listOfNotNull(subject, text.takeIf { it.isNotBlank() }).joinToString("\n")
                    out += SmsItem(
                        id = id, address = addressOf(ctx, id, box), body = body, date = c.getLong(2) * 1000,
                        type = box, read = c.getInt(4) == 1, threadId = c.getLong(1), subId = c.getInt(5),
                        isMms = true, images = images,
                    )
                }
            }
        } catch (e: Exception) {
        }
        return out
    }

    private fun parts(ctx: Context, id: Long): Pair<String, List<String>> {
        val text = StringBuilder()
        val images = ArrayList<String>()
        try {
            ctx.contentResolver.query(
                Uri.parse("content://mms/part"),
                arrayOf(Telephony.Mms.Part._ID, Telephony.Mms.Part.CONTENT_TYPE, Telephony.Mms.Part.TEXT),
                "${Telephony.Mms.Part.MSG_ID} = ?", arrayOf(id.toString()), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val ct = c.getString(1) ?: continue
                    when {
                        ct == "text/plain" -> c.getString(2)?.let { if (text.isNotEmpty()) text.append('\n'); text.append(it) }
                        ct.startsWith("image/") -> images += "content://mms/part/${c.getLong(0)}"
                    }
                }
            }
        } catch (e: Exception) {
        }
        return text.toString() to images
    }

    fun inThreads(ctx: Context, ids: Set<Long>, fromMs: Long, toMs: Long, limit: Int = 200): List<SmsItem> {
        if (ids.isEmpty()) return emptyList()
        val sel = "${Telephony.Mms.THREAD_ID} IN (${ids.joinToString(",")}) AND ${Telephony.Mms.DATE} >= ${fromMs / 1000}" +
            (if (toMs < Long.MAX_VALUE) " AND ${Telephony.Mms.DATE} < ${(toMs + 999) / 1000}" else "") +
            " AND ${Telephony.Mms.MESSAGE_TYPE} != 130" // اعلان‌های دانلودنشده
        return query(ctx, sel, limit).filter { it.date in fromMs until toMs }
    }

    fun recent(ctx: Context, limit: Int = 100): List<SmsItem> = query(ctx, "${Telephony.Mms.MESSAGE_TYPE} != 130", limit)

    fun markRead(ctx: Context, ids: Set<Long>): Int = try {
        if (ids.isEmpty()) 0 else ctx.contentResolver.update(
            Telephony.Mms.CONTENT_URI,
            ContentValues().apply { put(Telephony.Mms.READ, 1); put(Telephony.Mms.SEEN, 1) },
            "${Telephony.Mms.THREAD_ID} IN (${ids.joinToString(",")}) AND ${Telephony.Mms.READ} = 0", null,
        )
    } catch (e: Exception) {
        0
    }
}
