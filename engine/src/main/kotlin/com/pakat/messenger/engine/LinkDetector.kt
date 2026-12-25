package com.pakat.messenger.engine

/** نوع لینکی که در متن پیام پیدا شده است. */
enum class LinkType { URL, EMAIL, PHONE }

/**
 * یک لینک در متن پیام.
 * @param start اندیس شروع در متن اصلی (شامل)
 * @param end اندیس پایان در متن اصلی (غیرشامل)
 * @param text همان بخشی از متن که لینک شده (بدون علامت‌های نگارشی انتهایی)
 * @param target نشانی‌ای که باز می‌شود: https://… ، mailto:… یا tel:… (ارقام فارسی/عربی به لاتین تبدیل شده‌اند)
 */
data class DetectedLink(
    val start: Int,
    val end: Int,
    val text: String,
    val type: LinkType,
    val target: String,
) {
    /** دامنه‌ی لینک (برای نمایش برجسته در پنجره‌ی تأیید)؛ برای ایمیل دامنه‌ی بعد از @ و برای تلفن خود شماره. */
    val host: String
        get() = when (type) {
            LinkType.URL -> LinkDetector.hostOf(target)
            LinkType.EMAIL -> target.removePrefix("mailto:").substringAfter('@').lowercase()
            LinkType.PHONE -> target.removePrefix("tel:")
        }
}

/**
 * تشخیص لینک‌ها در متن پیامک (منطق خالص و مستقل از اندروید تا در تست واحد بررسی شود).
 *
 * - نشانی‌های http/https، نشانی‌هایی که با www. شروع می‌شوند و دامنه‌های بدون پیشوند با پسوند شناخته‌شده
 *   (مثل example.com، yun.ir/abc، bit.ly/x)
 * - ایمیل (mailto:)
 * - شماره تلفن با ارقام لاتین، فارسی یا عربی (tel:)؛ فقط شماره‌های کامل (۰۹۱۲…، +۹۸…، ۰۰۹۸…) تا کد تایید،
 *   مبلغ، شماره‌ی کارت و شماره‌ی حساب لینک نشوند.
 * - علامت‌های نگارشی انتهایی (، . ) ؟ ! « » …) جزو لینک نیستند؛ پرانتز بسته فقط وقتی جزو لینک است که
 *   پرانتز بازِ متناظرش هم داخل لینک باشد.
 */
object LinkDetector {
    /** پسوندهای دامنه‌ای که بدون http:// هم لینک حساب می‌شوند (برای جلوگیری از لینک شدن «۲.۷.۱» یا «file.txt»). */
    val BARE_TLDS: Set<String> = setOf(
        "ir", "com", "net", "org", "io", "me", "co", "info", "biz", "app", "dev", "xyz", "ly", "gl", "link",
        "site", "online", "shop", "store", "top", "ai", "tv", "us", "uk", "de", "fr", "ru", "tr", "ae", "eu",
        "cc", "club", "website", "tech", "cloud", "vip", "icu", "tk", "ml", "ga", "cf", "gq", "su", "ws", "pw",
        "fm", "gg", "nl", "ch", "ca", "edu", "gov", "mobi",
    )

    // نویسه‌هایی که داخل نشانی می‌آیند (هر چیزی جز فاصله و چند جداکننده‌ی آشکار)
    private const val URL_CHARS = "[^\\s<>\"«»\\u200B\\u200E\\u200F\\u202A-\\u202E]"
    private const val TLD_ALT = "[a-z]{2,24}"

    private val SCHEME_URL = Regex("(?i)(?<![a-z0-9])https?://$URL_CHARS+")
    private val WWW_URL = Regex("(?i)(?<![a-z0-9@._/-])www\\.$URL_CHARS+")
    private val BARE_DOMAIN = Regex(
        "(?i)(?<![a-z0-9@._/:-])((?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+($TLD_ALT))" +
            "(?![a-z0-9-])(?::\\d{1,5})?(?:[/?#]$URL_CHARS*)?",
    )
    private val EMAIL = Regex("(?i)(?<![a-z0-9._%+-])[a-z0-9][a-z0-9._%+-]*@(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}(?![a-z0-9-])")

