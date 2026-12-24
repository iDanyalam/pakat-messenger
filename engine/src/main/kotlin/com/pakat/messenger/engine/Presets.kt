package com.pakat.messenger.engine

/** ابزار کوچک برای ساخت سریع قوانین در کد و تست. */
object Dsl {
    fun cond(type: String, vararg params: Pair<String, Any?>, negate: Boolean = false) =
        Condition(type, params.toMap(), negate = negate)

    fun and(vararg n: Node) = Group(LogicOp.AND, n.toList())
    fun or(vararg n: Node) = Group(LogicOp.OR, n.toList())
    fun not(vararg n: Node) = Group(LogicOp.NOT, n.toList())
    fun act(type: String, vararg params: Pair<String, Any?>) = ActionSpec(type, params.toMap())
}

/**
 * حالت‌های آماده‌ی فیلتر. هر حالت فقط قوانین آماده (شناسه‌ی `preset-…`) را تعیین می‌کند؛
 * قوانینی که کاربر خودش ساخته در هیچ حالتی دست نمی‌خورند.
 */
enum class FilterMode(val id: String, val title: String, val description: String) {
    SIMPLE(
        "simple", "ساده",
        "کم‌ترین سخت‌گیری: فقط تبلیغ‌های آشکار (لینک همراه چند کلمه‌ی تبلیغاتی) و فهرست سیاه کنار گذاشته می‌شوند.",
    ),
    ADVANCED(
        "advanced", "پیشرفته",
        "حالت پیش‌فرض و متعادل: لینک کوتاه از فرستنده‌ی نامعتبر هرزنامه، تبلیغ همراه لینک قرنطینه و تبلیغ بی‌لینک بی‌صدا می‌شود.",
    ),
    STRICT(
        "strict", "سخت‌گیرانه",
        "بیشترین سخت‌گیری: جز مخاطبین، فهرست سفید، بانک و کد ورود، پیام همه‌ی فرستنده‌های ناشناس به قرنطینه می‌رود و لینک از ناشناس‌ها مسدود است.",
    );

    companion object {
        val DEFAULT = ADVANCED
        fun fromId(id: String?): FilterMode? = values().firstOrNull { it.id == id }
    }
}

/** قوانین آماده؛ کاربر می‌تواند فعال/غیرفعال یا ویرایششان کند. */
object Presets {
    val OTP_WORDS = listOf(
        "کد ورود", "رمز یکبار مصرف", "رمز یک بار مصرف", "کد تایید", "کد فعال سازی",
        "رمز پویا", "رمز دوم", "کد امنیتی", "verification code", "otp",
    )
    val BANK_WORDS = listOf("برداشت", "واریز", "موجودی", "مانده", "خرید", "انتقال", "پرداخت", "تراکنش", "ریال")

    /** پیشوند شناسه‌ی قوانین آماده. */
    const val ID_PREFIX = "preset-"

    /** قوانین آماده‌ی حالت پیش‌فرض («پیشرفته»). */
    fun rules(): List<Rule> = rulesFor(FilterMode.DEFAULT)

    /** شناسه‌ی همه‌ی قوانین آماده در همه‌ی حالت‌ها. */
    val ALL_IDS: Set<String> by lazy { FilterMode.values().flatMap { m -> rulesFor(m).map { it.id } }.toSet() }

    fun isPreset(id: String): Boolean = id in ALL_IDS || id.startsWith(ID_PREFIX)

    /** قوانین آماده‌ی یک حالت. */
    fun rulesFor(mode: FilterMode): List<Rule> = when (mode) {
        FilterMode.ADVANCED -> advanced()
        FilterMode.SIMPLE -> simple()
        FilterMode.STRICT -> strict()
    }

    /**
     * فهرست کامل قوانین پس از رفتن به حالت [mode]:
     * قوانین کاربر همان‌طور می‌مانند، قوانین آماده با نسخه‌ی این حالت جایگزین می‌شوند
     * و قوانین آماده‌ای که در این حالت نیستند حذف می‌شوند.
     */
    fun applyMode(current: List<Rule>, mode: FilterMode): List<Rule> =
        current.filterNot { isPreset(it.id) } + rulesFor(mode)

    /** شناسه‌ی قوانینی که با رفتن به حالت [mode] حذف می‌شوند (قوانین آماده‌ای که در آن حالت نیستند). */
    fun idsToRemove(current: List<Rule>, mode: FilterMode): List<String> {
        val keep = rulesFor(mode).map { it.id }.toSet()
        return current.filter { isPreset(it.id) && it.id !in keep }.map { it.id }
    }

