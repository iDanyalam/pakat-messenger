@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pakat.messenger.engine.TextNorm

/** توضیح ساده‌ی هر شرط: «این شرط چه زمانی برقرار است». */
val CONDITION_HELP: Map<String, String> = mapOf(
    "text.contains" to "وقتی متن پیام یکی از عبارت‌هایی را که می‌نویسی داشته باشد.",
    "text.equals" to "وقتی کل متن پیام دقیقاً همان عبارت باشد.",
    "text.startsWith" to "وقتی پیام با عبارت مشخصی شروع شود؛ مثلاً «کد تایید».",
    "text.endsWith" to "وقتی پیام با عبارت مشخصی تمام شود؛ مثلاً «لغو۱۱».",
    "text.wildcard" to "الگوی ساده با * و ؟؛ مثلاً «*تخفیف*».",
    "text.length" to "بر اساس تعداد حروف پیام؛ مثلاً پیام‌های خیلی کوتاه یا خیلی بلند.",
    "text.script" to "بر اساس نوع حروف: فارسی، انگلیسی یا ترکیبی.",
    "text.special" to "وقتی پیام ایموجی یا نویسه‌ی خاص داشته باشد (رایج در تبلیغات).",
    "text.wordCount" to "بر اساس تعداد کلمات پیام.",
    "text.regex" to "برای حرفه‌ای‌ها: تطبیق با عبارت منظم (Regex).",
    "text.near" to "وقتی دو عبارت با فاصله‌ی کم از هم در پیام بیایند.",
    "text.repeated" to "وقتی یک کلمه چند بار تکرار شده باشد.",
    "text.promo" to "وقتی پیام کلمات تبلیغاتی رایج (تخفیف، جایزه، لغو۱۱ و …) داشته باشد.",
    "num.exists" to "وقتی در پیام حداقل یک عدد باشد.",
    "num.digitsExact" to "وقتی عددی با تعداد رقم مشخص باشد؛ مثلاً کد تایید ۶ رقمی.",
    "num.digitsRange" to "وقتی عددی با تعداد رقم در یک بازه باشد؛ مثلاً ۴ تا ۸ رقم.",
    "num.count" to "بر اساس تعداد عددهای داخل پیام.",
    "num.compare" to "وقتی یکی از عددها بزرگ‌تر/کوچک‌تر از مقدار مشخص باشد؛ مثلاً مبلغ تراکنش.",
    "num.position" to "وقتی عدد در ابتدا یا انتهای پیام آمده باشد.",
    "num.pattern" to "وقتی عدد با رقم‌های مشخصی شروع یا تمام شود.",
    "url.any" to "وقتی پیام هر نوع لینکی داشته باشد.",
    "url.scheme" to "بر اساس نوع لینک: امن (HTTPS) یا ناامن (HTTP).",
    "url.shortened" to "وقتی لینک کوتاه‌شده باشد (مثل bit.ly)؛ اغلب در پیام‌های مشکوک.",
    "url.domain" to "وقتی لینک از دامنه‌ی مشخصی باشد؛ مثلاً shaparak.ir.",
    "url.count" to "بر اساس تعداد لینک‌های پیام.",
    "url.position" to "وقتی لینک در ابتدا یا انتهای پیام باشد.",
    "url.pattern" to "برای حرفه‌ای‌ها: تطبیق لینک با Regex.",
    "date.jalali" to "وقتی پیام در بازه‌ی تاریخ شمسی مشخص برسد.",
    "date.gregorian" to "وقتی پیام در بازه‌ی تاریخ میلادی مشخص برسد.",
    "date.time" to "وقتی پیام در ساعت مشخصی برسد؛ مثلاً شب‌ها ۲۳ تا ۷.",
    "date.dateTime" to "ترکیب تاریخ و ساعت در یک شرط.",
    "date.format" to "وقتی متن پیام یک تاریخ/ساعت با قالب مشخص داشته باشد.",
    "date.bankPattern" to "وقتی پیام شبیه پیامک تراکنش بانکی باشد (مبلغ، مانده، تاریخ).",
    "sender.equals" to "وقتی فرستنده دقیقاً همین شماره یا نام باشد.",
    "sender.startsWith" to "وقتی شماره‌ی فرستنده با پیش‌شماره‌ی مشخص شروع شود؛ مثلاً 1000.",
    "sender.contains" to "وقتی شماره یا نام فرستنده عبارت مشخصی را داشته باشد.",
    "sender.inWhitelist" to "وقتی فرستنده در «فهرست سفید» (مطمئن‌ها) باشد.",
    "sender.inBlacklist" to "وقتی فرستنده در «فهرست سیاه» (مسدودها) باشد.",
    "sender.unknown" to "وقتی فرستنده در مخاطبین گوشی ذخیره نشده باشد.",
    "sender.service" to "وقتی فرستنده سرشماره‌ی خدماتی/تبلیغاتی باشد (مثل 3000… یا 5000…).",
    "sender.alpha" to "وقتی فرستنده به‌جای شماره، نام حرفی داشته باشد؛ مثل «Bank».",
    "sender.group" to "وقتی فرستنده عضو یکی از گروه‌های گفتگو باشد.",
)

