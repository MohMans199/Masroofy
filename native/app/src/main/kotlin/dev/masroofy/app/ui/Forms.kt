package dev.masroofy.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * حقل في نموذج. kind: text | num | date | month | select | hint.
 * select: opts = (القيمة، الاسم). show: يخفي الحقل حسب باقي القيم. التواريخ بتتكتب بصيغة 2026-12-05 والشهر 2026-12 (بنتحقق منها قبل الحفظ).
 */
data class F(val key: String, val label: String, val kind: String = "text", val opts: List<Pair<String, String>> = emptyList(), val show: ((Map<String, String>) -> Boolean)? = null, val text: ((Map<String, String>) -> String)? = null)

fun isDate(s: String) = runCatching { java.time.LocalDate.parse(s) }.isSuccess
fun isMonth(s: String) = Regex("\\d{4}-(0[1-9]|1[0-2])").matches(s)
fun numOf(s: String): Double = s.replace(',', '.').trim().toDoubleOrNull() ?: 0.0
fun today(): String = java.time.LocalDate.now().toString()

/** نموذج موحّد لكل الإضافات والتعديلات. validate بيرجّع رسالة خطأ أو null. onSave ممكن يرمي استثناء فيتعرض. onDelete اختياري. */
@Composable fun FormDialog(title: String, fields: List<F>, init: Map<String, String>, saveLabel: String = "حفظ", validate: (Map<String, String>) -> String? = { null },
                           onDelete: (suspend () -> Unit)? = null, deleteLabel: String = "حذف", onDismiss: () -> Unit, onSave: suspend (Map<String, String>) -> Unit) {
    val vals = remember { mutableStateMapOf<String, String>().also { it.putAll(init) } }
    var err by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var confirmDel by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val snap: Map<String, String> = vals.toMap()
            fields.filter { it.show?.invoke(snap) ?: true }.forEach { f ->
                when (f.kind) {
                    "hint" -> Text(f.text?.invoke(snap) ?: f.label, style = MaterialTheme.typography.bodyMedium)
                    "select" -> { Text(f.label, style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            f.opts.forEach { (v, n) -> FilterChip((vals[f.key] ?: "") == v, { vals[f.key] = v }, label = { Text(n) }) } } }
                    else -> OutlinedTextField(vals[f.key] ?: "", { x -> vals[f.key] = if (f.kind == "num") x.filter { c -> c.isDigit() || c == '.' || c == '-' } else x },
                        label = { Text(f.label + (if (f.kind == "date") " (2026-12-31)" else if (f.kind == "month") " (2026-12)" else "")) }, singleLine = f.key != "note",
                        keyboardOptions = KeyboardOptions(keyboardType = if (f.kind == "num") KeyboardType.Decimal else if (f.kind == "date" || f.kind == "month") KeyboardType.Number else KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth())
                }
            }
            if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (onDelete != null) { if (!confirmDel) TextButton({ confirmDel = true }) { Text(deleteLabel, color = MaterialTheme.colorScheme.error) }
                else TextButton({ scope.launch { runCatching { onDelete() }.onSuccess { onDismiss() }.onFailure { err = it.message ?: "تعذر الحذف"; confirmDel = false } } }) { Text("تأكيد: $deleteLabel", color = MaterialTheme.colorScheme.error) } }
        }
    }, confirmButton = {
        TextButton({ val s: Map<String, String> = vals.toMap(); val e = validate(s); if (e != null) { err = e; return@TextButton }
            busy = true; scope.launch { try { onSave(s); onDismiss() } catch (x: Exception) { err = x.message ?: "تعذر الحفظ" } finally { busy = false } } }, enabled = !busy) { Text(saveLabel) }
    }, dismissButton = { TextButton(onDismiss) { Text("إلغاء") } })
}

/** عرض مبلغ بصيغة موحدة. */
fun money(x: Double) = "${fmt(x)} ج"