    /**
     * تعداد قوانین آماده‌ای که با رفتن به حالت [mode] تغییر می‌کنند، اضافه یا حذف می‌شوند.
     * صفر یعنی قوانین فعلی دقیقاً همان حالت‌اند.
     */
    fun changeCount(current: List<Rule>, mode: FilterMode): Int {
        val now = current.filter { isPreset(it.id) }.associateBy { it.id }
        val target = rulesFor(mode).associateBy { it.id }
        return (now.keys + target.keys).count { id ->
            val a = now[id]
            val b = target[id]
            a == null || b == null || !sameRule(a, b)
        }
    }

    /** اگر قوانین آماده‌ی فعلی دقیقاً یکی از حالت‌ها باشند همان را برمی‌گرداند؛ وگرنه `null` (سفارشی). */
    fun detectMode(current: List<Rule>): FilterMode? =
        FilterMode.values().firstOrNull { changeCount(current, it) == 0 }

    /** مقایسه‌ی دو قانون مستقل از نوع عددها (Int/Long) پس از ذخیره در JSON. */
    fun sameRule(a: Rule, b: Rule): Boolean = RuleJson.ruleToJson(a) == RuleJson.ruleToJson(b)

    private fun trusted() = with(Dsl) {
        Rule(
            id = "preset-trusted", name = "فرستندگان مورد اعتماد", priority = 10, stopProcessing = true,
            description = "پیامک فرستندگان فهرست سفید همیشه مجاز است.",
            whenGroup = and(cond("sender.inWhitelist")),
            actions = listOf(act("allow")),
        )
    }

    private fun otp() = with(Dsl) {
        Rule(
            id = "preset-otp", name = "پیامک احراز هویت", priority = 20, stopProcessing = true,
            description = "عدد ۳ تا ۷ رقمی + عبارت‌هایی مثل «کد ورود». اگر لینک کوتاه از فرستنده‌ی غیرمعتبر داشته باشد استثنا می‌شود.",
            whenGroup = and(
                cond("num.digitsRange", "min" to 3, "max" to 7),
                cond("text.contains", "values" to OTP_WORDS, "mode" to "any"),
            ),
            unlessGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
            actions = listOf(act("category", "name" to "احراز هویت"), act("allow")),
        )
    }

    private fun bank() = with(Dsl) {
        Rule(
            id = "preset-bank", name = "پیامک تراکنش بانکی", priority = 30, stopProcessing = true,
            description = "تاریخ و ساعت + یکی از کلمات «برداشت»، «واریز»، «موجودی» و مانند آن.",
            whenGroup = and(
                cond("date.dateTime"),
                cond("text.contains", "values" to BANK_WORDS, "mode" to "any"),
            ),
            unlessGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
            actions = listOf(act("category", "name" to "بانکی"), act("allow")),
        )
    }

    private fun blacklist() = with(Dsl) {
        Rule(
            id = "preset-blacklist", name = "فهرست سیاه", priority = 5, stopProcessing = true,
            description = "فرستندگان فهرست سیاه به قرنطینه می‌روند.",
            whenGroup = and(cond("sender.inBlacklist")),
            actions = listOf(act("quarantine"), act("silent"), act("log", "note" to "فهرست سیاه")),
        )
    }

