package com.smsfirewall.sms

import android.Manifest
import android.app.role.RoleManager
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import com.smsfirewall.engine.TextNorm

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
) {
    val isOutgoing: Boolean get() = type != Telephony.Sms.MESSAGE_TYPE_INBOX
}

data class Conversation(
    val key: String,
    val address: String,
    val last: SmsItem,
    val count: Int,
    val unread: Int,
    val contactName: String? = null,
    /** متن چند پیام آخر گفتگو (برای تشخیص بهتر گروه، مثلاً بانک). */
    val recentText: String = "",
    /** متن نرمال‌شده‌ی همه‌ی پیام‌های گفتگو (برای جستجو در کل تاریخچه). */
    val searchText: String = "",
) {
    val title: String get() = contactName?.takeIf { it.isNotBlank() } ?: address
    val isContact: Boolean get() = !contactName.isNullOrBlank()
}

/** یک مخاطب ذخیره‌شده در دفترچه‌ی تلفن گوشی. */
data class ContactEntry(val name: String, val number: String, val key: String)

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
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext() && out.size < 5000) {
                    val number = c.getString(0) ?: continue
                    val name = c.getString(1)?.trim() ?: continue
                    val key = TextNorm.normalizeSender(number)
                    if (key.isEmpty() || name.isEmpty() || !seen.add(key)) continue
                    out += ContactEntry(name, number, key)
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
}

object SmsStore {
    private const val MAX_ROWS = 5000

    private val PROJECTION = arrayOf(
        Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
        Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.THREAD_ID, Telephony.Sms.SUBSCRIPTION_ID,
    )

    /** نگاشت کلید گفتگو ← شناسه‌های thread سیستم (برای بازکردن سریع گفتگو بدون خواندن کل صندوق). */
    @Volatile private var threadIndex: Map<String, Set<Long>> = emptyMap()

    /** کش نرمال‌سازی شماره‌ها (هر آدرس فقط یک‌بار نرمال می‌شود). */
    private val senderKeyCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun keyOf(address: String): String = senderKeyCache.getOrPut(address) { TextNorm.normalizeSender(address) }

    private fun query(ctx: Context, selection: String? = null, args: Array<String>? = null, limit: Int = MAX_ROWS, ascending: Boolean = false): List<SmsItem> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val out = ArrayList<SmsItem>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI, PROJECTION, selection, args,
                "${Telephony.Sms.DATE} ${if (ascending) "ASC" else "DESC"}",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    out += SmsItem(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1,
                        threadId = c.getLong(6),
                        subId = if (c.isNull(7)) -1 else c.getInt(7),
                    )
                }
            }
        } catch (e: Exception) {
            // دسترسی/سرویس در دسترس نیست
        }
        return out
    }

    private fun readAll(ctx: Context): List<SmsItem> = query(ctx)

    fun conversations(ctx: Context): List<Conversation> {
        val contacts = ContactBook.load(ctx)
        val grouped = readAll(ctx).groupBy { keyOf(it.address) }
        threadIndex = grouped.mapValues { (_, items) -> items.mapTo(HashSet()) { it.threadId }.filterTo(HashSet()) { it >= 0 } }
        return grouped.map { (key, items) ->
            Conversation(
                key = key,
                address = items.first().address,
                last = items.first(),
                count = items.size,
                unread = items.count { !it.read && !it.isOutgoing },
                contactName = contacts[key],
                recentText = items.take(3).joinToString(" ") { it.body },
                searchText = TextNorm.normalize(items.joinToString("\n") { it.body }),
            )
        }.sortedByDescending { it.last.date }
    }

    private fun threadSelection(ids: Set<Long>): String = "${Telephony.Sms.THREAD_ID} IN (${ids.joinToString(",")})"

    /** پیام‌های یک گفتگو؛ در حالت عادی فقط همان thread از دیتابیس خوانده می‌شود. */
    fun thread(ctx: Context, key: String): List<SmsItem> {
        val ids = threadIndex[key]
        if (!ids.isNullOrEmpty()) {
            val items = query(ctx, threadSelection(ids), null, Int.MAX_VALUE, ascending = true)
            if (items.isNotEmpty()) return items
        }
        // نمایه هنوز ساخته نشده: یک‌بار کل صندوق را بخوان و نمایه را بساز
        val all = readAll(ctx).filter { keyOf(it.address) == key }
        val found = all.mapTo(HashSet()) { it.threadId }.filterTo(HashSet()) { it >= 0 }
        if (found.isNotEmpty()) threadIndex = threadIndex + (key to found)
        return all.sortedBy { it.date }
    }

    private val readValues: ContentValues
        get() = ContentValues().apply { put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1) }

    /** @return true اگر حداقل یک پیام خوانده‌نشده در این گفتگو خوانده شد. (یک update گروهی به‌جای حلقه) */
    fun markRead(ctx: Context, key: String): Boolean {
        if (!DefaultSms.isDefault(ctx)) return false
        val ids = threadIndex[key]
        return try {
            if (!ids.isNullOrEmpty()) {
                ctx.contentResolver.update(
                    Telephony.Sms.CONTENT_URI, readValues,
                    "${threadSelection(ids)} AND ${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}", null,
                ) > 0
            } else {
                var changed = false
                query(ctx, "${Telephony.Sms.READ} = 0 AND ${Telephony.Sms.TYPE} = ${Telephony.Sms.MESSAGE_TYPE_INBOX}")
                    .filter { keyOf(it.address) == key }
                    .forEach {
                        if (ctx.contentResolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, it.id), readValues, null, null) > 0) changed = true
                    }
                changed
            }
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
            val parts = sm.divideMessage(text)
            if (parts.size > 1) sm.sendMultipartTextMessage(to, null, parts, null, null)
            else sm.sendTextMessage(to, null, text, null, null)
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, to)
                put(Telephony.Sms.BODY, text)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            try { ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v) } catch (e: Exception) { }
            true
        } catch (e: Exception) {
            false
        }
    }
}

/** یک سیم‌کارت فعال گوشی. */
data class SimCard(val subId: Int, val slot: Int, val label: String)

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
                    SimCard(info.subscriptionId, info.simSlotIndex, "سیم ${info.simSlotIndex + 1}" + if (name.isNotBlank()) " · $name" else "")
                }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** سیم‌کارت پیش‌فرض پیامک گوشی (‎-1‎ اگر تعیین نشده). */
    fun defaultSmsSubId(): Int = try {
        SubscriptionManager.getDefaultSmsSubscriptionId()
    } catch (e: Exception) {
        -1
    }
}
