package com.pakat.messenger.sms

import android.content.ContentProviderOperation
import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.Graph
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.engine.Bulk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * کارهای گروهی سنگین (بازیابی/حذف پیام‌های قرنطینه، هرزنامه و سطل؛ حذف چند گفتگو)
 * بیرون از رشته‌ی اصلی، تکه‌تکه و با گزارش پیشرفت.
 *
 * علت ANR قبلی: «بازیابی» برای هر پیام یک coroutine روی رشته‌ی اصلی می‌ساخت که
 * contentResolver.insert را همان‌جا (هم‌زمان با رابط کاربری) صدا می‌زد؛ هر درج و هر حذف هم
 * فهرست Room و فهرست گفتگوها را دوباره بارگذاری می‌کرد (۸۰۰ پیام ≈ ۸۰۰ درج + ۱۶۰۰ بارگذاری).
 *
 * اکنون:
 *  • کار در یک scope مستقل از صفحه روی Dispatchers.IO اجرا می‌شود (خروج از صفحه آن را قطع نمی‌کند).
 *  • هر تکه با یک applyBatch به سرویس پیامک درج می‌شود و سپس همان تکه با یک دستور
 *    DELETE … IN (…) از پایگاه‌داده برداشته می‌شود. هر تکه NonCancellable است: «توقف» فقط بین
 *    تکه‌ها اعمال می‌شود، پس پیامی نیمه‌کاره (درج‌شده ولی هنوز در قرنطینه) نمی‌ماند.
 *  • تا پایان کار، فهرست‌ها دوباره بارگذاری نمی‌شوند ([active]) و در پایان یک بار تازه می‌شوند.
 */
object BulkOps {
    enum class Kind(val verb: String, val doneVerb: String) {
        RESTORE("بازیابی", "بازیابی شد"),
        DELETE("حذف", "حذف شد"),
        DELETE_CONVERSATIONS("حذف گفتگو", "حذف شد"),
    }

    data class Progress(val kind: Kind, val done: Int, val total: Int) {
        val text: String get() = Bulk.progressText(kind.verb, done, total)
        val fraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
    }

    data class Outcome(val kind: Kind, val done: Int, val failed: Int, val total: Int, val cancelled: Boolean, val note: String? = null)

    private const val RESTORE_CHUNK = 100
    private const val DELETE_CHUNK = 500
    private const val THREAD_CHUNK = 50

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    private val _progress = MutableStateFlow<Progress?>(null)
    val progress: StateFlow<Progress?> = _progress.asStateFlow()

    private val _active = MutableStateFlow(false)

    /** true تا وقتی یک کار گروهی در جریان است (بارگذاری دوباره‌ی فهرست‌ها تا پایان آن عقب می‌افتد). */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _outcomes = MutableSharedFlow<Outcome>(extraBufferCapacity = 4)
    val outcomes: SharedFlow<Outcome> = _outcomes

    fun isRunning(): Boolean = job?.isActive == true

    /** توقف تمیز: تکه‌ی در حال اجرا کامل می‌شود و بقیه انجام نمی‌شود. */
    fun cancel() {
        job?.cancel()
    }

