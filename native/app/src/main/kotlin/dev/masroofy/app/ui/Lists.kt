package dev.masroofy.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.masroofy.core.J
import dev.masroofy.core.Ledger

private val LABELS = mapOf("amt" to "المبلغ", "monthly" to "القسط الشهري", "months" to "عدد الشهور", "target" to "المستهدف", "saved" to "المدخر", "cost" to "التكلفة", "value" to "القيمة الحالية",
    "due" to "الاستحقاق", "principal" to "الأصل", "dir" to "النوع", "note" to "ملاحظة", "start" to "البداية", "day" to "اليوم", "kind" to "النوع", "unit" to "الوحدة", "qty" to "الكمية")
private val HIDDEN = setOf("id", "name", "who", "ts", "u", "h", "pin", "plen", "ord")

/** عرض قائمة عناصر بصيغة الموقع. للقراءة حاليًا: الإضافة والتعديل بيتعملوا من الموقع وبيظهروا هنا تلقائيًا بالمزامنة. */
@Composable fun ItemList(items: List<J>, empty: String, extra: (J) -> String? = { null }) {
    if (items.isEmpty()) { Box(Modifier.fillMaxSize().padding(24.dp)) { Text(empty) }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(items, key = { it["id"].toString() }) { j ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text((j["name"] ?: j["who"] ?: "—").toString(), style = MaterialTheme.typography.titleMedium)
                j.entries.filter { it.key !in HIDDEN && (it.value is String || it.value is Number || it.value is Boolean) && it.value.toString().isNotBlank() }.take(6)
                    .forEach { (k, v) -> Text("${LABELS[k] ?: k}: ${if (v is Number) fmt(v.toDouble()) else if (v == "forMe") "ليّا عنده" else if (v == "onMe") "عليّا" else v}", style = MaterialTheme.typography.bodySmall) }
                extra(j)?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            } }
        }
    }
}

/** تقرير شهري حقيقي: دخل/مصروف/ادخار، المصروف حسب التصنيف، ومقارنة بالشهر اللي قبله. التحويلات والتسويات مش بتتحسب دخل ولا مصروف. */
@Composable fun ReportsTab(l: Ledger) {
    val months = remember(l.txs) { l.txs.map { it.ts.take(7) }.filter { it.length == 7 }.distinct().sortedDescending() }
    var idx by remember { mutableIntStateOf(0) }
    if (months.isEmpty()) { Box(Modifier.fillMaxSize().padding(24.dp)) { Text("مفيش حركات لسه. أول ما تسجّل حركة هتظهر هنا التقارير.") }; return }
    val m = months[idx.coerceIn(0, months.size - 1)]; val prev = months.getOrNull(idx + 1)
    val f = l.flow { it.ts.startsWith(m) }; val pf = prev?.let { p -> l.flow { it.ts.startsWith(p) } }
    val byCat = l.txs.filter { it.ts.startsWith(m) && it.type == dev.masroofy.core.TxType.OUT }.groupBy { it.cat.ifBlank { "غير مصنّف" } }.mapValues { e -> e.value.sumOf { it.egp } }.entries.sortedByDescending { it.value }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ if (idx < months.size - 1) idx++ }, enabled = idx < months.size - 1) { Text("◀ أقدم") }; Text(m, style = MaterialTheme.typography.titleLarge)
            TextButton({ if (idx > 0) idx-- }, enabled = idx > 0) { Text("أحدث ▶") } } }
        item { Card { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("دخل ${fmt(f.income)}", style = MaterialTheme.typography.titleMedium, color = Ink.income)
                Text("مصروف ${fmt(f.expense)}", style = MaterialTheme.typography.titleMedium, color = Ink.expense)
                Text("ادخار ${f.savingPct}%", style = MaterialTheme.typography.titleMedium, color = Ink.transfer)
            }
            pf?.let { Text("الشهر اللي قبله ($prev): دخل ${fmt(it.income)} • مصروف ${fmt(it.expense)}", style = MaterialTheme.typography.bodySmall) }
        } } }
        if (idx == 0) { val today = java.time.LocalDate.now(); val fc = dev.masroofy.core.Advisor.forecast(l, today, 0.0); val dom = today.dayOfMonth
            val prevSame = l.flow { it.ts.startsWith(java.time.YearMonth.from(today).minusMonths(1).toString()) && (it.ts.substring(8, 10).toIntOrNull() ?: 99) <= dom }
            item { Card { Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("الشهر ده مقابل نفس الفترة من الشهر اللي فات", style = MaterialTheme.typography.titleMedium)
                fun ch(a: Double, b: Double) = if (b > 0) " (${if (a >= b) "+" else ""}${Math.round((a - b) / b * 100)}%)" else ""
                Text("المصروف: ${fmt(f.expense)}${ch(f.expense, prevSame.expense)}"); Text("الدخل: ${fmt(f.income)}${ch(f.income, prevSame.income)}")
                if (fc.avg > 0) { Text("معدل الصرف اليومي: ${fmt(fc.avg)} • المتوقع تصرفه بنهاية الشهر: ${fmt(fc.projOut)}")
                    Text(if (fc.endLiq >= 0) "المتوقع يتبقى من السيولة: ${fmt(fc.endLiq)}" else "تنبيه: السيولة ممكن تنقص ${fmt(-fc.endLiq)} بنهاية الشهر", style = MaterialTheme.typography.titleSmall)
                    Text("التوقع قبل خصم الالتزامات القادمة (الفواتير والأقساط)؛ شوفها في التنبيهات.", style = MaterialTheme.typography.bodySmall) } } } } }
        item { SectionTitle("المصروف حسب التصنيف", Icons.Filled.PieChart, Ink.expense) }
        items(byCat, key = { it.key }) { (c, v) ->
            val frac = if (f.expense > 0) (v / f.expense).toFloat().coerceIn(0f, 1f) else 0f
            Column(Modifier.padding(vertical = 2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(c, style = MaterialTheme.typography.bodyLarge)
                    Text(fmt(v) + "  ·  " + Math.round(frac * 100) + "%", style = MaterialTheme.typography.titleSmall, color = Ink.expense)
                }
                LinearProgressIndicator(progress = { frac }, color = Ink.expense, trackColor = Ink.expenseBg, modifier = Modifier.fillMaxWidth().heightIn(min = 6.dp))
            }
        }
        item { Text("ملحوظة: المبالغ بالجنيه حسب سعر التحويل المسجّل وقت كل حركة.", style = MaterialTheme.typography.bodySmall) }
    }
}
