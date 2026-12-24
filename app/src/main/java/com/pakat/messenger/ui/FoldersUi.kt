@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.ListEntry
import com.pakat.messenger.data.customChatGroups
import com.pakat.messenger.data.folderMeta
import com.pakat.messenger.engine.ChatFolders
import com.pakat.messenger.engine.ChatGroups

/** جدا کردن الگوها (هر خط، یا با ویرگول) و حذف موارد خالی/تکراری. */
private fun parsePatterns(text: String): List<String> =
    text.split('\n', ',', '،').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

/**
 * ساخت یا ویرایش یک پوشه‌ی گفتگو.
 * پوشه‌ی سفارشی: نام، الگوهای فرستنده/کلمه، نمایش/پنهان و حذف.
 * گروه داخلی (مخاطبین، بانک، احراز هویت، تبلیغات): نام نمایشی، الگوهای اضافه و نمایش/پنهان.
 *
 * @param editKey کلید پوشه برای ویرایش؛ `null` یعنی پوشه‌ی جدید.
 */
@Composable
fun FolderEditDialog(
    vm: MainViewModel,
    editKey: String?,
    entries: List<ListEntry>,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit = {},
    onDeleted: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val meta = remember(entries) { folderMeta(entries) }
    val groups = remember(entries) { customChatGroups(entries) }
    val customNames = remember(groups) { groups.keys.filter { !ChatFolders.isBuiltin(it) } }
    val builtin = editKey != null && ChatFolders.isBuiltin(editKey)
    val isAll = editKey == ChatGroups.ALL

    var name by remember(editKey) { mutableStateOf(if (editKey == null) "" else ChatFolders.label(editKey, meta)) }
    var patterns by remember(editKey) { mutableStateOf(groups[editKey].orEmpty().joinToString("\n")) }
    var visible by remember(editKey) { mutableStateOf(editKey == null || editKey !in meta.hidden) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text(if (editKey == null) "پوشه‌ی جدید" else "ویرایش پوشه") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    when {
                        isAll -> "«همه» همیشه نمایش داده می‌شود؛ فقط نامش قابل تغییر است."
                        builtin -> "این پوشه‌ی داخلی برنامه است و خودکار پر می‌شود. می‌توانید نامش را عوض کنید، الگوهای بیشتری اضافه کنید یا پنهانش کنید."
                        else -> "پیام‌هایی که فرستنده یا متن آن‌ها با یکی از الگوهای زیر مطابقت داشته باشد در این پوشه قرار می‌گیرند."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    name, { name = it }, Modifier.fillMaxWidth(),
                    label = { Text(if (builtin) "نام نمایشی" else "نام پوشه (مثلاً فروشگاه)") },
                    supportingText = if (builtin) {
                        { Text("نام پیش‌فرض: ${ChatFolders.DEFAULT_LABELS[editKey]}؛ خالی بگذارید تا به آن برگردد.") }
                    } else null,
                    singleLine = true,
                )
                if (!isAll) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        patterns, { patterns = it }, Modifier.fillMaxWidth(),
                        label = { Text(if (builtin) "الگوهای اضافه (اختیاری؛ هر خط یک مورد)" else "فرستنده یا کلمه‌ها (هر خط یک مورد)") },
                        placeholder = { Text("مثلاً 700* یا سفارش") },
                        minLines = 3,
                    )
                    if (editKey != null) {
                        Spacer(Modifier.height(4.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("نمایش در نوار پوشه‌ها", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = visible, onCheckedChange = { visible = it })
                        }
                    }
                    if (editKey != null && !builtin) {
                        Spacer(Modifier.height(4.dp))
                        TextButton(onClick = { confirmDelete = true }) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.width(6.dp))
                            Text("حذف پوشه", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val values = parsePatterns(patterns)
                val n = name.trim()
                val error = if (builtin && n.isEmpty()) null else ChatFolders.validateName(n, customNames, meta, editKey)
                when {
                    error != null -> toast(ctx, error)
                    !builtin && values.isEmpty() -> toast(ctx, "حداقل یک فرستنده یا کلمه وارد کنید")
                    else -> {
                        val finalKey = if (builtin) editKey!! else n
                        vm.saveChatFolder(editKey, n, values, hidden = if (editKey == null || isAll) null else !visible)
                        onSaved(finalKey)
                        onDismiss()
                    }
                }
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )

    if (confirmDelete && editKey != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("حذف پوشه‌ی «$editKey»؟") },
            text = { Text("فقط خود پوشه و الگوهایش حذف می‌شود؛ پیام‌ها دست نمی‌خورند و در «همه» دیده می‌شوند.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteChatFolder(editKey)
                    onDeleted()
                    onDismiss()
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } },
        )
    }
}

/** مدیریت همه‌ی پوشه‌ها: ترتیب (بالا/پایین)، نمایش/پنهان، ویرایش و افزودن. */
@Composable
fun FolderManagerDialog(vm: MainViewModel, entries: List<ListEntry>, onDismiss: () -> Unit) {
    val groups = remember(entries) { customChatGroups(entries) }
    val customNames = remember(groups) { groups.keys.filter { !ChatFolders.isBuiltin(it) } }
    // نسخه‌ی محلی تا لمس‌های پشت‌سرهم روی فلش‌ها گم نشوند؛ با هر تغییر ذخیره‌شده همگام می‌شود
    var meta by remember { mutableStateOf(folderMeta(entries)) }
    LaunchedEffect(entries) { meta = folderMeta(entries) }
    var editKey by remember { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf(false) }

    fun update(m: com.pakat.messenger.engine.FolderMeta) {
        meta = m
        vm.saveFolderMeta(m)
    }

    val keys = ChatFolders.orderedKeys(customNames, meta)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text("مدیریت پوشه‌ها") },
        text = {
            Column {
                Text(
                    "ترتیب را با فلش‌ها عوض کنید؛ در دسته‌بندی، پوشه‌ی سفارشی بالاتر اولویت دارد. با کلید، پوشه را پنهان یا نمایان کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(keys, key = { _, k -> k }) { i, k ->
                        val isAll = k == ChatGroups.ALL
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    ChatFolders.label(k, meta),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    when {
                                        isAll -> "همیشه نمایش داده می‌شود"
                                        ChatFolders.isBuiltin(k) -> "پوشه‌ی داخلی"
                                        else -> "${groups[k].orEmpty().size} الگو"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = { update(ChatFolders.move(customNames, meta, k, -1)) },
                                enabled = !isAll && i > 1,
                                modifier = Modifier.size(36.dp),
                            ) { Icon(Icons.Default.KeyboardArrowUp, contentDescription = "بالاتر") }
                            IconButton(
                                onClick = { update(ChatFolders.move(customNames, meta, k, 1)) },
                                enabled = !isAll && i < keys.lastIndex,
                                modifier = Modifier.size(36.dp),
                            ) { Icon(Icons.Default.KeyboardArrowDown, contentDescription = "پایین‌تر") }
                            IconButton(onClick = { editKey = k }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Edit, contentDescription = "ویرایش")
                            }
                            Switch(
                                checked = isAll || k !in meta.hidden,
                                onCheckedChange = { show -> update(ChatFolders.setHidden(meta, k, !show)) },
                                enabled = !isAll,
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.Start) {
                    TextButton(onClick = { creating = true }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("پوشه‌ی جدید")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
    )

    editKey?.let { k ->
        FolderEditDialog(vm = vm, editKey = k, entries = entries, onDismiss = { editKey = null })
    }
    if (creating) {
        FolderEditDialog(vm = vm, editKey = null, entries = entries, onDismiss = { creating = false })
    }
}
