package com.pakat.messenger.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * سیگنال عمومی «چیز جدیدی در پیامک‌ها/مخاطبین هست».
 * از receiver، Activity و صفحه‌ها ارسال می‌شود تا فهرست پیام‌ها بلافاصله به‌روز شود.
 */
object RefreshBus {
    private val _tick = MutableStateFlow(0)
    val tick: StateFlow<Int> = _tick

    fun ping() {
        _tick.value = _tick.value + 1
    }
}
