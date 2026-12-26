package com.pakat.messenger.engine

/** نوع مقداری که زیر حباب پیام با یک لمس کپی می‌شود. */
enum class SmartCopyKind { OTP, PASSWORD, CARD, SHEBA }

/**
 * یک مقدار قابل کپی در متن پیام. [value] همان چیزی است که در کلیپ‌بورد می‌رود: فقط ارقام لاتین بدون
 * فاصله/خط تیره (شبا با پیشوند IR).
 */
data class SmartCopyItem(val kind: SmartCopyKind, val value: String) {
    /** کد تایید و رمز پویا در کلیپ‌بورد «حساس» علامت می‌خورند (اندروید ۱۳+ پیش‌نمایش را پنهان می‌کند). */
    val sensitive: Boolean get() = kind == SmartCopyKind.OTP || kind == SmartCopyKind.PASSWORD

    /** متن دکمه، مثل «کپی کد ۴۸۲۱۵». */
    val label: String
        get() = when (kind) {
            SmartCopyKind.OTP -> "کپی کد " + Bulk.faDigits(value)
            SmartCopyKind.PASSWORD -> "کپی رمز " + Bulk.faDigits(value)
            SmartCopyKind.CARD -> "کپی شماره کارت"
            SmartCopyKind.SHEBA -> "کپی شبا"
        }
}

/**
 * «کپی هوشمند»: پیدا کردن شماره کارت، شبا، کد تایید و رمز پویا در متن پیامک تا بدون کپی کل پیام کپی شوند.
 * کاملاً آفلاین و بدون وابستگی به اندروید.
 *
 * - کارت: ۱۶ رقم (یکجا یا چهارتایی با فاصله/خط تیره) که از آزمون Luhn بگذرد؛ کارت ستاره‌دار (*) نادیده گرفته می‌شود.
 * - شبا: IR + ۲۴ رقم (فاصله مجاز) یا ۲۴ رقم درست بعد از کلمه‌ی «شبا»؛ باید از آزمون mod-97 (ISO 13616) بگذرد.
 * - کد/رمز: عدد ۴ تا ۸ رقمی نزدیک کلمه‌های کلیدی (کد تایید، کد ورود، رمز پویا، OTP، ...)؛ نزدیک‌ترین عدد
 *   انتخاب می‌شود. مبلغ (با ریال/تومان یا بعد از مبلغ/مانده)، تاریخ، ساعت، اعداد اعشاری/سه‌رقمی‌جداشده،
 *   شماره تلفن و کارت ستاره‌دار کد حساب نمی‌شوند.
 */
object SmartCopyDetector {
    const val MAX_ITEMS = 3

    /** کلمه‌های کد تایید (پس از نرمال‌سازی TextNorm؛ «تأیید» به «تایید» و نیم‌فاصله به فاصله تبدیل می‌شود). */
    private val OTP_KEYWORDS = listOf(
        "کد تایید", "کد تأیید", "کد ورود", "کد فعالسازی", "کد فعال سازی", "کد امنیتی", "کد یکبار مصرف",
        "verification code", "code", "otp",
    )

    /** کلمه‌های رمز پویا/یکبار مصرف. */
    private val PASSWORD_KEYWORDS = listOf(
        "رمز دوم پویا", "رمز پویا", "رمز یکبار مصرف", "رمز یک بار مصرف", "رمز دوم", "password", "passcode",
    )

    private val AMOUNT_AFTER = listOf("ریال", "تومان", "rial", "irr", "toman")
    private val AMOUNT_BEFORE = listOf("مبلغ", "مانده", "موجودی", "برداشت", "واریز", "قیمت")

    /** پنجره‌ی فاصله (نویسه) از کلمه‌ی کلیدی تا عدد. */
    private const val WINDOW_AFTER = 40
    private const val WINDOW_BEFORE = 25

    // «توکن عددی»: ارقام همراه با جداکننده‌های درون‌عددی؛ کد فقط توکنی است که تماماً رقم باشد.
    // پس ۱۴۰۳/۰۹/۱۲، ۱۲:۳۰، ۱,۵۰۰,۰۰۰، ۶۰۳۷**۱۲۳۴ و ۰۹۱۲-۱۲۳-۴۵۶۷ هرگز کد حساب نمی‌شوند.
    private val NUM_TOKEN = Regex("[0-9*](?:[0-9*/:.,\\-]*[0-9*])?")
    private val CARD = Regex("(?<![0-9*])([0-9]{4})[ \\-]?([0-9]{4})[ \\-]?([0-9]{4})[ \\-]?([0-9]{4})(?![0-9*])")
    private val SHEBA_IR = Regex("(?<![a-z])ir[ ]?((?:[ \\-]?[0-9]){24})(?![ \\-]?[0-9])")
    private val SHEBA_WORD = Regex("شبا[^0-9a-z]{0,12}((?:[ \\-]?[0-9]){24})(?![ \\-]?[0-9])")

