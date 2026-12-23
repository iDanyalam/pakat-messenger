package com.pakat.messenger.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pakat.messenger.data.Graph
import com.pakat.messenger.engine.ActionSpec
import com.pakat.messenger.engine.Condition
import com.pakat.messenger.engine.Group
import com.pakat.messenger.engine.LogicOp
import com.pakat.messenger.engine.ModuleRegistry
import com.pakat.messenger.engine.Node
import com.pakat.messenger.engine.ParamKind
import com.pakat.messenger.engine.ParamSpec
import com.pakat.messenger.engine.Params
import com.pakat.messenger.engine.Rule
import com.pakat.messenger.engine.TextNorm
import java.util.UUID

/** مدل قابل‌ویرایش (با state کامپوز) برای درخت شرط‌ها. */
sealed class ENode {
    abstract var enabled: Boolean
}

class EGroup(op: LogicOp, enabled: Boolean = true, label: String = "") : ENode() {
    var op by mutableStateOf(op)
    override var enabled by mutableStateOf(enabled)
    var label by mutableStateOf(label)
    val children = mutableStateListOf<ENode>()
}

class ECond(type: String, enabled: Boolean = true, negate: Boolean = false) : ENode() {
    var type by mutableStateOf(type)
    override var enabled by mutableStateOf(enabled)
    var negate by mutableStateOf(negate)
    val params = mutableStateMapOf<String, Any?>()
}

class EAction(type: String) {
    var type by mutableStateOf(type)
    val params = mutableStateMapOf<String, Any?>()
}

fun defaultFor(spec: ParamSpec): Any? = when (spec.kind) {
    ParamKind.BOOL -> spec.default as? Boolean ?: false
    ParamKind.TEXT_LIST -> (spec.default as? List<*>)?.joinToString("\n") ?: ""
    ParamKind.ENUM -> spec.default?.toString() ?: spec.options.firstOrNull()?.first ?: ""
    else -> spec.default?.let { if (it is Number) Params.numToString(it) else it.toString() } ?: ""
}

fun loadParams(specs: List<ParamSpec>, source: Map<String, Any?>, target: MutableMap<String, Any?>) {
    val p = Params(source)
    for (s in specs) {
        target[s.key] = if (source.containsKey(s.key)) {
            when (s.kind) {
                ParamKind.BOOL -> p.bool(s.key)
                ParamKind.TEXT_LIST -> p.list(s.key).joinToString("\n")
                else -> p.str(s.key)
            }
        } else {
            defaultFor(s)
        }
    }
}

fun exportParams(specs: List<ParamSpec>, params: Map<String, Any?>): Map<String, Any?> {
    val out = LinkedHashMap<String, Any?>()
    for (s in specs) {
        val raw = params[s.key]
        when (s.kind) {
            ParamKind.TEXT_LIST -> {
                val l = (raw as? String ?: "").split('\n').map { it.trim() }.filter { it.isNotEmpty() }
                if (l.isNotEmpty()) out[s.key] = l
            }
            ParamKind.INT -> TextNorm.normalize(raw as? String ?: "").trim().toIntOrNull()?.let { out[s.key] = it }
            ParamKind.BOOL -> out[s.key] = raw as? Boolean ?: false
            else -> (raw as? String ?: "").trim().takeIf { it.isNotEmpty() }?.let { out[s.key] = it }
        }
    }
    return out
}

fun Node.toEditable(modules: ModuleRegistry): ENode = when (this) {
    is Group -> EGroup(op, enabled, label).also { g -> children.forEach { g.children.add(it.toEditable(modules)) } }
    is Condition -> ECond(type, enabled, negate).also { c ->
        modules.get(type)?.let { loadParams(it.params, params, c.params) }
    }
}

fun ENode.toNode(modules: ModuleRegistry): Node = when (this) {
    is EGroup -> Group(op, children.map { it.toNode(modules) }, enabled, label)
    is ECond -> Condition(type, modules.get(type)?.let { exportParams(it.params, params) } ?: emptyMap(), enabled, negate)
}

class RuleEditorState(rule: Rule?) {
    private val modules = Graph.engine.modules
    private val actionModules = Graph.engine.actions

    val isNew = rule == null
    val id: String = rule?.id ?: UUID.randomUUID().toString()
    var name by mutableStateOf(rule?.name ?: "")
    var description by mutableStateOf(rule?.description ?: "")
    var priority by mutableStateOf((rule?.priority ?: 100).toString())
    var stop by mutableStateOf(rule?.stopProcessing ?: false)
    var enabled by mutableStateOf(rule?.enabled ?: true)
    val whenGroup: EGroup = (rule?.whenGroup ?: Group(LogicOp.AND, emptyList())).toEditable(modules) as EGroup
    var hasUnless by mutableStateOf(rule?.unlessGroup != null)
    val unlessGroup: EGroup = (rule?.unlessGroup ?: Group(LogicOp.OR, emptyList())).toEditable(modules) as EGroup
    val actions = mutableStateListOf<EAction>().apply {
        rule?.actions?.forEach { a ->
            add(EAction(a.type).also { e -> actionModules.get(a.type)?.let { loadParams(it.params, a.params, e.params) } })
        }
    }

    fun newCondition(type: String): ECond = ECond(type).also { c ->
        modules.get(type)?.params?.forEach { c.params[it.key] = defaultFor(it) }
    }

    fun newAction(type: String): EAction = EAction(type).also { a ->
        actionModules.get(type)?.params?.forEach { a.params[it.key] = defaultFor(it) }
    }

    fun toRule(): Rule = Rule(
        id = id,
        name = name.trim(),
        description = description.trim(),
        enabled = enabled,
        priority = TextNorm.normalize(priority).trim().toIntOrNull() ?: 100,
        stopProcessing = stop,
        whenGroup = whenGroup.toNode(modules) as Group,
        unlessGroup = if (hasUnless) unlessGroup.toNode(modules) as Group else null,
        actions = actions.map { a ->
            ActionSpec(a.type, actionModules.get(a.type)?.let { exportParams(it.params, a.params) } ?: emptyMap())
        },
    )
}
