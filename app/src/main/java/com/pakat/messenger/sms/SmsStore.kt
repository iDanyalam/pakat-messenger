package com.pakat.messenger.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.Settings
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import com.pakat.messenger.engine.TextNorm

data class SmsItem(
    val id: Long,
    val address: String,
    val body: String,
    val date: Long,
    val type: Int,
    val read: Boolean,
    val threadId: Long = -1L,
    /** شناسه‌ی سیم‌کارتی که پیام با آن دریافت/ارسال شده (‎-1‎ = نامشخص). */
    val subId: Int = -1,
    /** وضعیت تحویل (Telephony.Sms.STATUS): ‎-1‎ نامشخص، ۰ تحویل شد، ۳۲ در انتظار، ۶۴ ناموفق. */
    val status: Int = -1,
    /** پیام چندرسانه‌ای (MMS) */
    val isMms: Boolean = false,
    /** آدرس تصاویر MMS (content://mms/part/ID) */
    val images: List<String> = emptyList(),
) {
    /** کلید یکتا برای فهرست‌ها (شناسه‌ی SMS و MMS ممکن است تکراری باشد). */
    val uid: String get() = (if (isMms) "m" else "s") + id

    val isOutgoing: Boolean get() = type != Telephony.Sms.MESSAGE_TYPE_INBOX

    /** وضعیت نمایشی پیام ارسالی برای تیک‌ها. */
    val sendState: SendState
        get() = when {
            type == Telephony.Sms.MESSAGE_TYPE_FAILED || status >= Telephony.Sms.STATUS_FAILED -> SendState.FAILED
            type == Telephony.Sms.MESSAGE_TYPE_OUTBOX || type == Telephony.Sms.MESSAGE_TYPE_QUEUED -> SendState.SENDING
            status == Telephony.Sms.STATUS_COMPLETE -> SendState.DELIVERED
            else -> SendState.SENT
        }
}

enum class SendState { SENDING, SENT, DELIVERED, FAILED }

data class Conversation(
    val key: String,
    val address: String,
    val last: SmsItem,
    val count: Int,
    val unread: Int,
    val contactName: String? = null,
    /** متن چند پیام آخر گفتگو (برای تشخیص بهتر گروه، مثلاً بانک). */
    val recentText: String = "",
) {
    val title: String get() = contactName?.takeIf { it.isNotBlank() } ?: address
    val isContact: Boolean get() = !contactName.isNullOrBlank()
}

/** یک مخاطب ذخیره‌شده در دفترچه‌ی تلفن گوشی. */
data class ContactEntry(val name: String, val number: String, val key: String, val photo: String? = null)

object DefaultSms {
    /**
     * آیا برنامه پیش‌فرض پیامک است؟
     * در بعضی دستگاه‌ها getDefaultSmsPackage با نقش واقعی هم‌خوان نیست؛ بنابراین نقش سیستمی (RoleManager) هم بررسی می‌شود.
     */
    fun isDefault(ctx: Context): Boolean {
        if (Telephony.Sms.getDefaultSmsPackage(ctx) == ctx.packageName) return true
        return try {
            ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } catch (e: Exception) {
            false
        }
    }

    /** Intent درخواست نقش پیش‌فرض پیامک (بدون شرط isRoleAvailable تا روی همه‌ی دستگاه‌ها تلاش شود). */
    fun requestIntent(ctx: Context): Intent? = try {
        ctx.getSystemService(RoleManager::class.java)?.createRequestRoleIntent(RoleManager.ROLE_SMS)
    } catch (e: Exception) {
        null
    }

    /** جایگزین: صفحه‌ی «برنامه‌های پیش‌فرض» در تنظیمات سیستم. */
    fun settingsFallbackIntent(): Intent? = try {
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    } catch (e: Exception) {
        null
    }
}

/** دفترچه‌ی تلفن گوشی با کش کوتاه‌مدت (برای نام مخاطب و گروه «مخاطبین»). */
object ContactBook {
    private const val CACHE_MS = 10_000L

    @Volatile private var cacheTime = 0L
    @Volatile private var cache: List<ContactEntry> = emptyList()

    fun invalidate() {
        cacheTime = 0L
    }

