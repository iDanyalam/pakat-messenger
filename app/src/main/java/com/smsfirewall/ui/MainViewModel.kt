package com.smsfirewall.ui

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.Telephony
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smsfirewall.data.BlockedMessage
import com.smsfirewall.data.Graph
import com.smsfirewall.data.ListEntry
import com.smsfirewall.data.LogEntry
import com.smsfirewall.data.StatRow
import com.smsfirewall.engine.Rule
import com.smsfirewall.sms.ContactBook
import com.smsfirewall.sms.ContactEntry
import com.smsfirewall.sms.Conversation
import com.smsfirewall.sms.SmsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Period(val title: String, val days: Int) {
    DAY("روزانه", 1), WEEK("هفتگی", 7), MONTH("ماهانه", 30);

    fun since(): Long = System.currentTimeMillis() - days * 24L * 3600 * 1000
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = Graph.repo
    private fun <T> kotlinx.coroutines.flow.Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)

    val rules: StateFlow<List<Rule>> = repo.rules.state(emptyList())
    val listEntries: StateFlow<List<ListEntry>> = repo.listEntries.state(emptyList())
    val spam: StateFlow<List<BlockedMessage>> = repo.blocked("SPAM").state(emptyList())
    val quarantine: StateFlow<List<BlockedMessage>> = repo.blocked("QUARANTINE").state(emptyList())
    val trash: StateFlow<List<BlockedMessage>> = repo.blocked("TRASH").state(emptyList())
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
        refresh()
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

    /** خواندن دوباره‌ی پیامک‌ها و مخاطبین از گوشی (هم بلافاصله و هم با هر تغییر). */
    fun refresh() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val convs = withContext(Dispatchers.IO) { SmsStore.conversations(app) }
            val cts = withContext(Dispatchers.IO) { ContactBook.loadEntries(app) }
            conversations.value = convs
            contacts.value = cts
            smsVersion.value = smsVersion.value + 1
            defaultSmsVersion.value = defaultSmsVersion.value + 1
        }
    }

    fun saveRule(rule: Rule) = viewModelScope.launch { repo.saveRule(rule) }
    fun deleteRule(id: String) = viewModelScope.launch { repo.deleteRule(id) }
    fun setEnabled(rule: Rule, enabled: Boolean) = viewModelScope.launch { repo.setRuleEnabled(rule, enabled) }
    fun addToList(list: String, value: String) = viewModelScope.launch { repo.addToList(list, value) }
    fun removeFromList(list: String, value: String) = viewModelScope.launch { repo.removeFromList(list, value) }
    fun restorePresets() = viewModelScope.launch { repo.restorePresets() }
    fun deleteBlocked(id: Long) = viewModelScope.launch { repo.db.blocked().delete(id) }
    fun clearFolder(folder: String) = viewModelScope.launch { repo.db.blocked().clearFolder(folder) }
    fun clearLogs() = viewModelScope.launch { repo.db.logs().clear() }

    /** حذف کامل یک گروه سفارشی گفتگو. */
    fun removeChatGroup(name: String) = viewModelScope.launch {
        repo.removeList(com.smsfirewall.data.CHAT_GROUP_PREFIX + name)
    }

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
        onDone()
    }

    /** ریست کامل برنامه: همه‌ی داده‌ها و تنظیمات ظاهری به حالت اولیه برمی‌گردند. */
    fun resetApp(onDone: () -> Unit = {}) = viewModelScope.launch {
        repo.resetApp()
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
        val ok = com.smsfirewall.sms.MessageProcessor.insertIntoInbox(
            getApplication(), m.sender, m.body, System.currentTimeMillis(), m.timestamp, read = false,
        )
        if (ok) repo.db.blocked().delete(m.id)
        refresh()
        onResult(ok)
    }
}
