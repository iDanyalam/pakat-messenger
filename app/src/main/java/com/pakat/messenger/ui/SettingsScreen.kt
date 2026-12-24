@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.GROUP_PREFIX
import com.pakat.messenger.data.LIST_BLACK
import com.pakat.messenger.data.LIST_PROMO
import com.pakat.messenger.data.LIST_SHORT
import com.pakat.messenger.data.LIST_WHITE
import com.pakat.messenger.data.ListEntry
import com.pakat.messenger.engine.RuleJson

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit, onSim: () -> Unit) {
    val ctx = LocalContext.current
    val entries by vm.listEntries.collectAsState()
    var pendingImport by remember { mutableStateOf<String?>(null) }
    val versionName = remember { appVersionName(ctx) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.export { json ->
            runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } }
                .onSuccess { toast(ctx, "فایل ذخیره شد") }
                .onFailure { toast(ctx, "ذخیره‌ی فایل ناموفق بود") }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { String(it.readBytes(), Charsets.UTF_8) } }.getOrNull()
            if (text == null) toast(ctx, "خواندن فایل ناموفق بود") else pendingImport = text
        }
    }

    Screen("تنظیمات", onBack = onBack) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // فقط وقتی مجوزی گرفته شده باشد دیده می‌شود
            item { MissingPermissionsCard() }
            // ---------- تنظیمات ظاهری: فونت، اندازه‌ی فونت، حالت تیره/روشن/خودکار ----------
            item {
                SectionCard {
                    Text("ظاهر برنامه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(10.dp))

                    Text("حالت نمایش", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(4.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.values().forEach { m ->
                            FilterChip(
                                selected = UiSettings.themeMode == m,
                                onClick = { UiSettings.setThemeMode(m) },
                                label = { Text(m.label) },
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text("فونت", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AppFont.values().forEach { f ->
                        Row(
                            Modifier.fillMaxWidth().clickable { UiSettings.setFont(f) }.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = UiSettings.font == f, onClick = { UiSettings.setFont(f) })
                            Text(f.label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        "اندازه‌ی فونت: ${(UiSettings.fontScale * 100).toInt()}٪",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = UiSettings.fontScale,
                        onValueChange = { UiSettings.setFontScale(it) },
                        valueRange = UiSettings.MIN_SCALE..UiSettings.MAX_SCALE,
                        steps = 6,
                    )
                    Text(
                        "نمونه متن پیامک — کد ورود شما ۱۲۳۴۵ است.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable { UiSettings.setGlass(!UiSettings.glass) },
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("ظاهر شیشه‌ای", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "نوار بالا، نوار پوشه‌ها، نوار نوشتن پیام، منوی کناری و پنجره‌ها شیشه‌ای و مات می‌شوند؛ " +
                                    "پیام‌ها و فهرست‌ها برای خوانایی تار نمی‌شوند. در حالت صرفه‌جویی باتری فقط رنگ نیمه‌شفاف (بدون تاری) استفاده می‌شود. (آزمایشی)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.material3.Switch(checked = UiSettings.glass, onCheckedChange = { UiSettings.setGlass(it) })
                    }
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = { UiSettings.resetAppearance() }) { Text("بازگردانی ظاهر به پیش‌فرض") }
                }
            }


            item {
                SectionCard {
                    Text("خروجی، ورودی و پشتیبان‌گیری (JSON)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("قوانین و فهرست‌ها در یک فایل ذخیره می‌شوند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Gap()
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { exportLauncher.launch("pakat-messenger-rules.json") }) { Text("خروجی گرفتن") }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("واردکردن") }
                    }
                }
            }


            item {
                SectionCard {
                    Text("درباره‌ی برنامه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("پاکت — نسخه‌ی $versionName", style = MaterialTheme.typography.bodyMedium)
                    Text("توسعه‌دهنده: تیم پاکت", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(8.dp))
                    Text("حریم خصوصی", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "همه‌ی پردازش‌ها روی همین دستگاه انجام می‌شود. برنامه مجوز اینترنت ندارد، تبلیغات و ردیاب ندارد و محتوای پیامک‌ها را به هیچ سروری نمی‌فرستد.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    pendingImport?.let { text ->
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("واردکردن قوانین") },
            text = { Text("«جایگزینی» همه‌ی قوانین و فهرست‌های فعلی را پاک می‌کند. «ادغام» موارد فایل را به موارد فعلی اضافه می‌کند (قوانین هم‌شناسه به‌روز می‌شوند).") },
            confirmButton = {
                TextButton(onClick = { doImport(vm, ctx, text, true); pendingImport = null }) { Text("جایگزینی") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { doImport(vm, ctx, text, false); pendingImport = null }) { Text("ادغام") }
                    TextButton(onClick = { pendingImport = null }) { Text("انصراف") }
                }
            },
        )
    }
}

private fun doImport(vm: MainViewModel, ctx: android.content.Context, text: String, replace: Boolean) {
    vm.import(text, replace) { r ->
        r.onSuccess { toast(ctx, "$it قانون وارد شد") }
            .onFailure { e -> toast(ctx, if (e is RuleJson.FormatException) e.message ?: "فایل نامعتبر" else "واردکردن ناموفق بود") }
    }
}

@Composable
private fun ListSection(title: String, hint: String, listName: String, entries: List<ListEntry>, vm: MainViewModel, description: String = "") {
    var open by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val mine = entries.filter { it.listName == listName }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$title (${mine.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (description.isNotBlank()) {
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(if (open) "▲" else "▼")
        }
        if (open) {
            Gap()
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(hint) }, singleLine = true)
                IconButton(onClick = { vm.addToList(listName, input); input = "" }) { Icon(Icons.Default.Add, contentDescription = "افزودن") }
            }
            mine.forEach { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(e.value, Modifier.weight(1f))
                    IconButton(onClick = { vm.removeFromList(listName, e.value) }) { Icon(Icons.Default.Close, contentDescription = "حذف") }
                }
            }
        }
    }
}

@Composable
private fun GroupsSection(entries: List<ListEntry>, vm: MainViewModel) {
    var open by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    val mine = entries.filter { it.listName.startsWith(GROUP_PREFIX) }
    SectionCard {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically) {
            Text("گروه‌های فرستندگان (${mine.size})", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(if (open) "▲" else "▼")
        }
        if (open) {
            Gap()
            Text("در قانون‌ها با شرط «فرستنده در گروه» و نام گروه استفاده کنید.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(group, { group = it }, Modifier.fillMaxWidth(), label = { Text("نام گروه (مثلاً بانک‌ها)") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(number, { number = it }, Modifier.weight(1f), label = { Text("شماره/نام فرستنده") }, singleLine = true)
                IconButton(onClick = {
                    if (group.isNotBlank()) vm.addToList(GROUP_PREFIX + group.trim(), number)
                    number = ""
                }) { Icon(Icons.Default.Add, contentDescription = "افزودن") }
            }
            mine.forEach { e ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${e.listName.removePrefix(GROUP_PREFIX)}: ${e.value}", Modifier.weight(1f))
                    IconButton(onClick = { vm.removeFromList(e.listName, e.value) }) { Icon(Icons.Default.Close, contentDescription = "حذف") }
                }
            }
        }
    }
}


