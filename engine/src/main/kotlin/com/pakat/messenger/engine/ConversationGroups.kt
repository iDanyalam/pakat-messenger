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

/**
 * تنظیمات نمایش پوشه‌های گفتگو (گروه‌ها): ترتیب، پوشه‌های پنهان و نام دلخواه گروه‌های داخلی.
 * پوشه‌های سفارشی با نام خودشان شناخته می‌شوند و گروه‌های داخلی با کلیدشان (bank، otp و …).
 */
data class FolderMeta(
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val labels: Map<String, String> = emptyMap(),
)

/** منطق خالص مدیریت پوشه‌ها (ترتیب، نام، پنهان‌سازی، اعتبارسنجی نام) تا در تست واحد بررسی شود. */
object ChatFolders {
    const val LIST_ORDER = "chatfolder:order"
    const val LIST_HIDDEN = "chatfolder:hidden"
    const val LIST_LABEL = "chatfolder:label"
    const val META_PREFIX = "chatfolder:"

    /** قالب ذخیره‌ی الگوهای پوشه‌ی سفارشی در list_entries: chatgroup:<نام پوشه> ← الگو. */
    const val GROUP_PREFIX = "chatgroup:"

    val DEFAULT_LABELS: Map<String, String> = linkedMapOf(
        ChatGroups.ALL to "همه",
        ChatGroups.CONTACTS to "مخاطبین",
        ChatGroups.BANK to "بانک",
        ChatGroups.OTP to "احراز هویت",
        ChatGroups.PROMO to "تبلیغات",
    )

    fun isBuiltin(key: String): Boolean = key in ChatGroups.BUILTIN_SET

    /** نام نمایشی یک پوشه. */
    fun label(key: String, meta: FolderMeta): String =
        meta.labels[key]?.takeIf { it.isNotBlank() } ?: DEFAULT_LABELS[key] ?: key

    /**
     * همه‌ی پوشه‌ها به ترتیب نمایش: «همه» همیشه اول، سپس ترتیب ذخیره‌شده،
     * و پوشه‌هایی که در ترتیب ذخیره‌شده نیستند (گروه‌های داخلی به ترتیب پیش‌فرض، سپس سفارشی‌ها الفبایی).
     */
    fun orderedKeys(customNames: Collection<String>, meta: FolderMeta): List<String> {
        val customs = customNames.filter { it.isNotBlank() && !isBuiltin(it) }
        val all = LinkedHashSet<String>().apply {
            addAll(ChatGroups.BUILTIN)
            addAll(customs.sorted())
        }
        val result = LinkedHashSet<String>()
        result += ChatGroups.ALL
        meta.order.forEach { if (it in all) result += it }
        result += all
        return result.toList()
    }

    /** پوشه‌های قابل نمایش در نوار بالای گفتگوها («همه» هرگز پنهان نمی‌شود). */
    fun visibleKeys(customNames: Collection<String>, meta: FolderMeta): List<String> =
        orderedKeys(customNames, meta).filter { it == ChatGroups.ALL || it !in meta.hidden }

    /** جابه‌جایی یک پوشه به بالا (delta=-1) یا پایین (delta=+1). «همه» جابه‌جا نمی‌شود. */
    fun move(customNames: Collection<String>, meta: FolderMeta, key: String, delta: Int): FolderMeta {
        val keys = orderedKeys(customNames, meta).toMutableList()
        val i = keys.indexOf(key)
        val j = i + delta
        if (key == ChatGroups.ALL || i < 0 || j < 1 || j >= keys.size) return meta
        keys.removeAt(i)
        keys.add(j, key)
        return meta.copy(order = keys)
    }

    fun setHidden(meta: FolderMeta, key: String, hidden: Boolean): FolderMeta {
        if (key == ChatGroups.ALL) return meta
        return meta.copy(hidden = if (hidden) meta.hidden + key else meta.hidden - key)
    }

    /** تغییر نام نمایشی گروه داخلی (نام خالی یا برابر پیش‌فرض یعنی بازگشت به پیش‌فرض). */
    fun setLabel(meta: FolderMeta, key: String, label: String): FolderMeta {
        val l = label.trim()
        val labels = if (l.isEmpty() || l == DEFAULT_LABELS[key]) meta.labels - key else meta.labels + (key to l)
        return meta.copy(labels = labels)
    }

    /** تغییر نام پوشه‌ی سفارشی: جایگاه و وضعیت پنهان بودنش حفظ می‌شود. */
    fun rename(meta: FolderMeta, old: String, new: String): FolderMeta {
        if (old == new) return meta
        return meta.copy(
            order = meta.order.map { if (it == old) new else it }.distinct(),
            hidden = meta.hidden.map { if (it == old) new else it }.toSet(),
            labels = meta.labels - old,
        )
    }

    fun remove(meta: FolderMeta, key: String): FolderMeta =
        meta.copy(order = meta.order - key, hidden = meta.hidden - key, labels = meta.labels - key)

