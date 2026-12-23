package com.smsfirewall.engine

/** تشخیص کد تایید / رمز یکبارمصرف در متن پیامک (برای دکمه‌ی «کپی کد» در اعلان). */
object Otp {
    private val KEYWORDS = listOf("کد", "رمز", "code", "otp", "pin", "password", "passcode")
    private val NUM = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")
    private const val WINDOW = 40

    fun extract(body: String): String? {
        val t = TextNorm.normalize(body)
        val strict = ConversationGroups.OTP_WORDS.any { t.contains(TextNorm.normalize(it)) }
        val positions = KEYWORDS.flatMap { k -> Regex(Regex.escape(k)).findAll(t).map { it.range.first }.toList() }.sorted()
        if (!strict && positions.isEmpty()) return null
        val nums = NUM.findAll(t).toList()
        if (nums.isEmpty()) return null
        // نزدیک‌ترین عدد بعد از کلمه‌ی «کد/رمز»
        for (p in positions) {
            nums.firstOrNull { it.range.first > p && it.range.first - p <= WINDOW }?.let { return it.groupValues[1] }
        }
        // «۱۲۳۴۵ کد ورود شماست» یا پیام کد تایید با یک عدد
        if (strict && nums.size == 1) return nums[0].groupValues[1]
        return null
    }
}