@Composable
internal fun ScanInboxCard(vm: MainViewModel) {
    val ctx = LocalContext.current
    val progress by vm.scanProgress.collectAsState()
    val result by vm.scanResult.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    SectionCard {
        Text("اسکن همه‌ی پیام‌ها با فیلترها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "همه‌ی پیام‌های صندوق ورودی، از اولین تا آخرین، از فیلترهای فعلی رد می‌شوند: تبلیغاتی‌ها به قرنطینه، هرزنامه‌ها به هرزنامه، و بقیه در گروه‌های بانک، کد ورود و … دسته‌بندی می‌شوند. بعد می‌توانی قرنطینه یا هرزنامه را یکجا پاک کنی.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        val p = progress
        if (p != null) {
            val frac = if (p.total > 0) p.done.toFloat() / p.total else 0f
            androidx.compose.material3.LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${p.done} از ${p.total} پیام", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { vm.cancelScan() }) { Text("توقف") }
            }
        } else {
            Button(onClick = {
                if (!com.pakat.messenger.sms.DefaultSms.isDefault(ctx)) toast(ctx, "برای جابه‌جایی پیام‌ها، برنامه باید پیش‌فرض پیامک باشد")
                else confirm = true
            }) { Text("شروع اسکن") }
        }
        result?.let { r ->
            Spacer(Modifier.height(10.dp))
            if (r.scanned < 0) {
                Text("اسکن ناموفق بود.", color = MaterialTheme.colorScheme.error)
            } else {
                val g = r.groups
                Text("نتیجه‌ی اسکن ${r.scanned} پیام:", fontWeight = FontWeight.SemiBold)
                Text("قرنطینه: ${r.quarantined}  •  هرزنامه: ${r.spam}  •  سطل: ${r.trashed}")
                Text(
                    "بانک: ${g[com.pakat.messenger.engine.ChatGroups.BANK] ?: 0}  •  کد ورود: ${g[com.pakat.messenger.engine.ChatGroups.OTP] ?: 0}  •  تبلیغات: ${g[com.pakat.messenger.engine.ChatGroups.PROMO] ?: 0}  •  مخاطبین: ${g[com.pakat.messenger.engine.ChatGroups.CONTACTS] ?: 0}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("اسکن همه‌ی پیام‌ها؟") },
            text = { Text("پیام‌هایی که فیلترها کنار می‌گذارند از صندوق ورودی برداشته و به قرنطینه/هرزنامه/سطل منتقل می‌شوند و از همان‌جا قابل بازگردانی‌اند. ممکن است چند دقیقه طول بکشد.") },
            confirmButton = { TextButton(onClick = { confirm = false; vm.startScan() }) { Text("شروع") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("انصراف") } },
        )
    }
}


/** صفحه‌ی اختصاصی فهرست‌ها (از منوی کناری): فهرست سفید/سیاه، کوتاه‌کننده‌ها، کلمات تبلیغاتی و گروه‌ها. */
@Composable
fun ListsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val entries by vm.listEntries.collectAsState()
    var showFolders by remember { mutableStateOf(false) }
    Screen("فهرست‌ها", onBack = onBack) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text(
                    "فیلترها از این فهرست‌ها استفاده می‌کنند. هر تغییری اینجا بلافاصله روی پیام‌های بعدی اثر دارد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { ListSection("فهرست سفید", "مثلاً 1000* یا BankMellat", LIST_WHITE, entries, vm, "فرستندگان مطمئن؛ از فیلتر تبلیغات معاف‌اند") }
            item { ListSection("فهرست سیاه", "شماره یا نام فرستنده", LIST_BLACK, entries, vm, "پیام‌هایشان بی‌صدا به قرنطینه می‌رود") }
            item { ListSection("دامنه‌های کوتاه‌کننده‌ی لینک", "مثلاً bit.ly", LIST_SHORT, entries, vm, "برای شرط «لینک کوتاه‌شده»") }
            item { ListSection("کلمات تبلیغاتی", "عبارت تبلیغاتی", LIST_PROMO, entries, vm, "برای شرط «شامل کلمات تبلیغاتی» و گروه تبلیغات") }
            item { GroupsSection(entries, vm) }
            item {
                SectionCard {
                    Text("پوشه‌های گفتگو", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "نام، الگوها، ترتیب و نمایش پوشه‌های صفحه‌ی گفتگوها (مخاطبین، بانک، … و پوشه‌های خودتان).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Gap()
                    OutlinedButton(onClick = { showFolders = true }) { Text("مدیریت پوشه‌ها") }
                }
            }
        }
    }
    if (showFolders) FolderManagerDialog(vm = vm, entries = entries, onDismiss = { showFolders = false })
}
