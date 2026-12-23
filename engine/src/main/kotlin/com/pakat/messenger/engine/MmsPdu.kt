package com.pakat.messenger.engine

import java.nio.charset.Charset

/**
 * خواننده‌ی حداقلی PDUهای MMS (OMA MMS / WAP WSP) — بدون وابستگی به اندروید.
 * فقط آنچه برای دریافت پیام چندرسانه‌ای لازم است:
 *  - m-notification-ind (اعلان رسیدن MMS: آدرس دانلود، فرستنده، شناسه)
 *  - m-retrieve-conf (خود پیام: فرستنده، گیرنده‌ها، تاریخ، موضوع، بخش‌ها)
 */
object MmsPdu {
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_RETRIEVE_CONF = 0x84

    data class Part(val contentType: String, val charset: Int, val name: String?, val data: ByteArray) {
        val isText: Boolean get() = contentType.startsWith("text/plain")
        val isImage: Boolean get() = contentType.startsWith("image/")
        fun text(): String = String(data, charsetOf(charset))
    }

    data class Pdu(
        val messageType: Int,
        val transactionId: String? = null,
        val from: String? = null,
        val to: List<String> = emptyList(),
        val cc: List<String> = emptyList(),
        val subject: String? = null,
        val contentLocation: String? = null,
        val messageId: String? = null,
        val dateSeconds: Long = 0L,
        val messageSize: Long = 0L,
        val expirySeconds: Long = 0L,
        val contentType: String? = null,
        val parts: List<Part> = emptyList(),
    ) {
        /** متن پیام (همه‌ی بخش‌های text/plain پشت سر هم). */
        val text: String get() = parts.filter { it.isText }.joinToString("\n") { it.text().trim() }.trim()
        val images: List<Part> get() = parts.filter { it.isImage }
    }

    class ParseException(msg: String) : Exception(msg)

