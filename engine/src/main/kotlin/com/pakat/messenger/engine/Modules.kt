package com.pakat.messenger.engine

enum class ParamKind { TEXT, TEXT_LIST, INT, ENUM, BOOL }

/** توصیف یک پارامتر؛ رابط کاربری فرم ویرایش را به‌صورت خودکار از روی همین ساخته می‌شود. */
data class ParamSpec(
    val key: String,
    val label: String,
    val kind: ParamKind,
    val options: List<Pair<String, String>> = emptyList(),
    val default: Any? = null,
    val hint: String = "",
)

class Params(val map: Map<String, Any?>) {
    fun str(key: String, def: String = ""): String = when (val v = map[key]) {
        null -> def
        is String -> v
        is Number -> numToString(v)
        else -> v.toString()
    }

    fun double(key: String, def: Double = 0.0): Double = when (val v = map[key]) {
        is Number -> v.toDouble()
        is String -> TextNorm.normalize(v).trim().toDoubleOrNull() ?: def
        else -> def
    }

    fun int(key: String, def: Int = 0): Int = double(key, def.toDouble()).toInt()

    fun bool(key: String, def: Boolean = false): Boolean = when (val v = map[key]) {
        is Boolean -> v
        is String -> v == "true"
        else -> def
    }

    fun list(key: String): List<String> = when (val v = map[key]) {
        is List<*> -> v.mapNotNull { it?.toString() }.filter { it.isNotBlank() }
        is String -> v.split('\n').filter { it.isNotBlank() }
        else -> emptyList()
    }

    companion object {
        fun numToString(v: Number): String {
            val d = v.toDouble()
            return if (d % 1.0 == 0.0 && Math.abs(d) < 1e15) d.toLong().toString() else d.toString()
        }
    }
}

/** زمینه‌ی ارزیابی: پیامک + فهرست‌ها + مقادیر محاسبه‌شده‌ی تنبل. */
class EvalContext(val msg: SmsMessage, val lists: FilterLists) {
    val text: String = TextNorm.normalize(msg.body)
    val trimmed: String = text.trim()
    val sender: String = TextNorm.normalizeSender(msg.sender)
    val numbers: List<NumberToken> by lazy { Extract.numbers(text) }
    val urls: List<UrlToken> by lazy { Extract.urls(text) }
    val words: List<String> by lazy { text.split(Regex("\\s+")).filter { it.isNotEmpty() } }

    private fun junk(c: Char) = c.isWhitespace() || c in ".!?؟،,:;)(\"'«»-"
    fun onlyJunkBefore(index: Int): Boolean = text.substring(0, index).all { junk(it) }
    fun onlyJunkAfter(index: Int): Boolean = text.substring(index).all { junk(it) }
}

class ConditionModule(
    val type: String,
    val title: String,
    val category: String,
    val params: List<ParamSpec>,
    val eval: (Params, EvalContext) -> Boolean,
)

class ModuleRegistry {
    private val map = LinkedHashMap<String, ConditionModule>()

    fun register(m: ConditionModule): ModuleRegistry {
        map[m.type] = m
        return this
    }

    fun get(type: String): ConditionModule? = map[type]
    fun all(): List<ConditionModule> = map.values.toList()
    fun categories(): List<String> = map.values.map { it.category }.distinct()

    companion object {
        fun default(): ModuleRegistry = ModuleRegistry().also { BuiltInConditions.registerAll(it) }
    }
}

private val CMP_OPTIONS = listOf(
    "eq" to "برابر با", "gt" to "بزرگ‌تر از", "gte" to "بزرگ‌تر یا مساوی",
    "lt" to "کوچک‌تر از", "lte" to "کوچک‌تر یا مساوی", "between" to "بین دو مقدار",
)

private fun cmpSpecs(defOp: String = "gte", defValue: Int = 1) = listOf(
    ParamSpec("op", "مقایسه", ParamKind.ENUM, CMP_OPTIONS, defOp),
    ParamSpec("value", "مقدار", ParamKind.INT, default = defValue),
    ParamSpec("value2", "تا مقدار (فقط برای «بین»)", ParamKind.INT),
)

fun compareValue(p: Params, actual: Double): Boolean {
    val v = p.double("value")
    val v2 = p.double("value2", v)
    return when (p.str("op", "gte")) {
        "eq" -> actual == v
        "gt" -> actual > v
        "gte" -> actual >= v
        "lt" -> actual < v
        "lte" -> actual <= v
        "between" -> actual in minOf(v, v2)..maxOf(v, v2)
        else -> false
    }
}

