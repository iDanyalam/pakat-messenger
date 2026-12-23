package com.pakat.messenger.data

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import com.pakat.messenger.engine.DEFAULT_PROMO_WORDS
import com.pakat.messenger.engine.DEFAULT_SHORTENERS
import com.pakat.messenger.engine.FilterLists
import com.pakat.messenger.engine.Presets
import com.pakat.messenger.engine.Rule
import com.pakat.messenger.engine.RuleEngine
import com.pakat.messenger.engine.RuleJson
import com.pakat.messenger.engine.RuleSet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

const val LIST_WHITE = "whitelist"
const val LIST_BLACK = "blacklist"
const val LIST_SHORT = "shorteners"
const val LIST_PROMO = "promo"
const val GROUP_PREFIX = "group:"

/** قالب ذخیره‌ی گروه‌های سفارشی گفتگوها در جدول list_entries: chatgroup:<نام گروه> ← الگو (شماره/کلمه). */
const val CHAT_GROUP_PREFIX = "chatgroup:"

/** گروه‌های سفارشی گفتگوها را از فهرست‌های ذخیره‌شده استخراج می‌کند. */
fun customChatGroups(entries: List<ListEntry>): Map<String, List<String>> =
    entries.filter { it.listName.startsWith(CHAT_GROUP_PREFIX) }
        .groupBy({ it.listName.removePrefix(CHAT_GROUP_PREFIX) }, { it.value })

private const val DB_NAME = "pakat-messenger.db"

object Graph {
    lateinit var appContext: Context
        private set
    lateinit var db: AppDatabase
        private set
    val engine = RuleEngine()
    val repo: Repository by lazy { Repository(db) }

    @Volatile
    private var ready = false

    fun init(context: Context) {
        if (ready) return
        synchronized(this) {
            if (ready) return
            appContext = context.applicationContext
            // انتقال پایگاه‌داده از نام قدیمی (نسخه‌های ≤ 2.6.0) بدون از دست رفتن داده
            val newDb = appContext.getDatabasePath(DB_NAME)
            val oldDb = appContext.getDatabasePath("smsfirewall.db")
            if (!newDb.exists() && oldDb.exists()) {
                listOf("", "-wal", "-shm", "-journal").forEach { sfx ->
                    val f = java.io.File(oldDb.path + sfx)
                    if (f.exists()) f.renameTo(java.io.File(newDb.path + sfx))
                }
            }
            db = Room.databaseBuilder(appContext, AppDatabase::class.java, DB_NAME).addMigrations(MIGRATION_1_2).build()
            ready = true
        }
    }
}

class Repository(val db: AppDatabase) {
    val rules: Flow<List<Rule>> = db.rules().observeAll().map { list ->
        list.mapNotNull { runCatching { RuleJson.ruleFromJson(it.json) }.getOrNull() }
    }
    val listEntries: Flow<List<ListEntry>> = db.lists().observeAll()
    fun blocked(folder: String) = db.blocked().observe(folder)
    fun recentLogs(limit: Int) = db.logs().observeRecent(limit)
    fun statsSince(since: Long) = db.logs().statsSince(since)

    fun buildLists(entries: List<ListEntry>): FilterLists {
        val by = entries.groupBy { it.listName }
        fun values(name: String) = by[name].orEmpty().map { it.value }
        return FilterLists(
            whitelist = values(LIST_WHITE).toSet(),
            blacklist = values(LIST_BLACK).toSet(),
            shorteners = values(LIST_SHORT).toSet(),
            promoWords = values(LIST_PROMO),
            senderGroups = by.filterKeys { it.startsWith(GROUP_PREFIX) }
                .mapKeys { it.key.removePrefix(GROUP_PREFIX) }
                .mapValues { e -> e.value.map { it.value }.toSet() },
        )
    }

    suspend fun loadRuleSet(): RuleSet {
        val rules = db.rules().getAll().mapNotNull { runCatching { RuleJson.ruleFromJson(it.json) }.getOrNull() }
        return RuleSet(rules, buildLists(db.lists().getAll()))
    }

    private fun toEntity(r: Rule) = RuleEntity(r.id, r.name, r.enabled, r.priority, RuleJson.ruleToJson(r))

