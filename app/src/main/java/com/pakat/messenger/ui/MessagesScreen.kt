@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pakat.messenger.sms.SendState
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.widthIn
import com.pakat.messenger.data.CHAT_GROUP_PREFIX
import com.pakat.messenger.data.LIST_PROMO
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.data.customChatGroups
import com.pakat.messenger.engine.ChatGroups
import com.pakat.messenger.engine.Jalali
import com.pakat.messenger.engine.TextNorm
import com.pakat.messenger.sms.Conversation
import com.pakat.messenger.sms.DefaultSms
import com.pakat.messenger.sms.SmsItem
import com.pakat.messenger.sms.SmsStore
import com.pakat.messenger.sms.SimCard
import com.pakat.messenger.sms.SimCards
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * صفحه‌ی اصلی برنامه: فهرست گفتگوهای پیامکی با گروه‌بندی (همه/مخاطبین/بانک/...)،
 * جستجو، و آیکن فیلترها. به‌صورت realtime با تغییر دیتابیس پیامک‌ها به‌روز می‌شود.
 */
@Composable
fun MessagesScreen(
    vm: MainViewModel,
    onOpen: (String) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuarantine: () -> Unit,
) {
    val ctx = LocalContext.current
    val conversations by vm.conversations.collectAsState()
    val entries by vm.listEntries.collectAsState()
    val busTick by RefreshBus.tick.collectAsState()

    var isDefault by remember { mutableStateOf(DefaultSms.isDefault(ctx)) }
    var selectedGroup by remember { mutableStateOf(ChatGroups.ALL) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var hideUnreadCard by remember { mutableStateOf(false) }
    var onlyUnread by remember { mutableStateOf(false) }
    // با فیلتر فعال، بارگذاری خودکار محدود است تا کل تاریخچه بی‌دلیل خوانده نشود
    val filtering = onlyUnread || selectedGroup != ChatGroups.ALL
    var autoLoads by remember(onlyUnread, selectedGroup) { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var showAddGroup by remember { mutableStateOf(false) }
    var showNewMessage by remember { mutableStateOf(false) }

    val canRead = ctx.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    val requestPerms = rememberPermissionRequest { vm.refresh() }
    val isLoading by vm.loading.collectAsState()
    val allContacts by vm.contacts.collectAsState()
    val photos = remember(allContacts) { allContacts.mapNotNull { e -> e.photo?.let { e.key to it } }.toMap() }

    LaunchedEffect(busTick) {
        isDefault = DefaultSms.isDefault(ctx)
        vm.refresh()
    }

    val customGroups = remember(entries) { customChatGroups(entries) }
    val promoWords = remember(entries) { entries.filter { it.listName == LIST_PROMO }.map { it.value } }
    val builtinChips = listOf(
        ChatGroups.ALL to "همه",
        ChatGroups.CONTACTS to "مخاطبین",
        ChatGroups.BANK to "بانک",
        ChatGroups.OTP to "احراز هویت",
        ChatGroups.PROMO to "تبلیغات",
    )
    val customNames = remember(customGroups) {
        customGroups.keys.filter { it !in ChatGroups.BUILTIN_SET }.sorted()
    }
    // گروه هر گفتگو بر اساس چند پیام آخر، مخاطب بودن فرستنده و گروه‌های سفارشی
    val groupOf = remember(conversations, customGroups, promoWords) {
        conversations.associate { c ->
            c.key to ChatGroups.classify(c.address, c.recentText.ifEmpty { c.last.body }, c.isContact, customGroups, promoWords)
        }
    }
    LaunchedEffect(customNames, selectedGroup) {
        if (selectedGroup != ChatGroups.ALL && selectedGroup !in ChatGroups.BUILTIN_SET && selectedGroup !in customNames) {
            selectedGroup = ChatGroups.ALL
        }
    }

    val q = query.trim()
    val searchingActive = q.isNotEmpty()
    val searchResults by vm.searchResults.collectAsState()
    LaunchedEffect(q) { vm.search(q) }
    val source = if (searchingActive) searchResults.orEmpty() else conversations
    val visible = source.filter { c ->
        // هنگام جستجو، در همه‌ی گروه‌ها و همه‌ی پیام‌ها (خوانده و نخوانده) جستجو می‌شود.
        val groupOk = searchingActive || selectedGroup == ChatGroups.ALL || groupOf[c.key] == selectedGroup
        val unreadOk = searchingActive || !onlyUnread || c.unread > 0
        groupOk && unreadOk
    }
    val hasMore by vm.hasMore.collectAsState()
    val unreadTotal by vm.unreadTotal.collectAsState()

    fun markAllRead() {
        vm.markAllRead { changed ->
            when {
                changed < 0 -> toast(ctx, "برای علامت‌زدن پیام‌ها به‌عنوان خوانده‌شده، برنامه باید پیش‌فرض پیامک باشد")
                changed == 0 -> toast(ctx, "پیام خوانده‌نشده‌ای وجود ندارد")
                else -> {
                    onlyUnread = false
                    toast(ctx, "همه‌ی پیام‌ها خوانده شدند")
                }
            }
        }
    }

    // انتخاب تکی/گروهی گفتگوها (نگه‌داشتن انگشت روی یک گفتگو)
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    val selecting = selected.isNotEmpty()
    var confirmDelete by remember { mutableStateOf(false) }
    val selScope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler(enabled = selecting) { selected = emptySet() }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف ${selected.size} گفتگو؟") },
            text = { Text("همه‌ی پیام‌های گفتگوهای انتخاب‌شده برای همیشه از گوشی پاک می‌شوند.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (!isDefault) { toast(ctx, "حذف نیازمند پیش‌فرض بودن برنامه است"); return@TextButton }
                    val keys = selected
                    selected = emptySet()
                    selScope.launch {
                        withContext(Dispatchers.IO) { keys.forEach { SmsStore.deleteConversation(ctx, it) } }
                        vm.refresh()
                        toast(ctx, "${keys.size} گفتگو حذف شد")
                    }
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("انصراف") } },
        )
    }

    Screen(
        title = if (selecting) "${selected.size} انتخاب شده" else "پاکت",
        onMenu = if (selecting) null else onOpenDrawer,
        onBack = if (selecting) ({ selected = emptySet() }) else null,
        actions = {
            if (selecting) {
                IconButton(onClick = {
                    val all = visible.map { it.key }.toSet()
                    selected = if (selected.containsAll(all)) emptySet() else all
                }) { Icon(Icons.Default.Done, contentDescription = "انتخاب همه") }
                IconButton(onClick = {
                    val keys = selected
                    selected = emptySet()
                    selScope.launch {
                        withContext(Dispatchers.IO) { keys.forEach { SmsStore.markRead(ctx, it) } }
                        vm.refresh()
                    }
                }) { Icon(Icons.Default.Email, contentDescription = "خوانده شد") }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, contentDescription = "حذف") }
            } else {
                IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                    Icon(Icons.Default.Search, contentDescription = "جستجو")
                }
                IconButton(onClick = onOpenFilters) { Icon(FilterListIcon, contentDescription = "فیلترها") }
            }
        },
        fab = {
            FloatingActionButton(
                onClick = { showNewMessage = true },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) { Icon(ChatIcon, contentDescription = "پیام جدید") }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            // کارت پیام‌های خوانده‌نشده (مثل اسکرین‌شات)
            if (!hideUnreadCard && unreadTotal > 0) {
                UnreadCard(
                    unread = unreadTotal,
                    onlyUnread = onlyUnread,
                    onView = { onlyUnread = !onlyUnread },
                    onMarkAllRead = { markAllRead() },
                    onClose = { hideUnreadCard = true },
                )
            }
            // کارت «برنامه‌ی پیش‌فرض پیامک» حذف نشده و همیشه در دسترس است
            if (!isDefault) {
                Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { DefaultSmsCard() }
            }
            if (searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    placeholder = { Text("جستجو در پیام‌ها…") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, contentDescription = "پاک کردن") }
                    },
                    singleLine = true,
                    shape = PillShape,
                )
            }
            // ردیف گروه‌ها + آیکن فیلتر + جستجو + منوی بیشتر (مثل اسکرین‌شات)
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    builtinChips.forEach { (key, label) ->
                        GroupChip(label, selected = selectedGroup == key) { selectedGroup = key }
                    }
                    customNames.forEach { name ->
                        GroupChip(name, selected = selectedGroup == name) { selectedGroup = name }
                    }
                    IconButton(onClick = { showAddGroup = true }) {
                        Icon(Icons.Default.Add, contentDescription = "گروه جدید", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "بیشتر") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("خواندن همه‌ی پیام‌ها") }, onClick = { menuOpen = false; markAllRead() })
                        DropdownMenuItem(text = { Text("فیلترها") }, onClick = { menuOpen = false; onOpenFilters() })
                        DropdownMenuItem(text = { Text("قرنطینه") }, onClick = { menuOpen = false; onOpenQuarantine() })
                        DropdownMenuItem(text = { Text("تنظیمات") }, onClick = { menuOpen = false; onOpenSettings() })
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    !canRead -> PermissionPrompt { requestPerms(APP_PERMISSIONS) }
                    isLoading && conversations.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                    visible.isEmpty() && filtering && hasMore && !searchingActive -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("در پیام‌های اخیر موردی نیست.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { vm.loadMore() }) { Text("جستجو در پیام‌های قدیمی‌تر") }
                        }
                    }
                    visible.isEmpty() -> EmptyMessages(
                        text = when {
                            conversations.isEmpty() -> "پیامی وجود ندارد."
                            searchingActive -> "نتیجه‌ای یافت نشد."
                            onlyUnread -> "پیام خوانده‌نشده‌ای نیست."
                            selectedGroup != ChatGroups.ALL -> "در این گروه پیامی نیست."
                            else -> "نتیجه‌ای یافت نشد."
                        },
                    )
                    else -> {
                        val listState = rememberLazyListState()
                        // ۱۵ ردیف مانده به انتها، ۵۰ فرستنده‌ی بعدی از قبل بارگذاری می‌شود
                        val nearEnd by remember {
                            derivedStateOf {
                                val info = listState.layoutInfo
                                val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                                info.totalItemsCount > 0 && last >= info.totalItemsCount - 15
                            }
                        }
                        LaunchedEffect(nearEnd, hasMore, searchingActive, visible.size) {
                            if (nearEnd && hasMore && !searchingActive && (!filtering || autoLoads < 3)) {
                                if (filtering) autoLoads++
                                vm.loadMore()
                            }
                        }
                        LazyColumn(Modifier.fillMaxSize(), state = listState) {
                            items(visible, key = { it.key }) { c ->
                                ConversationRow(
                                    c, photos[c.key],
                                    selected = c.key in selected,
                                    onLongClick = { selected = selected + c.key },
                                ) {
                                    if (selecting) selected = if (c.key in selected) selected - c.key else selected + c.key
                                    else onOpen(c.key)
                                }
                            }
                            if (filtering && hasMore && autoLoads >= 3 && !searchingActive) {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                        OutlinedButton(onClick = { autoLoads = 0; vm.loadMore() }) { Text("جستجو در پیام‌های قدیمی‌تر") }
                                    }
                                }
                            }
                            item { Spacer(Modifier.height(84.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (showAddGroup) {
        AddGroupDialog(
            customNames = customNames,
            onDismiss = { showAddGroup = false },
            onSave = { name, rules ->
                rules.forEach { vm.addToList(CHAT_GROUP_PREFIX + name, it) }
                selectedGroup = name
                showAddGroup = false
            },
            onDelete = { name ->
                vm.removeChatGroup(name)
                if (selectedGroup == name) selectedGroup = ChatGroups.ALL
            },
        )
    }
    if (showNewMessage) {
        var number by remember { mutableStateOf("") }
        val nq = TextNorm.normalize(number).trim()
        val matches = remember(nq, allContacts) {
            if (nq.isEmpty()) emptyList()
            else allContacts.filter { TextNorm.normalize(it.name).contains(nq) || it.key.contains(TextNorm.normalizeSender(number).ifEmpty { "\u0000" }) }.take(30)
        }
        AlertDialog(
            onDismissRequest = { showNewMessage = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("پیام جدید") },
            text = {
                Column {
                    // صفحه‌کلید متنی تا هم نام و هم شماره قابل جستجو باشد
                    OutlinedTextField(
                        number, { number = it }, Modifier.fillMaxWidth(),
                        label = { Text("شماره یا نام مخاطب") }, singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                    )
                    if (matches.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        LazyColumn(Modifier.heightIn(max = 280.dp)) {
                            items(matches, key = { it.key }) { ct ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                        .clickable { showNewMessage = false; onOpen(ct.key) }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ContactAvatar(ct.photo, 36.dp) {
                                        Box(
                                            Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center,
                                        ) { Text(ct.name.take(1), color = MaterialTheme.colorScheme.onPrimaryContainer) }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(ct.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(ct.number, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val key = TextNorm.normalizeSender(number)
                    when {
                        matches.size == 1 -> { showNewMessage = false; onOpen(matches[0].key) }
                        key.isEmpty() || key.none { it.isDigit() } -> toast(ctx, "شماره را وارد کنید یا مخاطب را از فهرست انتخاب کنید")
                        else -> { showNewMessage = false; onOpen(key) }
                    }
                }) { Text("شروع گفتگو") }
            },
            dismissButton = { TextButton(onClick = { showNewMessage = false }) { Text("انصراف") } },
        )
    }
}

@Composable
private fun UnreadCard(unread: Int, onlyUnread: Boolean, onView: () -> Unit, onMarkAllRead: () -> Unit, onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Surface(Modifier.fillMaxWidth(), shape = CardShape, color = MaterialTheme.colorScheme.surfaceVariant) {
            Box(Modifier.fillMaxWidth().padding(vertical = 22.dp, horizontal = 16.dp)) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "$unread پیام خوانده‌نشده",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = PillShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(
                                if (onlyUnread) "نمایش همه" else "مشاهده",
                                modifier = Modifier.clickable(onClick = onView).padding(horizontal = 22.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Surface(shape = PillShape, color = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                "خواندن همه",
                                modifier = Modifier.clickable(onClick = onMarkAllRead).padding(horizontal = 22.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Default.Close, contentDescription = "بستن", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PermissionPrompt(onGrant: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "برای نمایش پیام‌ها به مجوز خواندن پیامک نیاز است.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Button(onClick = onGrant) { Text("اعطای مجوزها") }
    }
}

@Composable
private fun EmptyMessages(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun ConversationRow(
    c: Conversation,
    photo: String? = null,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (selected) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Check, contentDescription = "انتخاب‌شده", tint = MaterialTheme.colorScheme.onPrimary) }
        } else ContactAvatar(photo, 44.dp) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(formatSmsTime(c.last.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    c.last.body.ifBlank { " " },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (c.unread > 0) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.defaultMinSize(minWidth = 22.dp, minHeight = 22.dp).clip(PillShape).background(AccentOrange).padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (c.unread > 99) "99+" else c.unread.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
        thickness = 0.6.dp,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun AddGroupDialog(
    customNames: List<String>,
    onDismiss: () -> Unit,
    onSave: (String, List<String>) -> Unit,
    onDelete: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var rules by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceVariant,
        title = { Text("گروه‌بندی جدید") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "پیام‌هایی که فرستنده یا متن آن‌ها با یکی از الگوهای زیر مطابقت داشته باشد در این گروه قرار می‌گیرند.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("نام گروه (مثلاً فروشگاه)") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    rules, { rules = it }, Modifier.fillMaxWidth(),
                    label = { Text("فرستنده یا کلمه‌ها (هر خط یک مورد)") },
                    placeholder = { Text("مثلاً 700* یا سفارش") },
                    minLines = 3,
                )
                if (customNames.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("گروه‌های سفارشی موجود", style = MaterialTheme.typography.titleSmall)
                    customNames.forEach { g ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(g, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { onDelete(g) }) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف گروه", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val n = name.trim()
                val values = rules.split('\n', ',', '،').map { it.trim() }.filter { it.isNotEmpty() }
                when {
                    n.isEmpty() -> toast(ctx, "نام گروه را وارد کنید")
                    n in ChatGroups.BUILTIN_SET -> toast(ctx, "این نام رزرو شده است؛ نام دیگری انتخاب کنید")
                    values.isEmpty() -> toast(ctx, "حداقل یک فرستنده یا کلمه وارد کنید")
                    else -> onSave(n, values)
                }
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
fun ThreadScreen(key: String, vm: MainViewModel, onBack: () -> Unit, onOpenProfile: () -> Unit = {}) {
    val ctx = LocalContext.current
    val version by vm.smsVersion.collectAsState()
    val contacts by vm.contacts.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<SmsItem>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    var hasOlder by remember(key) { mutableStateOf(false) }
    var loadingOlder by remember(key) { mutableStateOf(false) }
    // بارگذاری/به‌روزرسانی جدیدترین پیام‌ها (همان تعدادی که الان نمایش داده شده، حداقل ۵۰)
    LaunchedEffect(tick, version, key) {
        val want = maxOf(SmsStore.PAGE_SIZE, items.count { !it.isMms })
        val (marked, page) = withContext(Dispatchers.IO) {
            val changed = SmsStore.markRead(ctx, key)
            changed to SmsStore.threadPage(ctx, key, 0, want)
        }
        if (marked) vm.refresh()
        items = page.items
        hasOlder = page.hasMore
    }
    // ۱۵ پیام مانده به قدیمی‌ترین پیام نمایش‌داده‌شده، ۵۰ پیام قبلی از قبل بارگذاری می‌شود
    val nearTop by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 15
        }
    }
    LaunchedEffect(nearTop, hasOlder, items.size) {
        if (!nearTop || !hasOlder || loadingOlder) return@LaunchedEffect
        loadingOlder = true
        val smsLoaded = items.count { !it.isMms }
        val page = withContext(Dispatchers.IO) { SmsStore.threadPage(ctx, key, smsLoaded) }
        val have = items.mapTo(HashSet()) { it.uid }
        items = items + page.items.filter { it.uid !in have }
        hasOlder = page.hasMore
        loadingOlder = false
    }
    val address = items.firstOrNull { it.address.isNotBlank() }?.address ?: key
    val title = contacts.firstOrNull { it.key == key }?.name ?: address
    var pendingDelete by remember { mutableStateOf<SmsItem?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var threadMenu by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    pendingDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("حذف پیام؟") },
            text = { Text("این پیام برای همیشه از گوشی پاک می‌شود.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDelete = null
                    if (!DefaultSms.isDefault(ctx)) { toast(ctx, "حذف نیازمند پیش‌فرض بودن برنامه است"); return@TextButton }
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { SmsStore.deleteMessage(ctx, m) }
                        if (ok) { items = items.filter { it.uid != m.uid }; vm.refresh() } else toast(ctx, "حذف ممکن نشد")
                    }
                }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("انصراف") } },
        )
    }
    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("حذف کل گفتگو؟") },
            text = { Text("همه‌ی پیام‌های این گفتگو برای همیشه از گوشی پاک می‌شوند.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteAll = false
                    if (!DefaultSms.isDefault(ctx)) { toast(ctx, "حذف نیازمند پیش‌فرض بودن برنامه است"); return@TextButton }
                    scope.launch {
                        withContext(Dispatchers.IO) { SmsStore.deleteConversation(ctx, key) }
                        vm.refresh()
                        onBack()
                    }
                }) { Text("حذف همه", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("انصراف") } },
        )
    }

    // سیم‌کارت‌ها: پیش‌فرض = سیمی که آخرین پیام این گفتگو با آن رد و بدل شده، وگرنه سیم پیش‌فرض پیامک گوشی
    var simTick by remember { mutableIntStateOf(0) }
    val sims by produceState(initialValue = emptyList<SimCard>(), version, simTick) {
        value = withContext(Dispatchers.IO) { SimCards.active(ctx) }
    }
    // مجوز «تلفن» فقط برای شناختن سیم‌کارت‌ها لازم است و فقط وقتی گوشی دوسیمکارته است درخواست می‌شود
    val dualCapable = remember { SimCards.modemCount(ctx) > 1 }
    val hasPhonePerm = ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    val requestPhone = rememberPermissionRequest { simTick++ }
    var chosenSub by remember(key) { mutableStateOf<Int?>(null) }
    val autoSub = remember(items, sims) {
        val ids = sims.map { it.subId }.toSet()
        items.firstOrNull { it.subId in ids }?.subId ?: SimCards.defaultSmsSubId().takeIf { it in ids } ?: sims.firstOrNull()?.subId ?: -1
    }
    val activeSub = chosenSub?.takeIf { id -> sims.any { it.subId == id } } ?: autoSub
    var simMenu by remember { mutableStateOf(false) }
    Screen(
        title,
        onBack = onBack,
        centerTitle = true,
        actions = {
            IconButton(onClick = onOpenProfile) { Icon(Icons.Default.Person, contentDescription = "پروفایل فرستنده") }
            Box {
                IconButton(onClick = { threadMenu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "بیشتر") }
                DropdownMenu(expanded = threadMenu, onDismissRequest = { threadMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("حذف گفتگو", color = MaterialTheme.colorScheme.error) },
                        onClick = { threadMenu = false; confirmDeleteAll = true },
                    )
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().imePadding()) {
            if (items.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("پیامی در این گفتگو نیست.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                // جدیدترین پیام پایین صفحه؛ با اسکرول به بالا پیام‌های قدیمی‌تر اضافه می‌شوند
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    state = listState,
                    reverseLayout = true,
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(items.size, key = { items[it].uid }) { i ->
                        val m = items[i]
                        Column(Modifier.fillMaxWidth()) {
                            // سرتیتر روز (مثل تلگرام) بالای اولین پیام هر روز
                            val older = items.getOrNull(i + 1)
                            val day = Jalali.format(m.date, withTime = false)
                            if (older == null || Jalali.format(older.date, withTime = false) != day) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
                                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)) {
                                        Text(day, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            MessageBubble(
                                m,
                                onCopy = {
                                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("پیام", m.body))
                                    toast(ctx, "کپی شد")
                                },
                                onForward = {
                                    try {
                                        ctx.startActivity(
                                            android.content.Intent.createChooser(
                                                android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                                    .putExtra(android.content.Intent.EXTRA_TEXT, m.body),
                                                "فوروارد پیام",
                                            ),
                                        )
                                    } catch (e: Exception) {
                                        toast(ctx, "فوروارد ممکن نشد")
                                    }
                                },
                                onDelete = { pendingDelete = m },
                            )
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (sims.isEmpty() && dualCapable && !hasPhonePerm) {
                    Surface(
                        onClick = { requestPhone(arrayOf(Manifest.permission.READ_PHONE_STATE)) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.padding(end = 6.dp),
                    ) {
                        Text(
                            "انتخاب سیم",
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                if (sims.size > 1) {
                    Box {
                        val current = sims.firstOrNull { it.subId == activeSub }
                        Surface(
                            onClick = { simMenu = true },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.padding(end = 6.dp),
                        ) {
                            Text(
                                current?.name?.takeIf { it.isNotBlank() } ?: "سیم ${(current?.slot ?: 0) + 1}",
                                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        DropdownMenu(expanded = simMenu, onDismissRequest = { simMenu = false }) {
                            sims.forEach { sim ->
                                DropdownMenuItem(
                                    text = { Text(sim.label + if (sim.subId == activeSub) "  ✔" else "") },
                                    onClick = { chosenSub = sim.subId; simMenu = false },
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    text, { text = it }, Modifier.weight(1f),
                    placeholder = { Text("پیام…") }, maxLines = 4, shape = RoundedCornerShape(22.dp),
                )
                IconButton(onClick = {
                    if (!DefaultSms.isDefault(ctx)) toast(ctx, "ارسال و ذخیره‌ی پیام نیازمند پیش‌فرض بودن برنامه است")
                    else if (SmsStore.send(ctx, address, text, if (sims.size > 1) activeSub else -1)) { text = ""; tick++; vm.refresh() }
                    else toast(ctx, "ارسال انجام نشد")
                }) { Icon(Icons.Default.Send, contentDescription = "ارسال", tint = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}


/** حباب پیام به سبک تلگرام: ساعت ریز گوشه‌ی پایین و تیک وضعیت برای پیام ارسالی. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun MessageBubble(m: SmsItem, onCopy: () -> Unit = {}, onForward: () -> Unit = {}, onDelete: () -> Unit = {}) {
    val out = m.isOutgoing
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = if (out) Alignment.CenterEnd else Alignment.CenterStart) {
      // منو به خود حباب لنگر می‌شود تا برای پیام‌های هر دو طرف زیر همان پیام باز شود
      Box {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (m.body.isNotBlank()) {
                DropdownMenuItem(text = { Text("کپی متن") }, onClick = { menu = false; onCopy() })
                DropdownMenuItem(text = { Text("فوروارد") }, onClick = { menu = false; onForward() })
            }
            DropdownMenuItem(text = { Text("حذف", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; onDelete() })
        }
        Card(
            modifier = Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(18.dp))
                .combinedClickable(onClick = {}, onLongClick = { menu = true }),
            shape = RoundedCornerShape(
                topStart = 18.dp, topEnd = 18.dp,
                bottomStart = if (out) 18.dp else 4.dp, bottomEnd = if (out) 4.dp else 18.dp,
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (out) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 5.dp)) {
                m.images.forEach { img ->
                    MmsImage(img)
                    Spacer(Modifier.height(4.dp))
                }
                if (m.body.isNotBlank() || m.images.isEmpty()) {
                    Text(m.body.ifBlank { if (m.isMms) "پیام چندرسانه‌ای" else "" }, color = MaterialTheme.colorScheme.onSurface)
                }
                Row(
                    Modifier.align(Alignment.End).padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val z = java.time.Instant.ofEpochMilli(m.date).atZone(java.time.ZoneId.systemDefault())
                    Text(
                        "%02d:%02d".format(z.hour, z.minute),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (out) {
                        Spacer(Modifier.width(3.dp))
                        SendTicks(m.sendState)
                    }
                }
            }
        }
      }
    }
}

@Composable
private fun SendTicks(state: SendState) {
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val blue = Color(0xFF2AABEE)
    when (state) {
        SendState.SENDING -> Text("🕓", fontSize = 10.sp, color = grey)
        SendState.SENT -> Text("✓", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = grey)
        SendState.DELIVERED -> Text("✓✓", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = blue, letterSpacing = (-3).sp)
        SendState.FAILED -> Text("!", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
    }
}