private fun norm(list: List<String>) = list.map { TextNorm.normalize(it).trim() }.filter { it.isNotEmpty() }

private fun hostMatches(host: String, domain: String): Boolean {
    val d = TextNorm.normalize(domain).trim().removePrefix("www.")
    return d.isNotEmpty() && (host == d || host.endsWith(".$d"))
}

object BuiltInConditions {
    fun registerAll(r: ModuleRegistry) {
        registerText(r)
        registerNumeric(r)
        registerUrl(r)
        registerDate(r)
        registerSender(r)
    }

    private val MODE_ANY_ALL = listOf("any" to "یکی از آن‌ها", "all" to "همه‌ی آن‌ها")

    private fun registerText(r: ModuleRegistry) {
        val cat = "متن پیامک"
        r.register(ConditionModule(
            "text.contains", "متن شامل عبارت", cat,
            listOf(
                ParamSpec("values", "عبارت‌ها", ParamKind.TEXT_LIST, hint = "هر خط یک عبارت؛ * به‌عنوان wildcard مجاز است"),
                ParamSpec("mode", "حالت", ParamKind.ENUM, MODE_ANY_ALL + ("none" to "هیچ‌کدام"), "any"),
            ),
        ) { p, c ->
            val terms = p.list("values")
            if (terms.isEmpty()) false
            else when (p.str("mode", "any")) {
                "all" -> terms.all { TextNorm.containsTerm(c.text, it) }
                "none" -> terms.none { TextNorm.containsTerm(c.text, it) }
                else -> terms.any { TextNorm.containsTerm(c.text, it) }
            }
        })
        r.register(ConditionModule(
            "text.equals", "متن دقیقاً برابر با", cat,
            listOf(ParamSpec("value", "متن", ParamKind.TEXT)),
        ) { p, c -> c.trimmed == TextNorm.normalize(p.str("value")).trim() && c.trimmed.isNotEmpty() })
        r.register(ConditionModule(
            "text.startsWith", "متن شروع شود با", cat,
            listOf(ParamSpec("value", "عبارت", ParamKind.TEXT)),
        ) { p, c ->
            val t = TextNorm.normalize(p.str("value")).trim()
            t.isNotEmpty() && c.trimmed.startsWith(t)
        })
        r.register(ConditionModule(
            "text.endsWith", "متن تمام شود با", cat,
            listOf(ParamSpec("value", "عبارت", ParamKind.TEXT)),
        ) { p, c ->
            val t = TextNorm.normalize(p.str("value")).trim()
            t.isNotEmpty() && c.trimmed.endsWith(t)
        })
        r.register(ConditionModule(
            "text.wildcard", "متن مطابق الگوی Wildcard", cat,
            listOf(ParamSpec("pattern", "الگو", ParamKind.TEXT, hint = "مثلاً *جایزه* یا کد ورود* ؛ ? یعنی یک نویسه")),
        ) { p, c -> TextNorm.wildcardFullMatch(c.text, p.str("pattern")) })
        r.register(ConditionModule(
            "text.length", "طول متن (تعداد نویسه)", cat, cmpSpecs("gt", 100),
        ) { p, c -> compareValue(p, c.trimmed.length.toDouble()) })
        r.register(ConditionModule(
            "text.script", "نوع حروف متن", cat,
            listOf(ParamSpec("script", "نوع", ParamKind.ENUM,
                listOf("fa" to "فقط فارسی", "en" to "فقط انگلیسی", "mixed" to "ترکیبی"), "fa")),
        ) { p, c ->
            val fa = c.text.any { TextNorm.isPersianLetter(it) }
            val en = c.text.any { it in 'a'..'z' }
            when (p.str("script", "fa")) {
                "fa" -> fa && !en
                "en" -> en && !fa
                else -> fa && en
            }
        })
        r.register(ConditionModule(
            "text.special", "ایموجی یا کاراکتر خاص", cat,
            listOf(ParamSpec("kind", "نوع", ParamKind.ENUM,
                listOf("emoji" to "ایموجی", "special" to "کاراکتر خاص"), "emoji")),
        ) { p, c -> if (p.str("kind", "emoji") == "emoji") TextNorm.hasEmoji(c.text) else TextNorm.hasSpecialChars(c.text) })
        r.register(ConditionModule(
            "text.wordCount", "تعداد کلمات", cat, cmpSpecs("gt", 20),
        ) { p, c -> compareValue(p, c.words.size.toDouble()) })
        r.register(ConditionModule(
            "text.regex", "تطبیق با Regex", cat,
            listOf(
                ParamSpec("patterns", "الگوها", ParamKind.TEXT_LIST, hint = "هر خط یک Regex (ارقام را انگلیسی بنویسید)"),
                ParamSpec("mode", "حالت", ParamKind.ENUM, MODE_ANY_ALL, "any"),
            ),
        ) { p, c ->
            val pats = p.list("patterns")
            if (pats.isEmpty()) false
            else if (p.str("mode", "any") == "all") pats.all { SafeRegex.find(it, c.text) }
            else pats.any { SafeRegex.find(it, c.text) }
        })
        r.register(ConditionModule(
            "text.near", "عبارت‌ها در کنار یکدیگر", cat,
            listOf(
                ParamSpec("terms", "کلمات", ParamKind.TEXT_LIST, hint = "هر خط یک کلمه"),
                ParamSpec("window", "حداکثر فاصله (کلمه)", ParamKind.INT, default = 5),
            ),
        ) { p, c ->
            val terms = norm(p.list("terms"))
            val w = p.int("window", 5).coerceAtLeast(1)
            if (terms.isEmpty()) false
            else c.words.indices.any { i ->
                val slice = c.words.subList(i, minOf(c.words.size, i + w))
                terms.all { t -> slice.any { it.contains(t) } }
            }
        })
        r.register(ConditionModule(
            "text.repeated", "کلمه‌ی تکراری", cat,
            listOf(ParamSpec("min", "حداقل تکرار", ParamKind.INT, default = 3)),
        ) { p, c ->
            c.words.filter { it.length >= 2 }.groupingBy { it }.eachCount().any { it.value >= p.int("min", 3) }
        })
        r.register(ConditionModule(
            "text.promo", "شامل کلمات تبلیغاتی", cat,
            listOf(
                ParamSpec("min", "حداقل تعداد کلمه‌ی تبلیغاتی", ParamKind.INT, default = 1),
                ParamSpec("extra", "کلمات تبلیغاتی اضافه", ParamKind.TEXT_LIST, hint = "علاوه بر فهرست تبلیغاتی برنامه"),
            ),
        ) { p, c ->
            val words = (norm(c.lists.promoWords) + norm(p.list("extra"))).distinct()
            words.count { c.text.contains(it) } >= p.int("min", 1).coerceAtLeast(1)
        })
    }

