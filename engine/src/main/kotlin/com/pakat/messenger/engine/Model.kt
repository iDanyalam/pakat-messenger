package com.pakat.messenger.engine

/** پیامک ورودی که موتور روی آن تصمیم می‌گیرد. */
data class SmsMessage(
    val sender: String,
    val body: String,
    val timestamp: Long = 0L,
    /** آیا فرستنده در مخاطبین گوشی ذخیره شده است؟ (توسط لایه‌ی اندروید پر می‌شود) */
    val isSavedContact: Boolean = false,
)

enum class LogicOp { AND, OR, NOT }

/** گره‌ی درخت شرط‌ها: یا یک گروه منطقی است یا یک شرط تکی. */
sealed interface Node {
    val enabled: Boolean
}

data class Group(
    val op: LogicOp,
    val children: List<Node>,
    override val enabled: Boolean = true,
    val label: String = "",
) : Node

data class Condition(
    val type: String,
    val params: Map<String, Any?> = emptyMap(),
    override val enabled: Boolean = true,
    val negate: Boolean = false,
) : Node

data class ActionSpec(
    val type: String,
    val params: Map<String, Any?> = emptyMap(),
)

/**
 * یک قانون: IF [whenGroup] (UNLESS [unlessGroup]) THEN [actions].
 * عدد کوچک‌تر در [priority] یعنی اولویت بالاتر.
 */
data class Rule(
    val id: String,
    val name: String,
    val whenGroup: Group,
    val actions: List<ActionSpec>,
    val unlessGroup: Group? = null,
    val enabled: Boolean = true,
    val priority: Int = 100,
    val stopProcessing: Boolean = false,
    val description: String = "",
)

val DEFAULT_SHORTENERS: Set<String> = linkedSetOf(
    "bit.ly", "tinyurl.com", "t.co", "cutt.ly", "rb.gy", "is.gd", "goo.gl", "ow.ly",
    "buff.ly", "shorturl.at", "tiny.cc", "s.id", "v.gd", "t.ly", "lnkd.in", "rebrand.ly",
)

val DEFAULT_PROMO_WORDS: List<String> = listOf(
    "جایزه", "برنده", "تخفیف", "فروش ویژه", "فرصت ویژه", "همین حالا", "خرید کنید",
    "رایگان", "قرعه کشی", "قرعه‌کشی", "هدیه", "کد تخفیف", "حراج", "شانس", "لغو 11", "لغو۱۱",
    "پیشنهاد ویژه", "ثبت نام کنید", "جشنواره",
)

/** فهرست‌های قابل ویرایش توسط کاربر. */
data class FilterLists(
    val whitelist: Set<String> = emptySet(),
    val blacklist: Set<String> = emptySet(),
    val shorteners: Set<String> = DEFAULT_SHORTENERS,
    val promoWords: List<String> = DEFAULT_PROMO_WORDS,
    val senderGroups: Map<String, Set<String>> = emptyMap(),
)

data class RuleSet(
    val rules: List<Rule> = emptyList(),
    val lists: FilterLists = FilterLists(),
    val schemaVersion: Int = 1,
)
