package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationGroupsTest {

    @Test fun bankMessageByText() {
        assertEquals(
            ChatGroups.BANK,
            ChatGroups.classify("+981000555", "برداشت ۵۰۰۰۰۰ ریال، تاریخ ۱۴۰۵/۰۹/۲۰، ساعت ۱۴:۳۰", isContact = false),
        )
    }

    @Test fun bankMessageBySenderName() {
        assertEquals(
            ChatGroups.BANK,
            ChatGroups.classify("BankMellat", "موجودی حساب شما ۱٬۰۰۰٬۰۰۰ ریال است", isContact = false),
        )
    }

    @Test fun bankCardPurchase() {
        assertEquals(
            ChatGroups.BANK,
            ChatGroups.classify("2000123", "خرید موفق ۵۰۰٬۰۰۰ ریال، کارت ۶۰۳۷****۱۲۳۴", isContact = false),
        )
    }

    @Test fun bankAmountFromAccount() {
        assertEquals(
            ChatGroups.BANK,
            ChatGroups.classify("2000123", "مبلغ ۱۲۰٬۰۰۰ تومان از حساب شما کسر شد", isContact = false),
        )
    }

    @Test fun bankBySenderShortName() {
        assertEquals(ChatGroups.BANK, ChatGroups.classify("Saman", "پیام شما ثبت شد", isContact = false))
        assertEquals(ChatGroups.BANK, ChatGroups.classify("Parsian", "اعلان جدید", isContact = false))
    }

    @Test fun bankNameInsideText() {
        assertEquals(
            ChatGroups.BANK,
            ChatGroups.classify("2000123", "بانک ملت: رمز پویا 12345", isContact = false),
        )
    }

    @Test fun giftCardPurchaseIsNotBank() {
        assertEquals(
            ChatGroups.PROMO,
            ChatGroups.classify("+989121234567", "خرید کارت هدیه با تخفیف ویژه", isContact = false),
        )
    }

    @Test fun contactPersonalMessage() {
        assertEquals(
            ChatGroups.CONTACTS,
            ChatGroups.classify("+989121234567", "سلام، فردا می‌بینمت", isContact = true),
        )
    }

    @Test fun unknownSenderPersonalMessageIsUngrouped() {
        assertNull(ChatGroups.classify("+989121234567", "سلام، فردا می‌بینمت", isContact = false))
    }

    @Test fun otpMessage() {
        assertEquals(
            ChatGroups.OTP,
            ChatGroups.classify("300012", "کد ورود شما 483921 است.", isContact = false),
        )
    }

    @Test fun promoMessage() {
        assertEquals(
            ChatGroups.PROMO,
            ChatGroups.classify("+989121234567", "فرصت ویژه! برای دریافت جایزه روی لینک bit.ly/abc کلیک کنید.", isContact = false),
        )
    }

    @Test fun promoIsNotClassifiedAsBankJustBecauseOfKharid() {
        // «خرید» به‌تنهایی نشانه‌ی بانکی نیست؛ «خرید کنید» نشانه‌ی تبلیغ است.
        assertEquals(
            ChatGroups.PROMO,
            ChatGroups.classify("+989121234567", "همین حالا خرید کنید", isContact = false),
        )
    }

    @Test fun customGroupBySenderWildcard() {
        val groups = mapOf("فروشگاه" to listOf("700*"))
        assertEquals("فروشگاه", ChatGroups.classify("70012345", "سفارش شما ارسال شد", false, groups))
    }

    @Test fun customGroupByKeyword() {
        val groups = mapOf("فروشگاه" to listOf("سفارش"))
        assertEquals("فروشگاه", ChatGroups.classify("+989121234567", "سفارش شما ارسال شد", false, groups))
    }

    @Test fun customGroupTakesPriorityOverContact() {
        val groups = mapOf("خانواده" to listOf("0912123*"))
        assertEquals("خانواده", ChatGroups.classify("09121234567", "سلام", true, groups))
    }

    @Test fun builtInGroupCanReceiveExtraRules() {
        val groups = mapOf(ChatGroups.BANK to listOf("1000*"))
        assertEquals(ChatGroups.BANK, ChatGroups.classify("1000123", "سلام", false, groups))
        // نام داخلی «بانک» به‌عنوان گروه سفارشی تکراری ساخته نمی‌شود.
        assertTrue(ChatGroups.BUILTIN_SET.contains(ChatGroups.BANK))
        assertFalse(ChatGroups.BUILTIN_SET.contains("فروشگاه"))
    }

    @Test fun customRuleForContactsGroup() {
        val groups = mapOf(ChatGroups.CONTACTS to listOf("1000*"))
        assertEquals(ChatGroups.CONTACTS, ChatGroups.classify("1000555", "پیام ساده", false, groups))
    }

    @Test fun customPromoWordsReplaceDefaults() {
        assertEquals(
            ChatGroups.PROMO,
            ChatGroups.classify("x", "این یک پیام ویژه است", false, promoWords = listOf("پیام ویژه")),
        )
        assertNull(
            ChatGroups.classify("x", "این یک پیام ویژه است", false, promoWords = listOf("کلمه دیگر")),
        )
    }

    @Test fun emptyPromoWordsFallsBackToDefaults() {
        assertEquals(
            ChatGroups.PROMO,
            ChatGroups.classify("x", "تخفیف ویژه", false, promoWords = emptyList()),
        )
    }

    @Test fun emptyInputsReturnNull() {
        assertNull(ChatGroups.classify("", "", false))
        assertNull(ChatGroups.classify("", "   ", false))
    }

    @Test fun matchesRuleHandlesNormalization() {
        assertTrue(ChatGroups.matchesRule("+989121234567", "", "0912*"))
        assertTrue(ChatGroups.matchesRule("09121234567", "", "+989121234567"))
        assertTrue(ChatGroups.matchesRule("x", "کد ورود شما", "کد ورود"))
        assertTrue(ChatGroups.matchesRule("x", "کد ورود شما", "کد‌ورود"))
        assertFalse(ChatGroups.matchesRule("x", "سلام", ""))
        assertFalse(ChatGroups.matchesRule("x", "سلام", "خداحافظ"))
    }
}
