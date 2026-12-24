package com.pakat.messenger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pakat.messenger.engine.Jalali
import com.pakat.messenger.engine.ParamKind
import com.pakat.messenger.engine.ParamSpec
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** شکل قرصی (کپسولی) برای چیپ‌ها، دکمه‌ها و نوار پایین. */
val PillShape = RoundedCornerShape(percent = 50)

/** گوشه‌های گرد بزرگ کارت‌ها (مثل اسکرین‌شات). */
val CardShape = RoundedCornerShape(24.dp)

// ---------- آیکن‌های سفارشی (Material Icons Core آیکن فیلتر/گفتگو/منفی/بانک ندارد) ----------

/** آیکن قیف فیلتر (filter_list). */
val FilterListIcon: ImageVector by lazy {
    ImageVector.Builder(name = "FilterList", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(10f, 18f); horizontalLineToRelative(4f); verticalLineToRelative(-2f); horizontalLineToRelative(-4f); verticalLineToRelative(2f); close()
            moveTo(3f, 6f); verticalLineToRelative(2f); horizontalLineToRelative(18f); verticalLineTo(6f); horizontalLineTo(3f); close()
            moveTo(6f, 13f); horizontalLineToRelative(12f); verticalLineToRelative(-2f); horizontalLineTo(6f); verticalLineToRelative(2f); close()
        }
    }.build()
}

/** آیکن حباب گفتگو (chat). */
val ChatIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Chat", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(20f, 2f)
            horizontalLineTo(4f)
            curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
            verticalLineToRelative(18f)
            lineToRelative(4f, -4f)
            horizontalLineToRelative(14f)
            curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
            verticalLineTo(4f)
            curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
            close()
        }
    }.build()
}

/** آیکن منفی/حذف قرمز (remove). */
val MinusIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Remove", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(19f, 13f); horizontalLineTo(5f); verticalLineToRelative(-2f); horizontalLineToRelative(14f); verticalLineToRelative(2f); close()
        }
    }.build()
}

/** آیکن عدد (#) برای شرایط عددی. */
val HashIcon: ImageVector by lazy {
    ImageVector.Builder(name = "Hash", defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(9f, 3f); horizontalLineToRelative(2f); verticalLineToRelative(18f); horizontalLineToRelative(-2f); close()
            moveTo(13f, 3f); horizontalLineToRelative(2f); verticalLineToRelative(18f); horizontalLineToRelative(-2f); close()
            moveTo(4f, 8f); horizontalLineToRelative(16f); verticalLineToRelative(2f); horizontalLineToRelative(-16f); close()
            moveTo(4f, 14f); horizontalLineToRelative(16f); verticalLineToRelative(2f); horizontalLineToRelative(-16f); close()
        }
    }.build()
}

// ---------- اجزای مشترک رابط کاربری ----------

/** کارت تیره‌ی گرد با رنگ surfaceVariant (مثل کارت‌های صفحه‌ی Create routine). */
@Composable
fun RoutineCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), shape = CardShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(content = content)
    }
}

/** ردیف اصلی یک کارت (آیکن + عنوان + زیرعنوان + بخش پایانی قابل سفارشی‌سازی). */
@Composable
fun RoutineHeaderRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val base = Modifier.fillMaxWidth()
    val rowModifier = if (onClick != null) base.clickable(onClick = onClick) else base
    Row(rowModifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** دکمه‌ی منفی قرمز انتهای ردیف. */
@Composable
fun RoutineMinusButton(onClick: () -> Unit, description: String) {
    IconButton(onClick = onClick) {
        Icon(MinusIcon, contentDescription = description, tint = MaterialTheme.colorScheme.error)
    }
}

/** ردیف «افزودن ...» با علامت + سبز (Add condition / Add action در اسکرین‌شات). */
@Composable
fun RoutineAddRow(label: String, onClick: () -> Unit) {
    Surface(modifier = Modifier.fillMaxWidth(), shape = CardShape, color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** چیپ گروه پیام‌ها (مثل All / Contacts / Bank در اسکرین‌شات). نگه‌داشتن انگشت: [onLongClick] (مثلاً ویرایش پوشه). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun GroupChip(label: String, selected: Boolean, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    // هر پوشه یک چیپ گرد کاملاً جدا (نه نوار به‌هم‌چسبیده): پس‌زمینه‌ی ملایم برای همه، پررنگ‌تر برای انتخاب‌شده
    val scheme = MaterialTheme.colorScheme
    val glass = glassActive()
    val bg = when {
        selected && glass -> scheme.onSurface.copy(alpha = 0.16f)
        selected -> scheme.surfaceContainerHighest
        glass -> scheme.onSurface.copy(alpha = 0.06f)
        else -> scheme.surfaceVariant
    }
    val border = if (selected) scheme.onSurface.copy(alpha = 0.22f) else scheme.outlineVariant.copy(alpha = if (glass) 0.6f else 1f)
    // در ظاهر شیشه‌ای ردیف پوشه‌ها هیچ پس‌زمینه‌ای ندارد و روی فهرست شناور است؛ پس هر چیپ خودش
    // یک قرص شیشه‌ای (تاری فهرست زیرش) است تا متنش خوانا بماند. انتخاب‌شده کمی پررنگ‌تر است.
    val surface = if (glass) {
        Modifier.glassChrome(PillShape, edge = false)
            .background(if (selected) scheme.onSurface.copy(alpha = 0.14f) else Color.Transparent, PillShape)
    } else {
        Modifier.clip(PillShape).background(bg, PillShape)
    }
    Box(
        surface
            .border(1.dp, border, PillShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** خلاصه‌ی خوانای پارامترهای یک شرط/اقدام برای زیرعنوان کارت. */
fun summarizeParams(specs: List<ParamSpec>, params: Map<String, Any?>): String {
    val parts = ArrayList<String>()
    for (s in specs) {
        val raw = params[s.key] ?: continue
        val text: String? = when (s.kind) {
            ParamKind.BOOL -> if (raw == true) "بله" else null
            ParamKind.ENUM -> s.options.firstOrNull { it.first == raw.toString() }?.second ?: raw.toString()
            ParamKind.TEXT_LIST -> (raw as? String ?: "").split('\n', ',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(" | ")
            ParamKind.INT, ParamKind.TEXT -> raw.toString().trim()
        }
        if (!text.isNullOrBlank()) parts += "${s.label}: $text"
    }
    return parts.joinToString(" • ").ifEmpty { "بدون پارامتر" }
}

/** زمان پیام: امروز ساعت، دیروز، و در غیر این صورت تاریخ شمسی. */
fun formatSmsTime(epochMillis: Long): String {
    val z = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault())
    val today = LocalDate.now(z.zone)
    return when (z.toLocalDate()) {
        today -> "%02d:%02d".format(z.hour, z.minute)
        today.minusDays(1) -> "دیروز"
        else -> Jalali.format(epochMillis, withTime = false)
    }
}
