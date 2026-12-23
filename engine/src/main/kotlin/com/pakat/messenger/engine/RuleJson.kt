package com.pakat.messenger.engine

/** تبدیل قوانین و فهرست‌ها از/به JSON (برای خروجی، ورودی و پشتیبان‌گیری). */
object RuleJson {
    const val SCHEMA_VERSION = 1

    class FormatException(message: String) : RuntimeException(message)

    fun toJson(set: RuleSet, pretty: Boolean = true): String = Json.stringify(setToMap(set), pretty)

    fun ruleToJson(rule: Rule): String = Json.stringify(ruleToMap(rule), false)

    fun ruleFromJson(text: String): Rule = ruleFromMap(asMap(Json.parse(text), "rule"))

    fun parse(text: String): RuleSet {
        val root = try { Json.parse(text) } catch (e: Json.JsonException) { throw FormatException("JSON نامعتبر: ${e.message}") }
        val m = asMap(root, "ریشه")
        val version = (m["schemaVersion"] as? Number)?.toInt() ?: 1
        if (version > SCHEMA_VERSION) throw FormatException("نسخه‌ی فایل ($version) جدیدتر از نسخه‌ی پشتیبانی‌شده ($SCHEMA_VERSION) است")
        val lists = (m["lists"] as? Map<*, *>)?.let { listsFromMap(it) } ?: FilterLists()
        val rules = (m["rules"] as? List<*>)?.map { ruleFromMap(asMap(it, "rule")) } ?: emptyList()
        return RuleSet(rules, lists, version)
    }

    private fun asMap(v: Any?, what: String): Map<String, Any?> {
        @Suppress("UNCHECKED_CAST")
        return (v as? Map<String, Any?>) ?: throw FormatException("ساختار «$what» باید آبجکت باشد")
    }