/** توضیح ساده‌ی هر اقدام: «با این اقدام چه اتفاقی برای پیام می‌افتد». */
val ACTION_HELP: Map<String, String> = mapOf(
    "allow" to "پیام عادی وارد صندوق ورودی می‌شود و اعلان می‌دهد.",
    "spam" to "پیام به پوشه‌ی هرزنامه می‌رود و در صندوق ورودی دیده نمی‌شود.",
    "quarantine" to "پیام کنار گذاشته می‌شود؛ هر وقت خواستی از «قرنطینه» برش می‌گردانی.",
    "delete" to "پیام حذف می‌شود؛ تا ۳۰ روز در سطل می‌ماند، مگر «حذف دائمی» را روشن کنی.",
    "silent" to "پیام می‌رسد ولی هیچ اعلانی نمایش داده نمی‌شود.",
    "mute" to "اعلان نمایش داده می‌شود ولی صدا و لرزش ندارد.",
    "notify" to "یک اعلان با عنوان و متن دلخواه خودت نشان می‌دهد.",
    "category" to "یک برچسب (مثل «بانکی») به پیام می‌زند که در گزارش‌ها دیده می‌شود.",
    "markRead" to "پیام خوانده‌شده علامت می‌خورد و در شمارنده‌ی خوانده‌نشده‌ها نمی‌آید.",
    "log" to "اجرای فیلتر با توضیح تو در گزارش ثبت می‌شود (برای عیب‌یابی).",
)

/** دسته‌بندی اقدام‌ها برای انتخاب راحت‌تر. */
val ACTION_GROUPS: List<Pair<String, List<String>>> = listOf(
    "سرنوشت پیام" to listOf("allow", "quarantine", "spam", "delete"),
    "اعلان" to listOf("silent", "mute", "notify"),
    "سازمان‌دهی" to listOf("category", "markRead", "log"),
)

/** رنگ معنایی اقدام (سبز = مجاز، نارنجی = کنار گذاشتن، قرمز = حذف/هرزنامه). */
@Composable
fun actionTint(type: String): Color = when (type) {
    "allow" -> Color(0xFF2E9E5B)
    "quarantine" -> Color(0xFFE08A00)
    "spam", "delete" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.primary
}

data class PickerItem(val id: String, val title: String, val help: String, val group: String, val icon: ImageVector, val tint: Color? = null)

/**
 * انتخابگر شرط/اقدام به‌صورت Bottom Sheet: جستجو، تب دسته‌ها و کارت هر گزینه با توضیح کوتاه.
 */
@Composable
fun RulePickerSheet(title: String, items: List<PickerItem>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<String?>(null) }
    val groups = remember(items) { items.map { it.group }.distinct() }
    val q = TextNorm.normalize(query).trim()
    val shown = items.filter { (group == null || it.group == group) && (q.isEmpty() || TextNorm.normalize(it.title + " " + it.help).contains(q)) }

    // ظاهر شیشه‌ای: برگه‌ی پایین نیمه‌شفاف با تاری پشت پنجره (اگر سیستم پشتیبانی کند)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = glassSurface(MaterialTheme.colorScheme.surface, if (LocalGlassBlur.current) 0.84f else 0.95f),
    ) {
        GlassDialogWindow()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).navigationBarsPadding()) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(10.dp))
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("جستجو…") }, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                shape = RoundedCornerShape(16.dp),
            )
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterChip(selected = group == null, onClick = { group = null }, label = { Text("همه") })
                groups.forEach { g -> FilterChip(selected = group == g, onClick = { group = g }, label = { Text(g) }) }
            }
            LazyColumn(Modifier.heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { it.id }) { p ->
                    Surface(
                        Modifier.fillMaxWidth().clickable { onPick(p.id) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            val tint = p.tint ?: MaterialTheme.colorScheme.primary
                            Box(
                                Modifier.size(40.dp).background(tint.copy(alpha = 0.15f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) { Icon(p.icon, null, tint = tint) }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                if (p.help.isNotBlank()) {
                                    Text(p.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.size(16.dp)) }
            }
        }
    }
}

/** یک خط راهنما (آیکن i + توضیح) داخل کارت شرط/اقدام. */
@Composable
fun HelpLine(text: String?) {
    if (text.isNullOrBlank()) return
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), RoundedCornerShape(12.dp)).padding(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Default.Info, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}
