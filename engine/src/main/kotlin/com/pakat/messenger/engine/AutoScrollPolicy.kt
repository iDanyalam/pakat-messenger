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
     * آیا کاربر پیش از تغییر، نزدیک لبه بود؟ [anchorKey] کلید اولین ردیفی است که کاربر پیش از تغییر می‌دید.
     *
     * هشدار (علت باگ ۲.۷.۲): این تابع فقط وقتی درست است که [anchorKey] پیش از اعمال چیدمان تازه خوانده شود.
     * اگر بعد از چیدمان خوانده شود و ردیفی که از پایین فهرست بالا آمده در ناحیه‌ی حاشیه‌ی بالا (زیر سربرگ شیشه‌ای)
     * چیده شده باشد، کلید همان ردیف جابه‌جاشده برگردانده می‌شود که جایش در فهرست قبلی پایین است و نتیجه
     * به‌اشتباه «دور از لبه» می‌شود. برای همین صفحه‌ها از [EdgeTracker] استفاده می‌کنند.
     */
    fun <K> wasNearEdge(oldKeys: List<K>, newKeys: List<K>, anchorKey: K?, threshold: Int = NEAR_EDGE_ITEMS): Boolean {
        if (anchorKey == null) return true // هنوز چیزی چیده نشده
        val idx = oldKeys.indexOf(anchorKey)
        if (idx >= 0) return idx <= threshold
        // ردیف دیده‌شده خودش تازه است (مثلاً زیر حاشیه‌ی بالا افتاده): یعنی کاربر کنار لبه است
        val inNew = newKeys.indexOf(anchorKey)
        return inNew >= 0 && inNew < newAtEdge(oldKeys, newKeys) + threshold + 1
    }

    /** اندیس اولین ردیف دیده‌شده [firstIndex] نزدیک لبه است؟ */
    fun isNearEdge(firstIndex: Int, threshold: Int = NEAR_EDGE_ITEMS): Boolean = firstIndex <= threshold

    /**
     * نگه‌دارنده‌ی «کاربر نزدیک لبه بود» که فقط با اسکرول (کشیدن، پرتاب یا اسکرول برنامه‌ای) عوض می‌شود.
     *
     * LazyColumn وقتی ردیفی بالای ردیف دیده‌شده درج یا جابه‌جا می‌شود، بدون اسکرول اندیس اول را عوض می‌کند
     * (مثلاً ۰ → ۱) تا همان ردیف در دید بماند. اگر تصمیم اسکرول از وضعیت بعد از این جابه‌جایی گرفته شود،
     * کاربری که بالای فهرست بود «دور از لبه» دیده می‌شود. این کلاس آن جابه‌جایی‌های بدون اسکرول را نادیده
     * می‌گیرد، پس مقدارش همیشه موقعیت کاربر پیش از تغییر داده است.
     *
     * [onScroll] با هر تغییر (اندیس اولین ردیف، آیا اسکرول در جریان است) صدا زده می‌شود؛ اولین فراخوانی
     * (مثلاً موقعیت بازیابی‌شده هنگام برگشت به صفحه) همیشه پذیرفته می‌شود.
     */
    class EdgeTracker(private val threshold: Int = NEAR_EDGE_ITEMS) {
        var nearEdge: Boolean = true
            private set
        private var initialized = false
        private var scrolling = false

        fun onScroll(firstIndex: Int, inProgress: Boolean) {
            // در جریان اسکرول، و در لحظه‌ی پایان آن (موقعیت نهایی)، موقعیت پذیرفته می‌شود
            if (!initialized || inProgress || scrolling) nearEdge = isNearEdge(firstIndex, threshold)
            initialized = true
            scrolling = inProgress
        }
    }

    /**
     * صفحه‌ی گفتگو (جدیدترین پیام = اندیس ۰).
     * - پیام تازه‌ای که خود کاربر فرستاده → همیشه اسکرول به جدیدترین.
     * - پیام دریافتی و کاربر (پیش از تغییر) نزدیک جدیدترین → اسکرول.
     * - پیام دریافتی و کاربر بالاتر در حال خواندن تاریخچه → نشانگر با تعداد پیام‌های دریافتی تازه.
     * بارگذاری پیام‌های قدیمی‌تر (اضافه شدن به انتها)، حذف پیام و بارگذاری اول هیچ کاری نمی‌کنند.
     */
    fun <K> forChat(
        oldKeys: List<K>,
        newKeys: List<K>,
        wasNearEdge: Boolean,
        isOutgoing: (K) -> Boolean,
    ): Decision {
        val n = newAtEdge(oldKeys, newKeys)
        if (n == 0) return Decision(Action.NONE)
        val fresh = newKeys.subList(0, n)
        if (fresh.any(isOutgoing)) return Decision(Action.SCROLL_TO_EDGE, n)
        if (wasNearEdge) return Decision(Action.SCROLL_TO_EDGE, n)
        return Decision(Action.SHOW_INDICATOR, fresh.count { !isOutgoing(it) })
    }

    /** نسخه‌ی مبتنی بر کلید ردیف دیده‌شده (کلید باید پیش از اعمال چیدمان تازه خوانده شده باشد). */
    fun <K> forChatAnchored(
        oldKeys: List<K>,
        newKeys: List<K>,
        anchorKey: K?,
        isOutgoing: (K) -> Boolean,
        threshold: Int = NEAR_EDGE_ITEMS,
    ): Decision = forChat(oldKeys, newKeys, wasNearEdge(oldKeys, newKeys, anchorKey, threshold), isOutgoing)

    /**
     * فهرست گفتگوها (بالاترین گفتگو = اندیس ۰). اگر گفتگوی اول عوض شد (گفتگوی تازه، یا گفتگوی موجودی که با
     * پیام دریافتی/ارسالی بالا آمد) و کاربر پیش از تغییر نزدیک بالای فهرست بود، به بالا اسکرول شود؛ اگر
     * پایین‌تر است جابه‌جا نشود. [oldKeys] باید آخرین فهرستی باشد که تصمیمش کامل اجرا شده (نه فهرست میانی‌ای که
     * اسکرولش نیمه‌کاره لغو شد).
     */
    fun <K> forList(oldKeys: List<K>, newKeys: List<K>, wasNearEdge: Boolean): Action {
        if (oldKeys.isEmpty() || newKeys.isEmpty()) return Action.NONE
        if (newKeys.first() == oldKeys.first()) return Action.NONE
        return if (wasNearEdge) Action.SCROLL_TO_EDGE else Action.NONE
    }

    /** نسخه‌ی مبتنی بر کلید ردیف دیده‌شده (کلید باید پیش از اعمال چیدمان تازه خوانده شده باشد). */
    fun <K> forListAnchored(oldKeys: List<K>, newKeys: List<K>, anchorKey: K?, threshold: Int = NEAR_EDGE_ITEMS): Action =
        forList(oldKeys, newKeys, wasNearEdge(oldKeys, newKeys, anchorKey, threshold))
}
