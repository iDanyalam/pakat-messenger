package com.pakat.messenger

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pakat.messenger.data.RefreshBus
import com.pakat.messenger.engine.TextNorm
import com.pakat.messenger.sms.Notifier
import com.pakat.messenger.ui.AppRoot
import com.pakat.messenger.ui.AppTheme

class MainActivity : ComponentActivity() {
    /** گفتگویی که باید مستقیم باز شود (از روی اعلان یا لینک sms:). */
    private val pendingThreadKey = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // در چرخش صفحه دوباره به گفتگو پرش نکن؛ فقط در شروع تازه.
        if (savedInstanceState == null) {
            pendingThreadKey.value = extractThreadKey(intent)
        }
        setContent {
            val key by pendingThreadKey
            AppTheme {
                AppRoot(
                    pendingThreadKey = key,
                    onPendingThreadHandled = { pendingThreadKey.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractThreadKey(intent)?.let { pendingThreadKey.value = it }
    }

    override fun onResume() {
        super.onResume()
        // پیامک‌های جدیدی که هنگام بسته/در پس‌زمینه بودن برنامه رسیده‌اند فوراً دیده شوند.
        RefreshBus.ping()
    }

    private fun extractThreadKey(intent: Intent?): String? {
        if (intent == null) return null
        intent.getStringExtra(Notifier.EXTRA_THREAD_KEY)?.takeIf { it.isNotBlank() }?.let { return it }
        if (intent.action == Intent.ACTION_SENDTO || intent.action == Intent.ACTION_SEND) {
            val data = intent.data ?: return null
            val scheme = data.scheme?.lowercase()
            if (scheme == "sms" || scheme == "smsto" || scheme == "mms" || scheme == "mmsto") {
                val raw = data.schemeSpecificPart?.substringBefore('?')?.trim()
                if (!raw.isNullOrEmpty()) return TextNorm.normalizeSender(raw)
            }
        }
        return null
    }
}