    suspend fun saveRule(rule: Rule) = db.rules().upsert(toEntity(rule))
    suspend fun deleteRule(id: String) = db.rules().delete(id)
    suspend fun setRuleEnabled(rule: Rule, enabled: Boolean) = saveRule(rule.copy(enabled = enabled))

    suspend fun addToList(list: String, value: String) {
        val v = value.trim()
        if (v.isNotEmpty()) db.lists().add(ListEntry(listName = list, value = v))
    }

    suspend fun removeFromList(list: String, value: String) = db.lists().remove(list, value)

    /** حذف کامل یک فهرست (مثلاً همه‌ی الگوهای یک گروه سفارشی گفتگو). */
    suspend fun removeList(list: String) = db.lists().removeList(list)

    /** بار اول: قوانین آماده و فهرست‌های پیش‌فرض را در دیتابیس می‌ریزد تا کاربر بتواند ویرایششان کند. */
    suspend fun seedIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences("app", Context.MODE_PRIVATE)
        if (prefs.getBoolean("seeded_v1", false)) return
        db.withTransaction {
            db.rules().upsertAll(Presets.rules().map { toEntity(it) })
            db.lists().addAll(DEFAULT_SHORTENERS.map { ListEntry(listName = LIST_SHORT, value = it) })
            db.lists().addAll(DEFAULT_PROMO_WORDS.map { ListEntry(listName = LIST_PROMO, value = it) })
        }
        prefs.edit().putBoolean("seeded_v1", true).apply()
    }

    suspend fun restorePresets() = db.rules().upsertAll(Presets.rules().map { toEntity(it) })

    /** بازنشانی فیلترها و فهرست‌ها به حالت پیش‌فرض (بدون دست‌زدن به قرنطینه، گزارش‌ها و تنظیمات ظاهری). */
    suspend fun resetFilters() {
        db.withTransaction {
            db.rules().clear()
            db.lists().clear()
            seedDefaults()
        }
    }

    /** بازنشانی کامل برنامه: قوانین، فهرست‌ها، قرنطینه/هرزنامه/سطل حذف و گزارش‌ها پاک و پیش‌فرض‌ها دوباره ساخته می‌شوند. */
    suspend fun resetApp() {
        db.withTransaction {
            db.rules().clear()
            db.lists().clear()
            db.blocked().clearAll()
            db.logs().clear()
            seedDefaults()
        }
    }

    private suspend fun seedDefaults() {
        db.rules().upsertAll(Presets.rules().map { toEntity(it) })
        db.lists().addAll(DEFAULT_SHORTENERS.map { ListEntry(listName = LIST_SHORT, value = it) })
        db.lists().addAll(DEFAULT_PROMO_WORDS.map { ListEntry(listName = LIST_PROMO, value = it) })
    }

    suspend fun exportJson(): String = RuleJson.toJson(loadRuleSet())

    /** @return تعداد قوانین واردشده. در صورت خطا RuleJson.FormatException پرتاب می‌شود. */
    suspend fun importJson(text: String, replace: Boolean): Int {
        val set = RuleJson.parse(text)
        db.withTransaction {
            if (replace) {
                db.rules().clear()
                db.lists().clear()
            }
            db.rules().upsertAll(set.rules.map { toEntity(it) })
            val l = set.lists
            val entries = buildList {
                l.whitelist.forEach { add(ListEntry(listName = LIST_WHITE, value = it)) }
                l.blacklist.forEach { add(ListEntry(listName = LIST_BLACK, value = it)) }
                l.shorteners.forEach { add(ListEntry(listName = LIST_SHORT, value = it)) }
                l.promoWords.forEach { add(ListEntry(listName = LIST_PROMO, value = it)) }
                l.senderGroups.forEach { (g, vs) -> vs.forEach { add(ListEntry(listName = GROUP_PREFIX + g, value = it)) } }
            }
            db.lists().addAll(entries)
        }
        return set.rules.size
    }

    suspend fun purgeOld() {
        val now = System.currentTimeMillis()
        db.blocked().purgeTrashBefore(now - 30L * 24 * 3600 * 1000)
        db.logs().purgeBefore(now - 120L * 24 * 3600 * 1000)
    }
}