    fun charsetOf(mib: Int): Charset = try {
        when (mib) {
            3 -> Charsets.US_ASCII
            4 -> Charsets.ISO_8859_1
            1000 -> Charsets.UTF_16BE
            1013 -> Charsets.UTF_16BE
            1014 -> Charsets.UTF_16LE
            1015 -> Charsets.UTF_16
            2026 -> Charset.forName("Big5")
            0, 106 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
    } catch (e: Exception) {
        Charsets.UTF_8
    }

    private val WELL_KNOWN_TYPES = mapOf(
        0x00 to "*/*", 0x01 to "text/*", 0x02 to "text/html", 0x03 to "text/plain", 0x04 to "text/x-hdml",
        0x05 to "text/x-ttml", 0x06 to "text/x-vCalendar", 0x07 to "text/x-vCard", 0x08 to "text/vnd.wap.wml",
        0x09 to "text/vnd.wap.wmlscript", 0x0A to "text/vnd.wap.wta-event", 0x0B to "multipart/*",
        0x0C to "multipart/mixed", 0x0D to "multipart/form-data", 0x0E to "multipart/byterantes",
        0x0F to "multipart/alternative", 0x10 to "application/*", 0x11 to "application/java-vm",
        0x12 to "application/x-www-form-urlencoded", 0x13 to "application/x-hdmlc",
        0x1C to "image/*", 0x1D to "image/gif", 0x1E to "image/jpeg", 0x1F to "image/tiff",
        0x20 to "image/png", 0x21 to "image/vnd.wap.wbmp", 0x22 to "application/vnd.wap.multipart.*",
        0x23 to "application/vnd.wap.multipart.mixed", 0x24 to "application/vnd.wap.multipart.form-data",
        0x25 to "application/vnd.wap.multipart.byteranges", 0x26 to "application/vnd.wap.multipart.alternative",
        0x33 to "application/vnd.wap.multipart.related", 0x3E to "application/vnd.wap.mms-message",
    )

    private class Reader(val b: ByteArray, var pos: Int = 0, val end: Int = b.size) {
        fun has() = pos < end
        fun peek(): Int = if (pos < end) b[pos].toInt() and 0xFF else throw ParseException("eof")
        fun u8(): Int = peek().also { pos++ }

        fun uintvar(): Long {
            var v = 0L
            repeat(5) {
                val x = u8()
                v = (v shl 7) or (x and 0x7F).toLong()
                if (x and 0x80 == 0) return v
            }
            throw ParseException("bad uintvar")
        }

        /** Value-length: کوتاه (۰..۳۰) یا ۳۱ + uintvar */
        fun valueLength(): Int {
            val x = u8()
            return when {
                x < 31 -> x
                x == 31 -> uintvar().toInt()
                else -> throw ParseException("not a value-length")
            }
        }

        fun textBytes(): ByteArray {
            if (peek() == 0x7F) pos++ // quote
            val start = pos
            while (pos < end && b[pos].toInt() != 0) pos++
            val out = b.copyOfRange(start, pos)
            if (pos < end) pos++ // null
            return out
        }

        fun text(): String = String(textBytes(), Charsets.UTF_8)

        fun longInteger(): Long {
            val n = u8()
            if (n > 30) throw ParseException("bad long-integer")
            var v = 0L
            repeat(n) { v = (v shl 8) or u8().toLong() }
            return v
        }

        /** Integer-value: short-integer یا long-integer */
        fun integer(): Long {
            val x = peek()
            return if (x >= 0x80) (u8() and 0x7F).toLong() else longInteger()
        }

        /** Encoded-string-value: Text-string یا (Value-length Char-set Text-string) */
        fun encodedString(): String {
            val x = peek()
            if (x <= 31) {
                val len = valueLength()
                val stop = pos + len
                val cs = integer().toInt()
                val raw = textBytes()
                pos = stop
                return String(raw, charsetOf(cs))
            }
            return text()
        }

        /** رد کردن یک مقدار عمومی WSP */
        fun skipValue() {
            val x = peek()
            when {
                x <= 30 -> { pos++; pos += x }
                x == 31 -> { pos++; val n = uintvar().toInt(); pos += n }
                x in 32..127 -> textBytes()
                else -> pos++
            }
        }

        fun sub(len: Int): Reader = Reader(b, pos, minOf(end, pos + len))
    }

    private data class CType(val type: String, val charset: Int, val name: String?)

    /** Content-type value (هدر 0x84 یا هدر بخش) */
    private fun Reader.contentType(): CType {
        val x = peek()
        if (x >= 0x80) { pos++; return CType(WELL_KNOWN_TYPES[x and 0x7F] ?: "application/octet-stream", 0, null) }
        if (x in 32..127) return CType(text(), 0, null)
        // Content-general-form
        val len = valueLength()
        val stop = pos + len
        val r = sub(len)
        val mt = r.peek()
        val type = when {
            mt >= 0x80 -> { r.pos++; WELL_KNOWN_TYPES[mt and 0x7F] ?: "application/octet-stream" }
            mt <= 30 -> { val n = r.u8(); var v = 0; repeat(n) { v = (v shl 8) or r.u8() }; WELL_KNOWN_TYPES[v] ?: "application/octet-stream" }
            else -> r.text()
        }
        var charset = 0
        var name: String? = null
        while (r.has()) {
            val p = r.peek()
            if (p >= 0x80) {
                r.pos++
                when (p and 0x7F) {
                    0x01 -> charset = try { r.integer().toInt() } catch (e: Exception) { 0 }
                    0x05, 0x17 -> name = r.text() // Name, Name (1.4)
                    0x19, 0x18 -> name = name ?: r.text() // Filename
                    0x09, 0x0A -> r.skipValue() // Type / Start (related)
                    else -> r.skipValue()
                }
            } else if (p in 32..127) {
                r.text() // token-text
                if (r.has()) r.skipValue()
            } else {
                r.skipValue()
            }
        }
        pos = stop
        return CType(type.lowercase(), charset, name)
    }

    private fun Reader.address(): String {
        // آدرس‌ها مثل ‎+98912.../TYPE=PLMN‎ هستند
        return encodedString().substringBefore("/TYPE=").trim()
    }

    fun parse(data: ByteArray): Pdu {
        val r = Reader(data)
        var type = -1
        var tid: String? = null
        var from: String? = null
        val to = ArrayList<String>()
        val cc = ArrayList<String>()
        var subject: String? = null
        var location: String? = null
        var mid: String? = null
        var date = 0L
        var size = 0L
        var expiry = 0L
        var ctype: CType? = null
        loop@ while (r.has()) {
            val h = r.u8()
            if (h < 0x80) { // هدر غیراستاندارد (متن): نام و مقدار را رد کن
                r.pos--
                r.textBytes(); if (r.has()) r.skipValue()
                continue
            }
            when (h and 0x7F) {
                0x0C -> type = r.u8() and 0xFF
                0x18 -> tid = r.text()
                0x09 -> { // From
                    val len = r.valueLength(); val stop = r.pos + len
                    val token = r.u8()
                    if (token == 0x80) from = r.sub(stop - r.pos).address()
                    r.pos = stop
                }
                0x17 -> to += r.address()
                0x02 -> cc += r.address()
                0x16 -> subject = r.encodedString()
                0x03 -> location = r.text()
                0x0B -> mid = r.text()
                0x05 -> date = r.longInteger()
                0x0E -> size = r.longInteger()
                0x08 -> { // Expiry
                    val len = r.valueLength(); val stop = r.pos + len
                    val token = r.u8()
                    val v = r.longInteger()
                    expiry = if (token == 0x80) v else -v
                    r.pos = stop
                }
                0x04 -> { ctype = r.contentType(); break@loop } // Content-Type آخرین هدر است؛ بعدش بدنه
                else -> r.skipValue()
            }
        }
        if (type < 0) throw ParseException("no message type")
        val parts = ArrayList<Part>()
        val ct = ctype
        if (ct != null && r.has()) {
            if (ct.type.contains("multipart")) {
                val n = r.uintvar().toInt()
                repeat(n) {
                    if (!r.has()) return@repeat
                    val hLen = r.uintvar().toInt()
                    val dLen = r.uintvar().toInt()
                    val hStart = r.pos
                    val pct = r.sub(hLen).contentType()
                    r.pos = hStart + hLen
                    val end = minOf(data.size, r.pos + dLen)
                    parts += Part(pct.type, pct.charset, pct.name, data.copyOfRange(r.pos, end))
                    r.pos = end
                }
            } else {
                parts += Part(ct.type, ct.charset, ct.name, data.copyOfRange(r.pos, data.size))
            }
        }
        return Pdu(type, tid, from, to, cc, subject, location, mid, date, size, expiry, ct?.type, parts)
    }
}
