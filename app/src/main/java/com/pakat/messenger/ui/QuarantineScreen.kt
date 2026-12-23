@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.BlockedMessage
import com.pakat.messenger.data.FOLDER_QUARANTINE
import com.pakat.messenger.data.FOLDER_SPAM
import com.pakat.messenger.data.FOLDER_TRASH
import com.pakat.messenger.data.LIST_WHITE
import com.pakat.messenger.engine.Jalali

@Composable
fun QuarantineScreen(vm: MainViewModel, onBack: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val q by vm.quarantine.collectAsState()
    val s by vm.spam.collectAsState()
    val t by vm.trash.collectAsState()
    val folders = listOf(Triple("قرنطینه", q, FOLDER_QUARANTINE), Triple("هرزنامه", s, FOLDER_SPAM), Triple("سطل حذف", t, FOLDER_TRASH))
    val (_, current, folder) = folders[tab]
    var confirmClear by remember { mutableStateOf(false) }
    // انتخاب تکی/گروهی (نگه‌داشتن انگشت روی پیام)
    var selected by remember(tab) { mutableStateOf<Set<Long>>(emptySet()) }
    val selecting = selected.isNotEmpty()
    val ctx = LocalContext.current
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet() }

    Screen(
        if (selecting) "${selected.size} انتخاب شده" else "قرنطینه و هرزنامه",
        onBack = if (selecting) ({ selected = emptySet() }) else onBack,
        actions = {
            if (selecting) {
                TextButton(onClick = {
                    val all = current.map { it.id }.toSet()
                    selected = if (selected.containsAll(all)) emptySet() else all
                }) { Text("همه") }
                TextButton(onClick = {
                    val items = current.filter { it.id in selected }
                    selected = emptySet()
                    items.forEach { m -> vm.restore(m) {} }
                    toast(ctx, "${items.size} پیام بازیابی شد")
                }) { Text("بازیابی") }
                TextButton(onClick = {
                    selected.forEach { vm.deleteBlocked(it) }
                    toast(ctx, "${selected.size} پیام حذف شد")
                    selected = emptySet()
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            } else {
                TextButton(onClick = { confirmClear = true }) { Text("خالی کردن") }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                folders.forEachIndexed { i, f ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text("${f.first} (${f.second.size})") })
                }
            }
            LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (current.isEmpty()) item { Text("این پوشه خالی است.") }
                items(current, key = { it.id }) { m ->
                    BlockedRow(
                        m, vm,
                        selected = m.id in selected,
                        selecting = selecting,
                        onToggle = { selected = if (m.id in selected) selected - m.id else selected + m.id },
                    )
                }
            }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("خالی کردن پوشه؟") },
            text = { Text("همه‌ی پیامک‌های این پوشه برای همیشه حذف می‌شوند.") },
            confirmButton = { TextButton(onClick = { vm.clearFolder(folder); confirmClear = false }) { Text("حذف همه") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("انصراف") } },
        )
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun BlockedRow(
    m: BlockedMessage,
    vm: MainViewModel,
    selected: Boolean = false,
    selecting: Boolean = false,
    onToggle: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var why by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = { if (selecting) onToggle() }, onLongClick = onToggle),
    ) {
    SectionCard {
        if (selected) Text("✔ انتخاب‌شده", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text("${m.sender} — ${Jalali.format(m.timestamp)}", style = MaterialTheme.typography.titleSmall)
        Text(m.body, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 4.dp))
        Text(
            listOfNotNull(m.category?.let { "دسته: $it" }, m.ruleName?.let { "قانون: $it" }).joinToString(" | "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (why) Text(m.explanation, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
        Row {
            TextButton(onClick = {
                vm.restore(m) { ok -> toast(ctx, if (ok) "به صندوق ورودی بازگردانده شد" else "بازگردانی ممکن نشد؛ برنامه باید پیش‌فرض پیامک باشد") }
            }) { Text("بازیابی") }
            TextButton(onClick = {
                vm.addToList(LIST_WHITE, m.sender)
                toast(ctx, "فرستنده به فهرست سفید افزوده شد")
            }) { Text("فهرست سفید") }
            TextButton(onClick = { why = !why }) { Text("چرا؟") }
            TextButton(onClick = { vm.deleteBlocked(m.id) }) { Text("حذف") }
        }
    }
    }
}