    /**
     * حذف ارجاع به پوشه‌هایی که دیگر وجود ندارند (ردیف‌های یتیم ترتیب/پنهان/نام).
     * گروه‌های داخلی همیشه معتبرند. این کار مانع می‌شود که یک نسخه‌ی قدیمیِ تنظیمات
     * (مثلاً از یک پنجره‌ی باز) پوشه‌ی حذف‌شده را دوباره در پایگاه‌داده بنویسد.
     */
    fun prune(meta: FolderMeta, customNames: Collection<String>): FolderMeta {
        val valid = HashSet<String>(ChatGroups.BUILTIN_SET).apply { addAll(customNames) }
        return FolderMeta(
            order = meta.order.filter { it in valid },
            hidden = meta.hidden.filter { it in valid }.toSet(),
            labels = meta.labels.filterKeys { it in ChatGroups.BUILTIN_SET },
        )
    }

    /** آیا ردیف (نام فهرست، مقدار) از list_entries به پوشه‌ی سفارشی [key] تعلق دارد؟ */
    fun rowBelongsTo(listName: String, value: String, key: String): Boolean {
        val k = key.trim()
        if (k.isEmpty() || isBuiltin(k)) return false
        return when {
            // نام‌های قدیمی ممکن است فاصله‌ی اضافه داشته باشند
            listName.startsWith(GROUP_PREFIX) -> listName.removePrefix(GROUP_PREFIX).trim() == k
            listName == LIST_ORDER -> value.substringAfter('|', "").trim() == k
            listName == LIST_HIDDEN -> value.trim() == k
            listName == LIST_LABEL -> value.substringBefore('|').trim() == k
            else -> false
        }
    }

    /**
     * همه‌ی ردیف‌هایی که باید برای حذف دائمی پوشه‌ی سفارشی [key] پاک شوند
     * (الگوها، ترتیب، پنهان بودن و نام). برای گروه‌های داخلی چیزی برنمی‌گرداند؛ آن‌ها فقط پنهان می‌شوند.
     */
    fun <T> rowsToDelete(rows: List<T>, key: String, listName: (T) -> String, value: (T) -> String): List<T> =
        rows.filter { rowBelongsTo(listName(it), value(it), key) }

    /**
     * اعتبارسنجی نام پوشه.
     * @param editing کلید پوشه‌ای که ویرایش می‌شود (برای پوشه‌ی جدید `null`).
     * @return پیام خطا یا `null` اگر نام مجاز است.
     */
    fun validateName(name: String, customNames: Collection<String>, meta: FolderMeta, editing: String? = null): String? {
        val n = name.trim()
        if (n.isEmpty()) return "نام پوشه را وارد کنید"
        if (n.length > 40) return "نام پوشه حداکثر ۴۰ نویسه است"
        val norm = TextNorm.normalize(n).trim()
        if (editing == null || !isBuiltin(editing)) {
            if (isBuiltin(n)) return "این نام رزرو شده است؛ نام دیگری انتخاب کنید"
        }
        val taken = orderedKeys(customNames, meta).filter { it != editing }.flatMap { k ->
            listOfNotNull(label(k, meta), if (isBuiltin(k)) null else k)
        }
        if (taken.any { TextNorm.normalize(it).trim() == norm }) return "پوشه‌ای با این نام وجود دارد"
        return null
    }

    /** مرتب‌کردن گروه‌های سفارشی بر اساس ترتیب پوشه‌ها؛ در دسته‌بندی، پوشه‌ی بالاتر اولویت دارد. */
    fun <V> orderGroups(groups: Map<String, V>, meta: FolderMeta): Map<String, V> {
        val order = orderedKeys(groups.keys, meta)
        val out = LinkedHashMap<String, V>()
        order.forEach { k -> groups[k]?.let { out[k] = it } }
        groups.forEach { (k, v) -> if (k !in out) out[k] = v }
        return out
    }

    /** تبدیل تنظیمات پوشه‌ها به ردیف‌های (نام فهرست، مقدار) برای ذخیره. */
    fun encode(meta: FolderMeta): List<Pair<String, String>> = buildList {
        meta.order.forEachIndexed { i, k -> add(LIST_ORDER to i.toString().padStart(4, '0') + "|" + k) }
        meta.hidden.forEach { add(LIST_HIDDEN to it) }
        meta.labels.forEach { (k, l) -> add(LIST_LABEL to "$k|$l") }
    }

    fun decode(rows: List<Pair<String, String>>): FolderMeta {
        val order = rows.filter { it.first == LIST_ORDER }
            .mapNotNull { (_, v) ->
                val i = v.indexOf('|')
                if (i <= 0) null else (v.substring(0, i).toIntOrNull() ?: Int.MAX_VALUE) to v.substring(i + 1)
            }
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
        val hidden = rows.filter { it.first == LIST_HIDDEN }.map { it.second }.toSet()
        val labels = rows.filter { it.first == LIST_LABEL }.mapNotNull { (_, v) ->
            val i = v.indexOf('|')
            if (i <= 0) null else v.substring(0, i) to v.substring(i + 1)
        }.toMap()
        return FolderMeta(order, hidden, labels)
    }
}
