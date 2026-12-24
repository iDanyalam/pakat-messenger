@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.pakat.messenger.engine.FilterMode
import com.pakat.messenger.engine.Presets

/** صفحه‌ی فیلترها (قوانین)؛ از آیکن قیف در صفحه‌ی اصلی یا منوی کناری باز می‌شود. */
@Composable
fun RulesScreen(vm: MainViewModel, onBack: () -> Unit, onEdit: (String) -> Unit, onNew: () -> Unit, onSim: () -> Unit) {
    val rules by vm.rules.collectAsState()
    val savedMode by vm.filterMode.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // حالتی که قوانین آماده‌ی فعلی دقیقاً با آن یکی‌اند؛ null یعنی «سفارشی»
    val detected = remember(rules) { if (rules.isEmpty()) savedMode else Presets.detectMode(rules) }
    var pendingMode by remember { mutableStateOf<FilterMode?>(null) }
    fun choose(m: FilterMode) {
        if (Presets.changeCount(rules, m) == 0) vm.applyFilterMode(m) else pendingMode = m
    }
    pendingMode?.let { m ->
        val n = Presets.changeCount(rules, m)
        AlertDialog(
            onDismissRequest = { pendingMode = null },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("رفتن به حالت «${m.title}»؟") },
            text = {
                Text(
                    "${m.description}\n\n" +
                        "با این کار $n فیلتر آماده تغییر می‌کند، اضافه یا حذف می‌شود. " +
                        "فیلترهایی که خودتان ساخته‌اید دست نمی‌خورند، ولی تغییراتی که روی فیلترهای آماده داده بودید از بین می‌رود.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingMode = null
                    vm.applyFilterMode(m) { toast(ctx, "حالت «${m.title}» اعمال شد") }
                }) { Text("اعمال") }
            },
            dismissButton = { TextButton(onClick = { pendingMode = null }) { Text("انصراف") } },
        )
    }
    Screen(
        "فیلترها",
        onBack = onBack,
        actions = { TextButton(onClick = onSim) { Text("شبیه‌ساز") } },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column {
                    Text(
                        "فیلترها به ترتیب اولویت (عدد کوچک‌تر = زودتر) اجرا می‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    RoutineAddRow("افزودن فیلتر جدید", onClick = onNew)
                }
            }
            item { FilterModeCard(detected = detected, base = savedMode, onChoose = ::choose) }
            item { ScanInboxCard(vm) }
            items(rules, key = { it.id }) { r ->
                val tag = buildString {
                    append("اولویت ${r.priority}")
                    if (r.stopProcessing) append(" • توقف پس از اجرا")
                    if (!r.enabled) append(" • غیرفعال")
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().clip(CardShape).clickable { onEdit(r.id) },
                    shape = CardShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        val main = r.actions.firstOrNull { it.type in setOf("allow", "quarantine", "spam", "delete") }?.type
                            ?: r.actions.firstOrNull()?.type ?: "allow"
                        val tint = actionTint(main)
                        androidx.compose.foundation.layout.Box(
                            Modifier.size(42.dp).background(tint.copy(alpha = if (r.enabled) 0.16f else 0.06f), androidx.compose.foundation.shape.CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { androidx.compose.material3.Icon(iconForAction(main), null, tint = if (r.enabled) tint else tint.copy(alpha = 0.4f)) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                r.name.ifBlank { "بدون نام" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (r.description.isNotBlank()) {
                                Text(
                                    r.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            val actionText = r.actions.mapNotNull { a -> com.pakat.messenger.data.Graph.engine.actions.get(a.type)?.title }.joinToString("، ")
                            if (actionText.isNotBlank()) {
                                Text("← $actionText", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(tag, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                        }
                        Switch(checked = r.enabled, onCheckedChange = { vm.setEnabled(r, it) })
                    }
                }
            }
            item {
                Row {
                    TextButton(onClick = { vm.restorePresets() }) { Text("بازگردانی فیلترهای آماده") }
                    TextButton(onClick = { vm.clearLogs() }) { Text("پاک‌کردن گزارش‌ها") }
                }
            }
        }
    }
}

/**
 * انتخاب حالت فیلتر: ساده، پیشرفته (پیش‌فرض) و سخت‌گیرانه.
 * اگر کاربر فیلترهای آماده را تغییر داده باشد، حالت «سفارشی» نشان داده می‌شود.
 */
@Composable
private fun FilterModeCard(detected: FilterMode?, base: FilterMode, onChoose: (FilterMode) -> Unit) {
    SectionCard {
        Text("حالت فیلتر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "یکی از سه حالت آماده را انتخاب کنید؛ بعد هم می‌توانید هر فیلتر را جداگانه تغییر دهید.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        FilterMode.values().forEach { m ->
            Row(
                Modifier.fillMaxWidth().clip(CardShape).clickable { onChoose(m) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = detected == m, onClick = { onChoose(m) })
                Column(Modifier.weight(1f)) {
                    Text(
                        m.title + if (m == FilterMode.DEFAULT) " (پیش‌فرض)" else "",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (detected == m) FontWeight.Bold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(m.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (detected == null) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = true, onClick = null)
                Column(Modifier.weight(1f)) {
                    Text("سفارشی", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "بر پایه‌ی حالت «${base.title}»، با تغییر در فیلترهای آماده.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = { onChoose(base) }) { Text("بازگشت به «${base.title}»") }
            }
        }
    }
}
