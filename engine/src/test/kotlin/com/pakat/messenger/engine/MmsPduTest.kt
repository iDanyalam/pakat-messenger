package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MmsPduTest {
    private fun ByteArrayOutputStream.text(s: String) { write(s.toByteArray(Charsets.UTF_8)); write(0) }
    private fun ByteArrayOutputStream.uintvar(v: Int) {
        val bytes = ArrayList<Int>()
        var x = v
        bytes += x and 0x7F
        x = x shr 7
        while (x > 0) { bytes += (x and 0x7F) or 0x80; x = x shr 7 }
        bytes.reversed().forEach { write(it) }
    }

    @Test fun notificationInd() {
        val o = ByteArrayOutputStream()
        o.write(0x8C); o.write(0x82)                 // type = notification-ind
        o.write(0x98); o.text("T123")                 // transaction id
        o.write(0x8D); o.write(0x92)                 // version 1.2
        o.write(0x89); val from = "+989121234567/TYPE=PLMN".toByteArray()
        o.write(from.size + 2); o.write(0x80); o.write(from); o.write(0)
        o.write(0x8A); o.write(0x80)                 // class personal
        o.write(0x8E); o.write(2); o.write(0x10); o.write(0x00) // size 4096
        o.write(0x88); o.write(4); o.write(0x81); o.write(2); o.write(0x0E); o.write(0x10) // expiry relative
        o.write(0x83); o.text("http://mms.example.ir/abc")
        val p = MmsPdu.parse(o.toByteArray())
        assertEquals(MmsPdu.TYPE_NOTIFICATION_IND, p.messageType)
        assertEquals("T123", p.transactionId)
        assertEquals("+989121234567", p.from)
        assertEquals("http://mms.example.ir/abc", p.contentLocation)
        assertEquals(4096L, p.messageSize)
    }

    @Test fun retrieveConfWithTextAndImage() {
        val o = ByteArrayOutputStream()
        o.write(0x8C); o.write(0x84)
        o.write(0x98); o.text("T9")
        o.write(0x85); o.write(4); o.write(0x65); o.write(0x00); o.write(0x00); o.write(0x00) // date
        o.write(0x89); val from = "09121234567/TYPE=PLMN".toByteArray()
        o.write(from.size + 2); o.write(0x80); o.write(from); o.write(0)
        o.write(0x97); o.text("+989350000000/TYPE=PLMN")
        // subject با charset utf-8
        val subj = "سلام".toByteArray(Charsets.UTF_8)
        o.write(0x96); o.write(subj.size + 2); o.write(0xEA); o.write(subj); o.write(0)
        // Content-Type: multipart.related (general form با پارامتر type)
        o.write(0x84); o.write(1); o.write(0xB3)
        // بدنه: دو بخش
        o.uintvar(2)
        val txt = "متن آزمایشی".toByteArray(Charsets.UTF_8)
        val th = byteArrayOf(3, 0x83.toByte(), 0x81.toByte(), 0xEA.toByte()) // general form: text/plain; charset=utf-8
        o.uintvar(th.size); o.uintvar(txt.size); o.write(th); o.write(txt)
        val img = ByteArray(10) { it.toByte() }
        val ih = byteArrayOf(0x9E.toByte()) // image/jpeg
        o.uintvar(ih.size); o.uintvar(img.size); o.write(ih); o.write(img)

        val p = MmsPdu.parse(o.toByteArray())
        assertEquals(MmsPdu.TYPE_RETRIEVE_CONF, p.messageType)
        assertEquals("09121234567", p.from)
        assertEquals(listOf("+989350000000"), p.to)
        assertEquals("سلام", p.subject)
        assertEquals(0x65000000L, p.dateSeconds)
        assertEquals(2, p.parts.size)
        assertEquals("متن آزمایشی", p.text)
        assertEquals(1, p.images.size)
        assertEquals("image/jpeg", p.images[0].contentType)
        assertTrue(p.images[0].data.contentEquals(img))
    }
}