    fun detect(body: String): List<SmartCopyItem> {
        if (body.isBlank()) return emptyList()
        val t = TextNorm.normalize(body)
        val used = ArrayList<IntRange>()
        val shebas = ArrayList<Pair<Int, SmartCopyItem>>()
        val cards = ArrayList<Pair<Int, SmartCopyItem>>()

        for (re in listOf(SHEBA_IR, SHEBA_WORD)) {
            for (m in re.findAll(t)) {
                val g = m.groups[1] ?: continue
                if (used.any { it.overlaps(g.range) }) continue
                val digits = g.value.filter { it.isDigit() }
                if (digits.length == 24 && isValidSheba(digits)) {
                    used += g.range
                    shebas += g.range.first to SmartCopyItem(SmartCopyKind.SHEBA, "IR$digits")
                }
            }
        }
        for (m in CARD.findAll(t)) {
            if (used.any { it.overlaps(m.range) }) continue
            val digits = m.value.filter { it.isDigit() }
            if (digits.length == 16 && luhn(digits)) {
                used += m.range
                cards += m.range.first to SmartCopyItem(SmartCopyKind.CARD, digits)
            }
        }
        val code = findCode(t, used)

        val out = LinkedHashMap<String, SmartCopyItem>()
        code?.let { out.putIfAbsent(it.value, it) }
        cards.sortedBy { it.first }.forEach { out.putIfAbsent(it.second.value, it.second) }
        shebas.sortedBy { it.first }.forEach { out.putIfAbsent(it.second.value, it.second) }
        return out.values.take(MAX_ITEMS)
    }

    private fun IntRange.overlaps(o: IntRange) = first <= o.last && o.first <= last

    private class Keyword(val start: Int, val end: Int, val kind: SmartCopyKind)

    private fun findCode(t: String, used: List<IntRange>): SmartCopyItem? {
        val keywords = ArrayList<Keyword>()
        fun collect(list: List<String>, kind: SmartCopyKind) {
            for (k in list) {
                val nk = TextNorm.normalize(k)
                var i = t.indexOf(nk)
                while (i >= 0) {
                    val end = i + nk.length
                    // کلمه‌های لاتین باید کلمه‌ی کامل باشند (نه «barcode» یا «otpx»)
                    val latin = nk.first() in 'a'..'z'
                    val okBefore = !latin || i == 0 || !t[i - 1].isLetter()
                    val okAfter = !latin || end >= t.length || !t[end].isLetter()
                    if (okBefore && okAfter && keywords.none { it.start <= i && end <= it.end }) keywords += Keyword(i, end, kind)
                    i = t.indexOf(nk, i + 1)
                }
            }
        }
        // رمزها اول: «رمز دوم پویا» نباید با «رمز دوم» دوباره شمرده شود
        collect(PASSWORD_KEYWORDS, SmartCopyKind.PASSWORD)
        collect(OTP_KEYWORDS, SmartCopyKind.OTP)
        if (keywords.isEmpty()) return null

        val candidates = NUM_TOKEN.findAll(t).filter { m ->
            m.value.length in 4..8 && m.value.all { it.isDigit() } &&
                used.none { it.overlaps(m.range) } && !looksLikeAmount(t, m.range)
        }.toList()
        if (candidates.isEmpty()) return null

        var best: Pair<Int, SmartCopyItem>? = null
        for (k in keywords) {
            for (c in candidates) {
                val dist = when {
                    c.range.first >= k.end -> (c.range.first - k.end).takeIf { it <= WINDOW_AFTER }
                    c.range.last < k.start -> (k.start - c.range.last - 1).takeIf { it <= WINDOW_BEFORE }?.let { it + 1 } // عدد بعد از کلمه اولویت دارد
                    else -> null
                } ?: continue
                if (best == null || dist < best.first) best = dist to SmartCopyItem(k.kind, c.value)
            }
        }
        return best?.second
    }

    private fun looksLikeAmount(t: String, r: IntRange): Boolean {
        val after = t.substring(minOf(t.length, r.last + 1)).trimStart().take(8)
        if (AMOUNT_AFTER.any { after.startsWith(it) }) return true
        val before = t.substring(maxOf(0, r.first - 16), r.first)
        return AMOUNT_BEFORE.any { before.contains(it) }
    }

    /** آزمون Luhn برای شماره کارت. */
    fun luhn(digits: String): Boolean {
        if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return false
        var sum = 0
        for ((i, c) in digits.reversed().withIndex()) {
            var d = c - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    /** آزمون mod-97 (ISO 13616) برای شبای ایران؛ [digits] همان ۲۴ رقم بعد از IR است. */
    fun isValidSheba(digits: String): Boolean {
        if (digits.length != 24 || !digits.all { it in '0'..'9' }) return false
        // BBAN + «IR» (I=18, R=27) + دو رقم کنترلی
        val rearranged = digits.substring(2) + "1827" + digits.substring(0, 2)
        var rem = 0
        for (c in rearranged) rem = (rem * 10 + (c - '0')) % 97
        return rem == 1
    }
}
