package com.pakat.messenger.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.pakat.messenger.engine.DetectedLink
import com.pakat.messenger.engine.LinkDetector
import com.pakat.messenger.engine.LinkType

/**
 * لینک‌های داخل متن پیام.
 *
 * لمس لینک عمداً با LinkAnnotation (که خودش یک clickable جدا روی لینک می‌گذارد) پیاده نشده، چون آن‌وقت
 * نگه‌داشتن انگشت روی لینک هم منوی پیام را باز می‌کرد و هم با برداشتن انگشت لینک را. به‌جای آن همان یک
 * combinedClickable حباب/ردیف همه‌ی لمس‌ها را می‌گیرد و فقط در onClick (لمس کوتاه) بررسی می‌شود که محل
 * لمس روی لینک بوده یا نه. پس نگه‌داشتن انگشت همیشه همان منو یا انتخاب قبلی است و لمس متن معمولی همان رفتار قبلی.
 */
class LinkHitTester {
    internal var layout: TextLayoutResult? = null
    internal var textCoords: LayoutCoordinates? = null
    internal var containerCoords: LayoutCoordinates? = null
    internal var lastDown: Offset? = null
    internal var links: List<DetectedLink> = emptyList()
    internal var slopPx: Float = 0f

    /** لینکی که آخرین لمس روی آن بوده، یا null اگر لمس روی متن معمولی/بیرون متن بوده. */
    fun linkAtLastTouch(): DetectedLink? {
        val down = lastDown ?: return null
        val tl = layout ?: return null
        val tc = textCoords ?: return null
        val cc = containerCoords ?: return null
        if (links.isEmpty() || !tc.isAttached || !cc.isAttached) return null
        val p = try { tc.localPositionOf(cc, down) } catch (e: IllegalStateException) { return null }
        if (p.y < -slopPx || p.y > tl.size.height + slopPx) return null
        val line = tl.getLineForVerticalPosition(p.y.coerceIn(0f, tl.size.height.toFloat()))
        if (p.x < tl.getLineLeft(line) - slopPx || p.x > tl.getLineRight(line) + slopPx) return null
        val off = tl.getOffsetForPosition(p)
        val len = tl.layoutInput.text.length
        for (link in links) {
            for (i in intArrayOf(off - 1, off)) {
                if (i < link.start || i >= link.end || i < 0 || i >= len) continue
                if (tl.getBoundingBox(i).inflate(slopPx).contains(p)) return link
            }
        }
        return null
    }
}

@Composable
fun rememberLinkHitTester(): LinkHitTester {
    val h = remember { LinkHitTester() }
    h.slopPx = with(LocalDensity.current) { 6.dp.toPx() }
    return h
}

/**
 * روی همان گره‌ای بگذارید که combinedClickable دارد (درست پیش از آن) تا محل لمس ثبت شود.
 * هیچ رویدادی مصرف نمی‌شود، پس نگه‌داشتن انگشت و لمس معمولی دست نمی‌خورند.
 */
fun Modifier.trackLinkTouches(h: LinkHitTester): Modifier = this
    .onGloballyPositioned { h.containerCoords = it }
    .pointerInput(h) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            h.lastDown = down.position
        }
    }

/** رنگ لینک: آبیِ تم (secondary) روی هر دو رنگ حباب (ورودی/خروجی) و در ظاهر شیشه‌ای کنتراست کافی دارد. */
@Composable
fun linkColor(): Color = MaterialTheme.colorScheme.secondary

/** متن پیام با لینک‌های زیرخط‌دار. لمس لینک را combinedClickable والد (با [LinkHitTester]) مدیریت می‌کند. */
@Composable
fun LinkifiedText(
    text: String,
    h: LinkHitTester,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    onOpenLink: ((DetectedLink) -> Unit)? = null,
) {
    val links = remember(text) { LinkDetector.detect(text) }
    val lc = linkColor()
    val annotated = remember(text, links, lc) {
        buildAnnotatedString {
            append(text)
            links.forEach { l ->
                addStyle(SpanStyle(color = lc, textDecoration = TextDecoration.Underline), l.start, l.end)
            }
        }
    }
    h.links = links
    val a11y = if (links.isNotEmpty() && onOpenLink != null) {
        Modifier.semantics {
            customActions = links.map { l ->
                CustomAccessibilityAction("باز کردن ${l.text}") { onOpenLink(l); true }
            }
        }
    } else Modifier
    Text(
        annotated,
        modifier = modifier.then(a11y).onGloballyPositioned { h.textCoords = it },
        color = color,
        style = style,
        onTextLayout = { h.layout = it },
    )
}

/** باز کردن لینک با برنامه‌ی مناسب؛ تلفن فقط شماره‌گیر را باز می‌کند و تماس نمی‌گیرد. */
fun openLink(ctx: Context, link: DetectedLink) {
    val intent = Intent(if (link.type == LinkType.PHONE) Intent.ACTION_DIAL else Intent.ACTION_VIEW, Uri.parse(link.target))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        toast(ctx, "برنامه‌ای برای باز کردن این لینک پیدا نشد")
    } catch (e: SecurityException) {
        toast(ctx, "باز کردن این لینک ممکن نشد")
    }
}

/** پنجره‌ی تأیید پیش از باز کردن لینک پیام‌های ناشناس یا قرنطینه: نشانی کامل با دامنه‌ی برجسته. */
@Composable
fun LinkConfirmDialog(link: DetectedLink, onDismiss: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val host = link.host
    val target = link.target
    val hi = MaterialTheme.colorScheme.primary
    val shown = remember(target, host, hi) {
        buildAnnotatedString {
            val i = if (host.isEmpty()) -1 else target.indexOf(host, ignoreCase = true)
            if (i < 0) {
                append(target)
            } else {
                append(target.substring(0, i))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = hi, background = hi.copy(alpha = 0.14f))) {
                    append(target.substring(i, i + host.length))
                }
                append(target.substring(i + host.length))
            }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("باز کردن این لینک؟") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                if (host.isNotEmpty()) {
                    Text(
                        host,
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Ltr),
                        fontWeight = FontWeight.Bold,
                        color = hi,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Text(
                    shown,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr, textAlign = TextAlign.Left),
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(8.dp),
                )
                Text(
                    "این پیام از فرستنده‌ی ناشناس است یا در قرنطینه/هرزنامه قرار دارد. فقط اگر به فرستنده و این نشانی اطمینان دارید باز کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = onOpen) { Text("باز کردن") } },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(android.content.ClipboardManager::class.java)
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("لینک", target.removePrefix("tel:").removePrefix("mailto:")))
                    toast(ctx, "کپی شد")
                    onDismiss()
                }) { Text("کپی") }
                TextButton(onClick = onDismiss) { Text("انصراف") }
            }
        },
    )
}
