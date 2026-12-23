package com.pakat.messenger.engine

enum class Disposition(val title: String) {
    ALLOW("مجاز"), SPAM("هرزنامه"), QUARANTINE("قرنطینه"), DELETE("حذف"),
}

/** نتیجه‌ی تجمیع اقدامات همه‌ی قوانینِ اجراشده. قانونِ با اولویت بالاتر برای disposition و دسته برنده است. */
class DecisionBuilder {
    var disposition: Disposition? = null
    var dispositionRuleId: String? = null
    var permanentDelete = false
    var suppressNotification = false
    var mute = false
    var markRead = false
    var category: String? = null
    var customNotification: Pair<String, String>? = null
    val logNotes = mutableListOf<String>()
    var currentRuleId: String = ""

    fun decide(d: Disposition) {
        if (disposition == null) {
            disposition = d
            dispositionRuleId = currentRuleId
        }
    }
}

class ActionModule(
    val type: String,
    val title: String,
    val params: List<ParamSpec>,
    val apply: (Params, DecisionBuilder, EvalContext) -> Unit,
)

class ActionRegistry {
    private val map = LinkedHashMap<String, ActionModule>()
    fun register(m: ActionModule): ActionRegistry { map[m.type] = m; return this }
    fun get(type: String): ActionModule? = map[type]
    fun all(): List<ActionModule> = map.values.toList()

    companion object {
        fun default(): ActionRegistry = ActionRegistry().apply {
            register(ActionModule("allow", "اجازه‌ی دریافت پیامک", emptyList()) { _, b, _ -> b.decide(Disposition.ALLOW) })
            register(ActionModule("spam", "انتقال به پوشه‌ی هرزنامه", emptyList()) { _, b, _ -> b.decide(Disposition.SPAM) })
            register(ActionModule("quarantine", "انتقال به قرنطینه", emptyList()) { _, b, _ -> b.decide(Disposition.QUARANTINE) })
            register(ActionModule(
                "delete", "حذف پیامک",
                listOf(ParamSpec("permanent", "حذف دائمی (غیرقابل بازیابی)", ParamKind.BOOL, default = false)),
            ) { p, b, _ ->
                if (b.disposition == null) b.permanentDelete = p.bool("permanent", false)
                b.decide(Disposition.DELETE)
            })
            register(ActionModule("silent", "عدم نمایش اعلان", emptyList()) { _, b, _ -> b.suppressNotification = true })
            register(ActionModule("mute", "بی‌صدا کردن اعلان", emptyList()) { _, b, _ -> b.mute = true })
            register(ActionModule(
                "category", "اختصاص دسته‌بندی",
                listOf(ParamSpec("name", "نام دسته", ParamKind.TEXT, default = "احراز هویت")),
            ) { p, b, _ -> if (b.category == null && p.str("name").isNotBlank()) b.category = p.str("name").trim() })
            register(ActionModule("markRead", "علامت‌گذاری به‌عنوان خوانده‌شده", emptyList()) { _, b, _ -> b.markRead = true })
            register(ActionModule(
                "log", "ثبت در گزارش فیلترها",
                listOf(ParamSpec("note", "توضیح", ParamKind.TEXT)),
            ) { p, b, _ -> b.logNotes += p.str("note").ifBlank { "ثبت در گزارش" } })
            register(ActionModule(
                "notify", "نمایش اعلان سفارشی",
                listOf(
                    ParamSpec("title", "عنوان", ParamKind.TEXT, default = "{sender}"),
                    ParamSpec("text", "متن", ParamKind.TEXT, hint = "متغیرها: {sender} {code} {body}", default = "{body}"),
                ),
            ) { p, b, c ->
                if (b.customNotification == null) b.customNotification = fill(p.str("title"), c) to fill(p.str("text"), c)
            })
        }

        private fun fill(template: String, c: EvalContext): String {
            val code = c.numbers.firstOrNull { it.digits.length in 3..8 }?.digits ?: ""
            return template.replace("{sender}", c.msg.sender).replace("{code}", code).replace("{body}", c.msg.body)
        }
    }
}
