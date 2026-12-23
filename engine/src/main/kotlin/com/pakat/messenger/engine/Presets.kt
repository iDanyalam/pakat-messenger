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

/** قوانین آماده؛ کاربر می‌تواند فعال/غیرفعال یا ویرایششان کند. */
object Presets {
    val OTP_WORDS = listOf(
        "کد ورود", "رمز یکبار مصرف", "رمز یک بار مصرف", "کد تایید", "کد فعال سازی",
        "رمز پویا", "رمز دوم", "کد امنیتی", "verification code", "otp",
    )
    val BANK_WORDS = listOf("برداشت", "واریز", "موجودی", "مانده", "خرید", "انتقال", "پرداخت", "تراکنش", "ریال")

    fun rules(): List<Rule> = with(Dsl) {
        listOf(
            Rule(
                id = "preset-trusted", name = "فرستندگان مورد اعتماد", priority = 10, stopProcessing = true,
                description = "پیامک فرستندگان فهرست سفید همیشه مجاز است.",
                whenGroup = and(cond("sender.inWhitelist")),
                actions = listOf(act("allow")),
            ),
            Rule(
                id = "preset-otp", name = "پیامک احراز هویت", priority = 20, stopProcessing = true,
                description = "عدد ۳ تا ۷ رقمی + عبارت‌هایی مثل «کد ورود». اگر لینک کوتاه از فرستنده‌ی غیرمعتبر داشته باشد استثنا می‌شود.",
                whenGroup = and(
                    cond("num.digitsRange", "min" to 3, "max" to 7),
                    cond("text.contains", "values" to OTP_WORDS, "mode" to "any"),
                ),
                unlessGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
                actions = listOf(act("category", "name" to "احراز هویت"), act("allow")),
            ),
            Rule(
                id = "preset-bank", name = "پیامک تراکنش بانکی", priority = 30, stopProcessing = true,
                description = "تاریخ و ساعت + یکی از کلمات «برداشت»، «واریز»، «موجودی» و مانند آن.",
                whenGroup = and(
                    cond("date.dateTime"),
                    cond("text.contains", "values" to BANK_WORDS, "mode" to "any"),
                ),
                unlessGroup = and(cond("url.shortened"), cond("sender.inWhitelist", negate = true)),
                actions = listOf(act("category", "name" to "بانکی"), act("allow")),
            ),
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
            Rule(
                id = "preset-blacklist", name = "فهرست سیاه", priority = 5, stopProcessing = true,
                description = "فرستندگان فهرست سیاه به قرنطینه می‌روند.",
                whenGroup = and(cond("sender.inBlacklist")),
                actions = listOf(act("quarantine"), act("silent"), act("log", "note" to "فهرست سیاه")),
            ),
        )
    }
}