    private fun hasPermission(ctx: Context): Boolean =
        ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun loadEntries(ctx: Context): List<ContactEntry> {
        if (!hasPermission(ctx)) return emptyList()
        val now = System.currentTimeMillis()
        if (now - cacheTime < CACHE_MS && cache.isNotEmpty()) return cache
        val out = ArrayList<ContactEntry>()
        val seen = HashSet<String>()
        try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.PHOTO_THUMBNAIL_URI,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext() && out.size < 5000) {
                    val number = c.getString(0) ?: continue
                    val name = c.getString(1)?.trim() ?: continue
                    val key = TextNorm.normalizeSender(number)
                    if (key.isEmpty() || name.isEmpty() || !seen.add(key)) continue
                    out += ContactEntry(name, number, key, c.getString(2))
                }
            }
        } catch (e: Exception) {
            // دسترسی/سرویس در دسترس نیست
        }
        val sorted = out.sortedBy { it.name }
        cache = sorted
        cacheTime = now
        return sorted
    }

    /** نگاشت شماره‌ی نرمال‌شده ← نام مخاطب. */
    fun load(ctx: Context): Map<String, String> = loadEntries(ctx).associate { it.key to it.name }

    /** نگاشت شماره‌ی نرمال‌شده ← آدرس عکس کوچک مخاطب (اگر عکس دارد). */
    fun photos(ctx: Context): Map<String, String> = loadEntries(ctx).mapNotNull { e -> e.photo?.let { e.key to it } }.toMap()
}

object SmsStore {
    private val PROJECTION = arrayOf(
        Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
        Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.THREAD_ID, Telephony.Sms.SUBSCRIPTION_ID,
        Telephony.Sms.STATUS,
    )

    /** نگاشت کلید گفتگو ← شناسه‌های thread سیستم (برای بازکردن سریع گفتگو بدون خواندن کل صندوق). */
    @Volatile private var threadIndex: Map<String, Set<Long>> = emptyMap()

    /** کش نرمال‌سازی شماره‌ها (هر آدرس فقط یک‌بار نرمال می‌شود). */
    private val senderKeyCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun keyOf(address: String): String = senderKeyCache.getOrPut(address) { TextNorm.normalizeSender(address) }

    /** اندازه‌ی هر صفحه: ۵۰ فرستنده در فهرست اصلی و ۵۰ پیام در هر گفتگو. */
    const val PAGE_SIZE = 50
    private const val SCAN_CHUNK = 250

    private fun readCursor(c: android.database.Cursor): SmsItem = SmsItem(
        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1,
        threadId = c.getLong(6),
        subId = if (c.isNull(7)) -1 else c.getInt(7),
        status = if (c.isNull(8)) -1 else c.getInt(8),
    )

