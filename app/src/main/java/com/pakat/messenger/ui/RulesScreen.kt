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

/** صفحه‌ی فیلترها (قوانین)؛ از آیکن قیف در صفحه‌ی اصلی یا منوی کناری باز می‌شود. */
@Composable
fun RulesScreen(vm: MainViewModel, onBack: () -> Unit, onEdit: (String) -> Unit, onNew: () -> Unit, onSim: () -> Unit) {
    val rules by vm.rules.collectAsState()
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
