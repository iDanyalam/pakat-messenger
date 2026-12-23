@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.Graph
import com.pakat.messenger.engine.ConditionModule
import com.pakat.messenger.engine.LogicOp
import com.pakat.messenger.engine.ParamKind
import com.pakat.messenger.engine.ParamSpec
import com.pakat.messenger.engine.RuleSet
import com.pakat.messenger.engine.RuleValidator

/**
 * ویرایشگر فیلتر به سبک صفحه‌ی «Create routine»:
 * بخش «اگر» با کارت‌های شرط (آیکن + عنوان + زیرعنوان + دکمه‌ی منفی قرمز)، ردیف «افزودن شرط» با + سبز،
 * بخش «آنگاه» با کارت‌های اقدام و ردیف «افزودن اقدام»، و نوار پایین «انصراف | ذخیره».
 */
@Composable
fun RuleEditorScreen(vm: MainViewModel, id: String, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val rules by vm.rules.collectAsState()
    val existing = rules.firstOrNull { it.id == id }
    if (id != "new" && existing == null) {
        Screen("ویرایش فیلتر", onBack = onDone) { pad ->
            Text("در حال بارگذاری…", Modifier.padding(pad).padding(16.dp))
        }
        return
    }
    val state = remember(id) { RuleEditorState(existing) }
    var showTest by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickAction by remember { mutableStateOf(false) }

    fun save() {
        val rule = state.toRule()
        val errors = RuleValidator.validate(rule, Graph.engine.modules, Graph.engine.actions)
        if (errors.isNotEmpty()) toast(ctx, errors.joinToString("\n")) else { vm.saveRule(rule); onDone() }
    }

    Screen(
        if (state.isNew) "فیلتر جدید" else "ویرایش فیلتر",
        onBack = onDone,
        actions = {
            TextButton(onClick = { showTest = true }) { Text("آزمایش") }
            if (!state.isNew) {
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionTitle("اطلاعات فیلتر", "نام، توضیح و اولویت")
                RoutineCard {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(state.name, { state.name = it }, Modifier.fillMaxWidth(), label = { Text("نام فیلتر") }, singleLine = true)
                        OutlinedTextField(state.description, { state.description = it }, Modifier.fillMaxWidth(), label = { Text("توضیح (اختیاری)") })
                        OutlinedTextField(
                            state.priority, { state.priority = it }, Modifier.fillMaxWidth(),
                            label = { Text("اولویت (عدد کوچک‌تر = زودتر)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        )
                        SwitchRow("توقف پردازش فیلترهای بعدی پس از اجرای این فیلتر", state.stop) { state.stop = it }
                        SwitchRow("فیلتر فعال باشد", state.enabled) { state.enabled = it }
                    }
                }

                RuleSummary(state)

                SectionTitle("اگر", "If — شرط‌های اجرای فیلتر")
                RoutineGroupEditor(state, state.whenGroup, 0, null)

                SectionTitle("مگر اینکه", "Unless — استثنا")
                RoutineCard {
                    Row(
                        Modifier.fillMaxWidth().clickable { state.hasUnless = !state.hasUnless }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("فیلتر اجرا نشود اگر شرط‌های زیر برقرار باشد", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text("شرط‌های استثنا (UNLESS)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        }
                        Switch(checked = state.hasUnless, onCheckedChange = { state.hasUnless = it })
                    }
                }
                if (state.hasUnless) {
                    RoutineGroupEditor(state, state.unlessGroup, 0, null)
                }

                SectionTitle("آنگاه", "Then — اقدام‌ها")
                state.actions.toList().forEach { a ->
                    key(a) { RoutineActionCard(a) { state.actions.remove(a) } }
                }
                RoutineAddRow("افزودن اقدام") { pickAction = true }

                Spacer(Modifier.height(24.dp))
            }

            // نوار پایین «انصراف | ذخیره» (مثل اسکرین‌شات)
            Box(
                Modifier.fillMaxWidth().padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(shape = PillShape, color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 3.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onDone, modifier = Modifier.height(48.dp)) {
                            Text("انصراف", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                        }
                        VerticalDivider(Modifier.height(24.dp), color = MaterialTheme.colorScheme.outline)
                        TextButton(onClick = { save() }, modifier = Modifier.height(48.dp)) {
                            Text("ذخیره", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        }
    }

    if (pickAction) {
        val all = Graph.engine.actions.all()
        val items = ACTION_GROUPS.flatMap { (g, types) ->
            types.mapNotNull { t -> all.firstOrNull { it.type == t } }.map { m -> PickerItem(m.type, m.title, ACTION_HELP[m.type].orEmpty(), g, iconForAction(m.type), actionTint(m.type)) }
        } + all.filter { m -> ACTION_GROUPS.none { m.type in it.second } }
            .map { m -> PickerItem(m.type, m.title, ACTION_HELP[m.type].orEmpty(), "سایر", iconForAction(m.type)) }
        RulePickerSheet("چه اتفاقی برای پیام بیفتد؟", items, onDismiss = { pickAction = false }) { type ->
            state.actions.add(state.newAction(type)); pickAction = false
        }
    }

    if (showTest) {
        AlertDialog(
            onDismissRequest = { showTest = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            confirmButton = { TextButton(onClick = { showTest = false }) { Text("بستن") } },
            title = { Text("آزمایش همین فیلتر") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SimulatorPanel {
                        RuleSet(listOf(state.toRule().copy(enabled = true)), Graph.repo.buildLists(vm.listEntries.value))
                    }
                }
            },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("حذف فیلتر؟") },
            text = { Text("این فیلتر برای همیشه حذف می‌شود.") },
            confirmButton = { TextButton(onClick = { vm.deleteRule(state.id); confirmDelete = false; onDone() }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } },
        )
    }
}

@Composable
private fun SectionTitle(text: String, subtitle: String) {
    Column(Modifier.padding(top = 14.dp, bottom = 2.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun opLabel(op: LogicOp) = when (op) {
    LogicOp.AND -> "AND (همه)"
    LogicOp.OR -> "OR (یکی)"
    LogicOp.NOT -> "NOT (هیچ‌کدام)"
}

@Composable
private fun RoutineGroupEditor(state: RuleEditorState, g: EGroup, depth: Int, onRemove: (() -> Unit)?) {
    var picking by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LogicOp.values().forEach { op ->
                    FilterChip(selected = g.op == op, onClick = { g.op = op }, label = { Text(opLabel(op)) })
                }
            }
            if (onRemove != null) {
                RoutineMinusButton(onRemove, "حذف گروه")
            }
        }
        if (onRemove != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("گروه شرط‌ها فعال باشد", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Switch(checked = g.enabled, onCheckedChange = { g.enabled = it })
            }
        }
        g.children.toList().forEach { child ->
            key(child) {
                when (child) {
                    is EGroup -> RoutineCard {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "گروه تو در تو",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            RoutineGroupEditor(state, child, depth + 1) { g.children.remove(child) }
                        }
                    }
                    is ECond -> RoutineConditionCard(state, child, depth) { g.children.remove(child) }
                }
            }
        }
        RoutineAddRow("افزودن شرط") { picking = true }
        Row {
            TextButton(onClick = { g.children.add(EGroup(LogicOp.AND)) }) {
                Text("+ افزودن گروه تو در تو", color = MaterialTheme.colorScheme.secondary)
            }
        }
    }
    if (picking) {
        ModulePickerDialog(onDismiss = { picking = false }) { m ->
            g.children.add(state.newCondition(m.type))
            picking = false
        }
    }
}

@Composable
private fun ModulePickerDialog(onDismiss: () -> Unit, onPick: (ConditionModule) -> Unit) {
    val modules = Graph.engine.modules
    val items = modules.categories().flatMap { cat ->
        modules.all().filter { it.category == cat }.map { m -> PickerItem(m.type, m.title, CONDITION_HELP[m.type].orEmpty(), cat, iconForCategory(cat)) }
    }
    RulePickerSheet("چه زمانی فیلتر اجرا شود؟", items, onDismiss = onDismiss) { type ->
        modules.get(type)?.let(onPick)
    }
}

private fun iconForCategory(category: String?): ImageVector = when {
    category == null -> Icons.Default.Info
    category.contains("متن") -> Icons.Default.Email
    category.contains("عدد") -> HashIcon
    category.contains("لینک") || category.contains("URL") -> Icons.Default.Share
    category.contains("تاریخ") -> Icons.Default.DateRange
    category.contains("فرستنده") -> Icons.Default.Person
    else -> Icons.Default.Info
}

internal fun iconForAction(type: String): ImageVector = when (type) {
    "allow" -> Icons.Default.Check
    "spam", "quarantine" -> Icons.Default.Warning
    "delete" -> Icons.Default.Delete
    "silent", "mute", "notify" -> Icons.Default.Notifications
    "category" -> Icons.Default.Star
    "markRead" -> Icons.Default.Done
    "log" -> Icons.AutoMirrored.Filled.List
    else -> Icons.Default.PlayArrow
}

@Composable
private fun RoutineConditionCard(state: RuleEditorState, c: ECond, depth: Int, onRemove: () -> Unit) {
    val module = Graph.engine.modules.get(c.type)
    var expanded by remember { mutableStateOf(false) }
    RoutineCard {
        RoutineHeaderRow(
            icon = iconForCategory(module?.category),
            title = module?.title ?: "ماژول ناشناخته: ${c.type}",
            subtitle = buildString {
                if (c.negate) append("NOT • ")
                if (!c.enabled) append("غیرفعال • ")
                append(module?.let { summarizeParams(it.params, c.params) } ?: "بدون پارامتر")
            },
            onClick = { expanded = !expanded },
            trailing = { RoutineMinusButton(onRemove, "حذف شرط") },
        )
        if (expanded) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = c.negate, onClick = { c.negate = !c.negate }, label = { Text("NOT (برعکس شود)") })
                    Spacer(Modifier.weight(1f))
                    Text("فعال", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = c.enabled, onCheckedChange = { c.enabled = it })
                }
                HelpLine(CONDITION_HELP[c.type]?.let { if (c.negate) "برعکس: فیلتر وقتی اجرا می‌شود که این شرط برقرار نباشد. ($it)" else it })
                module?.params?.forEach { spec -> ParamField(spec, c.params) }
            }
        }
    }
}

@Composable
private fun RoutineActionCard(a: EAction, onRemove: () -> Unit) {
    val module = Graph.engine.actions.get(a.type)
    var expanded by remember { mutableStateOf(false) }
    RoutineCard {
        RoutineHeaderRow(
            icon = iconForAction(a.type),
            title = module?.title ?: a.type,
            subtitle = module?.let { m -> if (m.params.isEmpty()) "بدون پارامتر" else summarizeParams(m.params, a.params) } ?: "بدون پارامتر",
            onClick = { expanded = !expanded },
            trailing = { RoutineMinusButton(onRemove, "حذف اقدام") },
        )
        if (expanded && module != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                HelpLine(ACTION_HELP[a.type])
                module.params.forEach { spec -> ParamField(spec, a.params) }
            }
        }
    }
}

@Composable
private fun ParamField(spec: ParamSpec, params: MutableMap<String, Any?>) {
    when (spec.kind) {
        ParamKind.TEXT, ParamKind.INT, ParamKind.TEXT_LIST -> OutlinedTextField(
            value = params[spec.key] as? String ?: "",
            onValueChange = { params[spec.key] = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(spec.label) },
            supportingText = if (spec.hint.isNotBlank()) ({ Text(spec.hint) }) else null,
            singleLine = spec.kind != ParamKind.TEXT_LIST,
            minLines = if (spec.kind == ParamKind.TEXT_LIST) 2 else 1,
            keyboardOptions = if (spec.kind == ParamKind.INT) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        )
        ParamKind.ENUM -> OptionDropdown(
            spec.label, spec.options, params[spec.key] as? String ?: "",
            onSelect = { params[spec.key] = it }, modifier = Modifier.fillMaxWidth(),
        )
        ParamKind.BOOL -> SwitchRow(spec.label, params[spec.key] as? Boolean ?: false) { params[spec.key] = it }
    }
}


/** خلاصه‌ی خوانا و زنده‌ی فیلتر: «اگر … آنگاه …». */
@Composable
private fun RuleSummary(state: RuleEditorState) {
    val modules = Graph.engine.modules
    val actions = Graph.engine.actions
    fun describe(g: EGroup): String {
        val parts = g.children.filter { it.enabled }.map { n ->
            when (n) {
                is ECond -> (if (n.negate) "نه " else "") + "«" + (modules.get(n.type)?.title ?: n.type) + "»"
                is EGroup -> "(" + describe(n) + ")"
            }
        }
        val joiner = when (g.op) { LogicOp.AND -> " و "; LogicOp.OR -> " یا "; LogicOp.NOT -> " و " }
        val body = parts.joinToString(joiner)
        return if (g.op == LogicOp.NOT && body.isNotEmpty()) "هیچ‌کدام از $body" else body
    }
    val cond = describe(state.whenGroup).ifBlank { "هنوز شرطی انتخاب نشده" }
    val unless = if (state.hasUnless) describe(state.unlessGroup).takeIf { it.isNotBlank() } else null
    val acts = state.actions.joinToString("، ") { actions.get(it.type)?.title ?: it.type }.ifBlank { "هنوز اقدامی انتخاب نشده" }
    Surface(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        shape = CardShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("این فیلتر چه می‌کند؟", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
            Text("اگر $cond", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
            if (unless != null) Text("مگر اینکه $unless", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium)
            Text("آنگاه $acts", color = MaterialTheme.colorScheme.onPrimaryContainer, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}