    /**
     * خواندن یک بازه از پیام‌ها (offset/limit) تا هیچ‌وقت کل صندوق در حافظه نباشد.
     * ابتدا LIMIT/OFFSET در خود کوئری؛ اگر سازنده‌ی گوشی پشتیبانی نکند، پرش با Cursor.
     */
    private fun queryRange(
        ctx: Context, selection: String?, args: Array<String>?, offset: Int, limit: Int, ascending: Boolean = false,
    ): List<SmsItem> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val order = "${Telephony.Sms.DATE} ${if (ascending) "ASC" else "DESC"}"
        val out = ArrayList<SmsItem>(minOf(limit, 512))
        try {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, PROJECTION, selection, args, "$order LIMIT $limit OFFSET $offset")
                ?.use { c -> while (c.moveToNext() && out.size < limit) out += readCursor(c) }
            return out
        } catch (e: Exception) {
            out.clear()
        }
        try {
            ctx.contentResolver.query(Telephony.Sms.CONTENT_URI, PROJECTION, selection, args, order)?.use { c ->
                if (offset > 0 && !c.moveToPosition(offset - 1)) return out
                while (c.moveToNext() && out.size < limit) out += readCursor(c)
            }
        } catch (e: Exception) {
            // دسترسی/سرویس در دسترس نیست
        }
        return out
    }

    /** نتیجه‌ی یک صفحه از فهرست گفتگوها. */
    data class ConversationPage(val items: List<Conversation>, val hasMore: Boolean)

    private class Acc(var first: SmsItem) {
        var count = 0
        val recent = ArrayList<String>(3)
        val threads = HashSet<Long>()
    }

    /**
     * فقط `wanted` فرستنده‌ی آخر را می‌سازد؛ پیام‌ها تکه‌تکه (۲۵۰تایی) خوانده می‌شوند
     * و به‌محض پیدا شدن فرستنده‌ی بعدی، خواندن متوقف می‌شود.
     */
    fun conversations(ctx: Context, wanted: Int = PAGE_SIZE): ConversationPage {
        val contacts = ContactBook.load(ctx)
        val acc = LinkedHashMap<String, Acc>()
        var offset = 0
        var hasMore = false
        scan@ while (true) {
            val chunk = queryRange(ctx, null, null, offset, SCAN_CHUNK)
            for (m in chunk) {
                val key = keyOf(m.address)
                var a = acc[key]
                if (a == null) {
                    if (acc.size >= wanted) { hasMore = true; break@scan }
                    a = Acc(m); acc[key] = a
                }
                a.count++
                if (a.recent.size < 3) a.recent += m.body
                if (m.threadId >= 0) a.threads += m.threadId
            }
            if (chunk.size < SCAN_CHUNK) break
            offset += chunk.size
        }
        // ادغام MMSها (تعدادشان معمولاً کم است)
        val oldest = if (hasMore) acc.values.minOfOrNull { it.first.date } ?: 0L else 0L
        for (m in MmsStore.recent(ctx)) {
            if (m.address.isBlank()) continue
            val key = keyOf(m.address)
            val a = acc[key]
            if (a == null) {
                if (m.date < oldest) continue
                acc[key] = Acc(m).also { it.count = 1; it.recent += m.body; it.threads += m.threadId }
            } else {
                a.count++
                a.threads += m.threadId
                if (m.date > a.first.date) a.first = m
            }
        }
        val unread = unreadByKey(ctx)
        threadIndex = threadIndex + acc.mapValues { (k, v) -> v.threads + threadIndex[k].orEmpty() }
        val items = acc.entries.sortedByDescending { it.value.first.date }.map { (key, a) ->
            Conversation(
                key = key,
                address = a.first.address,
                last = a.first,
                count = a.count,
                unread = unread[key] ?: 0,
                contactName = contacts[key],
                recentText = a.recent.joinToString(" "),
            )
        }
        return ConversationPage(items, hasMore)
    }

    /** تعداد پیام‌های خوانده‌نشده به تفکیک فرستنده (فقط ردیف‌های خوانده‌نشده خوانده می‌شوند). */
    fun unreadByKey(ctx: Context): Map<String, Int> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyMap()
        val out = HashMap<String, Int>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS),
                "${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}", null, null,
            )?.use { c -> while (c.moveToNext()) { val k = keyOf(c.getString(0) ?: ""); out[k] = (out[k] ?: 0) + 1 } }
        } catch (e: Exception) {
        }
        return out
    }

    /** جستجو در کل تاریخچه مستقیماً در دیتابیس پیامک (بدون بارگذاری همه‌ی پیام‌ها). */
    fun search(ctx: Context, raw: String, limit: Int = 400): List<Conversation> {
        val q = raw.trim()
        if (q.isEmpty()) return emptyList()
        val contacts = ContactBook.load(ctx)
        val variants = linkedSetOf(q, TextNorm.normalize(q))
        val sel = variants.joinToString(" OR ") { "${Telephony.Sms.BODY} LIKE ? ESCAPE '\\' OR ${Telephony.Sms.ADDRESS} LIKE ? ESCAPE '\\'" }
        fun esc(t: String) = t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        val args = variants.flatMap { listOf("%${esc(it)}%", "%${esc(it)}%") }.toTypedArray()
        val rows = queryRange(ctx, sel, args, 0, limit)
        // تطبیق با نام مخاطب
        val nq = TextNorm.normalize(q)
        val nameKeys = contacts.filter { TextNorm.normalize(it.value).contains(nq) }.keys
        val unread = unreadByKey(ctx)
        val byKey = LinkedHashMap<String, MutableList<SmsItem>>()
        rows.forEach { byKey.getOrPut(keyOf(it.address)) { ArrayList() } += it }
        val result = byKey.map { (key, items) ->
            Conversation(key, items.first().address, items.first(), items.size, unread[key] ?: 0, contacts[key], items.take(3).joinToString(" ") { it.body })
        }.toMutableList()
        val missing = nameKeys - byKey.keys
        missing.take(30).forEach { key ->
            val last = threadPage(ctx, key, 0, 1).items.firstOrNull() ?: return@forEach
            result += Conversation(key, last.address, last, 1, unread[key] ?: 0, contacts[key], last.body)
        }
        return result.sortedByDescending { it.last.date }
    }

    /** پیدا کردن threadهای یک فرستنده (فقط وقتی نمایه هنوز ساخته نشده، مثلاً بازشدن از اعلان). */
    fun threadIdsFor(ctx: Context, key: String): Set<Long> {
        threadIndex[key]?.takeIf { it.isNotEmpty() }?.let { return it }
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptySet()
        val found = HashSet<Long>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.THREAD_ID), null, null, null,
            )?.use { c -> while (c.moveToNext()) if (keyOf(c.getString(0) ?: "") == key) found += c.getLong(1) }
        } catch (e: Exception) {
        }
        MmsStore.recent(ctx, 300).forEach { if (it.address.isNotBlank() && keyOf(it.address) == key) found += it.threadId }
        if (found.isNotEmpty()) threadIndex = threadIndex + (key to found)
        return found
    }

    private fun threadSelection(ids: Set<Long>): String = "${Telephony.Sms.THREAD_ID} IN (${ids.joinToString(",")})"

    data class ThreadPage(val items: List<SmsItem>, val hasMore: Boolean)

    /** یک صفحه از پیام‌های گفتگو، جدیدترین اول. */
    fun threadPage(ctx: Context, key: String, offset: Int, limit: Int = PAGE_SIZE): ThreadPage {
        val ids = threadIdsFor(ctx, key)
        if (ids.isEmpty()) return ThreadPage(emptyList(), false)
        // SMSها با offset؛ MMSهای همان بازه‌ی زمانی هم اضافه می‌شوند
        val from = if (offset > 0) offset - 1 else 0
        val raw = queryRange(ctx, threadSelection(ids), null, from, limit + 1 + (if (offset > 0) 1 else 0))
        val upper = if (offset > 0) raw.firstOrNull()?.date ?: Long.MAX_VALUE else Long.MAX_VALUE
        val sms = if (offset > 0) raw.drop(1) else raw
        val hasMore = sms.size > limit
        val page = sms.take(limit)
        val lower = if (hasMore) page.lastOrNull()?.date ?: 0L else 0L
        val mms = MmsStore.inThreads(ctx, ids, lower, if (offset > 0 && raw.isEmpty()) 0L else upper)
        return ThreadPage((page + mms).sortedByDescending { it.date }, hasMore)
    }

    /** حذف یک پیام (SMS یا MMS). نیازمند پیش‌فرض بودن برنامه. */
    fun deleteMessage(ctx: Context, item: SmsItem): Boolean = try {
        val uri = if (item.isMms) Uri.parse("content://mms/${item.id}") else Uri.parse("content://sms/${item.id}")
        ctx.contentResolver.delete(uri, null, null) > 0
    } catch (e: Exception) {
        false
    }

    /** حذف کامل یک گفتگو (همه‌ی threadهای این فرستنده). */
    fun deleteConversation(ctx: Context, key: String): Int {
        val ids = threadIdsFor(ctx, key)
        if (ids.isEmpty()) return 0
        var n = 0
        ids.forEach { t ->
            try { n += ctx.contentResolver.delete(Uri.parse("content://mms-sms/conversations/$t"), null, null) } catch (e: Exception) {
                try { n += ctx.contentResolver.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID} = $t", null) } catch (e2: Exception) {}
            }
        }
        threadIndex = threadIndex - key
        Notifier.cancel(ctx, key)
        return n
    }

    /**
     * threadهای چند فرستنده با حداکثر یک پیمایش صندوق (برای کار گروهی)؛
     * قبلاً برای هر گفتگو جداگانه کل صندوق خوانده می‌شد.
     */
    fun threadIdsForKeys(ctx: Context, keys: Set<String>): Map<String, Set<Long>> {
        val out = HashMap<String, MutableSet<Long>>()
        val missing = HashSet<String>()
        keys.forEach { k ->
            val known = threadIndex[k]
            if (known.isNullOrEmpty()) missing += k else out[k] = known.toMutableSet()
        }
        if (missing.isNotEmpty() && ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                ctx.contentResolver.query(
                    Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.THREAD_ID), null, null, null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val k = keyOf(c.getString(0) ?: "")
                        if (k in missing) out.getOrPut(k) { HashSet() } += c.getLong(1)
                    }
                }
            } catch (e: Exception) {
            }
            MmsStore.recent(ctx, 300).forEach { m ->
                if (m.address.isNotBlank()) {
                    val k = keyOf(m.address)
                    if (k in missing) out.getOrPut(k) { HashSet() } += m.threadId
                }
            }
        }
        return out
    }

    /**
     * حذف چند گفتگو با یک applyBatch روی mms-sms (در صورت پشتیبانی‌نشدن، حذف تکی).
     * @return تعداد گفتگوهایی که حداقل یک thread آن‌ها حذف شد.
     */
    fun deleteConversationsBatch(ctx: Context, threadsByKey: Map<String, Set<Long>>): Int {
        val cr = ctx.contentResolver
        val pairs = threadsByKey.flatMap { (k, ts) -> ts.map { k to it } }
        val okKeys = HashSet<String>()
        val batched = try {
            val ops = ArrayList<android.content.ContentProviderOperation>(pairs.size)
            pairs.forEach { (_, t) -> ops += android.content.ContentProviderOperation.newDelete(Uri.parse("content://mms-sms/conversations/$t")).build() }
            val res: Array<android.content.ContentProviderResult> = if (ops.isEmpty()) emptyArray() else cr.applyBatch("mms-sms", ops)
            res.forEachIndexed { i, r -> if ((r.count ?: 0) > 0) okKeys += pairs[i].first }
            res.size == pairs.size
        } catch (e: Exception) {
            false
        }
        if (!batched) {
            pairs.forEach { (k, t) ->
                val n = try { cr.delete(Uri.parse("content://mms-sms/conversations/$t"), null, null) } catch (e: Exception) {
                    try { cr.delete(Telephony.Sms.CONTENT_URI, "${Telephony.Sms.THREAD_ID} = $t", null) } catch (e2: Exception) { 0 }
                }
                if (n > 0) okKeys += k
            }
        }
        threadIndex = threadIndex - threadsByKey.keys
        threadsByKey.keys.forEach { Notifier.cancel(ctx, it) }
        return okKeys.size
    }

    /** پیام‌های خوانده‌نشده‌ی یک فرستنده (برای اعلان)، جدیدترین اول. */
    fun unreadOf(ctx: Context, key: String, limit: Int = 6): List<SmsItem> {
        val ids = threadIdsFor(ctx, key)
        if (ids.isEmpty()) return emptyList()
        return queryRange(
            ctx, "${threadSelection(ids)} AND ${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}",
            null, 0, limit,
        )
    }

    private val readValues: ContentValues
        get() = ContentValues().apply { put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1) }

    /** @return true اگر حداقل یک پیام خوانده‌نشده در این گفتگو خوانده شد. (یک update گروهی به‌جای حلقه) */
    fun markRead(ctx: Context, key: String): Boolean {
        Notifier.cancel(ctx, key)
        if (!DefaultSms.isDefault(ctx)) return false
        val ids = threadIdsFor(ctx, key)
        return try {
            if (ids.isNotEmpty()) {
                val a = ctx.contentResolver.update(
                    Telephony.Sms.CONTENT_URI, readValues,
                    "${threadSelection(ids)} AND ${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}", null,
                )
                (a + MmsStore.markRead(ctx, ids)) > 0
            } else false
        } catch (e: Exception) {
            false
        }
    }

    /**
     * خواندن همه‌ی پیام‌های خوانده‌نشده‌ی صندوق ورودی (یک update گروهی).
     * @return تعداد پیام‌های خوانده‌شده، یا ‎-1‎ اگر برنامه پیش‌فرض پیامک نباشد.
     */
    fun markAllRead(ctx: Context): Int {
        if (!DefaultSms.isDefault(ctx)) return -1
        Notifier.cancelAllSms(ctx)
        return try {
            ctx.contentResolver.update(
                Telephony.Sms.CONTENT_URI, readValues,
                "${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}", null,
            )
        } catch (e: Exception) {
            0
        }
    }

    /**
     * ارسال پیامک.
     * @param subId شناسه‌ی سیم‌کارت؛ ‎-1‎ یعنی سیم‌کارت پیش‌فرض گوشی.
     * @return true اگر ارسال آغاز شد.
     */
    fun send(ctx: Context, to: String, text: String, subId: Int = -1): Boolean {
        if (text.isBlank() || ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            val base = ctx.getSystemService(SmsManager::class.java)
            val sm = if (subId >= 0) base.createForSubscriptionId(subId) else base
            // ۱) ثبت در صف ارسال با وضعیت «در انتظار» (ساعت)
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, to)
                put(Telephony.Sms.BODY, text)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                put(Telephony.Sms.TYPE, Telephony.Sms.MESSAGE_TYPE_OUTBOX)
                put(Telephony.Sms.STATUS, Telephony.Sms.STATUS_PENDING)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            val uri = try { ctx.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, v) } catch (e: Exception) { null }
            // ۲) ارسال با گزارش «ارسال شد» (یک تیک) و «تحویل شد» (دو تیک)
            val parts = sm.divideMessage(text)
            val sent = ArrayList<android.app.PendingIntent?>()
            val delivered = ArrayList<android.app.PendingIntent?>()
            parts.indices.forEach { i ->
                val last = i == parts.lastIndex
                sent += if (uri != null) SmsStatusReceiver.intent(ctx, SmsStatusReceiver.ACTION_SENT, uri, i, parts.size) else null
                delivered += if (uri != null && last) SmsStatusReceiver.intent(ctx, SmsStatusReceiver.ACTION_DELIVERED, uri, i, parts.size) else null
            }
            if (parts.size > 1) sm.sendMultipartTextMessage(to, null, parts, sent, delivered)
            else sm.sendTextMessage(to, null, text, sent.firstOrNull(), delivered.firstOrNull())
            if (uri == null) {
                // اگر درج در صف ممکن نبود، مثل قبل در «ارسال‌شده‌ها» ثبت شود
                v.remove(Telephony.Sms.TYPE); v.remove(Telephony.Sms.STATUS)
                try { ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v) } catch (e: Exception) { }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** یک سیم‌کارت فعال گوشی. */