    private const val DIGIT = "[0-9\\u06F0-\\u06F9\\u0660-\\u0669]"
    private val PHONE = Regex("(?<![0-9\\u06F0-\\u06F9\\u0660-\\u0669a-zA-Z+/_.-])(?:\\+|00|$DIGIT)$DIGIT*(?:[ \\-]?$DIGIT+)*")

    /** علامت‌هایی که اگر انتهای نشانی باشند جزو آن نیستند. */
    private const val TRAILING = ".,;:!?،؛؟!…»«\"'’”)]}>*_-~\u060C\u061B\u061F\u066B\u066C\u06D4"

    fun detect(text: String): List<DetectedLink> {
        if (text.isEmpty()) return emptyList()
        val candidates = ArrayList<Pair<Int, DetectedLink>>() // اولویت ← لینک

        SCHEME_URL.findAll(text).forEach { m ->
            trimUrl(text, m.range.first, m.range.last + 1)?.let { (s, e) ->
                val raw = text.substring(s, e)
                if (raw.substringAfter("://").isNotEmpty()) candidates += 0 to DetectedLink(s, e, raw, LinkType.URL, lowerScheme(raw))
            }
        }
        EMAIL.findAll(text).forEach { m ->
            val raw = m.value.trimEnd('.')
            candidates += 1 to DetectedLink(m.range.first, m.range.first + raw.length, raw, LinkType.EMAIL, "mailto:$raw")
        }
        WWW_URL.findAll(text).forEach { m ->
            trimUrl(text, m.range.first, m.range.last + 1)?.let { (s, e) ->
                val raw = text.substring(s, e)
                if (raw.length > 4 && hostOf("https://$raw").contains('.')) {
                    candidates += 2 to DetectedLink(s, e, raw, LinkType.URL, "https://$raw")
                }
            }
        }
        BARE_DOMAIN.findAll(text).forEach { m ->
            val tld = m.groupValues[2].lowercase()
            val domain = m.groupValues[1]
            if (tld in BARE_TLDS && domain.substringBeforeLast('.').any { it.isLetter() }) {
                trimUrl(text, m.range.first, m.range.last + 1)?.let { (s, e) ->
                    val raw = text.substring(s, e)
                    if (raw.length >= domain.trimEnd('.').length && raw.contains('.')) {
                        candidates += 3 to DetectedLink(s, e, raw, LinkType.URL, "https://$raw")
                    }
                }
            }
        }
        PHONE.findAll(text).forEach { m ->
            phonesIn(m.value).forEach { (s, e) ->
                val raw = m.value.substring(s, e)
                val target = phoneTarget(raw) ?: return@forEach
                candidates += 4 to DetectedLink(m.range.first + s, m.range.first + e, raw, LinkType.PHONE, target)
            }
        }

        // حذف هم‌پوشانی‌ها: اول شروع زودتر، بعد اولویت بالاتر، بعد طولانی‌تر
        val sorted = candidates.sortedWith(
            compareBy<Pair<Int, DetectedLink>>({ it.second.start }, { it.first }, { -(it.second.end - it.second.start) }),
        )
        val out = ArrayList<DetectedLink>()
        var lastEnd = 0
        for ((_, link) in sorted) {
            if (link.start >= lastEnd && link.end > link.start) {
                out += link
                lastEnd = link.end
            }
        }
        return out
    }

    /** علامت‌های انتهایی را حذف می‌کند؛ پرانتز/کروشه‌ی بسته اگر جفتش داخل نشانی باشد می‌ماند. */
    private fun trimUrl(text: String, start: Int, endExclusive: Int): Pair<Int, Int>? {
        var e = endExclusive
        while (e > start) {
            val c = text[e - 1]
            if (c !in TRAILING) break
            val open = when (c) { ')' -> '('; ']' -> '['; '}' -> '{'; else -> null }
            if (open != null) {
                val part = text.substring(start, e)
                if (part.count { it == open } >= part.count { it == c }) break
            }
            e--
        }
        return if (e > start) start to e else null
    }

    private fun lowerScheme(url: String): String {
        val i = url.indexOf("://")
        return if (i > 0) url.substring(0, i).lowercase() + url.substring(i) else url
    }

    /** دامنه‌ی یک نشانی (بدون پیشوند، نام کاربری، درگاه و مسیر)، با حروف کوچک. */
    fun hostOf(url: String): String {
        var t = url
        val i = t.indexOf("://")
        if (i >= 0) t = t.substring(i + 3)
        t = t.takeWhile { it != '/' && it != '?' && it != '#' }
        t = t.substringAfterLast('@')
        t = t.substringBefore(':')
        return t.lowercase()
    }

