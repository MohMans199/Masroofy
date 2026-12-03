package dev.masroofy.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.masroofy.core.*
import java.util.UUID

/** شاشة الإضافة/السحب/التحويل. الحساب بيتحدد تلقائيًا من البطاقة، والتحويل مش بيتحسب دخل ولا مصروف، والأثر بيظهر قبل التأكيد. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun TxSheet(l: Ledger, req: SheetRequest, onDismiss: () -> Unit, onSave: (List<Tx>) -> Unit) {
    val accs = l.accounts.filter { !it.archived }
    var kind by remember { mutableStateOf(req.kind) }
    var from by remember { mutableStateOf(req.accId.ifEmpty { accs.firstOrNull()?.id ?: "" }) }
    var to by remember { mutableStateOf("") }
    var amt by remember { mutableStateOf("") }; var amt2 by remember { mutableStateOf("") }; var fee by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var ts by remember { mutableStateOf(nowIso()) }
    val A = accs.firstOrNull { it.id == from }; val B = accs.firstOrNull { it.id == to }
    val amount = amt.toDoubleOrNull() ?: 0.0
    val diffCur = kind == TxKind.TRANSFER && A != null && B != null && A.unit != B.unit
    val tsOk = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}""").matches(ts)
    val id = remember { "t" + UUID.randomUUID().toString().replace("-", "").take(12) }

    fun build(): List<Tx> {
        val a = A ?: return emptyList()
        val egp = amount * l.rates(a)
        return when (kind) {
            TxKind.INCOME -> listOf(Tx(id, TxType.IN, ts, acc = a.id, amt = amount, cat = cat, note = note, egp = egp))
            TxKind.EXPENSE -> listOf(Tx(id, TxType.OUT, ts, acc = a.id, amt = amount, cat = cat, note = note, egp = egp))
            TxKind.TRANSFER -> buildList {
                add(Tx(id, TxType.MOVE, ts, acc = a.id, to = to, amt = amount, amt2 = if (diffCur) amt2.toDoubleOrNull() else null, note = note, egp = 0.0))
                val f = fee.toDoubleOrNull() ?: 0.0
                if (f > 0) add(Tx(id + "f", TxType.OUT, ts, acc = a.id, amt = f, cat = "رسوم تحويل", note = "رسوم تحويل", egp = f * l.rates(a)))
            }
        }
    }
    val txs = if (amount > 0 && A != null) build() else emptyList()
    val valid = txs.isNotEmpty() && tsOk && (kind != TxKind.TRANSFER || (B != null && B.id != A?.id && (!diffCur || (amt2.toDoubleOrNull() ?: 0.0) > 0)))
    // الأثر قبل التأكيد: نجمع أثر كل الحركات على كل حساب
    val impact = if (valid) accs.mapNotNull { a -> val d = txs.sumOf { l.deltaFor(it, a) }; if (d != 0.0) Triple(a, l.balance(a), l.balance(a) + d) else null } else emptyList()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { TxKind.values().forEach { k -> FilterChip(kind == k, { kind = k }, label = { Text(k.label) }) } }
            AccPick(if (kind == TxKind.TRANSFER) "من حساب" else "الحساب", accs, from) { from = it }
            if (kind == TxKind.TRANSFER) {
                TextButton({ val x = from; from = to; to = x }, enabled = to.isNotEmpty()) { Text("⇅ عكس الاتجاه") }
                AccPick("إلى حساب", accs.filter { it.id != from }, to) { to = it }
            }
            OutlinedTextField(amt, { amt = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("المبلغ${A?.let { " (${it.unit})" } ?: ""}") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (diffCur) OutlinedTextField(amt2, { amt2 = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("المبلغ الداخل (${B?.unit})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (kind == TxKind.TRANSFER) OutlinedTextField(fee, { fee = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("رسوم التحويل (اختياري، بتتسجل مصروف مستقل)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            else OutlinedTextField(cat, { cat = it }, label = { Text("التصنيف") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(note, { note = it }, label = { Text("ملاحظة") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(ts, { ts = it }, label = { Text("التاريخ والوقت (تلقائي، ممكن تغيّره)") }, singleLine = true, isError = !tsOk, modifier = Modifier.fillMaxWidth())
            if (impact.isNotEmpty()) Card { Column(Modifier.padding(12.dp)) {
                Text("أثر العملية", style = MaterialTheme.typography.labelLarge)
                impact.forEach { (a, b, c) -> Text("${a.name}: ${fmt(b)} ← ${fmt(c)}") }
                if (kind == TxKind.TRANSFER) Text("تحويل: لا يُحسب دخلًا أو مصروفًا", style = MaterialTheme.typography.bodySmall)
            } }
            Button({ onSave(txs) }, enabled = valid, modifier = Modifier.fillMaxWidth()) { Text("تأكيد") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun AccPick(label: String, accs: List<Account>, sel: String, onSel: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(accs.firstOrNull { it.id == sel }?.name ?: "", {}, readOnly = true, label = { Text(label) }, modifier = Modifier.menuAnchor().fillMaxWidth(),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) { accs.forEach { a -> DropdownMenuItem({ Text(a.name) }, { onSel(a.id); open = false }) } }
    }
}
