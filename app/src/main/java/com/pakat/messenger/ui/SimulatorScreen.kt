@file:OptIn(ExperimentalMaterial3Api::class)

package com.pakat.messenger.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pakat.messenger.data.Graph
import com.pakat.messenger.engine.Decision
import com.pakat.messenger.engine.RuleSet
import com.pakat.messenger.engine.SmsMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Sample(val title: String, val sender: String, val body: String)

private val SAMPLES = listOf(
    Sample("۱ احراز هویت", "300012", "کد ورود شما 483921 است."),
    Sample("۲ احراز هویت + دامنه", "300012", "کد ورود شما 483921 است. ورود از طریق example.ir"),
    Sample("۳ تبلیغ + لینک کوتاه", "+989121234567", "فرصت ویژه! برای دریافت جایزه روی لینک bit.ly/abc کلیک کنید."),
    Sample("۴ تراکنش بانکی", "1000123", "برداشت ۵۰۰۰۰۰ ریال، تاریخ ۱۴۰۵/۰۹/۲۰، ساعت ۱۴:۳۰"),
    Sample("۵ تبلیغ بدون لینک", "+989121234567", "فروش ویژه محصولات با تخفیف استثنایی. همین حالا خرید کنید."),
)

@Composable
fun SimulatorScreen(onBack: () -> Unit) {
    Screen("شبیه‌ساز قوانین", onBack = onBack) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(12.dp)) {
            Text("یک پیامک نمونه وارد کنید تا ببینید کدام شرط‌ها و قوانین اجرا می‌شوند. هیچ پیامکی تغییر نمی‌کند.", style = MaterialTheme.typography.bodySmall)
            Gap()
            SimulatorPanel { Graph.repo.loadRuleSet() }
        }
    }
}

@Composable
fun SimulatorPanel(provider: suspend () -> RuleSet) {
    var sender by remember { mutableStateOf("+989121234567") }
    var body by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Decision?>(null) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SAMPLES.forEach { s -> AssistChip(onClick = { sender = s.sender; body = s.body }, label = { Text(s.title) }) }
        }
        OutlinedTextField(sender, { sender = it }, Modifier.fillMaxWidth(), label = { Text("فرستنده") }, singleLine = true)
        OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("متن پیامک") }, minLines = 3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = saved, onCheckedChange = { saved = it })
            Text("فرستنده در مخاطبین ذخیره است")
        }
        Button(onClick = {
            scope.launch {
                result = withContext(Dispatchers.Default) {
                    Graph.engine.evaluate(SmsMessage(sender, body, System.currentTimeMillis(), saved), provider())
                }
            }
        }) { Text("اجرای آزمایش") }
        result?.let { d ->
            Text("نتیجه: ${d.disposition.title}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            SelectionContainer { Text(d.explain(), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall) }
        }
    }
}