    /** حالت «پیشرفته»: دقیقاً همان مجموعه‌ی پیش‌فرض نسخه‌های قبلی. */
    private fun advanced(): List<Rule> = with(Dsl) {
        listOf(
            trusted(),
            otp(),
            bank(),
            Rule(
                id = "preset-short-link", name = "لینک کوتاه از فرستنده‌ی نامعتبر", priority = 40,
                description = "لینک کوتاه‌شده و فرستنده در فهرست سفید نیست ← هرزنامه.",
                whenGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("spam"), act("silent"), act("log", "note" to "لینک کوتاه")),
            ),
            Rule(
                id = "preset-promo-link", name = "تبلیغ همراه لینک", priority = 50, enabled = true,
                description = "لینک + کلمات تبلیغاتی + فرستنده‌ی غیرمعتبر ← قرنطینه.",
                whenGroup = and(
                    cond("url.any"),
                    cond("text.promo", "min" to 1),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("quarantine"), act("silent"), act("log", "note" to "تبلیغ همراه لینک")),
            ),
            Rule(
                id = "preset-promo-text", name = "تبلیغ بدون لینک", priority = 60,
                description = "حداقل دو کلمه‌ی تبلیغاتی ← دسته‌ی تبلیغاتی و اعلان بی‌صدا.",
                whenGroup = and(
                    cond("text.promo", "min" to 2),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("mute")),
            ),
            blacklist(),
        )
    }

    /** حالت «ساده»: فقط تبلیغ آشکار؛ بقیه‌ی پیام‌ها دست نمی‌خورند. */
    private fun simple(): List<Rule> = with(Dsl) {
        listOf(
            trusted(),
            otp(),
            bank(),
            Rule(
                id = "preset-short-link", name = "لینک کوتاه از فرستنده‌ی نامعتبر", priority = 40, enabled = false,
                description = "در حالت ساده خاموش است؛ با روشن کردن، لینک کوتاه از فرستنده‌ی نامعتبر به قرنطینه می‌رود.",
                whenGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("quarantine"), act("silent"), act("log", "note" to "لینک کوتاه")),
            ),
            Rule(
                id = "preset-promo-link", name = "تبلیغ آشکار همراه لینک", priority = 50,
                description = "لینک + حداقل دو کلمه‌ی تبلیغاتی + فرستنده‌ی غیرمعتبر ← قرنطینه.",
                whenGroup = and(
                    cond("url.any"),
                    cond("text.promo", "min" to 2),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("quarantine"), act("silent"), act("log", "note" to "تبلیغ همراه لینک")),
            ),
            Rule(
                id = "preset-promo-text", name = "تبلیغ بدون لینک", priority = 60,
                description = "حداقل سه کلمه‌ی تبلیغاتی ← فقط دسته‌ی تبلیغاتی (اعلان عادی می‌ماند).",
                whenGroup = and(
                    cond("text.promo", "min" to 3),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی")),
            ),
            blacklist(),
        )
    }

    /** حالت «سخت‌گیرانه»: هر فرستنده‌ی ناشناس جز بانک و کد ورود قرنطینه می‌شود. */
    private fun strict(): List<Rule> = with(Dsl) {
        listOf(
            trusted(),
            otp(),
            bank(),
            Rule(
                id = "preset-short-link", name = "لینک کوتاه از فرستنده‌ی نامعتبر", priority = 40,
                description = "لینک کوتاه‌شده و فرستنده در فهرست سفید نیست ← هرزنامه.",
                whenGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("spam"), act("silent"), act("log", "note" to "لینک کوتاه")),
            ),
            Rule(
                id = "preset-unknown-link", name = "لینک از فرستنده‌ی ناشناس", priority = 45, stopProcessing = true,
                description = "هر لینکی از فرستنده‌ای که در مخاطبین یا فهرست سفید نیست ← هرزنامه.",
                whenGroup = and(
                    cond("url.any"),
                    cond("sender.unknown"),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("spam"), act("silent"), act("log", "note" to "لینک از ناشناس")),
            ),
            Rule(
                id = "preset-promo-link", name = "تبلیغ همراه لینک", priority = 50,
                description = "لینک + کلمات تبلیغاتی + فرستنده‌ی غیرمعتبر ← قرنطینه.",
                whenGroup = and(
                    cond("url.any"),
                    cond("text.promo", "min" to 1),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("quarantine"), act("silent"), act("log", "note" to "تبلیغ همراه لینک")),
            ),
            Rule(
                id = "preset-promo-text", name = "تبلیغ بدون لینک", priority = 60,
                description = "حتی یک کلمه‌ی تبلیغاتی از فرستنده‌ی غیرمعتبر ← قرنطینه.",
                whenGroup = and(
                    cond("text.promo", "min" to 1),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("category", "name" to "تبلیغاتی"), act("quarantine"), act("silent")),
            ),
            Rule(
                id = "preset-unknown-sender", name = "فرستنده‌ی ناشناس", priority = 90,
                description = "پیام فرستنده‌ای که در مخاطبین یا فهرست سفید نیست (جز بانک و کد ورود) ← قرنطینه.",
                whenGroup = and(
                    cond("sender.unknown"),
                    cond("sender.inWhitelist", negate = true),
                ),
                actions = listOf(act("quarantine"), act("silent"), act("log", "note" to "فرستنده‌ی ناشناس")),
            ),
            blacklist(),
        )
    }
}
