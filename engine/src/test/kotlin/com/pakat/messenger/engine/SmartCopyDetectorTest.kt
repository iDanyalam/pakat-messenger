package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartCopyDetectorTest {
    private fun detect(s: String) = SmartCopyDetector.detect(s)
    private fun values(s: String) = detect(s).map { it.value }

    // شماره‌های نمونه‌ی ساختگی که از آزمون‌ها می‌گذرند
    private val card = "6037991234567893"
    private val card2 = "6274129876543219"
    private val sheba = "IR050170000000123456789012"

    @Test fun luhnAndSheba() {
        assertTrue(SmartCopyDetector.luhn(card))
        assertFalse(SmartCopyDetector.luhn("6037991234567890"))
        assertTrue(SmartCopyDetector.isValidSheba(sheba.drop(2)))
        assertFalse(SmartCopyDetector.isValidSheba("060170000000123456789012"))
    }

    @Test fun otpPersianWithPersianDigits() {
        val r = detect("کد تایید شما: ۴۸۲۱۵\nاین کد را به کسی ندهید.")
        assertEquals(listOf(SmartCopyItem(SmartCopyKind.OTP, "48215")), r)
        assertEquals("کپی کد ۴۸۲۱۵", r[0].label)
        assertTrue(r[0].sensitive)
    }

    @Test fun otpWithHamzaAndZwnjAndArabicIndic() {
        assertEquals(listOf("482150"), values("کد تأیید ورود: ٤٨٢١٥٠"))
        assertEquals(listOf("7731"), values("کد فعال‌سازی حساب 7731 است"))
    }

    @Test fun otpBeforeKeyword() {
        assertEquals(listOf("90817"), values("90817 کد ورود شما به دیجی‌کالا"))
    }

    @Test fun dynamicPasswordIsPasswordKind() {
        val r = detect("بانک ملت\nرمز دوم پویا: 61823477\nمبلغ: 1,250,000 ریال\nزمان اعتبار 2 دقیقه")
        assertEquals(listOf(SmartCopyItem(SmartCopyKind.PASSWORD, "61823477")), r)
        assertEquals("کپی رمز ۶۱۸۲۳۴۷۷", r[0].label)
    }

    @Test fun englishCode() {
        assertEquals(listOf("552031"), values("Your verification code is 552031. Do not share it."))
        assertEquals(listOf("1234"), values("OTP: 1234"))
        assertTrue(values("Use barcode 123456 at checkout").isEmpty())
    }

    @Test fun prefersClosestNumber() {
        // عدد اول کد پیگیری دور است؛ نزدیک‌ترین عدد به «رمز پویا» انتخاب می‌شود
        assertEquals(listOf("338812"), values("سفارش 7788 ثبت شد. رمز پویا 338812 می‌باشد"))
    }

    @Test fun amountsAreNotCodes() {
        assertTrue(values("کد تایید تراکنش به مبلغ 500000 ریال").isEmpty())
        assertTrue(values("رمز پویا ارسال شد. 250000 تومان").isEmpty())
        assertTrue(values("کد ورود. مانده: 1200000").isEmpty())
        assertTrue(values("کد تایید مبلغ 1,250,000").isEmpty())
    }

    @Test fun datesTimesPhonesAreNotCodes() {
        assertTrue(values("کد ورود در تاریخ 1403/09/12 ساعت 12:30 منقضی شد").isEmpty())
        assertTrue(values("کد ورود را به 09121234567 نفرستید").isEmpty())
        assertTrue(values("کد ورود: 2026-12-26").isEmpty())
    }

    @Test fun maskedCardIsIgnored() {
        assertTrue(values("برداشت از کارت 6037-99**-****-7893 کد پیگیری").isEmpty())
        assertTrue(values("کارت 603799******7893").isEmpty())
    }

    @Test fun cardGroupedOrPlain() {
        assertEquals(listOf(card), values("شماره کارت: 6037-9912-3456-7893 به نام علی"))
        assertEquals(listOf(card), values("لطفاً به ۶۰۳۷ ۹۹۱۲ ۳۴۵۶ ۷۸۹۳ واریز کنید"))
        assertEquals(listOf(card), values("کارت $card"))
        val r = detect("کارت $card")
        assertEquals(SmartCopyKind.CARD, r[0].kind)
        assertEquals("کپی شماره کارت", r[0].label)
        assertFalse(r[0].sensitive)
    }

    @Test fun cardFailingLuhnIgnored() {
        assertTrue(values("شماره 6037991234567890").isEmpty())
    }

    @Test fun shebaWithPrefixSpacesAndWord() {
        assertEquals(listOf(sheba), values("شبا: IR05 0170 0000 0012 3456 7890 12"))
        assertEquals(listOf(sheba), values("ir050170000000123456789012"))
        assertEquals(listOf(sheba), values("شماره شبا ۰۵۰۱۷۰۰۰۰۰۰۰۱۲۳۴۵۶۷۸۹۰۱۲"))
        assertEquals("کپی شبا", detect(sheba)[0].label)
        // رقم کنترلی اشتباه
        assertTrue(values("IR060170000000123456789012").isEmpty())
    }

    @Test fun shebaDigitsAreNotReusedAsCardOrCode() {
        val r = detect("کد ورود 4821. شبا IR050170000000123456789012")
        assertEquals(listOf("4821", sheba), r.map { it.value })
    }

    @Test fun combinedAndCapped() {
        val r = detect("کد تایید 4821\nکارت $card\nکارت دوم $card2\nشبا $sheba")
        assertEquals(SmartCopyDetector.MAX_ITEMS, r.size)
        assertEquals(listOf("4821", card, card2), r.map { it.value })
    }

    @Test fun deduped() {
        assertEquals(listOf(card), values("کارت $card یا ${card.chunked(4).joinToString("-")}"))
    }

    @Test fun plainMessagesHaveNothing() {
        assertTrue(values("سلام، فردا ساعت ۵ می‌بینمت").isEmpty())
        assertTrue(values("").isEmpty())
        assertTrue(values("قیمت 4500 تومان").isEmpty())
    }
}
