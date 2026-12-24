package com.pakat.messenger.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** هر قانون به‌صورت JSON ذخیره می‌شود تا افزودن شرط/اقدام جدید نیاز به مهاجرت دیتابیس نداشته باشد. */
@Entity(tableName = "rules")
data class RuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean,
    val priority: Int,
    val json: String,
)

@Entity(tableName = "list_entries", indices = [Index(value = ["listName", "value"], unique = true)])
data class ListEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listName: String,
    val value: String,
)

const val FOLDER_SPAM = "SPAM"
const val FOLDER_QUARANTINE = "QUARANTINE"
const val FOLDER_TRASH = "TRASH"

@Entity(tableName = "blocked")
data class BlockedMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val body: String,
    val timestamp: Long,
    val folder: String,
    val category: String?,
    val ruleName: String?,
    val explanation: String,
    /** زمان انتقال به این پوشه (برای پاک‌سازی خودکار ۳۰ روزه؛ مستقل از تاریخ اصلی پیام). */
    @ColumnInfo(defaultValue = "0") val blockedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "logs")
data class LogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val sender: String,
    val disposition: String,
    val category: String?,
    val rules: String,
    val note: String,
)

data class StatRow(
    @ColumnInfo(name = "disposition") val disposition: String,
    @ColumnInfo(name = "category") val category: String?,
    @ColumnInfo(name = "cnt") val cnt: Int,
)

@Dao
interface RuleDao {
    @Query("SELECT * FROM rules ORDER BY priority ASC, name ASC")
    fun observeAll(): Flow<List<RuleEntity>>

    @Query("SELECT * FROM rules ORDER BY priority ASC, name ASC")
    suspend fun getAll(): List<RuleEntity>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun get(id: String): RuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(r: RuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<RuleEntity>)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM rules")
    suspend fun clear()
}

@Dao
interface ListDao {
    @Query("SELECT * FROM list_entries ORDER BY id ASC")
    fun observeAll(): Flow<List<ListEntry>>

    @Query("SELECT * FROM list_entries ORDER BY id ASC")
    suspend fun getAll(): List<ListEntry>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(e: ListEntry)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAll(list: List<ListEntry>)

    @Query("DELETE FROM list_entries WHERE listName = :list AND value = :value")
    suspend fun remove(list: String, value: String)

    @Query("DELETE FROM list_entries WHERE listName = :list")
    suspend fun removeList(list: String)

    /** حذف همه‌ی فهرست‌هایی که نامشان با [prefix] شروع می‌شود (بدون حساسیت به % و _). */
    @Query("DELETE FROM list_entries WHERE substr(listName, 1, length(:prefix)) = :prefix")
    suspend fun removeListsWithPrefix(prefix: String)

    @Query("DELETE FROM list_entries WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>): Int

    @Query("DELETE FROM list_entries")
    suspend fun clear()
}

@Dao
interface BlockedDao {
    @Query("SELECT * FROM blocked WHERE folder = :folder ORDER BY timestamp DESC")
    fun observe(folder: String): Flow<List<BlockedMessage>>

    @Insert
    suspend fun insert(m: BlockedMessage): Long

    @Query("DELETE FROM blocked WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM blocked WHERE folder = :folder")
    suspend fun count(folder: String): Int

    /** یک صفحه از پیام‌های پوشه به ترتیب شناسه (برای کار گروهی تکه‌تکه، بدون بارگذاری همه در حافظه). */
    @Query("SELECT * FROM blocked WHERE folder = :folder AND id > :after ORDER BY id ASC LIMIT :limit")
    suspend fun pageAfter(folder: String, after: Long, limit: Int): List<BlockedMessage>

    @Query("SELECT * FROM blocked WHERE id IN (:ids) ORDER BY id ASC")
    suspend fun byIds(ids: List<Long>): List<BlockedMessage>

    /** حذف یک تکه در یک دستور (و یک تراکنش). */
    @Query("DELETE FROM blocked WHERE id IN (:ids)")
    suspend fun deleteIds(ids: List<Long>): Int

    @Query("DELETE FROM blocked WHERE folder = :folder")
    suspend fun clearFolder(folder: String)

    @Query("DELETE FROM blocked WHERE folder IN ('TRASH', 'SPAM') AND blockedAt < :before")
    suspend fun purgeTrashBefore(before: Long)

    @Query("DELETE FROM blocked")
    suspend fun clearAll()
}

@Dao
interface LogDao {
    @Insert
    suspend fun insert(e: LogEntry)

    @Query("SELECT * FROM logs ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<LogEntry>>

    @Query("SELECT disposition AS disposition, category AS category, COUNT(*) AS cnt FROM logs WHERE timestamp >= :since GROUP BY disposition, category")
    fun statsSince(since: Long): Flow<List<StatRow>>

    @Query("DELETE FROM logs WHERE timestamp < :before")
    suspend fun purgeBefore(before: Long)

    @Query("DELETE FROM logs")
    suspend fun clear()
}

@Database(
    entities = [RuleEntity::class, ListEntry::class, BlockedMessage::class, LogEntry::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun rules(): RuleDao
    abstract fun lists(): ListDao
    abstract fun blocked(): BlockedDao
    abstract fun logs(): LogDao
}

/** نسخه‌ی ۲: ستون blockedAt برای پاک‌سازی خودکار سطل و هرزنامه. */
val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
    override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE blocked ADD COLUMN blockedAt INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE blocked SET blockedAt = timestamp")
    }
}
