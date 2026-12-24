package com.pakat.messenger.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatFoldersTest {
    private val customs = listOf("فروشگاه", "کار")

    @Test fun defaultOrder() {
        assertEquals(
            listOf("all", "contacts", "bank", "otp", "promo", "فروشگاه", "کار").sorted().size,
            ChatFolders.orderedKeys(customs, FolderMeta()).size,
        )
        val keys = ChatFolders.orderedKeys(customs, FolderMeta())
        assertEquals(ChatGroups.BUILTIN, keys.take(5))
        assertEquals(customs.sorted(), keys.drop(5))
    }

    @Test fun moveUpAndDownKeepsAllFirst() {
        var meta = FolderMeta()
        meta = ChatFolders.move(customs, meta, "کار", -1)
        val keys = ChatFolders.orderedKeys(customs, meta)
        assertEquals(ChatGroups.ALL, keys.first())
        assertTrue(keys.indexOf("کار") < keys.indexOf("فروشگاه"))
        // «همه» جابه‌جا نمی‌شود و هیچ پوشه‌ای بالای آن نمی‌رود
        assertEquals(meta, ChatFolders.move(customs, meta, ChatGroups.ALL, 1))
        assertEquals(meta, ChatFolders.move(customs, meta, ChatGroups.CONTACTS, -1))
        // پایین‌تر از آخر نمی‌رود
        val last = keys.last()
        assertEquals(meta, ChatFolders.move(customs, meta, last, 1))
    }

    @Test fun hideAndShow() {
        var meta = ChatFolders.setHidden(FolderMeta(), ChatGroups.PROMO, true)
        assertFalse(ChatGroups.PROMO in ChatFolders.visibleKeys(customs, meta))
        assertTrue(ChatGroups.PROMO in ChatFolders.orderedKeys(customs, meta))
        meta = ChatFolders.setHidden(meta, ChatGroups.ALL, true)
        assertTrue(ChatGroups.ALL in ChatFolders.visibleKeys(customs, meta))
        meta = ChatFolders.setHidden(meta, ChatGroups.PROMO, false)
        assertTrue(ChatGroups.PROMO in ChatFolders.visibleKeys(customs, meta))
    }

    @Test fun builtinLabels() {
        val meta = ChatFolders.setLabel(FolderMeta(), ChatGroups.PROMO, "آگهی‌ها")
        assertEquals("آگهی‌ها", ChatFolders.label(ChatGroups.PROMO, meta))
        assertEquals("بانک", ChatFolders.label(ChatGroups.BANK, meta))
        // نام خالی یا پیش‌فرض یعنی بازگشت به پیش‌فرض
        assertTrue(ChatFolders.setLabel(meta, ChatGroups.PROMO, "  ").labels.isEmpty())
        assertTrue(ChatFolders.setLabel(meta, ChatGroups.PROMO, "تبلیغات").labels.isEmpty())
    }

    @Test fun renameKeepsPositionAndHidden() {
        var meta = ChatFolders.move(customs, FolderMeta(), "کار", -3)
        meta = ChatFolders.setHidden(meta, "کار", true)
        val pos = ChatFolders.orderedKeys(customs, meta).indexOf("کار")
        val renamed = ChatFolders.rename(meta, "کار", "اداره")
        val newCustoms = listOf("فروشگاه", "اداره")
        assertEquals(pos, ChatFolders.orderedKeys(newCustoms, renamed).indexOf("اداره"))
        assertTrue("اداره" in renamed.hidden)
        assertFalse("کار" in renamed.hidden)
    }

    @Test fun removeCleansMeta() {
        var meta = ChatFolders.move(customs, FolderMeta(), "کار", -1)
        meta = ChatFolders.setHidden(meta, "کار", true)
        val removed = ChatFolders.remove(meta, "کار")
        assertFalse("کار" in removed.order)
        assertFalse("کار" in removed.hidden)
    }

    @Test fun validateName() {
        val meta = ChatFolders.setLabel(FolderMeta(), ChatGroups.PROMO, "آگهی")
        assertNotNull(ChatFolders.validateName("  ", customs, meta))
        assertNotNull(ChatFolders.validateName("bank", customs, meta))
        assertNotNull(ChatFolders.validateName("فروشگاه", customs, meta))
        assertNotNull(ChatFolders.validateName("بانک", customs, meta))
        assertNotNull(ChatFolders.validateName("آگهی", customs, meta))
        assertNull(ChatFolders.validateName("خانواده", customs, meta))
        // ویرایش همان پوشه با همان نام مجاز است
        assertNull(ChatFolders.validateName("فروشگاه", customs, meta, editing = "فروشگاه"))
        assertNull(ChatFolders.validateName("تبلیغات", customs, meta, editing = ChatGroups.PROMO))
        assertNotNull(ChatFolders.validateName("بانک", customs, meta, editing = ChatGroups.PROMO))
    }

    @Test fun encodeDecodeRoundTrip() {
        var meta = ChatFolders.move(customs, FolderMeta(), "کار", -2)
        meta = ChatFolders.setHidden(meta, ChatGroups.OTP, true)
        meta = ChatFolders.setLabel(meta, ChatGroups.BANK, "بانک‌ها|حساب")
        val decoded = ChatFolders.decode(ChatFolders.encode(meta))
        assertEquals(meta.order, decoded.order)
        assertEquals(meta.hidden, decoded.hidden)
        assertEquals(meta.labels, decoded.labels)
        // ترتیب بیش از ۱۰ پوشه هم درست بازخوانی می‌شود
        val many = (1..12).map { "g$it" }
        val m2 = FolderMeta(order = many.reversed())
        assertEquals(many.reversed(), ChatFolders.decode(ChatFolders.encode(m2).shuffled()).order)
    }

    @Test fun folderOrderDecidesClassificationPriority() {
        val groups = mapOf("الف" to listOf("سفارش"), "ب" to listOf("سفارش"))
        assertEquals("الف", ChatGroups.classify("+989121234567", "سفارش شما ثبت شد", false, ChatFolders.orderGroups(groups, FolderMeta())))
        val meta = ChatFolders.move(groups.keys, FolderMeta(), "ب", -1)
        assertEquals("ب", ChatGroups.classify("+989121234567", "سفارش شما ثبت شد", false, ChatFolders.orderGroups(groups, meta)))
    }
}
