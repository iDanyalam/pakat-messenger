package com.pakat.messenger.engine

import com.pakat.messenger.engine.Dsl.act
import com.pakat.messenger.engine.Dsl.and
import com.pakat.messenger.engine.Dsl.cond
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetsTest {
    private val engine = RuleEngine()
    private val lists = FilterLists(whitelist = setOf("bankmellat"), blacklist = setOf("+989000000000"))

    private val userRule = Rule(
        id = "my-rule-1", name = "قانون من", priority = 70,
        whenGroup = and(cond("text.contains", "values" to listOf("سلام"), "mode" to "any")),
        actions = listOf(act("category", "name" to "شخصی")),
    )

    private fun run(mode: FilterMode, sender: String, body: String, contact: Boolean = false) =
        engine.evaluate(SmsMessage(sender, body, isSavedContact = contact), Presets.rulesFor(mode), lists)

    private fun roundTrip(rules: List<Rule>) = rules.map { RuleJson.ruleFromJson(RuleJson.ruleToJson(it)) }

    @Test fun defaultIsAdvanced() {
        assertEquals(FilterMode.ADVANCED, FilterMode.DEFAULT)
        assertEquals(Presets.rulesFor(FilterMode.ADVANCED), Presets.rules())
    }

    @Test fun everyPresetIsValidAndUsesPresetIds() {
        FilterMode.values().forEach { m ->
            val rules = Presets.rulesFor(m)
            assertEquals("duplicate ids in $m", rules.size, rules.map { it.id }.toSet().size)
            rules.forEach { r ->
                assertTrue(r.id.startsWith(Presets.ID_PREFIX))
                assertTrue(Presets.isPreset(r.id))
                assertEquals("${r.id} in $m", emptyList<String>(), RuleValidator.validate(r, engine.modules, engine.actions))
            }
        }
        assertFalse(Presets.isPreset(userRule.id))
    }

    @Test fun detectModeAfterJsonRoundTrip() {
        FilterMode.values().forEach { m ->
            val stored = roundTrip(Presets.rulesFor(m) + userRule)
            assertEquals(m, Presets.detectMode(stored))
            assertEquals(0, Presets.changeCount(stored, m))
        }
    }

    @Test fun modesAreDistinct() {
        val all = FilterMode.values()
        for (a in all) for (b in all) if (a != b) {
            assertNotEquals("$a vs $b", 0, Presets.changeCount(Presets.rulesFor(a), b))
        }
    }

    @Test fun customisedPresetIsDetectedAsCustom() {
        val rules = Presets.rulesFor(FilterMode.ADVANCED).map { if (it.id == "preset-promo-text") it.copy(enabled = false) else it }
        assertNull(Presets.detectMode(rules))
        assertEquals(1, Presets.changeCount(rules, FilterMode.ADVANCED))
        // حذف یک قانون آماده هم «سفارشی» حساب می‌شود
        assertNull(Presets.detectMode(Presets.rulesFor(FilterMode.ADVANCED).drop(1)))
    }

    @Test fun userRulesDoNotAffectDetection() {
        assertEquals(FilterMode.STRICT, Presets.detectMode(Presets.rulesFor(FilterMode.STRICT) + userRule))
    }

    @Test fun applyModeKeepsUserRulesAndReplacesPresets() {
        val start = Presets.rulesFor(FilterMode.STRICT) + userRule
        val toSimple = Presets.applyMode(start, FilterMode.SIMPLE)
        assertTrue(toSimple.contains(userRule))
        assertEquals(FilterMode.SIMPLE, Presets.detectMode(toSimple))
        // قوانین مخصوص حالت سخت‌گیرانه حذف می‌شوند
        assertFalse(toSimple.any { it.id == "preset-unknown-sender" })
        assertEquals(listOf("preset-unknown-link", "preset-unknown-sender"), Presets.idsToRemove(start, FilterMode.SIMPLE).sorted())
        // و دوباره برگشت به سخت‌گیرانه
        val back = Presets.applyMode(toSimple, FilterMode.STRICT)
        assertEquals(FilterMode.STRICT, Presets.detectMode(back))
        assertEquals(1, back.count { it.id == userRule.id })
    }

    @Test fun applyModeDiscardsEditsToPresetsOnly() {
        val edited = Presets.rulesFor(FilterMode.ADVANCED).map { if (it.id == "preset-short-link") it.copy(priority = 99) else it } + userRule
        val applied = Presets.applyMode(edited, FilterMode.ADVANCED)
        assertEquals(FilterMode.ADVANCED, Presets.detectMode(applied))
        assertTrue(applied.contains(userRule))
    }

    // ---------- رفتار هر حالت ----------
    private val promoNoLink = "تخفیف ویژه و جایزه برای شما"
    private val promoWithLink = "جایزه ببرید: example.ir"
    private val plainUnknown = "سلام، فردا جلسه داریم؟"

    @Test fun otpAndBankAllowedInEveryMode() {
        FilterMode.values().forEach { m ->
            val otp = run(m, "+989121234567", "کد ورود شما 483921 است.")
            assertEquals("$m", Disposition.ALLOW, otp.disposition)
            assertEquals("احراز هویت", otp.category)
            val bank = run(m, "+98700123", "برداشت 500000 ریال 1403/05/12 14:30")
            assertEquals("$m", Disposition.ALLOW, bank.disposition)
            assertEquals("بانکی", bank.category)
        }
    }

    @Test fun blacklistQuarantinedInEveryMode() {
        FilterMode.values().forEach { m ->
            assertEquals("$m", Disposition.QUARANTINE, run(m, "+989000000000", "سلام").disposition)
        }
    }

    @Test fun simpleIsLeastRestrictive() {
        // تبلیغ با یک کلمه و لینک: در ساده مجاز، در پیشرفته قرنطینه
        assertEquals(Disposition.ALLOW, run(FilterMode.SIMPLE, "+989121234567", promoWithLink).disposition)
        assertEquals(Disposition.QUARANTINE, run(FilterMode.ADVANCED, "+989121234567", promoWithLink).disposition)
        // لینک کوتاه: در ساده مجاز، در پیشرفته هرزنامه
        assertEquals(Disposition.ALLOW, run(FilterMode.SIMPLE, "+989121234567", "ببینید bit.ly/abc").disposition)
        assertEquals(Disposition.SPAM, run(FilterMode.ADVANCED, "+989121234567", "ببینید bit.ly/abc").disposition)
        // تبلیغ آشکار (لینک + دو کلمه) در ساده هم قرنطینه می‌شود
        assertEquals(Disposition.QUARANTINE, run(FilterMode.SIMPLE, "+989121234567", "تخفیف ویژه و جایزه: example.ir").disposition)
        // تبلیغ بدون لینک در ساده بی‌صدا نمی‌شود
        val d = run(FilterMode.SIMPLE, "+989121234567", promoNoLink)
        assertEquals(Disposition.ALLOW, d.disposition)
        assertFalse(d.mute)
    }

    @Test fun advancedPromoTextIsMutedNotBlocked() {
        val d = run(FilterMode.ADVANCED, "+989121234567", promoNoLink)
        assertEquals(Disposition.ALLOW, d.disposition)
        assertTrue(d.mute)
        assertEquals(Disposition.ALLOW, run(FilterMode.ADVANCED, "+989121234567", plainUnknown).disposition)
    }

    @Test fun strictQuarantinesUnknownSenders() {
        assertEquals(Disposition.QUARANTINE, run(FilterMode.STRICT, "+989121234567", plainUnknown).disposition)
        assertEquals(Disposition.QUARANTINE, run(FilterMode.STRICT, "+989121234567", promoNoLink).disposition)
        // لینک از ناشناس مسدود می‌شود
        assertEquals(Disposition.SPAM, run(FilterMode.STRICT, "+989121234567", "این را ببین example.ir").disposition)
    }

    @Test fun strictLetsContactsAndWhitelistThrough() {
        assertEquals(Disposition.ALLOW, run(FilterMode.STRICT, "+989121234567", plainUnknown, contact = true).disposition)
        assertEquals(Disposition.ALLOW, run(FilterMode.STRICT, "+989121234567", "این را ببین example.ir", contact = true).disposition)
        assertEquals(Disposition.ALLOW, run(FilterMode.STRICT, "BankMellat", plainUnknown).disposition)
    }
}
