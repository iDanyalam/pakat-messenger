@file:OptIn(dev.chrisbanes.haze.ExperimentalHazeApi::class)

package com.pakat.messenger.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild

/*
 * ظاهر شیشه‌ای (glassmorphism)
 *
 * • تاری واقعی پس‌زمینه فقط روی «قاب» برنامه: نوار بالا، نوار پوشه‌ها، نوار نوشتن پیام، منوی کناری
 *   و پنجره‌های گفتگو (دیالوگ). حباب پیام‌ها و ردیف‌های فهرست هرگز تار نمی‌شوند.
 * • قاب داخل صفحه با کتابخانه‌ی Haze (dev.chrisbanes.haze) و RenderEffect اندروید ۱۲+ تار می‌شود؛
 *   ورودی تاری با نصف وضوح (۲۵٪ پیکسل‌ها) رسم می‌شود تا هزینه کم بماند.
 * • دیالوگ‌ها پنجره‌ی جدا هستند؛ برای آن‌ها از «تاری پشت پنجره»ی خود سیستم (blurBehind) استفاده می‌شود.
 * • منوی کناری: محتوای پشت منو فقط تا وقتی منو باز است با RenderEffect تار می‌شود.
 * • اگر تاری ممکن نباشد (اندروید ۱۲.۰ / API 31 که Haze در آن تاری را خاموش می‌کند، یا حالت صرفه‌جویی باتری)
 *   به‌جای تاری یک رنگ نیمه‌شفاف و پررنگ‌تر استفاده می‌شود تا متن خوانا بماند.
 * • با خاموش بودن «ظاهر شیشه‌ای» هیچ‌کدام از این‌ها اعمال نمی‌شود و ظاهر دقیقاً مثل قبل است.
 */

/** ظاهر شیشه‌ای روشن است؟ */
val LocalGlassOn = staticCompositionLocalOf { false }

/** تاری واقعی الان ممکن است؟ (اندروید ۱۲L+ و خارج از حالت صرفه‌جویی باتری) */
val LocalGlassBlur = staticCompositionLocalOf { false }

/** وضعیت Haze صفحه‌ی فعلی (فقط وقتی صفحه محتوای خودش را زیر قاب‌ها می‌برد). */
val LocalHaze = compositionLocalOf<HazeState?> { null }

@Composable
fun glassActive(): Boolean = LocalGlassOn.current

// شعاع تاری قاب‌ها: ۲۲dp؛ با رنگ کم‌رنگ (tint با آلفای پایین) تا تاری محتوای زیر واقعاً دیده شود
private const val BLUR_DP = 22
private val DIALOG_BLUR = 28.dp

/** وضعیت حالت صرفه‌جویی باتری، با به‌روزرسانی زنده. */
@Composable
private fun rememberPowerSaveMode(): Boolean {
    val ctx = LocalContext.current.applicationContext
    val pm = remember(ctx) { ctx.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(pm?.isPowerSaveMode == true) }
    DisposableEffect(ctx) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                saving = pm?.isPowerSaveMode == true
            }
        }
        val ok = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                ctx, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.isSuccess
        onDispose { if (ok) runCatching { ctx.unregisterReceiver(receiver) } }
    }
    return saving
}

/** در ریشه‌ی تم: تعیین روشن بودن ظاهر شیشه‌ای و امکان تاری. */
@Composable
fun ProvideGlass(content: @Composable () -> Unit) {
    val on = UiSettings.glass
    val powerSave = if (on) rememberPowerSaveMode() else false
    val blur = on && Build.VERSION.SDK_INT >= 32 && !powerSave
    CompositionLocalProvider(LocalGlassOn provides on, LocalGlassBlur provides blur, content = content)
}

private fun isDark(bg: Color) = bg.luminance() < 0.5f

/**
 * پس‌زمینه‌ی گرادیان ملایم (پشت محتوا) تا شیشه دیده شود. ثابت است و فقط یک بار در کش ساخته می‌شود.
 * شدت رنگ‌ها کم است تا کنتراست متن روی آن حفظ شود.
 */
