package com.pakat.messenger.engine

/**
 * تصمیم اسکرول خودکار وقتی فهرست (گفتگوها یا پیام‌های یک گفتگو) با داده‌ی تازه عوض می‌شود.
 *
 * چرا لازم است: LazyColumn جای اسکرول را با «کلید» اولین ردیف دیده‌شده نگه می‌دارد. وقتی ردیف تازه‌ای
 * بالای فهرست (یا در صفحه‌ی گفتگو با reverseLayout، پایین آن) اضافه می‌شود، همان ردیف قبلی در دید می‌ماند و
 * ردیف تازه بیرون از صفحه قرار می‌گیرد؛ پس کاربر باید خودش اسکرول کند. این کلاس فقط تصمیم می‌گیرد
 * (بدون وابستگی به اندروید) تا قابل آزمون باشد.
 *
 * در هر دو فهرست، اندیس ۰ «لبه» است: بالاترین گفتگو در صفحه‌ی گفتگوها، و جدیدترین پیام در صفحه‌ی گفتگو.
 */
object AutoScrollPolicy {

    /** کاربر تا چند ردیف دور از لبه هنوز «نزدیک لبه» حساب می‌شود. */
    const val NEAR_EDGE_ITEMS = 1

    enum class Action {
        /** کاری لازم نیست. */
        NONE,

        /** به لبه (اندیس ۰) اسکرول شود. */
        SCROLL_TO_EDGE,

        /** کاربر را جابه‌جا نکن؛ دکمه‌ی «پیام جدید ↓» با شمارنده نشان داده شود. */
        SHOW_INDICATOR,
    }

    data class Decision(val action: Action, val newCount: Int = 0)

    /** تعداد کلیدهای ابتدای [newKeys] که در [oldKeys] نبوده‌اند (ردیف‌های تازه‌ی لبه). */
    fun <K> newAtEdge(oldKeys: List<K>, newKeys: List<K>): Int {
        if (oldKeys.isEmpty()) return 0
        val old = oldKeys.toHashSet()
        var n = 0
        for (k in newKeys) {
            if (k in old) break
            n++
        }
        return n
    }

    /**
     * آیا کاربر پیش از تغییر، نزدیک لبه بود؟ [anchorKey] کلید اولین ردیف دیده‌شده است. چون LazyColumn همین کلید
     * را بعد از درج هم در دید نگه می‌دارد، جایش در فهرست قبلی ([oldKeys]) موقعیت واقعی کاربر پیش از تغییر است،
     * چه چیدمان تازه اعمال شده باشد چه نه.
     */
    fun <K> wasNearEdge(oldKeys: List<K>, newKeys: List<K>, anchorKey: K?, threshold: Int = NEAR_EDGE_ITEMS): Boolean {
        if (anchorKey == null) return true // هنوز چیزی چیده نشده
        val idx = oldKeys.indexOf(anchorKey)
        if (idx >= 0) return idx <= threshold
        // ردیف دیده‌شده خودش تازه است (مثلاً زیر حاشیه‌ی بالا افتاده): یعنی کاربر کنار لبه است
        val inNew = newKeys.indexOf(anchorKey)
        return inNew >= 0 && inNew < newAtEdge(oldKeys, newKeys) + threshold + 1
    }

    /**
     * صفحه‌ی گفتگو (جدیدترین پیام = اندیس ۰).
     * - پیام تازه‌ای که خود کاربر فرستاده → همیشه اسکرول به جدیدترین.
     * - پیام دریافتی و کاربر نزدیک جدیدترین → اسکرول.
     * - پیام دریافتی و کاربر بالاتر در حال خواندن تاریخچه → نشانگر با تعداد پیام‌های دریافتی تازه.
     * بارگذاری پیام‌های قدیمی‌تر (اضافه شدن به انتها)، حذف پیام و بارگذاری اول هیچ کاری نمی‌کنند.
     */
    fun <K> forChat(
        oldKeys: List<K>,
        newKeys: List<K>,
        anchorKey: K?,
        isOutgoing: (K) -> Boolean,
        threshold: Int = NEAR_EDGE_ITEMS,
    ): Decision {
        val n = newAtEdge(oldKeys, newKeys)
        if (n == 0) return Decision(Action.NONE)
        val fresh = newKeys.subList(0, n)
        if (fresh.any(isOutgoing)) return Decision(Action.SCROLL_TO_EDGE, n)
        if (wasNearEdge(oldKeys, newKeys, anchorKey, threshold)) return Decision(Action.SCROLL_TO_EDGE, n)
        return Decision(Action.SHOW_INDICATOR, fresh.count { !isOutgoing(it) })
    }

    /**
     * فهرست گفتگوها (بالاترین گفتگو = اندیس ۰). اگر گفتگوی اول عوض شد (گفتگوی تازه، یا گفتگویی که با پیام
     * تازه بالا آمد) و کاربر نزدیک بالای فهرست بود، به بالا اسکرول شود؛ اگر پایین‌تر است جابه‌جا نشود.
     */
    fun <K> forList(oldKeys: List<K>, newKeys: List<K>, anchorKey: K?, threshold: Int = NEAR_EDGE_ITEMS): Action {
        if (oldKeys.isEmpty() || newKeys.isEmpty()) return Action.NONE
        val top = newKeys.first()
        if (top == oldKeys.first()) return Action.NONE
        return if (wasNearEdge(oldKeys, newKeys, anchorKey, threshold)) Action.SCROLL_TO_EDGE else Action.NONE
    }
}