    private fun start(kind: Kind, block: suspend (report: (Int, Int) -> Unit) -> Outcome): Boolean {
        if (isRunning()) return false
        _active.value = true
        _progress.value = Progress(kind, 0, 0)
        job = scope.launch {
            var last = Outcome(kind, 0, 0, 0, cancelled = true)
            try {
                last = block { done, total -> _progress.value = Progress(kind, done, total) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                val p = _progress.value
                last = Outcome(kind, p?.done ?: 0, 0, p?.total ?: 0, cancelled = true)
            } catch (e: Exception) {
                val p = _progress.value
                last = Outcome(kind, p?.done ?: 0, 0, p?.total ?: 0, cancelled = false, note = "خطا: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _progress.value = null
                _active.value = false
                RefreshBus.ping()
                _outcomes.tryEmit(last)
            }
        }
        return true
    }

    /**
     * پیام‌های انتخاب‌شده‌ی یک پوشه (قرنطینه/هرزنامه/سطل) را تکه‌تکه پردازش می‌کند.
     * @param all اگر true، همه‌ی پیام‌های پوشه به‌جز [keys]؛ وگرنه فقط [keys].
     */
    private suspend fun forEachChunk(
        folder: String,
        all: Boolean,
        keys: Set<Long>,
        chunk: Int,
        report: (Int, Int) -> Unit,
        action: suspend (List<BlockedMessage>) -> Int,
    ): Pair<Int, Int> {
        val dao = Graph.repo.db.blocked()
        val total = if (all) (dao.count(folder) - keys.size).coerceAtLeast(0) else keys.size
        var done = 0
        var ok = 0
        report(0, total)
        if (all) {
            var after = -1L
            while (true) {
                coroutineContext.ensureActive()
                val page = dao.pageAfter(folder, after, chunk)
                if (page.isEmpty()) break
                after = page.last().id
                val items = page.filter { it.id !in keys }
                if (items.isNotEmpty()) ok += withContext(NonCancellable) { action(items) }
                done += items.size
                report(done, maxOf(total, done))
            }
        } else {
            for (ids in Bulk.chunks(keys.sorted(), chunk)) {
                coroutineContext.ensureActive()
                val items = dao.byIds(ids).filter { it.folder == folder }
                if (items.isNotEmpty()) ok += withContext(NonCancellable) { action(items) }
                done += ids.size
                report(done, total)
            }
        }
        return ok to total
    }

    /** بازیابی گروهی به صندوق ورودی گوشی (نیازمند پیش‌فرض بودن برنامه‌ی پیامک). */
    fun restoreBlocked(ctx: Context, folder: String, all: Boolean, keys: Set<Long>): Boolean {
        val app = ctx.applicationContext
        if (!DefaultSms.isDefault(app)) {
            _outcomes.tryEmit(Outcome(Kind.RESTORE, 0, 0, 0, cancelled = false, note = "بازیابی ممکن نشد؛ برنامه باید پیش‌فرض پیامک باشد"))
            return false
        }
        return start(Kind.RESTORE) { report ->
            val (ok, total) = forEachChunk(folder, all, keys, RESTORE_CHUNK, report) { items -> restoreChunk(app, items) }
            Outcome(Kind.RESTORE, ok, total - ok, total, cancelled = false)
        }
    }

    /** حذف دائمی گروهی از پوشه (یا خالی کردن کل پوشه با all=true و keys خالی). */
    fun deleteBlocked(folder: String, all: Boolean, keys: Set<Long>): Boolean = start(Kind.DELETE) { report ->
        val dao = Graph.repo.db.blocked()
        val (ok, total) = forEachChunk(folder, all, keys, DELETE_CHUNK, report) { items -> dao.deleteIds(items.map { it.id }) }
        Outcome(Kind.DELETE, ok, total - ok, total, cancelled = false)
    }

    /**
     * درج یک تکه در صندوق ورودی با یک applyBatch؛ فقط پیام‌هایی که واقعاً درج شدند از پوشه حذف می‌شوند.
     * @return تعداد بازیابی‌شده‌ها.
     */
    private suspend fun restoreChunk(ctx: Context, items: List<BlockedMessage>): Int {
        val cr = ctx.contentResolver
        val ok = ArrayList<Long>(items.size)
        val ops = ArrayList<ContentProviderOperation>(items.size)
        items.forEach { m -> ops += ContentProviderOperation.newInsert(Telephony.Sms.Inbox.CONTENT_URI).withValues(inboxValues(m)).build() }
        val results = try {
            cr.applyBatch(Telephony.Sms.CONTENT_URI.authority ?: "sms", ops)
        } catch (e: Exception) {
            null
        }
        if (results != null && results.size == items.size) {
            items.forEachIndexed { i, m -> if (results[i].uri != null) ok += m.id }
        } else {
            // بعضی سازنده‌ها applyBatch را برای پیامک پشتیبانی نمی‌کنند: درج تکی، همچنان بیرون از رشته‌ی اصلی
            items.forEach { m ->
                val inserted = try { cr.insert(Telephony.Sms.Inbox.CONTENT_URI, inboxValues(m)) != null } catch (e: Exception) { false }
                if (inserted) ok += m.id
            }
        }
        if (ok.isNotEmpty()) Graph.repo.db.blocked().deleteIds(ok)
        return ok.size
    }

    private fun inboxValues(m: BlockedMessage) = ContentValues().apply {
        put(Telephony.Sms.ADDRESS, m.sender)
        put(Telephony.Sms.BODY, m.body)
        put(Telephony.Sms.DATE, m.timestamp)
        put(Telephony.Sms.DATE_SENT, m.timestamp)
        put(Telephony.Sms.READ, 1)
        put(Telephony.Sms.SEEN, 1)
    }

    /** حذف گروهی گفتگوها: شناسه‌های thread با یک پیمایش پیدا و تکه‌تکه با applyBatch حذف می‌شوند. */
    fun deleteConversations(ctx: Context, keys: Set<String>): Boolean {
        val app = ctx.applicationContext
        if (!DefaultSms.isDefault(app)) {
            _outcomes.tryEmit(Outcome(Kind.DELETE_CONVERSATIONS, 0, 0, 0, cancelled = false, note = "حذف نیازمند پیش‌فرض بودن برنامه است"))
            return false
        }
        return start(Kind.DELETE_CONVERSATIONS) { report ->
            val total = keys.size
            report(0, total)
            val threads = SmsStore.threadIdsForKeys(app, keys)
            var done = 0
            var ok = 0
            for (part in Bulk.chunks(keys.toList(), THREAD_CHUNK)) {
                coroutineContext.ensureActive()
                ok += withContext(NonCancellable) { SmsStore.deleteConversationsBatch(app, part.associateWith { threads[it].orEmpty() }) }
                done += part.size
                report(done, total)
            }
            Outcome(Kind.DELETE_CONVERSATIONS, ok, total - ok, total, cancelled = false)
        }
    }
}
