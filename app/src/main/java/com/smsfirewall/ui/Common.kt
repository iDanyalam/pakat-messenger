@file:OptIn(ExperimentalMaterial3Api::class)

package com.smsfirewall.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.smsfirewall.data.RefreshBus
import com.smsfirewall.sms.DefaultSms

fun toast(ctx: Context, text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()

/** نسخه‌ی نصب‌شده‌ی برنامه (از PackageManager). */
fun appVersionName(ctx: Context): String = try {
    @Suppress("DEPRECATION")
    val info = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    info.versionName ?: "1.0.0"
} catch (e: Exception) {
    "1.0.0"
}

@Composable
fun Screen(
    title: String,
    onBack: (() -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(title, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
                    } else if (onMenu != null) {
                        IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, contentDescription = "منوی کناری") }
                    }
                },
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    actionIconContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        floatingActionButton = fab,
        content = content,
    )
}

@Composable
fun OptionDropdown(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var expanded by remember { mutableStateOf(false) }
    val shown = options.firstOrNull { it.first == selected }?.second ?: selected.ifBlank { "انتخاب کنید" }
    Box(modifier) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label: $shown", maxLines = 1)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (key, text) ->
                DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(key); expanded = false })
            }
        }
    }
}

@Composable
fun SectionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) { Column(Modifier.padding(14.dp)) { content() } }
}

// مجوزهای اصلی؛ READ_CONTACTS عمداً جداست و فقط در صفحه‌ی مخاطبین درخواست می‌شود.
val APP_PERMISSIONS = arrayOf(
    Manifest.permission.READ_SMS,
    Manifest.permission.SEND_SMS,
    Manifest.permission.RECEIVE_SMS,
    Manifest.permission.POST_NOTIFICATIONS,
)

/** کارت وضعیت «برنامه‌ی پیش‌فرض پیامک» + دکمه‌ی درخواست نقش و مجوزها. */
@Composable
fun DefaultSmsCard() {
    val ctx = LocalContext.current
    val busTick by RefreshBus.tick.collectAsState()
    var isDefault by remember { mutableStateOf(DefaultSms.isDefault(ctx)) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(busTick, tick) { isDefault = DefaultSms.isDefault(ctx) }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = DefaultSms.isDefault(ctx)
        tick++
        RefreshBus.ping()
        if (!isDefault && it.resultCode != Activity.RESULT_OK) toast(ctx, "نقش برنامه‌ی پیش‌فرض پیامک داده نشد")
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    SectionCard {
        Text(
            if (isDefault) "✔ این برنامه، برنامه‌ی پیش‌فرض پیامک است و فیلترها روی پیامک‌های واقعی اجرا می‌شوند."
            else "این برنامه هنوز پیش‌فرض پیامک نیست؛ تا آن موقع فیلترها روی پیامک‌های واقعی اعمال نمی‌شوند (فقط آزمایش در شبیه‌ساز ممکن است).",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!isDefault) {
                Button(onClick = {
                    // ۱) پنجره‌ی سیستمی درخواست نقش پیش‌فرض پیامک
                    val roleIntent = DefaultSms.requestIntent(ctx)
                    var launched = false
                    if (roleIntent != null) {
                        try {
                            roleLauncher.launch(roleIntent)
                            launched = true
                        } catch (e: ActivityNotFoundException) {
                            launched = false
                        }
                    }
                    // ۲) اگر ممکن نبود، صفحه‌ی «برنامه‌های پیش‌فرض» تنظیمات سیستم
                    if (!launched) {
                        val settingsIntent = DefaultSms.settingsFallbackIntent()
                        var opened = false
                        if (settingsIntent != null) {
                            try {
                                ctx.startActivity(settingsIntent)
                                opened = true
                            } catch (e: ActivityNotFoundException) {
                                opened = false
                            }
                        }
                        toast(
                            ctx,
                            if (opened) "برنامه‌ی پیش‌فرض پیامک را از تنظیمات انتخاب کنید"
                            else "باز کردن تنظیمات پیش‌فرض پیامک در این دستگاه ممکن نیست",
                        )
                    }
                }) { Text("انتخاب به‌عنوان پیش‌فرض") }
            }
            if (isDefault) {
                OutlinedButton(onClick = { permLauncher.launch(APP_PERMISSIONS) }) { Text("مجوزها") }
            }
        }
    }
}

@Composable
fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))
