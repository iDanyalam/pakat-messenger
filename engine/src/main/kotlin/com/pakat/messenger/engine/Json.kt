package com.pakat.messenger.engine

/** پارسر/سریالایزر ساده‌ی JSON بدون وابستگی خارجی (تا موتور کاملاً مستقل از اندروید بماند). */
object Json {
    class JsonException(message: String) : RuntimeException(message)

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skipWs()
        val v = p.value()
        p.skipWs()
        if (p.i != text.length) throw JsonException("متن اضافه پس از JSON در موقعیت ${p.i}")
        return v
    }

    fun stringify(value: Any?, pretty: Boolean = true): String {
        val sb = StringBuilder()
        write(sb, value, pretty, 0)
        return sb.toString()
    }

    private class Parser(val s: String) {
        var i = 0

        fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(): Any? {
            if (i >= s.length) throw JsonException("پایان ناگهانی JSON")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw JsonException("نویسه‌ی نامعتبر '$c' در موقعیت $i")
            }
        }

        private fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw JsonException("مقدار نامعتبر در موقعیت $i")
            i += word.length
            return v
        }

        private fun num(): Any {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(st, i)
            return if (t.any { it == '.' || it == 'e' || it == 'E' }) {
                t.toDoubleOrNull() ?: throw JsonException("عدد نامعتبر: $t")
            } else {
                t.toLongOrNull() ?: throw JsonException("عدد نامعتبر: $t")
            }
        }

        private fun str(): String {
            i++ // "
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw JsonException("رشته بسته نشده است")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) throw JsonException("escape ناقص")
                        when (val e = s[i++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) throw JsonException("escape یونیکد ناقص")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> throw JsonException("escape نامعتبر \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun arr(): List<Any?> {
            i++ // [
            val out = ArrayList<Any?>()
            skipWs()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                skipWs()
                out.add(value())
                skipWs()
                if (i >= s.length) throw JsonException("آرایه بسته نشده است")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> throw JsonException("کاراکتر نامعتبر در آرایه، موقعیت ${i - 1}")
                }
            }
        }

        private fun obj(): Map<String, Any?> {
            i++ // {
            val out = LinkedHashMap<String, Any?>()
            skipWs()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skipWs()
                if (i >= s.length || s[i] != '"') throw JsonException("کلید رشته‌ای انتظار می‌رفت، موقعیت $i")
                val k = str()
                skipWs()
                if (i >= s.length || s[i] != ':') throw JsonException("':' انتظار می‌رفت، موقعیت $i")
                i++
                skipWs()
                out[k] = value()
                skipWs()
                if (i >= s.length) throw JsonException("آبجکت بسته نشده است")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> throw JsonException("کاراکتر نامعتبر در آبجکت، موقعیت ${i - 1}")
                }
            }
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private fun nl(sb: StringBuilder, pretty: Boolean, level: Int) {
        if (pretty) {
            sb.append('\n')
            repeat(level) { sb.append("  ") }
        }
    }

    private fun write(sb: StringBuilder, v: Any?, pretty: Boolean, level: Int) {
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean -> sb.append(v.toString())
            is Int, is Long -> sb.append(v.toString())
            is Number -> {
                val d = v.toDouble()
                if (d % 1.0 == 0.0 && Math.abs(d) < 1e15) sb.append(d.toLong().toString()) else sb.append(d.toString())
            }
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                sb.append('{')
                var first = true
                for ((k, x) in v) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, pretty, level + 1)
                    quote(sb, k.toString())
                    sb.append(if (pretty) ": " else ":")
                    write(sb, x, pretty, level + 1)
                }
                nl(sb, pretty, level)
                sb.append('}')
            }
            is Iterable<*> -> {
                val list = v.toList()
                if (list.isEmpty()) { sb.append("[]"); return }
                sb.append('[')
                var first = true
                for (x in list) {
                    if (!first) sb.append(',')
                    first = false
                    nl(sb, pretty, level + 1)
                    write(sb, x, pretty, level + 1)
                }
                nl(sb, pretty, level)
                sb.append(']')
            }
            else -> quote(sb, v.toString())
        }
    }
}
