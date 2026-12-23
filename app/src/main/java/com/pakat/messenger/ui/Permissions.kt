package com.pakat.messenger.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun permissionLabel(p: String): String = when (p) {
    Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS -> "پیامک"
    Manifest.permission.READ_CONTACTS -> "مخاطبین"
    Manifest.permission.POST_NOTIFICATIONS -> "اعلان‌ها"
    Manifest.permission.READ_PHONE_STATE -> "تلفن (فقط برای شناختن سیم‌کارت‌ها)"
    else -> p.substringAfterLast('.')
}

/** باز کردن صفحه‌ی اطلاعات برنامه در تنظیمات گوشی (برای فعال‌کردن دستی مجوز). */
fun openAppSettings(ctx: Context) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (e: Exception) {
        toast(ctx, "باز کردن تنظیمات ممکن نشد")
    }
}

/**
 * درخواست مجوز با پشتیبانی از حالت «رد دائمی»:
 * وقتی کاربر مجوز را دستی گرفته یا دو بار رد کرده، اندروید دیگر پنجره‌ی درخواست را نشان نمی‌دهد.
 * در این حالت پنجره‌ای راهنما باز می‌شود که کاربر را مستقیم به تنظیمات مجوزهای برنامه می‌برد.
 */
@Composable
fun rememberPermissionRequest(onResult: () -> Unit = {}): (Array<String>) -> Unit {
    val ctx = LocalContext.current
    var blocked by remember { mutableStateOf<List<String>>(emptyList()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val activity = ctx.findActivity()
        val permanent = res.filterValues { !it }.keys.filter { activity != null && !activity.shouldShowRequestPermissionRationale(it) }
        if (permanent.isNotEmpty()) blocked = permanent
        onResult()
    }
    if (blocked.isNotEmpty()) {
        val names = blocked.map(::permissionLabel).distinct().joinToString("، ")
        AlertDialog(
            onDismissRequest = { blocked = emptyList() },
            title = { Text("فعال‌کردن مجوز از تنظیمات") },
            text = {
                Text(
                    "مجوز $names قبلاً رد یا دستی گرفته شده و اندروید اجازه نمی‌دهد برنامه دوباره آن را درخواست کند.\n\n" +
                        "در صفحه‌ی بعد «مجوزها» را باز کن و آن را روی «اجازه» بگذار. اگر گزینه‌ی پیامک غیرفعال بود، " +
                        "از منوی سه‌نقطه‌ی همان صفحه «Allow restricted settings» را بزن.",
                )
            },
            confirmButton = { TextButton(onClick = { blocked = emptyList(); openAppSettings(ctx) }) { Text("رفتن به تنظیمات") } },
            dismissButton = { TextButton(onClick = { blocked = emptyList() }) { Text("بعداً") } },
        )
    }
    val request: (Array<String>) -> Unit = { perms: Array<String> ->
        val missing = perms.filter { ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) onResult() else launcher.launch(missing.toTypedArray())
    }
    return request
}