    private fun registerNumeric(r: ModuleRegistry) {
        val cat = "اعداد"
        r.register(ConditionModule("num.exists", "حداقل یک عدد وجود دارد", cat, emptyList()) { _, c -> c.numbers.isNotEmpty() })
        r.register(ConditionModule(
            "num.digitsExact", "عددی با طول دقیقاً N رقم", cat,
            listOf(ParamSpec("n", "تعداد ارقام", ParamKind.INT, default = 6)),
        ) { p, c -> c.numbers.any { it.digits.length == p.int("n", 6) } })
        r.register(ConditionModule(
            "num.digitsRange", "عددی با طول بین N تا M رقم", cat,
            listOf(
                ParamSpec("min", "حداقل ارقام", ParamKind.INT, default = 3),
                ParamSpec("max", "حداکثر ارقام", ParamKind.INT, default = 7),
            ),
        ) { p, c -> c.numbers.any { it.digits.length in p.int("min", 3)..p.int("max", 7) } })
        r.register(ConditionModule(
            "num.count", "تعداد اعداد در پیامک", cat, cmpSpecs("gte", 2),
        ) { p, c -> compareValue(p, c.numbers.size.toDouble()) })
        r.register(ConditionModule(
            "num.compare", "مقدار یکی از اعداد", cat, cmpSpecs("gt", 1000),
        ) { p, c -> c.numbers.any { compareValue(p, it.value) } })
        r.register(ConditionModule(
            "num.position", "موقعیت عدد در پیامک", cat,
            listOf(
                ParamSpec("where", "موقعیت", ParamKind.ENUM, listOf("start" to "ابتدای پیامک", "end" to "انتهای پیامک"), "start"),
                ParamSpec("min", "حداقل ارقام", ParamKind.INT, default = 1),
            ),
        ) { p, c ->
            val minDigits = p.int("min", 1)
            if (p.str("where", "start") == "start") c.numbers.any { it.digits.length >= minDigits && c.onlyJunkBefore(it.start) }
            else c.numbers.any { it.digits.length >= minDigits && c.onlyJunkAfter(it.end) }
        })
        r.register(ConditionModule(
            "num.pattern", "عدد با الگوی شروع/پایان", cat,
            listOf(
                ParamSpec("prefix", "شروع با", ParamKind.TEXT),
                ParamSpec("suffix", "پایان با", ParamKind.TEXT),
            ),
        ) { p, c ->
            val pre = TextNorm.normalize(p.str("prefix")).trim()
            val suf = TextNorm.normalize(p.str("suffix")).trim()
            (pre.isNotEmpty() || suf.isNotEmpty()) &&
                c.numbers.any { it.digits.startsWith(pre) && it.digits.endsWith(suf) }
        })
    }

