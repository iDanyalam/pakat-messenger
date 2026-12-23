package com.pakat.messenger.engine

import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

/** نرمال‌سازی متن فارسی/عربی قبل از ارزیابی شرط‌ها. */
object TextNorm {
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            when (ch) {
                in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
                in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
                '\u064A', '\u0649' -> sb.append('\u06CC') // ي ى -> ی
                '\u0643' -> sb.append('\u06A9') // ك -> ک
                '\u0623', '\u0625', '\u0671' -> sb.append('\u0627') // أ إ ٱ -> ا
                '\u066C' -> sb.append(',') // ٬
                '\u066B' -> sb.append('.') // ٫
                '\u0640', '\u064B', '\u064C', '\u064D', '\u064E', '\u064F', '\u0650', '\u0651', '\u0652' -> {}
                '\u200C' -> sb.append(' ') // نیم‌فاصله
                '\u200D', '\u200E', '\u200F', '\u202A', '\u202B', '\u202C' -> {}
                else -> sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString().replace(WHITESPACE_RUN, " ")
    }

    private val WHITESPACE_RUN = Regex("\\s+")

    fun normalizeSender(s: String): String {
        var t = normalize(s).replace(" ", "").replace("-", "").replace("(", "").replace(")", "")
        if (t.startsWith("+98")) t = "0" + t.substring(3)
        else if (t.startsWith("0098")) t = "0" + t.substring(4)
        else if (t.startsWith("98") && t.length == 12 && t.all { it.isDigit() }) t = "0" + t.substring(2)
        return t
    }

    fun senderMatches(entry: String, sender: String): Boolean {
        val e = normalizeSender(entry)
        if (e.isEmpty()) return false
        return if (e.endsWith("*")) sender.startsWith(e.dropLast(1)) else e == sender
    }

    fun isPersianLetter(c: Char): Boolean =
        c in '\u0600'..'\u06FF' && !c.isDigit() || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF'

    private val punctuation = ".,:;!?-_/()%+*=@#\"'،؛؟«»[]{}<>&\\|~^$"

    fun hasEmoji(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp == 0xFE0F || cp in 0x2190..0x21FF) return true
            i += Character.charCount(cp)
        }
        return false
    }

    fun hasSpecialChars(s: String): Boolean =
        s.any { !(it.isLetterOrDigit() || it.isWhitespace() || it in punctuation) }

    /** تطبیق عبارت با پشتیبانی از * به‌عنوان wildcard (حالت «شامل»). */
    fun containsTerm(text: String, rawTerm: String): Boolean {
        val term = normalize(rawTerm).trim()
        if (term.isEmpty()) return false
        if (!term.contains('*')) return text.contains(term)
        val re = Regex(term.split('*').joinToString(".*") { Regex.escape(it) }, RegexOption.DOT_MATCHES_ALL)
        return re.containsMatchIn(text)
    }

    /** Wildcard کامل: * هر تعداد نویسه، ? یک نویسه؛ کل متن باید مطابقت کند. */
    fun wildcardFullMatch(text: String, rawPattern: String): Boolean {
        val pattern = normalize(rawPattern).trim()
        if (pattern.isEmpty()) return false
        val sb = StringBuilder()
        for (c in pattern) {
            when (c) {
                '*' -> sb.append(".*")
                '?' -> sb.append('.')
                else -> sb.append(Regex.escape(c.toString()))
            }
        }
        return Regex(sb.toString(), RegexOption.DOT_MATCHES_ALL).matches(text.trim())
    }
}

data class NumberToken(val digits: String, val value: Double, val start: Int, val end: Int)
data class UrlToken(val raw: String, val host: String, val start: Int, val end: Int, val hasScheme: Boolean)

/** استخراج عدد، لینک، تاریخ و ساعت از متن نرمال‌شده. */
object Extract {
    private val numRe = Regex("(?<![0-9])[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]+)?(?![0-9])")

    fun numbers(text: String): List<NumberToken> = numRe.findAll(text).map { m ->
        val clean = m.value.replace(",", "")
        NumberToken(clean.substringBefore('.'), clean.toDoubleOrNull() ?: 0.0, m.range.first, m.range.last + 1)
    }.toList()

    private val urlRe = Regex(
        "(?<![a-z0-9@._-])((?:https?://)?(?:www\\.)?(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+([a-z]{2,24}))" +
            "(?::[0-9]{1,5})?(?:[/?#][^\\s\\u0600-\\u06FF]*)?",
        RegexOption.IGNORE_CASE,
    )