@Composable
fun Modifier.glassBackdrop(): Modifier {
    if (!glassActive()) return this
    val scheme = MaterialTheme.colorScheme
    val dark = isDark(scheme.background)
    val base = scheme.background
    val a = scheme.primary.copy(alpha = if (dark) 0.16f else 0.12f)
    val b = scheme.secondary.copy(alpha = if (dark) 0.16f else 0.12f)
    val c = scheme.tertiary.copy(alpha = if (dark) 0.08f else 0.07f)
    return this.drawWithCache {
        val w = size.width
        val h = size.height
        val r = maxOf(w, h)
        val g1 = Brush.radialGradient(listOf(a, Color.Transparent), center = Offset(w * 0.95f, h * 0.05f), radius = r * 0.65f)
        val g2 = Brush.radialGradient(listOf(b, Color.Transparent), center = Offset(w * 0.0f, h * 0.75f), radius = r * 0.7f)
        val g3 = Brush.radialGradient(listOf(c, Color.Transparent), center = Offset(w * 0.6f, h * 0.45f), radius = r * 0.45f)
        onDrawBehind {
            drawRect(base)
            drawRect(g1)
            drawRect(g2)
            drawRect(g3)
        }
    }
}

/**
 * محتوایی که زیر قاب‌های شیشه‌ای می‌رود (منبع تاری). گرادیان پس‌زمینه هم داخل منبع است
 * تا شیشه رنگ پس‌زمینه را هم نشان دهد.
 */
@Composable
fun Modifier.glassSource(): Modifier {
    val h = LocalHaze.current
    if (!glassActive() || h == null) return this
    // ترتیب مهم است: haze بیرونی است و فقط چیزی را ضبط می‌کند که «بعد» از آن کشیده می‌شود.
    // قبلاً گرادیان پس‌زمینه بیرون از haze بود، پس داخل لایه‌ی تاری فقط ردیف‌های فهرست روی رنگ سیاه
    // پس‌زمینه‌ی Haze می‌آمد و نوار بالا مثل یک رنگ تخت دیده می‌شد. حالا گرادیان هم جزو منبع تاری است.
    return this.haze(h).glassBackdrop()
}

/**
 * قاب شیشه‌ای: تاری پس‌زمینه + رنگ نیمه‌شفاف + لبه‌ی روشن ۱dp.
 * بدون منبع تاری یا بدون امکان تاری، فقط رنگ نیمه‌شفاف (پررنگ‌تر) کشیده می‌شود.
 */
@Composable
fun Modifier.glassChrome(shape: Shape = RectangleShape, edge: Boolean = true, blurRadius: Dp = BLUR_DP.dp): Modifier {
    if (!glassActive()) return this
    val h = LocalHaze.current
    val blur = LocalGlassBlur.current
    val scheme = MaterialTheme.colorScheme
    val dark = isDark(scheme.background)
    // tint کم‌رنگ (قبلاً ~۶۰٪ بود و تاری زیر آن عملاً دیده نمی‌شد)
    val tint = scheme.surface.copy(alpha = if (dark) 0.34f else 0.46f)
    val fallback = scheme.surface.copy(alpha = if (dark) 0.88f else 0.90f)
    val edgeColor = if (dark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.70f)
    var m = this.clip(shape)
    m = if (h != null && blur) {
        m.hazeChild(
            h,
            HazeStyle(
                backgroundColor = scheme.background,
                tint = HazeTint(tint),
                blurRadius = blurRadius,
                noiseFactor = 0.08f,
                fallbackTint = HazeTint(fallback),
            ),
        ) {
            // پیش‌فرض Haze روی API 31 تاری را خاموش می‌کند؛ اینجا فقط وقتی می‌رسیم که API ≥ 32 باشد
            // (LocalGlassBlur)، پس صریحاً روشن می‌کنیم تا به پیش‌فرض کتابخانه وابسته نباشد.
            blurEnabled = true
            inputScale = HazeInputScale.Fixed(0.5f)
        }
    } else {
        m.background(if (h == null && blur) tint else fallback, shape)
    }
    if (edge) m = m.border(1.dp, edgeColor, shape)
    return m
}

/** سطح نیمه‌شفاف (بدون تاری) برای کارت‌ها و حباب‌ها در ظاهر شیشه‌ای. */
@Composable
fun glassSurface(color: Color, alpha: Float = 0.86f): Color = if (glassActive()) color.copy(alpha = alpha * color.alpha) else color

