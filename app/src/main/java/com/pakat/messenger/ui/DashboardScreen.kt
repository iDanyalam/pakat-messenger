@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.LogEntry
import com.pakat.messenger.engine.Disposition
import com.pakat.messenger.engine.Jalali

@Composable
fun DashboardScreen(vm: MainViewModel, onBack: (() -> Unit)? = null) {
    val stats by vm.stats.collectAsState()
    val period by vm.period.collectAsState()
    val logs by vm.recentLogs.collectAsState()

    fun byDisposition(name: String) = stats.filter { it.disposition == name }.sumOf { it.cnt }
    fun byCategory(name: String) = stats.filter { it.category == name }.sumOf { it.cnt }
    val cells = listOf(
        "کل پیامک‌های دریافتی" to stats.sumOf { it.cnt },
        "مجاز" to byDisposition("ALLOW"),
        "قرنطینه‌شده" to byDisposition("QUARANTINE"),
        "مسدودشده (هرزنامه/حذف)" to (byDisposition("SPAM") + byDisposition("DELETE")),
        "تبلیغاتی شناسایی‌شده" to byCategory("تبلیغاتی"),
        "احراز هویت" to byCategory("احراز هویت"),
        "بانکی" to byCategory("بانکی"),
    )

    Screen("داشبورد", onBack = onBack) { pad ->
        LazyColumn(
            Modifier.padding(pad),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // بخش مجوزها حذف شد؛ فقط اگر مجوزی گم شده باشد یا برنامه پیش‌فرض نباشد کارت هشدار دیده می‌شود
            item { MissingPermissionsCard() }
            item { DefaultSmsCard() }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Period.values().forEach { p ->
                        FilterChip(selected = p == period, onClick = { vm.period.value = p }, label = { Text(p.title) })
                    }
                }
            }
            items(cells.chunked(2)) { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (title, value) ->
                        SectionCard(Modifier.weight(1f)) {
                            Text(value.toString(), style = MaterialTheme.typography.headlineMedium)
                            Text(title, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item { Text("آخرین رویدادها و قوانین اجراشده", style = MaterialTheme.typography.titleMedium) }
            if (logs.isEmpty()) item { Text("هنوز رویدادی ثبت نشده است.", style = MaterialTheme.typography.bodyMedium) }
            items(logs, key = { it.id }) { LogRow(it) }
        }
    }
}

@Composable
private fun LogRow(l: LogEntry) {
    val disp = runCatching { Disposition.valueOf(l.disposition).title }.getOrDefault(l.disposition)
    SectionCard {
        Text("${Jalali.format(l.timestamp)} — ${l.sender}", style = MaterialTheme.typography.bodyMedium)
        Text(
            buildString {
                append("نتیجه: $disp")
                if (!l.category.isNullOrBlank()) append(" | دسته: ${l.category}")
                if (l.rules.isNotBlank()) append("\nقوانین اجراشده: ${l.rules}")
                if (l.note.isNotBlank()) append("\n${l.note}")
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
