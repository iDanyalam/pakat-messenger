package com.pakat.messenger.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.pakat.messenger.engine.Bulk
import com.pakat.messenger.sms.BulkOps

/**
 * نوار پیشرفت غیرمسدودکننده‌ی کار گروهی، مثلاً «در حال بازیابی ۱۲۰ از ۸۰۰…» با دکمه‌ی توقف.
 * رابط کاربری در این مدت کاملاً قابل استفاده می‌ماند.
 */
@Composable
fun BulkProgressBanner(vm: MainViewModel, modifier: Modifier = Modifier) {
    val p by vm.bulkProgress.collectAsState()
    val progress = p ?: return
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = CardShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (progress.total <= 0) "در حال آماده‌سازی ${progress.kind.verb}…" else progress.text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { vm.cancelBulk() }) { Text("توقف") }
            }
            if (progress.total <= 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { progress.fraction }, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** نتیجه‌ی کار گروهی (حتی اگر کاربر صفحه را ترک کرده باشد) به‌صورت پیام کوتاه نمایش داده می‌شود. */
@Composable
fun BulkOutcomeToasts() {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) {
        BulkOps.outcomes.collect { o -> toast(ctx, outcomeText(o)) }
    }
}

fun outcomeText(o: BulkOps.Outcome): String {
    val noun = if (o.kind == BulkOps.Kind.DELETE_CONVERSATIONS) "گفتگو" else "پیام"
    val done = Bulk.faDigits(o.done)
    return when {
        o.note != null && o.total == 0 -> o.note
        o.note != null -> "${o.note} ($done $noun ${o.kind.doneVerb})"
        o.cancelled -> "متوقف شد؛ $done از ${Bulk.faDigits(o.total)} $noun ${o.kind.doneVerb}"
        o.failed > 0 -> "$done $noun ${o.kind.doneVerb}؛ ${Bulk.faDigits(o.failed)} مورد ممکن نشد"
        else -> "$done $noun ${o.kind.doneVerb}"
    }
}
