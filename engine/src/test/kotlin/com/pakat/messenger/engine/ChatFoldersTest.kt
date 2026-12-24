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

class ChatFolderDeleteTest {
    private data class Row(val list: String, val value: String)

    @Test fun deleteRemovesEveryRowOfTheFolder() {
        val meta = FolderMeta(order = listOf("bank", "فروشگاه", "کار"), hidden = setOf("فروشگاه", "promo"), labels = mapOf("bank" to "بانک‌ها"))
        val rows = ChatFolders.encode(meta).map { Row(it.first, it.second) } + listOf(
            Row(ChatFolders.GROUP_PREFIX + "فروشگاه", "700*"),
            Row(ChatFolders.GROUP_PREFIX + "فروشگاه", "سفارش"),
            Row(ChatFolders.GROUP_PREFIX + " فروشگاه ", "legacy"),
            Row(ChatFolders.GROUP_PREFIX + "کار", "شرکت"),
            Row(ChatFolders.GROUP_PREFIX + "bank", "mybank"),
            Row("whitelist", "فروشگاه"),
        )
        val gone = ChatFolders.rowsToDelete(rows, "فروشگاه", { it.list }, { it.value })
        val left = rows - gone.toSet()
        // هیچ ردیفی که به «فروشگاه» اشاره کند باقی نمی‌ماند
        assertTrue(left.none { ChatFolders.rowBelongsTo(it.list, it.value, "فروشگاه") })
        assertEquals(5, gone.size) // ۲ الگو + نسخه‌ی قدیمی + ترتیب + پنهان
        // پوشه‌های دیگر، الگوهای گروه داخلی و فهرست‌های دیگر دست نمی‌خورند
        assertTrue(Row(ChatFolders.GROUP_PREFIX + "کار", "شرکت") in left)
        assertTrue(Row(ChatFolders.GROUP_PREFIX + "bank", "mybank") in left)
        assertTrue(Row("whitelist", "فروشگاه") in left)
        val metaAfter = ChatFolders.decode(left.filter { it.list.startsWith(ChatFolders.META_PREFIX) }.map { it.list to it.value })
        assertFalse("فروشگاه" in metaAfter.order)
        assertFalse("فروشگاه" in metaAfter.hidden)
        assertTrue("promo" in metaAfter.hidden)
        assertEquals("بانک‌ها", metaAfter.labels["bank"])
    }

    @Test fun builtinFoldersAreNeverDeleted() {
        val rows = listOf(ChatFolders.GROUP_PREFIX + "bank" to "x", ChatFolders.LIST_HIDDEN to "bank")
        assertTrue(ChatFolders.rowsToDelete(rows, "bank", { it.first }, { it.second }).isEmpty())
        assertTrue(ChatFolders.rowsToDelete(rows, "all", { it.first }, { it.second }).isEmpty())
    }

    @Test fun pruneDropsStaleReferencesSoDeletedFolderCannotReturn() {
        // نسخه‌ی قدیمی تنظیمات که هنوز پوشه‌ی حذف‌شده را دارد
        val stale = FolderMeta(order = listOf("کار", "حذف‌شده", "bank"), hidden = setOf("حذف‌شده", "otp"), labels = mapOf("حذف‌شده" to "x", "bank" to "ب"))
        val pruned = ChatFolders.prune(stale, listOf("کار"))
        assertEquals(listOf("کار", "bank"), pruned.order)
        assertEquals(setOf("otp"), pruned.hidden)
        assertEquals(mapOf("bank" to "ب"), pruned.labels)
        // پوشه‌ی تازه با همان نام، وضعیت پنهانِ پوشه‌ی حذف‌شده را به ارث نمی‌برد
        assertTrue("حذف‌شده" in ChatFolders.visibleKeys(listOf("کار", "حذف‌شده"), pruned))
    }

    @Test fun afterDeleteConversationFallsBackToNormalGrouping() {
        val groups = mapOf("فروشگاه" to listOf("بانک"))
        assertEquals("فروشگاه", ChatGroups.classify("+989121234567", "بانک ملت: واریز", false, groups))
        assertEquals(ChatGroups.BANK, ChatGroups.classify("+989121234567", "بانک ملت: واریز", false, emptyMap()))
    }
}

class BulkTest {
    @Test fun selectAllKeepsOnlyExceptions() {
        var s = BulkSelection.everything<Long>()
        assertEquals(800, s.count(800))
        s = s.toggle(5L).toggle(6L)
        assertEquals(798, s.count(800))
        assertFalse(s.isSelected(5L))
        assertTrue(s.isSelected(7L))
        s = s.toggle(5L)
        assertTrue(s.isSelected(5L))
        assertEquals(799, s.count(800))
    }

    @Test fun explicitSelection() {
        val s = BulkSelection.none<Long>().toggle(1L).toggle(2L)
        assertEquals(2, s.count(800))
        assertTrue(s.isSelected(1L))
        assertFalse(s.isSelected(3L))
        assertTrue(BulkSelection.none<Long>().isEmpty(10))
    }

    @Test fun chunksAndProgressText() {
        val c = Bulk.chunks((1..450).toList(), 200)
        assertEquals(listOf(200, 200, 50), c.map { it.size })
        assertEquals("در حال بازیابی ۱۲۰ از ۸۰۰…", Bulk.progressText("بازیابی", 120, 800))
    }
}