/** لبه‌ی روشن ظریف ۱dp برای کارت‌ها/حباب‌ها در ظاهر شیشه‌ای. */
@Composable
fun Modifier.glassEdge(shape: Shape): Modifier {
    if (!glassActive()) return this
    val dark = isDark(MaterialTheme.colorScheme.background)
    return this.border(1.dp, if (dark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.75f), shape)
}

/**
 * تاری پشت پنجره‌ی دیالوگ (blurBehind سیستم، اندروید ۱۲+). باید داخل محتوای دیالوگ صدا زده شود.
 * اگر سیستم تاری بین پنجره‌ها را غیرفعال کرده باشد (مثلاً صرفه‌جویی باتری)، همان تیرگی معمولی می‌ماند.
 */
@Composable
fun GlassDialogWindow() {
    if (!glassActive()) return
    val view = LocalView.current
    val blur = LocalGlassBlur.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { DIALOG_BLUR.roundToPx() }
    DisposableEffect(view, blur) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null && blur) {
            val wm = view.context.getSystemService(WindowManager::class.java)
            if (wm?.isCrossWindowBlurEnabled == true) {
                runCatching {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    window.attributes = window.attributes.apply { blurBehindRadius = px }
                    window.setDimAmount(0.22f)
                }
            }
        }
        onDispose { }
    }
}

/**
 * جایگزین AlertDialog متریال در همه‌ی برنامه: در ظاهر شیشه‌ای، پس‌زمینه‌ی دیالوگ نیمه‌شفاف و
 * پشت آن تار می‌شود؛ در حالت عادی دقیقاً همان AlertDialog متریال است.
 */
@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = DialogProperties(),
) {
    val glass = glassActive()
    val blur = LocalGlassBlur.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            GlassDialogWindow()
            confirmButton()
        },
        modifier = if (glass) modifier.glassEdge(shape) else modifier,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = if (glass) containerColor.copy(alpha = if (blur) 0.82f else 0.95f) else containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = if (glass) 0.dp else tonalElevation,
        properties = properties,
    )
}

/** خط روشن ظریف زیر نوار شیشه‌ای. */
@Composable
fun Modifier.glassBottomEdge(): Modifier {
    if (!glassActive()) return this
    val dark = isDark(MaterialTheme.colorScheme.background)
    val c = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
    return this.drawWithContent {
        drawContent()
        val y = size.height - 0.5.dp.toPx()
        drawLine(c, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
    }
}

/* ---------------- کنترل‌های شناور پایین صفحه (قرص ناوبری + دکمه‌ی پیام جدید) ---------------- */

/** ارتفاع مشترک کنترل‌های شناور پایین: قرص «گفتگوها/مخاطبین» و دکمه‌ی «پیام جدید». */
val FloatingControlHeight: Dp = 56.dp

/** فاصله‌ی کنترل‌های شناور از لبه‌های صفحه (به‌علاوه‌ی ارتفاع نوار ناوبری سیستم). */
val FloatingControlMargin: Dp = 16.dp

/**
 * قرص ناوبری پایین که AppRoot برای صفحه‌های اصلی (گفتگوها، مخاطبین) فراهم می‌کند.
 * خود صفحه آن را داخل همان Box ای می‌کشد که منبع تاری (Haze) دارد، تا قرص واقعاً فهرست زیرش را تار کند.
 */
val LocalBottomNav = compositionLocalOf<(@Composable (Modifier) -> Unit)?> { null }

/** فاصله‌ی پایین لازم برای فهرست‌ها تا آخرین ردیف زیر کنترل‌های شناور پنهان نماند. */
@Composable
fun floatingBottomPadding(): Dp {
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    return nav + FloatingControlHeight + FloatingControlMargin * 2
}

/**
 * سطح کنترل شناور: در ظاهر شیشه‌ای همان شیشه‌ی تار قاب‌ها با لبه‌ی ظریف
 * (با صرفه‌جویی باتری/اندروید ۱۲.۰ رنگ نیمه‌شفاف پررنگ)؛ در حالت عادی سطح توپر با سایه‌ی ملایم.
 */
@Composable
fun Modifier.floatingSurface(shape: Shape): Modifier =
    if (glassActive()) {
        this.glassChrome(shape)
    } else {
        this.shadow(4.dp, shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
    }
