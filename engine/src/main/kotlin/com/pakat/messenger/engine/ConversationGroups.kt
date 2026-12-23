package com.pakat.messenger.engine

/**
 * دسته‌بندی گفتگوهای پیامکی به گروه‌ها (مخاطبین، بانک، احراز هویت، تبلیغات و گروه‌های سفارشی).
 * این منطق خالص و مستقل از اندروید است تا در تست‌های واحد بررسی شود.
 */
object ChatGroups {
    const val ALL = "all"
    const val CONTACTS = "contacts"
    const val BANK = "bank"
    const val OTP = "otp"
    const val PROMO = "promo"

    /** گروه‌های داخلی به همین ترتیب در نوار گروه‌ها نمایش داده می‌شوند. */
    val BUILTIN: List<String> = listOf(ALL, CONTACTS, BANK, OTP, PROMO)
    val BUILTIN_SET: Set<String> = BUILTIN.toSet()

    val BANK_WORDS: List<String> = listOf(
        "بانک", "برداشت", "واریز", "موجودی", "مانده", "تراکنش", "ریال", "تومان", "انتقال", "پرداخت",
        "صورت حساب", "صورتحساب", "کارت به کارت", "حساب شما", "برداشت از حساب", "واریز به حساب",
        "گردش حساب", "سپرده", "شتاب", "خرید موفق", "خرید اینترنتی", "خرید نقدی", "برداشت نقدی",
        "اینترنت بانک", "همراه بانک", "مانده حساب", "موجودی حساب", "کارتخوان", "پایا", "ساتنا",
        "حساب بانکی", "کارت بانکی", "شماره کارت", "حساب جاری",
    )

    val BANK_SENDER_HINTS: List<String> = listOf(
        "bank", "بانک", "mellat", "melli", "saman", "parsian", "pasargad", "saderat", "tejarat",
        "refah", "sepah", "blu", "bmi", "shahr", "resalat", "keshavarzi", "maskan", "ayandeh",
        "bankino", "postbank", "sina", "sarmayeh", "karafarin", "ghavamin", "hekmat", "dey",
        "tosee", "tose", "eghtesad", "novin", "iranzamin", "enbank", "middleeast", "bam",
        "shaparak", "shetab", "sadad", "sepehr", "mabna", "asanpardakht", "behpardakht",
    )

    val OTP_WORDS: List<String> = listOf(
        "کد ورود", "رمز یکبار مصرف", "رمز یک بار مصرف", "کد تایید", "کد فعال سازی",
        "رمز پویا", "رمز دوم", "کد امنیتی", "verification code", "otp",
    )

    val PROMO_WORDS: List<String> = listOf(
        "جایزه", "برنده", "تخفیف", "فروش ویژه", "فرصت ویژه", "همین حالا", "خرید کنید",
        "رایگان", "قرعه کشی", "قرعه‌کشی", "هدیه", "کد تخفیف", "حراج", "شانس",
        "پیشنهاد ویژه", "ثبت نام کنید", "جشنواره",
    )

    /**
     * الگوی کاربر (شماره‌ی کامل، پیشوند با `*`، یا یک کلمه) با فرستنده یا متن پیام مطابقت دارد؟
     */
    fun matchesRule(address: String, body: String, rule: String): Boolean {
        val r = TextNorm.normalize(rule).trim()
        if (r.isEmpty()) return false
        if (TextNorm.senderMatches(r, TextNorm.normalizeSender(address))) return true
        return TextNorm.normalize(body).contains(r)
    }

    private fun containsAny(text: String, words: List<String>): Boolean =
        words.any { w ->
            val n = TextNorm.normalize(w).trim()
            n.isNotEmpty() && text.contains(n)
        }

    private fun looksBank(sender: String, text: String): Boolean {
        if (containsAny(text, BANK_WORDS)) return true
        if (BANK_SENDER_HINTS.any { h ->
                val n = TextNorm.normalize(h).trim()
                n.isNotEmpty() && sender.contains(n)
            }
        ) return true
        // کلمه‌های عمومی («خرید»، «کارت»، «حساب»، «مبلغ») فقط کنار نشانه‌های مالی، نشانه‌ی بانک‌اند.
        // کارت هدیه/شارژ و پیامک‌های تبلیغاتی نباید بانکی حساب شوند.
        if (text.contains("کارت هدیه") || text.contains("کارت شارژ")) return false
        val cardOrAccount = text.contains("کارت") || text.contains("حساب")
        val money = text.contains("ریال") || text.contains("تومان") || text.contains("مبلغ")
        if (text.contains("خرید") && (cardOrAccount || money)) return true
        if (text.contains("مبلغ") && cardOrAccount) return true
        return false
    }

    /**
     * گروه یک گفتگو را تعیین می‌کند.
     * ترتیب اولویت: گروه‌های سفارشی کاربر ← بانک ← احراز هویت ← تبلیغات ← مخاطبین.
     * @return نام گروه یا `null` اگر در هیچ گروهی نباشد (فقط در «همه» دیده می‌شود).
     */
    fun classify(
        address: String,
        body: String,
        isContact: Boolean,
        customGroups: Map<String, List<String>> = emptyMap(),
        promoWords: List<String> = PROMO_WORDS,
    ): String? {
        val text = TextNorm.normalize(body)
        val sender = TextNorm.normalizeSender(address)
        if (sender.isEmpty() && text.isBlank()) return null

        // ۱) گروه‌های سفارشی (نام‌هایی که جزو گروه‌های داخلی نیستند)
        customGroups.forEach { (name, rules) ->
            if (name !in BUILTIN_SET && rules.any { matchesRule(address, body, it) }) return name
        }

        fun extra(group: String): List<String> = customGroups[group].orEmpty()

        // ۲) بانک
        if (extra(BANK).any { matchesRule(address, body, it) } || looksBank(sender, text)) return BANK
        // ۳) احراز هویت
        if (extra(OTP).any { matchesRule(address, body, it) } || containsAny(text, OTP_WORDS)) return OTP
        // ۴) تبلیغات
        val promos = promoWords.ifEmpty { PROMO_WORDS }
        if (extra(PROMO).any { matchesRule(address, body, it) } || containsAny(text, promos)) return PROMO
        // ۵) مخاطبین
        if (isContact || extra(CONTACTS).any { matchesRule(address, body, it) }) return CONTACTS
        return null
    }
}
