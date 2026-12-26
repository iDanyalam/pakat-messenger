package com.pakat.messenger.engine

import com.pakat.messenger.engine.AutoScrollPolicy.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoScrollPolicyTest {
    // صفحه‌ی گفتگو: اندیس ۰ جدیدترین پیام؛ کلیدها مثل uid («s» پیامک دریافتی/ارسالی)
    private val old = listOf("s5", "s4", "s3", "s2", "s1")
    private val outgoing = setOf("s6out", "s7out")
    private val isOut: (String) -> Boolean = { it in outgoing }

    @Test fun newAtEdgeCountsOnlyLeadingNewKeys() {
        assertEquals(2, AutoScrollPolicy.newAtEdge(old, listOf("s7", "s6") + old))
        assertEquals(0, AutoScrollPolicy.newAtEdge(old, old + listOf("s0")))
        assertEquals(0, AutoScrollPolicy.newAtEdge(emptyList(), old))
    }

    @Test fun sentMessageAlwaysScrollsEvenWhenReadingHistory() {
        val d = AutoScrollPolicy.forChatAnchored(old, listOf("s6out") + old, anchorKey = "s2", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessageScrollsWhenAtNewest() {
        val d = AutoScrollPolicy.forChatAnchored(old, listOf("s6") + old, anchorKey = "s5", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessageScrollsWhenNearNewest() {
        val d = AutoScrollPolicy.forChatAnchored(old, listOf("s6") + old, anchorKey = "s4", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessagesShowIndicatorWhenReadingHistory() {
        val d = AutoScrollPolicy.forChatAnchored(old, listOf("s7", "s6") + old, anchorKey = "s2", isOutgoing = isOut)
        assertEquals(Action.SHOW_INDICATOR, d.action)
        assertEquals(2, d.newCount)
    }

    @Test fun loadingOlderMessagesDoesNothing() {
        val d = AutoScrollPolicy.forChatAnchored(old, old + listOf("s0"), anchorKey = "s1", isOutgoing = isOut)
        assertEquals(Action.NONE, d.action)
    }

    @Test fun deletingNewestDoesNothing() {
        val d = AutoScrollPolicy.forChatAnchored(old, old.drop(1), anchorKey = "s5", isOutgoing = isOut)
        assertEquals(Action.NONE, d.action)
    }

    @Test fun firstLoadDoesNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forChatAnchored(emptyList(), old, anchorKey = null, isOutgoing = isOut).action)
    }

    @Test fun unchangedListDoesNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forChatAnchored(old, old, anchorKey = "s5", isOutgoing = isOut).action)
    }

    @Test fun anchorThatIsItselfNewCountsAsNearEdge() {
        assertTrue(AutoScrollPolicy.wasNearEdge(old, listOf("s6") + old, anchorKey = "s6"))
        assertFalse(AutoScrollPolicy.wasNearEdge(old, listOf("s6") + old, anchorKey = "s1"))
        assertTrue(AutoScrollPolicy.wasNearEdge(old, old, anchorKey = null))
    }

    // فهرست گفتگوها: اندیس ۰ بالاترین گفتگو؛ کلید = نشانی فرستنده
    private val threads = listOf("ali", "bank", "reza", "shop", "otp", "mom")

    @Test fun conversationMovedToTopScrollsWhenAtTop() {
        val now = listOf("mom") + threads.dropLast(1)
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forListAnchored(threads, now, anchorKey = "ali"))
    }

    @Test fun brandNewConversationScrollsWhenNearTop() {
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forListAnchored(threads, listOf("new") + threads, anchorKey = "bank"))
    }

    @Test fun noYankWhenScrolledFarDown() {
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(threads, listOf("new") + threads, anchorKey = "otp"))
    }

    @Test fun sameTopConversationDoesNothing() {
        // پیام تازه در همان گفتگوی اول: ترتیب عوض نمی‌شود
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(threads, threads, anchorKey = "ali"))
        // بارگذاری گفتگوهای قدیمی‌تر در انتهای فهرست
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(threads, threads + "old", anchorKey = "otp"))
    }

    @Test fun emptyListsDoNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(emptyList(), threads, anchorKey = null))
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(threads, emptyList(), anchorKey = "ali"))
    }

    // --- رفع باگ ۲.۷.۳: پیام دریافتی در صفحه‌ی گفتگوها اسکرول نمی‌کرد ---

    @Test fun anchorReadAfterLayoutMisjudgesMovedThread() {
        // در ظاهر شیشه‌ای، گفتگوی جابه‌جاشده («mom») پس از چیدمان در حاشیه‌ی بالا چیده می‌شود و اولین ردیف
        // دیده‌شده می‌شود؛ جایش در فهرست قبلی پایین است، پس تصمیم مبتنی بر کلید به‌اشتباه «اسکرول نکن» بود.
        val now = listOf("mom") + threads.dropLast(1)
        assertEquals(Action.NONE, AutoScrollPolicy.forListAnchored(threads, now, anchorKey = "mom"))
        // با وضعیتی که پیش از تغییر ثبت شده، تصمیم درست است
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, now, wasNearEdge = true))
    }

    @Test fun trackerIgnoresLayoutShiftWithoutScroll() {
        val t = AutoScrollPolicy.EdgeTracker()
        t.onScroll(0, inProgress = false) // بالای فهرست
        // گفتگوی تازه بالای فهرست درج شد؛ LazyColumn ردیف قبلی را نگه داشت و اندیس اول بدون اسکرول ۰ → ۳ شد
        t.onScroll(3, inProgress = false)
        assertTrue(t.nearEdge)
    }

    @Test fun trackerFollowsUserScrollAndFling() {
        val t = AutoScrollPolicy.EdgeTracker()
        t.onScroll(0, inProgress = false)
        t.onScroll(2, inProgress = true)
        t.onScroll(6, inProgress = true)
        t.onScroll(8, inProgress = false) // پایان پرتاب: موقعیت نهایی
        assertFalse(t.nearEdge)
        // درج بالای فهرست وقتی کاربر پایین است: باز هم «دور از لبه»
        t.onScroll(9, inProgress = false)
        assertFalse(t.nearEdge)
        // کاربر خودش به بالا برگشت
        t.onScroll(3, inProgress = true)
        t.onScroll(0, inProgress = false)
        assertTrue(t.nearEdge)
    }

    @Test fun trackerAcceptsRestoredPositionOnFirstCall() {
        // برگشت به صفحه با موقعیت ذخیره‌شده‌ی پایین فهرست: نباید با پیام تازه به بالا پرتاب شود
        val t = AutoScrollPolicy.EdgeTracker()
        t.onScroll(12, inProgress = false)
        assertFalse(t.nearEdge)
    }

    @Test fun existingThreadMovingToTopScrollsWhenUserWasAtTop() {
        val t = AutoScrollPolicy.EdgeTracker()
        t.onScroll(0, false)
        val now = listOf("otp") + threads.filter { it != "otp" }
        t.onScroll(1, false) // جابه‌جایی چیدمان
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, now, t.nearEdge))
    }

    @Test fun newThreadAppearingScrollsWhenUserWasAtTop() {
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, listOf("new") + threads, wasNearEdge = true))
        assertEquals(Action.NONE, AutoScrollPolicy.forList(threads, listOf("new") + threads, wasNearEdge = false))
    }

    @Test fun unreadFilterViewThreadAppearingAtTop() {
        // نمای «فقط خوانده‌نشده»: گفتگویی که خوانده شده بود با پیام تازه وارد نما می‌شود
        val unreadOnly = listOf("bank", "shop")
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(unreadOnly, listOf("mom", "bank", "shop"), wasNearEdge = true))
        // پوشه‌ای که گفتگوی اولش خودش پیام تازه گرفت: ترتیب عوض نمی‌شود
        assertEquals(Action.NONE, AutoScrollPolicy.forList(unreadOnly, unreadOnly, wasNearEdge = true))
    }

    @Test fun intermediateCancelledUpdateStillScrollsAgainstSettledKeys() {
        // به‌روزرسانی دو مرحله‌ای: A → B (اسکرول شروع و لغو شد) → C با همان گفتگوی اول B.
        // مقایسه با آخرین فهرست تثبیت‌شده (A) انجام می‌شود، نه B.
        val b = listOf("mom") + threads.dropLast(1)
        val c = listOf("mom", "new") + threads.dropLast(1)
        assertEquals(Action.NONE, AutoScrollPolicy.forList(b, c, wasNearEdge = true))
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, c, wasNearEdge = true))
    }

    @Test fun chatIncomingUsesPreUpdateState() {
        val t = AutoScrollPolicy.EdgeTracker()
        t.onScroll(0, false)
        t.onScroll(1, false) // پیام تازه پایین درج شد و چیدمان ردیف قبلی را نگه داشت
        val d = AutoScrollPolicy.forChat(old, listOf("s6") + old, t.nearEdge, isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
        val far = AutoScrollPolicy.EdgeTracker()
        far.onScroll(10, false)
        val d2 = AutoScrollPolicy.forChat(old, listOf("s6") + old, far.nearEdge, isOut)
        assertEquals(Action.SHOW_INDICATOR, d2.action)
        assertEquals(1, d2.newCount)
        // پیام ارسالی حتی وقتی بالاتر است
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forChat(old, listOf("s6out") + old, far.nearEdge, isOut).action)
    }
}