data class SimCard(val subId: Int, val slot: Int, val label: String, val name: String = "")

object SimCards {
    /** سیم‌کارت‌های فعال (نیازمند مجوز READ_PHONE_STATE). */
    fun active(ctx: Context): List<SimCard> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        return try {
            val sm = ctx.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
            sm.activeSubscriptionInfoList.orEmpty()
                .sortedBy { it.simSlotIndex }
                .map { info ->
                    val name = (info.displayName?.toString()?.takeIf { it.isNotBlank() } ?: info.carrierName?.toString()).orEmpty()
                    // displayName همان نامی است که کاربر در تنظیمات سیم‌کارت گوشی گذاشته
                    SimCard(info.subscriptionId, info.simSlotIndex, "سیم ${info.simSlotIndex + 1}" + if (name.isNotBlank()) " · $name" else "", name)
                }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** تعداد شیار سیم‌کارت گوشی (بدون نیاز به مجوز). */
    fun modemCount(ctx: Context): Int = try {
        ctx.getSystemService(android.telephony.TelephonyManager::class.java)?.activeModemCount ?: 1
    } catch (e: Exception) {
        1
    }

    /** سیم‌کارت پیش‌فرض پیامک گوشی (‎-1‎ اگر تعیین نشده). */
    fun defaultSmsSubId(): Int = try {
        SubscriptionManager.getDefaultSmsSubscriptionId()
    } catch (e: Exception) {
        -1
    }
}
