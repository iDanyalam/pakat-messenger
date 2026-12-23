package com.pakat.messenger.engine

class TraceNode(val label: String, val result: Boolean?, val children: List<TraceNode> = emptyList()) {
    fun format(indent: Int = 0): String {
        val pad = "  ".repeat(indent)
        val mark = when (result) { true -> "✔"; false -> "✘"; null -> "–" }
        val me = "$pad$mark $label" + if (result == null) " (نادیده)" else ""
        return (listOf(me) + children.map { it.format(indent + 1) }).joinToString("\n")
    }
}

enum class RuleStatus(val title: String) {
    DISABLED("غیرفعال"), NOT_MATCHED("شرط برقرار نشد"), EXCEPTION("استثنا برقرار شد"),
    FIRED("اجرا شد"), STOPPED("پردازش پیش‌تر متوقف شده بود"),
}

class RuleTrace(
    val ruleId: String,
    val ruleName: String,
    val status: RuleStatus,
    val whenTrace: TraceNode? = null,
    val unlessTrace: TraceNode? = null,
)

class Decision(
    val disposition: Disposition,
    val permanentDelete: Boolean,
    val suppressNotification: Boolean,
    val mute: Boolean,
    val markRead: Boolean,
    val category: String?,
    val customNotification: Pair<String, String>?,
    val logNotes: List<String>,
    val firedRuleIds: List<String>,
    val firedRuleNames: List<String>,
    val deciderRuleId: String?,
    val deciderRuleName: String?,
    val traces: List<RuleTrace>,
) {
    /** گزارش خوانا برای شبیه‌ساز و فهرست رویدادها. */
    fun explain(): String {
        val sb = StringBuilder()
        sb.appendLine("نتیجه‌ی نهایی: ${disposition.title}" + if (deciderRuleName != null) " — به‌دلیل قانون «$deciderRuleName»" else " — هیچ قانونی تصمیم نگرفت (پیش‌فرض: مجاز)")
        category?.let { sb.appendLine("دسته: $it") }
        if (suppressNotification) sb.appendLine("اعلان نمایش داده نمی‌شود")
        if (mute) sb.appendLine("اعلان بی‌صدا")
        if (markRead) sb.appendLine("به‌عنوان خوانده‌شده علامت می‌خورد")
        if (disposition == Disposition.DELETE) sb.appendLine(if (permanentDelete) "حذف دائمی" else "حذف قابل بازیابی (در سطل قرنطینه)")
        customNotification?.let { sb.appendLine("اعلان سفارشی: ${it.first} — ${it.second}") }
        logNotes.forEach { sb.appendLine("گزارش: $it") }
        sb.appendLine()
        for (t in traces) {
            sb.appendLine("• ${t.ruleName}: ${t.status.title}")
            t.whenTrace?.let { sb.appendLine(it.format(1)) }
            t.unlessTrace?.let { sb.appendLine("  استثنا:"); sb.appendLine(it.format(2)) }
        }
        return sb.toString().trimEnd()
    }
}

class RuleEngine(
    val modules: ModuleRegistry = ModuleRegistry.default(),
    val actions: ActionRegistry = ActionRegistry.default(),
) {
    fun evaluate(msg: SmsMessage, ruleSet: RuleSet): Decision = evaluate(msg, ruleSet.rules, ruleSet.lists)

    fun evaluate(msg: SmsMessage, rules: List<Rule>, lists: FilterLists): Decision {
        val ctx = EvalContext(msg, lists)
        val b = DecisionBuilder()
        val traces = mutableListOf<RuleTrace>()
        val fired = mutableListOf<Rule>()
        var stopped = false
        // sortedBy پایدار است: قوانین هم‌اولویت به ترتیب فهرست اجرا می‌شوند.
        for (rule in rules.sortedBy { it.priority }) {
            if (!rule.enabled) { traces += RuleTrace(rule.id, rule.name, RuleStatus.DISABLED); continue }
            if (stopped) { traces += RuleTrace(rule.id, rule.name, RuleStatus.STOPPED); continue }
            val wt = evalNode(rule.whenGroup, ctx)
            if (wt.result != true) { traces += RuleTrace(rule.id, rule.name, RuleStatus.NOT_MATCHED, wt); continue }
            val ut = rule.unlessGroup?.let { evalNode(it, ctx) }
            if (ut?.result == true) { traces += RuleTrace(rule.id, rule.name, RuleStatus.EXCEPTION, wt, ut); continue }
            b.currentRuleId = rule.id
            for (a in rule.actions) actions.get(a.type)?.apply?.invoke(Params(a.params), b, ctx)
            fired += rule
            traces += RuleTrace(rule.id, rule.name, RuleStatus.FIRED, wt, ut)
            if (rule.stopProcessing) stopped = true
        }
        val deciderId = b.dispositionRuleId ?: fired.firstOrNull()?.id
        return Decision(
            disposition = b.disposition ?: Disposition.ALLOW,
            permanentDelete = b.permanentDelete && b.disposition == Disposition.DELETE,
            suppressNotification = b.suppressNotification,
            mute = b.mute,
            markRead = b.markRead,
            category = b.category,
            customNotification = b.customNotification,
            logNotes = b.logNotes.toList(),
            firedRuleIds = fired.map { it.id },
            firedRuleNames = fired.map { it.name },
            deciderRuleId = deciderId,
            deciderRuleName = rules.firstOrNull { it.id == deciderId }?.name,
            traces = traces,
        )
    }

    private fun describe(m: ConditionModule, c: Condition): String {
        val parts = c.params.entries.mapNotNull { (k, v) ->
            val text = when (v) {
                null -> return@mapNotNull null
                is List<*> -> if (v.isEmpty()) return@mapNotNull null else v.joinToString(" | ")
                is Number -> Params.numToString(v)
                else -> v.toString()
            }
            if (text.isBlank()) return@mapNotNull null
            val spec = m.params.firstOrNull { it.key == k }
            val shown = spec?.options?.firstOrNull { it.first == text }?.second ?: text
            "${spec?.label ?: k}: $shown"
        }
        val base = m.title + if (parts.isEmpty()) "" else " (${parts.joinToString("، ")})"
        return if (c.negate) "NOT $base" else base
    }

    fun evalNode(node: Node, ctx: EvalContext): TraceNode = when (node) {
        is Condition -> evalCondition(node, ctx)
        is Group -> evalGroup(node, ctx)
    }

    private fun evalCondition(c: Condition, ctx: EvalContext): TraceNode {
        val module = modules.get(c.type) ?: return TraceNode("ماژول ناشناخته: ${c.type}", if (c.enabled) false else null)
        val label = describe(module, c)
        if (!c.enabled) return TraceNode(label, null)
        var r = try {
            module.eval(Params(c.params), ctx)
        } catch (e: SafeRegex.RegexTimeout) {
            false
        } catch (e: Exception) {
            false
        }
        if (c.negate) r = !r
        return TraceNode(label, r)
    }

    private fun evalGroup(g: Group, ctx: EvalContext): TraceNode {
        val title = g.op.name + if (g.label.isNotBlank()) " «${g.label}»" else ""
        if (!g.enabled) return TraceNode(title, null)
        val kids = g.children.map { evalNode(it, ctx) }
        val active = kids.mapNotNull { it.result }
        val res: Boolean? = if (active.isEmpty()) null else when (g.op) {
            LogicOp.AND -> active.all { it }
            LogicOp.OR -> active.any { it }
            LogicOp.NOT -> !active.all { it }
        }
        return TraceNode(title, res, kids)
    }
}