    /** تبدیل ارقام فارسی و عربی به لاتین. */
    fun latinDigits(s: String): String = buildString(s.length) {
        s.forEach { c ->
            append(
                when (c) {
                    in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                    in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                    else -> c
                },
            )
        }
    }

    private fun isDigitChar(c: Char): Boolean = c in '0'..'9' || c in '\u06F0'..'\u06F9' || c in '\u0660'..'\u0669'

    /**
     * یک رشته‌ی عدد/فاصله/خط‌تیره ممکن است چند عدد کنار هم باشد («۰۹۱۲۱۲۳۴۵۶۷ ۱۲ بهمن» یا دو شماره پشت سر هم)؛
     * بازه‌های شماره‌ی معتبر را از چپ به راست پیدا می‌کند: زودترین شروع و بلندترین طول.
     */
    private fun phonesIn(run: String): List<Pair<Int, Int>> {
        val starts = ArrayList<Int>()
        val ends = ArrayList<Int>()
        for (i in run.indices) {
            val c = run[i]
            val prevDigit = i > 0 && isDigitChar(run[i - 1])
            if ((c == '+' && i == 0) || (isDigitChar(c) && !prevDigit && !(i > 0 && run[i - 1] == '+'))) starts += i
            if (isDigitChar(c) && (i + 1 == run.length || !isDigitChar(run[i + 1]))) ends += i + 1
        }
        val out = ArrayList<Pair<Int, Int>>()
        var from = 0
        for (s in starts) {
            if (s < from) continue
            val e = ends.filter { it > s }.sortedDescending().firstOrNull { phoneTarget(run.substring(s, it)) != null } ?: continue
            out += s to e
            from = e
        }
        return out
    }

    /**
     * فقط شماره‌های تلفن کامل لینک می‌شوند تا کد تایید، مبلغ، شماره‌ی کارت و حساب لینک نشوند:
     * با ۰ (نه ۰۰) دقیقاً ۱۱ رقم (۰۹۱۲۱۲۳۴۵۶۷ یا ۰۲۱۱۲۳۴۵۶۷۸)، با + بین ۱۰ تا ۱۵ رقم، با ۰۰ بین ۱۲ تا ۱۷ رقم.
     */
    fun phoneTarget(raw: String): String? {
        val t = latinDigits(raw)
        val digits = t.filter { it.isDigit() }
        val ok = when {
            t.startsWith("+") -> digits.length in 10..15
            t.startsWith("00") -> digits.length in 12..17
            t.startsWith("0") -> digits.length == 11
            else -> false
        }
        if (!ok) return null
        return "tel:" + (if (t.startsWith("+")) "+" else "") + digits
    }
}

/** تصمیم ایمنی برای باز کردن لینک‌ها: کی پیش از باز شدن پنجره‌ی تأیید نشان داده شود. */
object LinkSafety {
    /**
     * فرستنده‌ی بانکی شناخته‌شده؟ فقط فرستنده‌های حرفی (نام ثبت‌شده مثل «BankMellat»)؛ شماره‌ی معمولی
     * حتی اگر متنش شبیه پیام بانک باشد قابل اعتماد نیست (فیشینگ معمولاً از شماره‌ی شخصی می‌آید).
     */
    fun isBankSender(address: String): Boolean {
        val s = TextNorm.normalizeSender(address)
        if (s.isEmpty() || !s.any { it.isLetter() }) return false
        return ChatGroups.BANK_SENDER_HINTS.any { h ->
            val n = TextNorm.normalize(h).trim()
            n.isNotEmpty() && s.contains(n)
        }
    }

    /**
     * آیا پیش از باز کردن لینک باید تأیید گرفته شود؟
     * @param fromQuarantine پیام در قرنطینه، هرزنامه یا سطل است
     * @param outgoing پیام را خود کاربر فرستاده
     */
    fun needsConfirm(address: String, isContact: Boolean, fromQuarantine: Boolean, outgoing: Boolean = false): Boolean {
        if (fromQuarantine) return true
        if (outgoing) return false
        if (isContact) return false
        if (isBankSender(address)) return false
        return true
    }
}
