package com.pakat.messenger.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pakat.messenger.data.LIST_BLACK
import com.pakat.messenger.data.LIST_WHITE
import com.pakat.messenger.engine.TextNorm
import com.pakat.messenger.sms.SmsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * پروفایل فرستنده: تماس، افزودن/مشاهده‌ی مخاطب، کپی شماره، مسدودسازی، فرستنده‌ی مطمئن،
 * و آمار پیام‌های قرنطینه/اسپم این فرستنده.
 */
@Composable
fun ProfileScreen(key: String, vm: MainViewModel, onBack: () -> Unit, onOpenThread: () -> Unit) {
    val ctx = LocalContext.current
    val contacts by vm.contacts.collectAsState()
    val entries by vm.listEntries.collectAsState()
    val quarantine by vm.quarantine.collectAsState()
    val spam by vm.spam.collectAsState()
    val version by vm.smsVersion.collectAsState()

    val address by produceState(initialValue = key, key, version) {
        value = withContext(Dispatchers.IO) { SmsStore.threadPage(ctx, key, 0, 1).items.firstOrNull()?.address } ?: key
    }
    val contact = contacts.firstOrNull { it.key == key }
    val name = contact?.name
    val isContact = contact != null
    val dialable = address.count { it.isDigit() } >= 5 && address.none { it.isLetter() }

    val blockedEntries = entries.filter { it.listName == LIST_BLACK && TextNorm.senderMatches(it.value, key) }
    val trustedEntries = entries.filter { it.listName == LIST_WHITE && TextNorm.senderMatches(it.value, key) }
    val isBlocked = blockedEntries.isNotEmpty()
    val isTrusted = trustedEntries.isNotEmpty()
    val qCount = quarantine.count { TextNorm.normalizeSender(it.sender) == key }
    val sCount = spam.count { TextNorm.normalizeSender(it.sender) == key }

    var confirmBlock by remember { mutableStateOf(false) }

    Screen("پروفایل", onBack = onBack) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ContactAvatar(contact?.photo, 88.dp) {
                Box(
                    Modifier.size(88.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    val initial = name?.trim()?.firstOrNull()?.toString()
                    if (initial != null) {
                        Text(initial, fontSize = 36.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    } else {
                        Icon(Icons.Default.Person, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(name ?: address, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            if (name != null) Text(address, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isBlocked) {
                Spacer(Modifier.height(6.dp))
                Text("مسدود شده", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
            } else if (isTrusted) {
                Spacer(Modifier.height(6.dp))
                Text("فرستنده‌ی مطمئن", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            }

            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                if (dialable) QuickAction(Icons.Default.Call, "تماس") {
                    ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(address))))
                }
                QuickAction(Icons.Default.Edit, "پیام") { onOpenThread() }
                QuickAction(Icons.Default.Share, "کپی شماره") {
                    ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("number", address))
                    toast(ctx, "شماره کپی شد")
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionCard {
                if (dialable) {
                    if (isContact) {
                        ActionRow(Icons.Default.Person, "مشاهده‌ی مخاطب") { openContact(ctx, address) }
                    } else {
                        ActionRow(Icons.Default.Add, "افزودن به مخاطبین") {
                            val i = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                                type = ContactsContract.RawContacts.CONTENT_TYPE
                                putExtra(ContactsContract.Intents.Insert.PHONE, address)
                            }
                            safeStart(ctx, i)
                        }
                    }
                    HorizontalDivider()
                }
                ToggleRow(Icons.Default.CheckCircle, "فرستنده‌ی مطمئن", "پیام‌هایش از فیلتر تبلیغات معاف است", isTrusted) { on ->
                    if (on) vm.addToList(LIST_WHITE, address) else trustedEntries.forEach { vm.removeFromList(LIST_WHITE, it.value) }
                }
                HorizontalDivider()
                ToggleRow(Icons.Default.Lock, "مسدودسازی", "پیام‌های بعدی بی‌صدا به قرنطینه می‌رود", isBlocked, danger = true) { on ->
                    if (on) confirmBlock = true else blockedEntries.forEach { vm.removeFromList(LIST_BLACK, it.value) }
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard {
                Text("آمار این فرستنده", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("در قرنطینه: $qCount پیام")
                Text("در اسپم: $sCount پیام")
            }
        }
    }

    if (confirmBlock) {
        AlertDialog(
            onDismissRequest = { confirmBlock = false },
            title = { Text("مسدودسازی ${name ?: address}") },
            text = { Text("پیام‌های بعدی این فرستنده بدون اعلان به قرنطینه می‌رود. هر وقت خواستی از همین صفحه آزادش کن.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.addToList(LIST_BLACK, address)
                    trustedEntries.forEach { vm.removeFromList(LIST_WHITE, it.value) }
                    confirmBlock = false
                    toast(ctx, "مسدود شد")
                }) { Text("مسدود کن", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmBlock = false }) { Text("انصراف") } },
        )
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(52.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, label: String, hint: String, checked: Boolean, danger: Boolean = false, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private fun safeStart(ctx: Context, intent: Intent) {
    try {
        ctx.startActivity(intent)
    } catch (e: Exception) {
        toast(ctx, "برنامه‌ای برای این کار پیدا نشد")
    }
}

/** باز کردن مخاطب در برنامه‌ی مخاطبین گوشی. */
private fun openContact(ctx: Context, number: String) {
    try {
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        ctx.contentResolver.query(
            uri, arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null,
        )?.use { c ->
            if (c.moveToFirst()) {
                val lookup = ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1))
                safeStart(ctx, Intent(Intent.ACTION_VIEW, lookup))
                return
            }
        }
    } catch (e: Exception) {
    }
    toast(ctx, "مخاطب پیدا نشد")
}
