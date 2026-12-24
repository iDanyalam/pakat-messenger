package com.pakat.messenger.engine

/**
 * انتخاب گروهی بدون نگه‌داشتن همه‌ی شناسه‌ها در حافظه:
 * در حالت «انتخاب همه»، فقط شناسه‌هایی که کاربر از انتخاب درآورده نگه داشته می‌شوند.
 */
data class BulkSelection<K>(
    val all: Boolean = false,
    /** اگر [all] باشد، استثناها (انتخاب‌نشده‌ها)؛ وگرنه موارد انتخاب‌شده. */
    val keys: Set<K> = emptySet(),
) {
    fun isSelected(k: K): Boolean = if (all) k !in keys else k in keys

    fun toggle(k: K): BulkSelection<K> = copy(keys = if (k in keys) keys - k else keys + k)

    /** تعداد انتخاب‌شده‌ها با دانستن تعداد کل موارد. */
    fun count(total: Int): Int = if (all) (total - keys.size).coerceAtLeast(0) else keys.size

    fun isEmpty(total: Int): Boolean = count(total) == 0

    companion object {
        fun <K> none(): BulkSelection<K> = BulkSelection()
        fun <K> everything(): BulkSelection<K> = BulkSelection(all = true)
    }
}

object Bulk {
    /** تکه‌کردن یک فهرست برای کار گروهی (پیش‌فرض ۲۰۰تایی، مثل اسکن صندوق). */
    fun <T> chunks(items: List<T>, size: Int = 200): List<List<T>> {
        require(size > 0)
        return items.chunked(size)
    }

    /** تبدیل ارقام لاتین به فارسی. */
    fun faDigits(n: Number): String = faDigits(n.toString())

    fun faDigits(s: String): String = buildString(s.length) {
        s.forEach { c -> append(if (c in '0'..'9') '۰' + (c - '0') else c) }
    }

    /** متن پیشرفت، مثلاً «در حال بازیابی ۱۲۰ از ۸۰۰…». */
    fun progressText(verb: String, done: Int, total: Int): String =
        "در حال $verb ${faDigits(done)} از ${faDigits(total)}…"
}