    private fun registerUrl(r: ModuleRegistry) {
        val cat = "لینک و URL"
        r.register(ConditionModule("url.any", "پیامک شامل لینک است", cat, emptyList()) { _, c -> c.urls.isNotEmpty() })
        r.register(ConditionModule(
            "url.scheme", "لینک با HTTP/HTTPS", cat,
            listOf(ParamSpec("scheme", "پروتکل", ParamKind.ENUM,
                listOf("any" to "هر کدام", "http" to "فقط HTTP", "https" to "فقط HTTPS"), "any")),
        ) { p, c ->
            c.urls.any {
                when (p.str("scheme", "any")) {
                    "http" -> it.raw.startsWith("http://")
                    "https" -> it.raw.startsWith("https://")
                    else -> it.hasScheme
                }
            }
        })
        r.register(ConditionModule(
            "url.shortened", "لینک کوتاه‌شده", cat,
            listOf(ParamSpec("extra", "دامنه‌های اضافه", ParamKind.TEXT_LIST, hint = "علاوه بر فهرست کوتاه‌کننده‌های برنامه")),
        ) { p, c ->
            val domains = c.lists.shorteners + p.list("extra")
            c.urls.any { u -> domains.any { hostMatches(u.host, it) } }
        })
        r.register(ConditionModule(
            "url.domain", "لینک از دامنه‌ی مشخص", cat,
            listOf(ParamSpec("domains", "دامنه‌ها", ParamKind.TEXT_LIST, hint = "مثلاً example.ir")),
        ) { p, c -> c.urls.any { u -> p.list("domains").any { hostMatches(u.host, it) } } })
        r.register(ConditionModule(
            "url.count", "تعداد لینک‌ها", cat, cmpSpecs("gte", 2),
        ) { p, c -> compareValue(p, c.urls.size.toDouble()) })
        r.register(ConditionModule(
            "url.position", "موقعیت لینک", cat,
            listOf(ParamSpec("where", "موقعیت", ParamKind.ENUM, listOf("start" to "ابتدای پیامک", "end" to "انتهای پیامک"), "end")),
        ) { p, c ->
            if (p.str("where", "end") == "start") c.urls.any { c.onlyJunkBefore(it.start) }
            else c.urls.any { c.onlyJunkAfter(it.end) }
        })
        r.register(ConditionModule(
            "url.pattern", "لینک مطابق Regex", cat,
            listOf(ParamSpec("pattern", "الگو", ParamKind.TEXT, hint = "Regex روی آدرس کامل لینک")),
        ) { p, c -> c.urls.any { SafeRegex.find(p.str("pattern"), it.raw) } })
    }