    private val commonTlds = setOf(
        "com", "net", "org", "info", "biz", "edu", "gov", "app", "shop", "xyz", "top", "site", "online",
        "store", "club", "live", "link", "click", "page", "dev", "cloud", "tech", "pro", "mobi", "name",
    )

    private val trailing = charArrayOf('.', ',', ';', ':', '!', '?', ')', '"', '\'', '»', '،', '؛', '؟')

    fun urls(text: String): List<UrlToken> = urlRe.findAll(text).mapNotNull { m ->
        val raw = m.value.trimEnd(*trailing)
        val hasScheme = raw.startsWith("http://") || raw.startsWith("https://")
        val noScheme = raw.removePrefix("https://").removePrefix("http://")
        val hostPart = noScheme.takeWhile { it != '/' && it != ':' && it != '?' && it != '#' }
        val tld = m.groupValues[2]
        val known = hasScheme || noScheme.startsWith("www.") || tld.length == 2 || tld in commonTlds
        if (!known || hostPart.isEmpty() || !hostPart.contains('.')) null
        else UrlToken(raw, hostPart.removePrefix("www."), m.range.first, m.range.first + raw.length, hasScheme)
    }.toList()

    val jalaliDate = Regex(
        "(?<![0-9])(?:1[34][0-9]{2}[/.-](?:0?[1-9]|1[0-2])[/.-](?:0?[1-9]|[12][0-9]|3[01])" +
            "|[0-9]{2}/(?:0[1-9]|1[0-2])/(?:0[1-9]|[12][0-9]|3[01]))(?![0-9])",
    )
    val gregorianDate = Regex(
        "(?<![0-9])(?:(?:19|20)[0-9]{2}[/.-](?:0?[1-9]|1[0-2])[/.-](?:0?[1-9]|[12][0-9]|3[01])" +
            "|(?:0?[1-9]|[12][0-9]|3[01])[/.-](?:0?[1-9]|1[0-2])[/.-](?:19|20)[0-9]{2})(?![0-9])",
    )
    val timeHm = Regex("(?<![0-9])(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?![0-9:])")
    val timeHms = Regex("(?<![0-9])(?:[01]?[0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9](?![0-9])")
    val timeAny = Regex("(?<![0-9])(?:[01]?[0-9]|2[0-3]):[0-5][0-9](?::[0-5][0-9])?(?![0-9])")
}

/** اجرای Regex کاربر با محدودیت زمانی تا از ReDoS جلوگیری شود. */
object SafeRegex {
    class RegexTimeout : RuntimeException("Regex timeout")

    private class DeadlineSeq(private val seq: CharSequence, private val limit: Long) : CharSequence {
        override val length: Int get() = seq.length
        override fun get(index: Int): Char {
            if (System.nanoTime() > limit) throw RegexTimeout()
            return seq[index]
        }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            DeadlineSeq(seq.subSequence(startIndex, endIndex), limit)
        override fun toString(): String = seq.toString()
    }

    private val cache = ConcurrentHashMap<String, Regex>()

    fun compile(pattern: String): Regex =
        cache.getOrPut(pattern) { Regex(pattern, setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)) }

    /** خطا در pattern → IllegalArgumentException؛ طولانی شدن → RegexTimeout. */
    fun find(pattern: String, text: String, timeoutMs: Long = 150): Boolean {
        val re = compile(pattern)
        val limit = System.nanoTime() + timeoutMs * 1_000_000
        return re.containsMatchIn(DeadlineSeq(text, limit))
    }

    fun isValid(pattern: String): Boolean = try { compile(pattern); true } catch (e: Exception) { false }
}

/** تبدیل تاریخ میلادی به شمسی برای نمایش در برنامه. */
object Jalali {
    data class Date(val year: Int, val month: Int, val day: Int) {
        override fun toString(): String = "%04d/%02d/%02d".format(year, month, day)
    }

    fun fromGregorian(gy: Int, gm: Int, gd: Int): Date {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1]
        var jy = -1595 + 33 * (days / 12053)
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + days / 31
            jd = 1 + days % 31
        } else {
            jm = 7 + (days - 186) / 30
            jd = 1 + (days - 186) % 30
        }
        return Date(jy, jm, jd)
    }

    fun format(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault(), withTime: Boolean = true): String {
        val z = Instant.ofEpochMilli(epochMillis).atZone(zone)
        val d = fromGregorian(z.year, z.monthValue, z.dayOfMonth)
        return if (withTime) "$d %02d:%02d".format(z.hour, z.minute) else d.toString()
    }
}
