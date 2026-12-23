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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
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
    centerTitle: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            val titleC: @Composable () -> Unit = {
                Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            val navC: @Composable () -> Unit = {
                if (onBack != null) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت") }
                } else if (onMenu != null) {
                    IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, contentDescription = "منوی کناری") }
                }
            }
            val colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
                navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                actionIconContentColor = MaterialTheme.colorScheme.onBackground,
            )
            if (centerTitle) {
                androidx.compose.material3.CenterAlignedTopAppBar(title = titleC, navigationIcon = navC, actions = actions, colors = colors)
            } else {
                TopAppBar(title = titleC, navigationIcon = navC, actions = actions, colors = colors)
            }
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

val APP_PERMISSIONS = arrayOf(
    Manifest.permission.READ_SMS,
    Manifest.permission.SEND_SMS,
    Manifest.permission.RECEIVE_SMS,
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.POST_NOTIFICATIONS,
    // برای فهرست سیم‌کارت‌ها و انتخاب سیم هنگام ارسال
    Manifest.permission.READ_PHONE_STATE,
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
            OutlinedButton(onClick = { permLauncher.launch(APP_PERMISSIONS) }) { Text("مجوزها") }
        }
    }
}

@Composable
fun Gap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun HGap(w: Int = 8) = Spacer(Modifier.width(w.dp))

/** کش عکس مخاطبین (عکس‌های کوچک؛ حداکثر ~۴ مگابایت). */
private object ContactPhotoCache {
    val cache = object : android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: androidx.compose.ui.graphics.ImageBitmap) = value.width * value.height * 4
    }
}

/** آواتار مخاطب: عکس پروفایل اگر دارد، وگرنه آیکن پیش‌فرض. */
@Composable
fun ContactAvatar(photoUri: String?, size: androidx.compose.ui.unit.Dp, fallback: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val bmp by androidx.compose.runtime.produceState(
        initialValue = photoUri?.let { ContactPhotoCache.cache.get(it) },
        photoUri,
    ) {
        if (photoUri != null && value == null) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    ctx.contentResolver.openInputStream(android.net.Uri.parse(photoUri))?.use { input ->
                        android.graphics.BitmapFactory.decodeStream(input)?.let { b ->
                            val img = b.asImageBitmap()
                            ContactPhotoCache.cache.put(photoUri, img)
                            img
                        }
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val b = bmp
    if (b != null) {
        androidx.compose.foundation.Image(
            bitmap = b,
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.size(size).clip(androidx.compose.foundation.shape.CircleShape),
        )
    } else {
        fallback()
    }
}
