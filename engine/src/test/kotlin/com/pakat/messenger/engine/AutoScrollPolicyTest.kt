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
        val d = AutoScrollPolicy.forChat(old, listOf("s6out") + old, anchorKey = "s2", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessageScrollsWhenAtNewest() {
        val d = AutoScrollPolicy.forChat(old, listOf("s6") + old, anchorKey = "s5", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessageScrollsWhenNearNewest() {
        val d = AutoScrollPolicy.forChat(old, listOf("s6") + old, anchorKey = "s4", isOutgoing = isOut)
        assertEquals(Action.SCROLL_TO_EDGE, d.action)
    }

    @Test fun receivedMessagesShowIndicatorWhenReadingHistory() {
        val d = AutoScrollPolicy.forChat(old, listOf("s7", "s6") + old, anchorKey = "s2", isOutgoing = isOut)
        assertEquals(Action.SHOW_INDICATOR, d.action)
        assertEquals(2, d.newCount)
    }

    @Test fun loadingOlderMessagesDoesNothing() {
        val d = AutoScrollPolicy.forChat(old, old + listOf("s0"), anchorKey = "s1", isOutgoing = isOut)
        assertEquals(Action.NONE, d.action)
    }

    @Test fun deletingNewestDoesNothing() {
        val d = AutoScrollPolicy.forChat(old, old.drop(1), anchorKey = "s5", isOutgoing = isOut)
        assertEquals(Action.NONE, d.action)
    }

    @Test fun firstLoadDoesNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forChat(emptyList(), old, anchorKey = null, isOutgoing = isOut).action)
    }

    @Test fun unchangedListDoesNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forChat(old, old, anchorKey = "s5", isOutgoing = isOut).action)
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
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, now, anchorKey = "ali"))
    }

    @Test fun brandNewConversationScrollsWhenNearTop() {
        assertEquals(Action.SCROLL_TO_EDGE, AutoScrollPolicy.forList(threads, listOf("new") + threads, anchorKey = "bank"))
    }

    @Test fun noYankWhenScrolledFarDown() {
        assertEquals(Action.NONE, AutoScrollPolicy.forList(threads, listOf("new") + threads, anchorKey = "otp"))
    }

    @Test fun sameTopConversationDoesNothing() {
        // پیام تازه در همان گفتگوی اول: ترتیب عوض نمی‌شود
        assertEquals(Action.NONE, AutoScrollPolicy.forList(threads, threads, anchorKey = "ali"))
        // بارگذاری گفتگوهای قدیمی‌تر در انتهای فهرست
        assertEquals(Action.NONE, AutoScrollPolicy.forList(threads, threads + "old", anchorKey = "otp"))
    }

    @Test fun emptyListsDoNothing() {
        assertEquals(Action.NONE, AutoScrollPolicy.forList(emptyList(), threads, anchorKey = null))
        assertEquals(Action.NONE, AutoScrollPolicy.forList(threads, emptyList(), anchorKey = "ali"))
    }
}
