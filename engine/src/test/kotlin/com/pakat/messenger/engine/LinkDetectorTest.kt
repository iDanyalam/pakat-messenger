package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkDetectorTest {
    private fun links(s: String) = LinkDetector.detect(s)
    private fun texts(s: String) = links(s).map { it.text }
    private fun targets(s: String) = links(s).map { it.target }

    // ---- نشانی‌ها ----

    @Test fun httpsInsidePersian() {
        val s = "برای پیگیری سفارش روی https://shop.example.ir/order/123 بزنید"
        val l = links(s).single()
        assertEquals("https://shop.example.ir/order/123", l.text)
        assertEquals(LinkType.URL, l.type)
        assertEquals(l.text, s.substring(l.start, l.end))
        assertEquals("shop.example.ir", l.host)
    }

    @Test fun persianGluedAfterNewline() {
        val s = "جشنواره‌ی تخفیف:\nhttps://x.ir/a\nلغو۱۱"
        assertEquals(listOf("https://x.ir/a"), texts(s))
    }

    @Test fun uppercaseSchemeIsLowercasedInTarget() =
        assertEquals(listOf("https://Example.com/Path"), targets("HTTPS://Example.com/Path"))

    @Test fun trailingPersianPunctuationNotIncluded() {
        assertEquals(listOf("https://example.com/a"), texts("لینک: https://example.com/a،"))
        assertEquals(listOf("https://example.com/a"), texts("آیا https://example.com/a؟"))
        assertEquals(listOf("https://example.com/a"), texts("ببینید https://example.com/a!"))
        assertEquals(listOf("https://example.com/a"), texts("ببینید https://example.com/a."))
        assertEquals(listOf("example.ir"), texts("سایت ما example.ir."))
        assertEquals(listOf("example.ir/abc"), texts("(سایت: example.ir/abc)"))
        assertEquals(listOf("https://example.com"), texts("«https://example.com»"))
        assertEquals(listOf("www.example.com"), texts("به www.example.com، سر بزنید"))
    }

    @Test fun balancedParenthesisKept() =
        assertEquals(listOf("https://en.wikipedia.org/wiki/Tehran_(city)"), texts("ر.ک https://en.wikipedia.org/wiki/Tehran_(city)."))

    @Test fun persianPathKeptInSchemeUrl() =
        assertEquals(listOf("https://fa.wikipedia.org/wiki/ایران"), texts("مقاله https://fa.wikipedia.org/wiki/ایران را بخوانید"))

    @Test fun wwwGetsHttps() {
        val l = links("سایت www.digikala.com را ببینید").single()
        assertEquals("www.digikala.com", l.text)
        assertEquals("https://www.digikala.com", l.target)
        assertEquals("www.digikala.com", l.host)
    }

    @Test fun bareDomains() {
        assertEquals(listOf("example.com"), texts("example.com"))
        assertEquals(listOf("example.ir"), texts("وبسایت example.ir"))
        assertEquals(listOf("https://example.com/ir"), targets("example.com/ir"))
        assertEquals(listOf("sub.domain.co.uk/path?q=1"), texts("see sub.domain.co.uk/path?q=1 now"))
    }

    @Test fun shortLinks() {
        assertEquals(listOf("yun.ir/ab12"), texts("جایزه بگیرید: yun.ir/ab12 لغو۱۱"))
        assertEquals(listOf("b2n.ir/x9"), texts("b2n.ir/x9"))
        assertEquals(listOf("bit.ly/3abcD"), texts("bit.ly/3abcD"))
        assertEquals(listOf("https://t.me/pakat"), targets("کانال t.me/pakat"))
    }

    @Test fun notLinks() {
        assertTrue(links("نسخه‌ی 2.7.1 منتشر شد").isEmpty())
        assertTrue(links("فایل report.pdf و photo.jpg").isEmpty())
        assertTrue(links("مبلغ 1,500,000 ریال واریز شد").isEmpty())
        assertTrue(links("سلام، فردا ساعت ۱۰ می‌بینمت.").isEmpty())
        assertTrue(links("").isEmpty())
    }

    // ---- ایمیل ----

    @Test fun email() {
        val l = links("ایمیل: support@pakat.ir.").single()
        assertEquals("support@pakat.ir", l.text)
        assertEquals(LinkType.EMAIL, l.type)
        assertEquals("mailto:support@pakat.ir", l.target)
        assertEquals("pakat.ir", l.host)
    }

    @Test fun emailDomainNotAlsoUrl() = assertEquals(1, links("a.b@mail.example.com").size)

    // ---- تلفن ----

    @Test fun persianDigitsMobile() {
        val l = links("با شماره‌ی ۰۹۱۲۳۴۵۶۷۸۹ تماس بگیرید").single()
        assertEquals(LinkType.PHONE, l.type)
        assertEquals("۰۹۱۲۳۴۵۶۷۸۹", l.text)
        assertEquals("tel:09123456789", l.target)
    }

    @Test fun arabicIndicDigits() = assertEquals(listOf("tel:09123456789"), targets("رقم ٠٩١٢٣٤٥٦٧٨٩"))

    @Test fun internationalAndSpaced() {
        assertEquals(listOf("tel:+989123456789"), targets("تماس: +۹۸ ۹۱۲ ۳۴۵ ۶۷۸۹"))
        assertEquals(listOf("tel:00989123456789"), targets("0098-912-345-6789"))
        assertEquals(listOf("tel:02112345678"), targets("تلفن ۰۲۱-۱۲۳۴۵۶۷۸."))
    }

    @Test fun phoneFollowedByOtherNumbers() {
        assertEquals(listOf("۰۹۱۲۳۴۵۶۷۸۹"), texts("تماس ۰۹۱۲۳۴۵۶۷۸۹ ۱۲ بهمن"))
        assertEquals(listOf("09123456789", "09351234567"), texts("09123456789 09351234567"))
        assertEquals(listOf("09123456789"), texts("کد 1234 09123456789"))
    }

    @Test fun otpCardAndAmountsAreNotPhones() {
        assertTrue(links("کد تایید شما: ۴۸۲۹۱۳").isEmpty())
        assertTrue(links("Your verification code is 7731").isEmpty())
        assertTrue(links("کارت 6037-9975-1234-5678 مبلغ 1500000").isEmpty())
        assertTrue(links("مانده 120000000 ریال").isEmpty())
        assertTrue(links("شبا IR120170000000123456789012").isEmpty())
    }

    @Test fun mixedMessageOrderAndOffsets() {
        val s = "سلام! سایت: example.ir، ایمیل info@example.ir و تلفن ۰۹۱۲۳۴۵۶۷۸۹؟"
        val l = links(s)
        assertEquals(listOf(LinkType.URL, LinkType.EMAIL, LinkType.PHONE), l.map { it.type })
        l.forEach { assertEquals(it.text, s.substring(it.start, it.end)) }
        assertEquals(listOf("example.ir", "info@example.ir", "۰۹۱۲۳۴۵۶۷۸۹"), l.map { it.text })
    }

    @Test fun phoneInsideUrlIsPartOfUrl() =
        assertEquals(listOf(LinkType.URL), links("https://x.ir/p/09123456789").map { it.type })

    // ---- ایمنی ----

    @Test fun safety() {
        assertTrue(LinkSafety.needsConfirm("+989121234567", isContact = false, fromQuarantine = false))
        assertFalse(LinkSafety.needsConfirm("+989121234567", isContact = true, fromQuarantine = false))
        assertTrue(LinkSafety.needsConfirm("+989121234567", isContact = true, fromQuarantine = true))
        assertFalse(LinkSafety.needsConfirm("BankMellat", isContact = false, fromQuarantine = false))
        assertTrue(LinkSafety.needsConfirm("BankMellat", isContact = false, fromQuarantine = true))
        assertFalse(LinkSafety.needsConfirm("+989121234567", isContact = false, fromQuarantine = false, outgoing = true))
        assertFalse(LinkSafety.isBankSender("09121234567"))
        assertTrue(LinkSafety.isBankSender("Bank Saman"))
    }
}
