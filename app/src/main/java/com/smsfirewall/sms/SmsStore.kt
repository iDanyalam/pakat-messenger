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
import com.smsfirewall.engine.TextNorm

data class SmsItem(val id: Long, val address: String, val body: String, val date: Long, val type: Int, val read: Boolean) {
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

    private fun readAll(ctx: Context): List<SmsItem> {
        if (ctx.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val out = ArrayList<SmsItem>()
        try {
            ctx.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.TYPE, Telephony.Sms.READ),
                null, null, "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < MAX_ROWS) {
                    out += SmsItem(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getLong(3), c.getInt(4), c.getInt(5) == 1)
                }
            }
        } catch (e: Exception) {
            // دسترسی/سرویس در دسترس نیست
        }
        return out
    }

    fun conversations(ctx: Context): List<Conversation> {
        val contacts = ContactBook.load(ctx)
        return readAll(ctx).groupBy { TextNorm.normalizeSender(it.address) }.map { (key, items) ->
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

    fun thread(ctx: Context, key: String): List<SmsItem> =
        readAll(ctx).filter { TextNorm.normalizeSender(it.address) == key }.sortedBy { it.date }

    /** علامت‌زدن یک ردیف به‌عنوان خوانده‌شده (اول از مسیر sms، در صورت نیاز از inbox). */
    private fun markRowRead(ctx: Context, id: Long): Boolean {
        val v = ContentValues().apply { put(Telephony.Sms.READ, 1); put(Telephony.Sms.SEEN, 1) }
        val n1 = try {
            ctx.contentResolver.update(ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, id), v, null, null)
        } catch (e: Exception) {
            0
        }
        if (n1 > 0) return true
        val n2 = try {
            ctx.contentResolver.update(ContentUris.withAppendedId(Telephony.Sms.Inbox.CONTENT_URI, id), v, null, null)
        } catch (e: Exception) {
            0
        }
        return n2 > 0
    }

    /** @return true اگر حداقل یک پیام خوانده‌نشده در این گفتگو خوانده شد. */
    fun markRead(ctx: Context, key: String): Boolean {
        if (!DefaultSms.isDefault(ctx)) return false
        var changed = false
        try {
            readAll(ctx)
                .filter { !it.read && !it.isOutgoing && TextNorm.normalizeSender(it.address) == key }
                .forEach { if (markRowRead(ctx, it.id)) changed = true }
        } catch (e: Exception) {
        }
        return changed
    }

    /**
     * خواندن همه‌ی پیام‌های خوانده‌نشده‌ی صندوق ورودی.
     * @return تعداد پیام‌های خوانده‌شده، یا ‎-1‎ اگر برنامه پیش‌فرض پیامک نباشد.
     */
    fun markAllRead(ctx: Context): Int {
        if (!DefaultSms.isDefault(ctx)) return -1
        var changed = 0
        try {
            readAll(ctx)
                .filter { !it.read && !it.isOutgoing }
                .forEach { if (markRowRead(ctx, it.id)) changed++ }
        } catch (e: Exception) {
        }
        return changed
    }

    /** @return true اگر ارسال آغاز شد. */
    fun send(ctx: Context, to: String, text: String): Boolean {
        if (text.isBlank() || ctx.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            val sm = ctx.getSystemService(SmsManager::class.java)
            val parts = sm.divideMessage(text)
            if (parts.size > 1) sm.sendMultipartTextMessage(to, null, parts, null, null)
            else sm.sendTextMessage(to, null, text, null, null)
            val v = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, to)
                put(Telephony.Sms.BODY, text)
                put(Telephony.Sms.DATE, System.currentTimeMillis())
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            try { ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, v) } catch (e: Exception) { }
            true
        } catch (e: Exception) {
            false
        }
    }
}
