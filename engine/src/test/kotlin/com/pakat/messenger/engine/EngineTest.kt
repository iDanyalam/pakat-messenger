package com.pakat.messenger.engine

import com.pakat.messenger.engine.Dsl.act
import com.pakat.messenger.engine.Dsl.and
import com.pakat.messenger.engine.Dsl.cond
import com.pakat.messenger.engine.Dsl.not
import com.pakat.messenger.engine.Dsl.or
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTest {
    private val engine = RuleEngine()
    private val lists = FilterLists(whitelist = setOf("bankmellat", "1000*"), blacklist = setOf("+989000000000"))
    private val presets = RuleSet(Presets.rules(), lists)

    private fun run(sender: String, body: String, rs: RuleSet = presets) = engine.evaluate(SmsMessage(sender, body), rs)

    // ---------- سناریوهای الزامی ----------
    @Test fun scenario1_otp() {
        val d = run("+989121234567", "کد ورود شما 483921 است.")
        assertEquals(Disposition.ALLOW, d.disposition)
        assertEquals("احراز هویت", d.category)
        assertEquals("preset-otp", d.deciderRuleId)
    }

    @Test fun scenario1_numberDetection() {
        val ctx = EvalContext(SmsMessage("x", "کد ورود شما ۴۸۳۹۲۱ است."), FilterLists())
        assertTrue(ctx.numbers.any { it.digits.length == 6 })
    }

    @Test fun scenario2_domainAloneDoesNotBlock() {
        val d = run("+989121234567", "کد ورود شما 483921 است. ورود از طریق example.ir")
        assertEquals(Disposition.ALLOW, d.disposition)
        assertEquals("احراز هویت", d.category)
        val ctx = EvalContext(SmsMessage("x", "ورود از طریق example.ir"), FilterLists())
        assertEquals(1, ctx.urls.size)
        assertEquals("example.ir", ctx.urls[0].host)
        assertFalse(engine.evalNode(cond("url.shortened"), ctx).result!!)
    }

    @Test fun scenario3_promoWithShortLink() {
        val d = run("+989121234567", "فرصت ویژه! برای دریافت جایزه روی لینک bit.ly/... کلیک کنید.")
        assertEquals(Disposition.SPAM, d.disposition)
        assertEquals("preset-short-link", d.deciderRuleId)
        assertTrue(d.suppressNotification)
        assertTrue(d.logNotes.isNotEmpty())
    }

    @Test fun scenario4_bankTransaction() {
        val d = run("+981000555", "برداشت ۵۰۰۰۰۰ ریال، تاریخ ۱۴۰۵/۰۹/۲۰، ساعت ۱۴:۳۰", RuleSet(Presets.rules(), FilterLists()))
        assertEquals(Disposition.ALLOW, d.disposition)
        assertEquals("بانکی", d.category)
        val ctx = EvalContext(SmsMessage("x", "تاریخ ۱۴۰۵/۰۹/۲۰، ساعت ۱۴:۳۰"), FilterLists())
        assertTrue(engine.evalNode(cond("date.jalali"), ctx).result!!)
        assertTrue(engine.evalNode(cond("date.time"), ctx).result!!)
        assertTrue(engine.evalNode(cond("date.dateTime"), ctx).result!!)
    }

    @Test fun scenario5_promoWithoutLink() {
        val d = run("+989121234567", "فروش ویژه محصولات با تخفیف استثنایی. همین حالا خرید کنید.")
        assertEquals("تبلیغاتی", d.category)
        assertTrue(d.mute)
        assertEquals(listOf("preset-promo-text"), d.firedRuleIds)
    }

    @Test fun scenario6_legitShortLinkException() {
        val text = "فرصت ویژه! اپلیکیشن جدید ما را از bit.ly/abc دریافت کنید."
        // الف) فرستنده‌ی سفید
        assertEquals(Disposition.ALLOW, run("bankmellat", text).disposition)
        assertEquals("preset-trusted", run("bankmellat", text).deciderRuleId)
        // ب) فرستنده‌ی ناشناس: مسدود
        assertEquals(Disposition.SPAM, run("+989121234567", text).disposition)
        // ج) استثنا بر اساس متن روی خود قانون
        val short = Presets.rules().first { it.id == "preset-short-link" }
        val withException = short.copy(unlessGroup = and(cond("text.contains", "values" to listOf("اپلیکیشن جدید ما"))))
        val d = run("+989121234567", text, RuleSet(listOf(withException), lists))
        assertEquals(Disposition.ALLOW, d.disposition)
        assertEquals(RuleStatus.EXCEPTION, d.traces[0].status)
    }

    @Test fun scenario7_complexAndOrNot() {
        val rule = Rule(
            id = "r", name = "ترکیبی",
            whenGroup = or(
                and(cond("text.contains", "values" to listOf("alpha")), cond("num.exists")),
                and(cond("text.contains", "values" to listOf("beta")), not(cond("url.any"))),
            ),
            actions = listOf(act("quarantine")),
        )
        val rs = RuleSet(listOf(rule))
        assertEquals(Disposition.QUARANTINE, run("a", "alpha 12", rs).disposition)
        assertEquals(Disposition.ALLOW, run("a", "alpha", rs).disposition)
        assertEquals(Disposition.QUARANTINE, run("a", "beta here", rs).disposition)
        assertEquals(Disposition.ALLOW, run("a", "beta see example.com", rs).disposition)
    }

    @Test fun scenario8_conflictsAreDeterministic() {
        val allow = Rule("a", "مجاز", and(cond("text.contains", "values" to listOf("سلام"))), listOf(act("allow")), priority = 10)
        val spam = Rule("s", "هرزنامه", and(cond("text.contains", "values" to listOf("سلام"))), listOf(act("spam")), priority = 20)
        val d = run("x", "سلام", RuleSet(listOf(spam, allow)))
        assertEquals(Disposition.ALLOW, d.disposition)
        assertEquals("a", d.deciderRuleId)
        assertEquals(listOf("a", "s"), d.firedRuleIds)
        // با توقف پردازش، قانون دوم اجرا نمی‌شود
        val d2 = run("x", "سلام", RuleSet(listOf(spam, allow.copy(stopProcessing = true))))
        assertEquals(listOf("a"), d2.firedRuleIds)
        assertEquals(RuleStatus.STOPPED, d2.traces[1].status)
        assertTrue(d2.explain().contains("مجاز"))
    }

    // ---------- رفتار موتور ----------
    @Test fun numberAloneNeverBlocks() {
        val d = run("+989121234567", "شماره سفارش شما 123456 ثبت شد")
        assertEquals(Disposition.ALLOW, d.disposition)
        assertNull(d.deciderRuleId)
    }

    @Test fun disabledConditionsAndGroupsAreIgnored() {
        val rule = Rule(
            "r", "x",
            Group(LogicOp.AND, listOf(
                Condition("text.contains", mapOf("values" to listOf("سلام"))),
                Condition("text.contains", mapOf("values" to listOf("ZZZ")), enabled = false),
                Group(LogicOp.OR, listOf(Condition("url.any")), enabled = false),
            )),
            listOf(act("spam")),
        )
        assertEquals(Disposition.SPAM, run("a", "سلام", RuleSet(listOf(rule))).disposition)
        assertEquals(Disposition.ALLOW, run("a", "سلام", RuleSet(listOf(rule.copy(enabled = false)))).disposition)
    }

    @Test fun emptyRuleNeverMatches() {
        val rule = Rule("r", "خالی", Group(LogicOp.AND, emptyList()), listOf(act("spam")))
        assertEquals(Disposition.ALLOW, run("a", "x", RuleSet(listOf(rule))).disposition)
    }

    @Test fun textConditions() {
        fun t(c: Condition, body: String, sender: String = "x") =
            engine.evalNode(c, EvalContext(SmsMessage(sender, body), lists)).result!!
        assertTrue(t(cond("text.contains", "values" to listOf("جایزه")), "برنده جایزه شدید"))
        assertTrue(t(cond("text.contains", "values" to listOf("a", "b"), "mode" to "all"), "a b"))
        assertFalse(t(cond("text.contains", "values" to listOf("a", "b"), "mode" to "all"), "a"))
        assertTrue(t(cond("text.contains", "values" to listOf("x", "y"), "mode" to "none"), "hello"))
        assertTrue(t(cond("text.equals", "value" to "سلام"), " سلام "))
        assertTrue(t(cond("text.startsWith", "value" to "کد ورود"), "کد ورود شما 1234"))
        assertTrue(t(cond("text.endsWith", "value" to "کلیک کنید"), "برای دریافت کلیک کنید"))
        assertTrue(t(cond("text.wildcard", "pattern" to "*جایزه*"), "شما جایزه گرفتید"))
        assertFalse(t(cond("text.wildcard", "pattern" to "جایزه*"), "شما جایزه گرفتید"))
        assertTrue(t(cond("text.length", "op" to "gt", "value" to 5), "123456"))
        assertTrue(t(cond("text.script", "script" to "fa"), "سلام دنیا"))
        assertTrue(t(cond("text.script", "script" to "mixed"), "سلام hello"))
        assertTrue(t(cond("text.special", "kind" to "emoji"), "تخفیف 🎉"))
        assertFalse(t(cond("text.special", "kind" to "emoji"), "تخفیف"))
        assertTrue(t(cond("text.wordCount", "op" to "eq", "value" to 3), "یک دو سه"))
        assertTrue(t(cond("text.repeated", "min" to 3), "ارزان ارزان ارزان"))
        assertTrue(t(cond("text.near", "terms" to listOf("خرید", "تخفیف"), "window" to 3), "خرید با تخفیف عالی"))
        assertTrue(t(cond("text.contains", "values" to listOf("کد   ورود")), "کد   ورود"))
    }

    @Test fun normalizationHelpsMatching() {
        assertTrue(engine.evalNode(cond("text.contains", "values" to listOf("رمز یک بار مصرف")),
            EvalContext(SmsMessage("x", "رمز یك بار‌ مصرف"), FilterLists())).result!!)
        assertTrue(engine.evalNode(cond("text.contains", "values" to listOf("کد تایید")),
            EvalContext(SmsMessage("x", "كد تأييد شما"), FilterLists())).result!!)
    }

    @Test fun numericConditions() {
        fun t(c: Condition, body: String) = engine.evalNode(c, EvalContext(SmsMessage("x", body), lists)).result!!
        assertTrue(t(cond("num.digitsExact", "n" to 6), "کد 123456"))
        assertFalse(t(cond("num.digitsExact", "n" to 5), "کد 123456"))
        assertTrue(t(cond("num.digitsRange", "min" to 4, "max" to 6), "کد ۱۲۳۴"))
        assertTrue(t(cond("num.count", "op" to "gte", "value" to 2), "12 و 34"))
        assertTrue(t(cond("num.compare", "op" to "gt", "value" to 100000), "مبلغ 500,000"))
        assertTrue(t(cond("num.compare", "op" to "between", "value" to 10, "value2" to 20), "عدد 15"))
        assertTrue(t(cond("num.position", "where" to "start"), "1234 کد شما"))
        assertFalse(t(cond("num.position", "where" to "start"), "کد شما 1234"))
        assertTrue(t(cond("num.position", "where" to "end"), "کد شما 1234."))
        assertTrue(t(cond("num.pattern", "prefix" to "98"), "کد 98765"))
        assertFalse(t(cond("num.pattern", "suffix" to "99"), "کد 98765"))
    }

    @Test fun urlConditions() {
        fun ctx(body: String) = EvalContext(SmsMessage("x", body), lists)
        assertTrue(engine.evalNode(cond("url.any"), ctx("see https://a.example.com/x?y=1")).result!!)
        assertFalse(engine.evalNode(cond("url.any"), ctx("سلام. خداحافظ")).result!!)
        assertFalse(engine.evalNode(cond("url.any"), ctx("Ok.Thanks")).result!!)
        assertTrue(engine.evalNode(cond("url.shortened"), ctx("go t.co/abc")).result!!)
        assertTrue(engine.evalNode(cond("url.shortened"), ctx("go https://www.bit.ly/abc")).result!!)
        assertFalse(engine.evalNode(cond("url.shortened"), ctx("go example.com/bit.ly")).result!!)
        assertTrue(engine.evalNode(cond("url.shortened", "extra" to listOf("my.sh")), ctx("go my.sh/q")).result!!)
        assertTrue(engine.evalNode(cond("url.count", "op" to "gte", "value" to 2), ctx("a.com b.ir")).result!!)
        assertTrue(engine.evalNode(cond("url.position", "where" to "end"), ctx("ورود: example.ir")).result!!)
        assertTrue(engine.evalNode(cond("url.position", "where" to "start"), ctx("example.ir ورود")).result!!)
        assertTrue(engine.evalNode(cond("url.scheme", "scheme" to "https"), ctx("https://x.ir")).result!!)
        assertFalse(engine.evalNode(cond("url.scheme", "scheme" to "https"), ctx("http://x.ir")).result!!)
        assertTrue(engine.evalNode(cond("url.pattern", "pattern" to "\\.ir$"), ctx("x.ir")).result!!)
        assertTrue(engine.evalNode(cond("url.domain", "domains" to listOf("example.ir")), ctx("a.example.ir")).result!!)
    }

    @Test fun senderConditions() {
        fun t(c: Condition, sender: String, saved: Boolean = false) =
            engine.evalNode(c, EvalContext(SmsMessage(sender, "x", isSavedContact = saved), lists)).result!!
        assertTrue(t(cond("sender.equals", "value" to "09121234567"), "+989121234567"))
        assertTrue(t(cond("sender.startsWith", "value" to "3000"), "300012"))
        assertTrue(t(cond("sender.contains", "value" to "bank"), "MyBank"))
        assertTrue(t(cond("sender.inWhitelist"), "1000123"))
        assertTrue(t(cond("sender.inWhitelist"), "BankMellat"))
        assertTrue(t(cond("sender.inBlacklist"), "09000000000"))
        assertTrue(t(cond("sender.unknown"), "0912", saved = false))
        assertFalse(t(cond("sender.unknown"), "0912", saved = true))
        assertTrue(t(cond("sender.service"), "30001234"))
        assertFalse(t(cond("sender.service"), "09121234567"))
        assertTrue(t(cond("sender.alpha"), "Bank"))
        val withGroup = lists.copy(senderGroups = mapOf("بانک‌ها" to setOf("5000*")))
        assertTrue(engine.evalNode(cond("sender.group", "group" to "بانک‌ها"),
            EvalContext(SmsMessage("500099", "x"), withGroup)).result!!)
    }

    @Test fun dateFormats() {
        fun t(c: Condition, body: String) = engine.evalNode(c, EvalContext(SmsMessage("x", body), lists)).result!!
        assertTrue(t(cond("date.gregorian"), "on 2026/12/10"))
        assertFalse(t(cond("date.jalali"), "on 2026/12/10"))
        assertTrue(t(cond("date.format", "format" to "ymd2"), "۰۵/۰۹/۲۰"))
        assertTrue(t(cond("date.format", "format" to "hms"), "12:30:45"))
        assertTrue(t(cond("date.bankPattern"), "مبلغ 250000 در 1405/09/20 ساعت 14:30"))
        assertFalse(t(cond("date.time"), "شماره 1234"))
    }

    @Test fun regexIsSafeAndValidated() {
        val evil = Condition("text.regex", mapOf("patterns" to listOf("(a+)+\$")))
        val body = "a".repeat(5000) + "b"
        val start = System.nanoTime()
        val r = engine.evalNode(evil, EvalContext(SmsMessage("x", body), lists)).result
        assertEquals(false, r)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 3000)
        assertTrue(engine.evalNode(cond("text.regex", "patterns" to listOf("\\d{4,6}", "کد"), "mode" to "all"),
            EvalContext(SmsMessage("x", "کد 1234"), lists)).result!!)
        val bad = Rule("r", "bad", and(cond("text.regex", "patterns" to listOf("([a-"))), listOf(act("spam")))
        assertTrue(RuleValidator.validate(bad, engine.modules, engine.actions).any { it.contains("Regex") })
        assertEquals(Disposition.ALLOW, run("a", "x", RuleSet(listOf(bad))).disposition)
    }

    @Test fun promoAndActions() {
        val d = run("+98912", "تخفیف ویژه! همین حالا ثبت‌نام کنید", RuleSet(listOf(Rule(
            "r", "n", and(cond("text.promo", "min" to 2)),
            listOf(act("delete", "permanent" to true), act("silent"), act("markRead"),
                act("notify", "title" to "از {sender}", "text" to "کد {code}")),
        ))))
        assertEquals(Disposition.DELETE, d.disposition)
        assertTrue(d.permanentDelete)
        assertTrue(d.suppressNotification)
        assertTrue(d.markRead)
        val d2 = run("111", "کد 4455 شما", RuleSet(listOf(Rule("r", "n", and(cond("num.exists")), listOf(act("notify", "title" to "از {sender}", "text" to "کد {code}"))))))
        assertEquals("از 111" to "کد 4455", d2.customNotification)
    }

    // ---------- JSON ----------
    @Test fun jsonRoundTrip() {
        val rs = RuleSet(Presets.rules(), FilterLists(whitelist = setOf("a", "b"), senderGroups = mapOf("g" to setOf("x"))))
        val j1 = RuleJson.toJson(rs)
        val back = RuleJson.parse(j1)
        assertEquals(j1, RuleJson.toJson(back))
        assertEquals(rs.rules.size, back.rules.size)
        assertEquals(setOf("a", "b"), back.lists.whitelist)
        // رفتار پس از رفت‌وبرگشت یکسان باشد
        val msg = "فرصت ویژه! جایزه bit.ly/x"
        assertEquals(run("+98912", msg, rs).disposition, run("+98912", msg, back).disposition)
    }

    @Test fun jsonUserWrittenRule() {
        val json = """
        {"schemaVersion":1,"rules":[{"name":"کد تایید","priority":1,"stopProcessing":true,
          "when":{"op":"AND","children":[
            {"type":"num.digitsRange","params":{"min":4,"max":6}},
            {"type":"text.contains","params":{"values":["کد تأیید"]}},
            {"type":"sender.inWhitelist"}]},
          "then":[{"type":"allow"},{"type":"category","params":{"name":"احراز هویت"}}]}],
         "lists":{"whitelist":["30001*"]}}
        """.trimIndent()
        val rs = RuleJson.parse(json)
        val d = engine.evaluate(SmsMessage("300012", "کد تایید شما 55123"), rs)
        assertEquals("احراز هویت", d.category)
        assertEquals(RuleStatus.NOT_MATCHED, engine.evaluate(SmsMessage("999", "کد تایید 55123"), rs).traces[0].status)
    }

    @Test fun jsonErrors() {
        assertTrue(runCatching { RuleJson.parse("{bad") }.exceptionOrNull() is RuleJson.FormatException)
        assertTrue(runCatching { RuleJson.parse("""{"rules":[{"when":{"op":"AND","children":[]}}]}""") }.exceptionOrNull() is RuleJson.FormatException)
        assertTrue(runCatching { RuleJson.parse("""{"schemaVersion":99,"rules":[]}""") }.exceptionOrNull() is RuleJson.FormatException)
    }

    @Test fun jalaliConversion() {
        assertEquals("1405/09/19", Jalali.fromGregorian(2026, 12, 10).toString())
        assertEquals("1405/01/01", Jalali.fromGregorian(2026, 3, 21).toString())
        assertEquals("1403/01/01", Jalali.fromGregorian(2024, 3, 20).toString())
    }

    @Test fun presetsPassValidation() {
        Presets.rules().forEach {
            assertTrue(it.name, RuleValidator.validate(it, engine.modules, engine.actions).isEmpty())
        }
        assertNotNull(engine.modules.get("text.regex"))
        assertTrue(engine.modules.all().size >= 40)
    }
}