    private fun registerDate(r: ModuleRegistry) {
        val cat = "تاریخ و ساعت"
        r.register(ConditionModule("date.jalali", "تاریخ شمسی", cat, emptyList()) { _, c -> Extract.jalaliDate.containsMatchIn(c.text) })
        r.register(ConditionModule("date.gregorian", "تاریخ میلادی", cat, emptyList()) { _, c -> Extract.gregorianDate.containsMatchIn(c.text) })
        r.register(ConditionModule("date.time", "ساعت", cat, emptyList()) { _, c -> Extract.timeAny.containsMatchIn(c.text) })
        r.register(ConditionModule("date.dateTime", "تاریخ و ساعت هم‌زمان", cat, emptyList()) { _, c ->
            (Extract.jalaliDate.containsMatchIn(c.text) || Extract.gregorianDate.containsMatchIn(c.text)) &&
                Extract.timeAny.containsMatchIn(c.text)
        })
        r.register(ConditionModule(
            "date.format", "قالب مشخص تاریخ/ساعت", cat,
            listOf(ParamSpec("format", "قالب", ParamKind.ENUM, listOf(
                "ymd4" to "سال۴رقمی/ماه/روز", "ymd2" to "سال۲رقمی/ماه/روز",
                "dmy" to "روز/ماه/سال", "hm" to "ساعت:دقیقه", "hms" to "ساعت:دقیقه:ثانیه",
            ), "ymd4")),
        ) { p, c ->
            when (p.str("format", "ymd4")) {
                "ymd4" -> Regex("(?<![0-9])(?:1[34]|19|20)[0-9]{2}[/.-][0-9]{1,2}[/.-][0-9]{1,2}(?![0-9])").containsMatchIn(c.text)
                "ymd2" -> Regex("(?<![0-9])[0-9]{2}/[0-9]{2}/[0-9]{2}(?![0-9])").containsMatchIn(c.text)
                "dmy" -> Regex("(?<![0-9])[0-9]{1,2}[/.-][0-9]{1,2}[/.-](?:1[34]|19|20)[0-9]{2}(?![0-9])").containsMatchIn(c.text)
                "hm" -> Extract.timeHm.containsMatchIn(c.text)
                else -> Extract.timeHms.containsMatchIn(c.text)
            }
        })
        r.register(ConditionModule("date.bankPattern", "الگوی رایج تراکنش بانکی", cat, emptyList()) { _, c ->
            (Extract.jalaliDate.containsMatchIn(c.text) || Extract.gregorianDate.containsMatchIn(c.text)) &&
                Extract.timeAny.containsMatchIn(c.text) && c.numbers.any { it.digits.length >= 4 }
        })
    }

    private fun registerSender(r: ModuleRegistry) {
        val cat = "فرستنده"
        r.register(ConditionModule(
            "sender.equals", "فرستنده دقیقاً برابر با", cat,
            listOf(ParamSpec("value", "شماره/نام", ParamKind.TEXT)),
        ) { p, c -> TextNorm.senderMatches(p.str("value").replace("*", ""), c.sender) })
        r.register(ConditionModule(
            "sender.startsWith", "فرستنده با پیش‌شماره", cat,
            listOf(ParamSpec("value", "پیش‌شماره", ParamKind.TEXT, hint = "مثلاً 3000 یا +98910")),
        ) { p, c ->
            val v = TextNorm.normalizeSender(p.str("value"))
            v.isNotEmpty() && c.sender.startsWith(v)
        })
        r.register(ConditionModule(
            "sender.contains", "فرستنده شامل عبارت", cat,
            listOf(ParamSpec("value", "عبارت", ParamKind.TEXT)),
        ) { p, c ->
            val v = TextNorm.normalizeSender(p.str("value"))
            v.isNotEmpty() && c.sender.contains(v)
        })
        r.register(ConditionModule("sender.inWhitelist", "فرستنده در فهرست سفید", cat, emptyList()) { _, c ->
            c.lists.whitelist.any { TextNorm.senderMatches(it, c.sender) }
        })
        r.register(ConditionModule("sender.inBlacklist", "فرستنده در فهرست سیاه", cat, emptyList()) { _, c ->
            c.lists.blacklist.any { TextNorm.senderMatches(it, c.sender) }
        })
        r.register(ConditionModule("sender.unknown", "فرستنده ناشناس (ذخیره‌نشده)", cat, emptyList()) { _, c -> !c.msg.isSavedContact })
        r.register(ConditionModule(
            "sender.service", "فرستنده سرشماره‌ی خدماتی/تبلیغاتی", cat,
            listOf(ParamSpec("prefixes", "سرشماره‌ها", ParamKind.TEXT_LIST, hint = "خالی = 1000، 2000، 3000، 5000، 9000")),
        ) { p, c ->
            val prefixes = p.list("prefixes").ifEmpty { listOf("1000", "2000", "3000", "5000", "9000") }
            val s = c.sender
            s.isNotEmpty() && s.all { it.isDigit() } && !s.startsWith("0") && prefixes.any { s.startsWith(it) }
        })
        r.register(ConditionModule(
            "sender.alpha", "فرستنده با نام حرفی (مثل Bank)", cat, emptyList(),
        ) { _, c -> c.sender.any { it.isLetter() } })
        r.register(ConditionModule(
            "sender.group", "فرستنده در گروه", cat,
            listOf(ParamSpec("group", "نام گروه", ParamKind.TEXT)),
        ) { p, c ->
            val entries = c.lists.senderGroups[p.str("group")].orEmpty()
            entries.any { TextNorm.senderMatches(it, c.sender) }
        })
    }
}
