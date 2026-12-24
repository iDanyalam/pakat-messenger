package com.pakat.messenger.ui

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.Graph
import com.pakat.messenger.data.ListEntry
import com.pakat.messenger.data.LogEntry
import com.pakat.messenger.data.StatRow
import com.pakat.messenger.engine.Rule
import com.pakat.messenger.sms.BulkOps
import com.pakat.messenger.sms.ContactBook
import com.pakat.messenger.sms.ContactEntry
import com.pakat.messenger.sms.Conversation
import com.pakat.messenger.sms.SmsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Period(val title: String, val days: Int) {
    DAY("روزانه", 1), WEEK("هفتگی", 7), MONTH("ماهانه", 30);

    fun since(): Long = System.currentTimeMillis() - days * 24L * 3600 * 1000
}

private const val PREF_FILTER_MODE = "filter_mode"

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Graph.repo
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)

    val rules: StateFlow<List<Rule>> = repo.rules.state(emptyList())
    val listEntries: StateFlow<List<ListEntry>> = repo.listEntries.state(emptyList())
    /**
     * فهرست هر پوشه؛ در طول یک کار گروهی، آخرین فهرست ثابت می‌ماند (هر تکه باعث بارگذاری و
     * رسم دوباره‌ی کل فهرست نمی‌شود) و در پایان کار یک بار تازه می‌شود.
     */
    private fun blockedFolder(folder: String) =
        BulkOps.active.flatMapLatest { busy -> if (busy) kotlinx.coroutines.flow.emptyFlow<List<BlockedMessage>>() else repo.blocked(folder) }

    val spam: StateFlow<List<BlockedMessage>> = blockedFolder("SPAM").state(emptyList())
    val quarantine: StateFlow<List<BlockedMessage>> = blockedFolder("QUARANTINE").state(emptyList())
    val trash: StateFlow<List<BlockedMessage>> = blockedFolder("TRASH").state(emptyList())

    /** پیشرفت کار گروهی در جریان (null = کاری در جریان نیست). */
    val bulkProgress: StateFlow<BulkOps.Progress?> = BulkOps.progress
    val recentLogs: StateFlow<List<LogEntry>> = repo.recentLogs(100).state(emptyList())

    val period = MutableStateFlow(Period.DAY)
    val stats: StateFlow<List<StatRow>> = period.flatMapLatest { repo.statsSince(it.since()) }.state(emptyList())

    /** گفتگوهای پیامکی (realtime؛ با تغییر دیتابیس SMS یا مخاطبین به‌روز می‌شود). */
    val conversations = MutableStateFlow<List<Conversation>>(emptyList())

    /** مخاطبین ذخیره‌شده در گوشی. */
    val contacts = MutableStateFlow<List<ContactEntry>>(emptyList())

    /** با هر بار به‌روزرسانی پیامک‌ها/مخاطبین زیاد می‌شود (برای صفحه‌ی گفتگو). */
    val smsVersion = MutableStateFlow(0)

    /** با هر بار تغییر «برنامه‌ی پیش‌فرض پیامک» در تنظیمات همگام می‌شود. */
    val defaultSmsVersion = MutableStateFlow(0)

    /**
     * درخواست‌های به‌روزرسانی (از observer، اعلان، صفحه‌ها و ...) در یک صف ادغام می‌شوند:
     * چند سیگنال پشت‌سرهم فقط یک بار خواندن انجام می‌دهد و خواندن قدیمی با سیگنال جدید لغو می‌شود.
     * قبلاً هر سیگنال یک خواندن کامل موازی از صندوق پیامک راه می‌انداخت که علت اصلی کندی بود.
     */
    private val refreshRequests = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
        extraBufferCapacity = 1,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    /** true تا وقتی اولین بارگذاری فهرست گفتگوها تمام نشده. */
    val loading = MutableStateFlow(true)

    /** آیا فرستنده‌های قدیمی‌تری برای بارگذاری هست؟ */
    val hasMore = MutableStateFlow(false)
    private val loadingMore = MutableStateFlow(false)

    /** تعداد فرستنده‌هایی که الان نگه داشته می‌شوند (با اسکرول ۵۰تا ۵۰تا زیاد می‌شود). */
    @Volatile private var wanted = SmsStore.PAGE_SIZE

    /** جمع کل پیام‌های خوانده‌نشده (دقیق، مستقل از صفحه‌بندی). */
    val unreadTotal = MutableStateFlow(0)

    /** نتایج جستجو در کل تاریخچه (null یعنی جستجو فعال نیست). */
    val searchResults = MutableStateFlow<List<Conversation>?>(null)
    private var searchJob: kotlinx.coroutines.Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            refresh()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            if (uri?.toString()?.contains("contact", ignoreCase = true) == true) ContactBook.invalidate()
            refresh()
        }
    }

    private var observing = false

    init {
        viewModelScope.launch {
            repo.seedIfNeeded(app)
            repo.purgeOld()
        }
        registerObservers()
        startRefreshLoop()
        // اولین بارگذاری بدون تأخیر
        viewModelScope.launch { loadNow() }
    }

    private fun registerObservers() {
        if (observing) return
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer)
            resolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, observer)
            observing = true
        } catch (e: Exception) {
            // در صورت خطا، به‌روزرسانی دستی و onResume همچنان کار می‌کند
        }
    }

    override fun onCleared() {
        if (observing) {
            try {
                getApplication<Application>().contentResolver.unregisterContentObserver(observer)
            } catch (e: Exception) {
            }
        }
        super.onCleared()
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun startRefreshLoop() {
        viewModelScope.launch {
            refreshRequests
                .debounce(150)
                .collectLatest {
                    // در طول کار گروهی، هر درج/حذف یک سیگنال می‌فرستد؛ بارگذاری تا پایان کار عقب می‌افتد
                    BulkOps.active.first { busy -> !busy }
                    loadNow()
                }
        }
    }

    private suspend fun loadNow() {
        val app = getApplication<Application>()
        val (page, cts) = withContext(Dispatchers.IO) { SmsStore.conversations(app, wanted) to ContactBook.loadEntries(app) }
        val total = withContext(Dispatchers.IO) { SmsStore.unreadByKey(app).values.sum() }
        conversations.value = page.items
        hasMore.value = page.hasMore
        unreadTotal.value = total
        contacts.value = cts
        loading.value = false
        smsVersion.value = smsVersion.value + 1
        defaultSmsVersion.value = defaultSmsVersion.value + 1
    }

    /** وضعیت اسکن کامل صندوق (null = در حال اجرا نیست). */
    val scanProgress = MutableStateFlow<com.pakat.messenger.sms.InboxScanner.Progress?>(null)
    val scanResult = MutableStateFlow<com.pakat.messenger.sms.InboxScanner.Result?>(null)
    private var scanJob: kotlinx.coroutines.Job? = null

    /** اسکن همه‌ی پیام‌های گوشی با فیلترهای فعلی. */
    fun startScan() {
        if (scanJob?.isActive == true) return
        scanResult.value = null
        scanJob = viewModelScope.launch {
            val app = getApplication<Application>()
            try {
                val r = withContext(Dispatchers.IO) {
                    com.pakat.messenger.sms.InboxScanner.scan(app) { p -> scanProgress.value = p }
                }
                scanResult.value = r
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                scanResult.value = com.pakat.messenger.sms.InboxScanner.Result(-1, 0, 0, 0, emptyMap())
            } finally {
                scanProgress.value = null
                refresh()
            }
        }
    }

    fun cancelScan() { scanJob?.cancel() }
    fun clearScanResult() { scanResult.value = null }

    /** بارگذاری ۵۰ فرستنده‌ی بعدی (قبل از رسیدن کاربر به انتهای فهرست صدا زده می‌شود). */
    fun loadMore() {
        if (!hasMore.value || loadingMore.value) return
        loadingMore.value = true
        viewModelScope.launch {
            try {
                wanted = conversations.value.size + SmsStore.PAGE_SIZE
                val app = getApplication<Application>()
                val page = withContext(Dispatchers.IO) { SmsStore.conversations(app, wanted) }
                conversations.value = page.items
                hasMore.value = page.hasMore
            } finally {
                loadingMore.value = false
            }
        }
    }

    /** جستجو در کل پیام‌ها (با کمی تأخیر تا با هر حرف تایپ‌شده کوئری اجرا نشود). */
    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) { searchResults.value = null; return }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(250)
            val app = getApplication<Application>()
            searchResults.value = withContext(Dispatchers.IO) { SmsStore.search(app, query) }
        }
    }

    /** خواندن دوباره‌ی پیامک‌ها و مخاطبین از گوشی (ادغام‌شده و بدون اجرای موازی). */
    fun refresh() {
        refreshRequests.tryEmit(Unit)
    }

    fun saveRule(rule: Rule) = viewModelScope.launch { repo.saveRule(rule) }
    fun deleteRule(id: String) = viewModelScope.launch { repo.deleteRule(id) }
    fun setEnabled(rule: Rule, enabled: Boolean) = viewModelScope.launch { repo.setRuleEnabled(rule, enabled) }
    fun addToList(list: String, value: String) = viewModelScope.launch { repo.addToList(list, value) }
    fun removeFromList(list: String, value: String) = viewModelScope.launch { repo.removeFromList(list, value) }
    /** بازگردانی قوانین آماده‌ی حالت انتخاب‌شده (قوانین کاربر دست نمی‌خورند). */
    fun restorePresets() = viewModelScope.launch { repo.restorePresets(filterMode.value) }

    private val appPrefs = app.getSharedPreferences("app", android.content.Context.MODE_PRIVATE)

    /** آخرین حالت آماده‌ی فیلتر که کاربر انتخاب کرده (ساده/پیشرفته/سخت‌گیرانه). */
    val filterMode = MutableStateFlow(
        com.pakat.messenger.engine.FilterMode.fromId(appPrefs.getString(PREF_FILTER_MODE, null))
            ?: com.pakat.messenger.engine.FilterMode.DEFAULT,
    )

    private fun saveFilterMode(mode: com.pakat.messenger.engine.FilterMode) {
        filterMode.value = mode
        appPrefs.edit().putString(PREF_FILTER_MODE, mode.id).apply()
    }

    /** رفتن به یک حالت آماده: فقط قوانین آماده عوض می‌شوند و انتخاب ذخیره می‌شود. */
    fun applyFilterMode(mode: com.pakat.messenger.engine.FilterMode, onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.applyFilterMode(mode)
        saveFilterMode(mode)
        onDone()
    }

    /** ایجاد یا ویرایش پوشه‌ی گفتگو. */
    fun saveChatFolder(oldKey: String?, name: String, patterns: List<String>, hidden: Boolean? = null, onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.saveChatFolder(oldKey, name, patterns, hidden)
        onDone()
    }

    fun deleteChatFolder(name: String) = viewModelScope.launch { repo.deleteChatFolder(name) }

    fun saveFolderMeta(meta: com.pakat.messenger.engine.FolderMeta) = viewModelScope.launch { repo.saveFolderMeta(meta) }
    fun deleteBlocked(id: Long) = viewModelScope.launch { repo.db.blocked().delete(id) }

    /** خالی کردن کل پوشه (تکه‌تکه و با نمایش پیشرفت). */
    fun clearFolder(folder: String) = BulkOps.deleteBlocked(folder, all = true, keys = emptySet())

    /** بازیابی گروهی؛ all=true یعنی همه‌ی پوشه به‌جز keys. */
    fun restoreSelected(folder: String, all: Boolean, keys: Set<Long>) = BulkOps.restoreBlocked(getApplication(), folder, all, keys)

    /** حذف گروهی؛ all=true یعنی همه‌ی پوشه به‌جز keys. */
    fun deleteSelected(folder: String, all: Boolean, keys: Set<Long>) = BulkOps.deleteBlocked(folder, all, keys)

    /** حذف چند گفتگو بیرون از رشته‌ی اصلی، با نمایش پیشرفت. */
    fun deleteConversations(keys: Set<String>) = BulkOps.deleteConversations(getApplication(), keys)

    fun cancelBulk() = BulkOps.cancel()
    fun clearLogs() = viewModelScope.launch { repo.db.logs().clear() }

    /** حذف کامل یک گروه سفارشی گفتگو. */
    fun removeChatGroup(name: String) = deleteChatFolder(name)

    /** علامت‌زدن همه‌ی پیام‌های خوانده‌نشده به‌عنوان خوانده‌شده (نیازمند پیش‌فرض بودن برنامه‌ی پیامک). */
    fun markAllRead(onResult: (Int) -> Unit = {}) = viewModelScope.launch {
        val app = getApplication<Application>()
        val changed = withContext(Dispatchers.IO) { SmsStore.markAllRead(app) }
        refresh()
        onResult(changed)
    }

    /** ریست فیلترها: قوانین و فهرست‌ها به حالت پیش‌فرض برمی‌گردند. */
    fun resetFilters(onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.resetFilters()
        saveFilterMode(com.pakat.messenger.engine.FilterMode.DEFAULT)
        onDone()
    }

    /** ریست کامل برنامه: همه‌ی داده‌ها و تنظیمات ظاهری به حالت اولیه برمی‌گردند. */
    fun resetApp(onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.resetApp()
        saveFilterMode(com.pakat.messenger.engine.FilterMode.DEFAULT)
        UiSettings.resetAppearance()
        refresh()
        onDone()
    }

    fun export(onDone: (String) -> Unit) = viewModelScope.launch { onDone(repo.exportJson()) }

    fun import(text: String, replace: Boolean, onResult: (Result<Int>) -> Unit) = viewModelScope.launch {
        onResult(runCatching { repo.importJson(text, replace) })
    }

    /** برگرداندن پیامک قرنطینه‌شده به صندوق ورودی (فقط وقتی برنامه پیش‌فرض SMS است). */
    fun restore(m: BlockedMessage, onResult: (Boolean) -> Unit) = viewModelScope.launch {
        // درج در سرویس پیامک یک فراخوانی بین‌فرآیندی است و نباید روی رشته‌ی اصلی اجرا شود
        val ok = withContext(Dispatchers.IO) {
            com.pakat.messenger.sms.MessageProcessor.insertIntoInbox(
                getApplication(), m.sender, m.body, m.timestamp, m.timestamp, read = true,
            )
        }
        if (ok) repo.db.blocked().delete(m.id)
        refresh()
        onResult(ok)
    }
}