    private fun setToMap(s: RuleSet): Map<String, Any?> = linkedMapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "lists" to listsToMap(s.lists),
        "rules" to s.rules.map { ruleToMap(it) },
    )

    fun listsToMap(l: FilterLists): Map<String, Any?> = linkedMapOf(
        "whitelist" to l.whitelist.toList(),
        "blacklist" to l.blacklist.toList(),
        "shorteners" to l.shorteners.toList(),
        "promoWords" to l.promoWords,
        "senderGroups" to l.senderGroups.mapValues { it.value.toList() },
    )

    private fun strList(v: Any?): List<String> = (v as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()

    fun listsFromMap(m: Map<*, *>): FilterLists = FilterLists(
        whitelist = strList(m["whitelist"]).toSet(),
        blacklist = strList(m["blacklist"]).toSet(),
        shorteners = if (m.containsKey("shorteners")) strList(m["shorteners"]).toSet() else DEFAULT_SHORTENERS,
        promoWords = if (m.containsKey("promoWords")) strList(m["promoWords"]) else DEFAULT_PROMO_WORDS,
        senderGroups = (m["senderGroups"] as? Map<*, *>)?.entries?.associate { it.key.toString() to strList(it.value).toSet() } ?: emptyMap(),
    )

    fun ruleToMap(r: Rule): Map<String, Any?> {
        val m = linkedMapOf<String, Any?>(
            "id" to r.id,
            "name" to r.name,
            "description" to r.description,
            "enabled" to r.enabled,
            "priority" to r.priority,
            "stopProcessing" to r.stopProcessing,
            "when" to nodeToMap(r.whenGroup),
        )
        if (r.unlessGroup != null) m["unless"] = nodeToMap(r.unlessGroup)
        m["then"] = r.actions.map { a ->
            val am = linkedMapOf<String, Any?>("type" to a.type)
            if (a.params.isNotEmpty()) am["params"] = a.params
            am
        }
        return m
    }

    fun nodeToMap(n: Node): Map<String, Any?> = when (n) {
        is Group -> linkedMapOf<String, Any?>("op" to n.op.name).also {
            if (n.label.isNotBlank()) it["label"] = n.label
            if (!n.enabled) it["enabled"] = false
            it["children"] = n.children.map { c -> nodeToMap(c) }
        }
        is Condition -> linkedMapOf<String, Any?>("type" to n.type).also {
            if (n.params.isNotEmpty()) it["params"] = n.params
            if (n.negate) it["negate"] = true
            if (!n.enabled) it["enabled"] = false
        }
    }

    fun ruleFromMap(m: Map<String, Any?>): Rule {
        val name = (m["name"] as? String)?.takeIf { it.isNotBlank() } ?: throw FormatException("هر قانون باید «name» داشته باشد")
        val whenNode = nodeFromMap(asMap(m["when"] ?: throw FormatException("قانون «$name» بخش when ندارد"), "when"))
        val whenGroup = whenNode as? Group ?: Group(LogicOp.AND, listOf(whenNode))
        val unless = (m["unless"] as? Map<*, *>)?.let {
            @Suppress("UNCHECKED_CAST")
            val n = nodeFromMap(it as Map<String, Any?>)
            n as? Group ?: Group(LogicOp.AND, listOf(n))
        }
        val actions = (m["then"] as? List<*>)?.map {
            val am = asMap(it, "action")
            val type = am["type"] as? String ?: throw FormatException("اقدام بدون type در قانون «$name»")
            @Suppress("UNCHECKED_CAST")
            ActionSpec(type, (am["params"] as? Map<String, Any?>) ?: emptyMap())
        } ?: emptyList()
        return Rule(
            id = (m["id"] as? String)?.takeIf { it.isNotBlank() } ?: java.util.UUID.randomUUID().toString(),
            name = name,
            whenGroup = whenGroup,
            actions = actions,
            unlessGroup = unless,
            enabled = m["enabled"] as? Boolean ?: true,
            priority = (m["priority"] as? Number)?.toInt() ?: 100,
            stopProcessing = m["stopProcessing"] as? Boolean ?: false,
            description = m["description"] as? String ?: "",
        )
    }

    fun nodeFromMap(m: Map<String, Any?>): Node {
        val enabled = m["enabled"] as? Boolean ?: true
        return if (m.containsKey("op")) {
            val op = try { LogicOp.valueOf(m["op"].toString().uppercase()) } catch (e: Exception) { throw FormatException("عملگر نامعتبر: ${m["op"]}") }
            val kids = (m["children"] as? List<*>)?.map { @Suppress("UNCHECKED_CAST") nodeFromMap(it as Map<String, Any?>) } ?: emptyList()
            Group(op, kids, enabled, m["label"] as? String ?: "")
        } else {
            val type = m["type"] as? String ?: throw FormatException("شرط بدون type")
            @Suppress("UNCHECKED_CAST")
            Condition(type, (m["params"] as? Map<String, Any?>) ?: emptyMap(), enabled, m["negate"] as? Boolean ?: false)
        }
    }
}

/** اعتبارسنجی قانون پیش از ذخیره. */
object RuleValidator {
    fun validate(rule: Rule, modules: ModuleRegistry, actions: ActionRegistry): List<String> {
        val errors = mutableListOf<String>()
        if (rule.name.isBlank()) errors += "نام قانون خالی است"
        if (rule.actions.isEmpty()) errors += "حداقل یک اقدام لازم است"
        rule.actions.forEach { if (actions.get(it.type) == null) errors += "اقدام ناشناخته: ${it.type}" }
        fun walk(n: Node) {
            when (n) {
                is Group -> n.children.forEach { walk(it) }
                is Condition -> {
                    if (modules.get(n.type) == null) { errors += "شرط ناشناخته: ${n.type}"; return }
                    val pats = when (n.type) {
                        "text.regex" -> Params(n.params).list("patterns")
                        "url.pattern" -> listOf(Params(n.params).str("pattern"))
                        else -> emptyList()
                    }
                    pats.filter { it.isNotBlank() && !SafeRegex.isValid(it) }.forEach { errors += "Regex نامعتبر: $it" }
                }
            }
        }
        walk(rule.whenGroup)
        rule.unlessGroup?.let { walk(it) }
        if (rule.whenGroup.children.none { it.enabled }) errors += "بخش IF شرط فعالی ندارد"
        return errors
    }
}
